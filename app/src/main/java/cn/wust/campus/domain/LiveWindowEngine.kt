package cn.wust.campus.domain

import cn.wust.campus.data.db.TaskEntity
import cn.wust.campus.data.prefs.LiveNotifyConfig
import cn.wust.campus.data.prefs.LiveRefreshMode
import cn.wust.campus.notify.LiveEventPayload
import cn.wust.campus.notify.LiveIslandStyleResolver
import cn.wust.campus.notify.LiveNotificationManager
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Serializable
data class PreviewLiveSession(
    val title: String,
    val location: String,
    val startTimeText: String,
    val endTimeText: String,
    val leadMinutes: Int,
    val classStartMs: Long,
    val classEndMs: Long,
    val includeInClass: Boolean = true,
    val forceFallback: Boolean = false
) {
    val windowEndMs: Long
        get() = if (includeInClass) classEndMs else classStartMs

    fun isActiveAt(nowMs: Long): Boolean = nowMs < windowEndMs
}

data class LiveNotificationSignature(
    val primaryId: String,
    val chipText: String,
    val title: String,
    val expandedText: String,
    val subText: String,
    val progressPercent: Int,
    val altId: String?,
    val altTitle: String?,
    val accentArgb: Long,
    val useFallback: Boolean,
    val capsuleIconId: String,
    val largeIconMode: String,
    val customLargeIconPath: String?,
    val progressStyle: String,
    val trackerMode: String
)

/**
 * 实况通知（流体云 / 灵动岛）窗口级保活与省电刷新纯逻辑引擎（零 Android 依赖）：
 * 1. 仅在存在活跃课程窗口、6 小时内紧急待办或有效测试预览期时允许运行窗口级轻前台服务，空闲/收起/关闭时 0 驻留；
 * 2. 亮屏（isScreenInteractive=true）时精准对齐每分钟（或均衡 5 分钟）整点 +250ms 刷新，灭屏时返回 null（0 次唤醒）；
 * 3. 对通知可见字段计算内容签名去重（Dedupe），同一分钟内重复触发不重发 Binder 通知；
 * 4. 让「发送实况通知」测试预览具备真实的分钟级倒计时与课中切换，方便用户在真机流体云直接验证实时刷新。
 */
object LiveWindowEngine {
    private const val MINUTE_MS = 60_000L
    private const val FIVE_MINUTES_MS = 5L * MINUTE_MS
    private const val TICK_OFFSET_MS = 250L
    private const val MIN_DELAY_MS = 1_000L
    private const val EARLY_JITTER_WINDOW_MS = 500L
    private val HH_MM_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun createPreviewSession(
        nowMs: Long,
        zoneId: ZoneId,
        title: String,
        location: String,
        leadMinutes: Int = 25,
        durationMinutes: Int = 45,
        includeInClass: Boolean = true,
        forceFallback: Boolean = false
    ): PreviewLiveSession {
        val safeLead = leadMinutes.coerceIn(1, 120)
        val safeDuration = durationMinutes.coerceIn(5, 180)
        val alignedStartMs = ((nowMs / MINUTE_MS) + safeLead.toLong()) * MINUTE_MS
        val alignedEndMs = alignedStartMs + safeDuration.toLong() * MINUTE_MS
        val startText = Instant.ofEpochMilli(alignedStartMs).atZone(zoneId).toLocalTime().format(HH_MM_FMT)
        val endText = Instant.ofEpochMilli(alignedEndMs).atZone(zoneId).toLocalTime().format(HH_MM_FMT)
        return PreviewLiveSession(
            title = title,
            location = location,
            startTimeText = startText,
            endTimeText = endText,
            leadMinutes = safeLead,
            classStartMs = alignedStartMs,
            classEndMs = alignedEndMs,
            includeInClass = includeInClass,
            forceFallback = forceFallback
        )
    }

    fun buildPreviewPayload(nowMs: Long, session: PreviewLiveSession): LiveEventPayload {
        val base = ReminderPlanner.buildClassLivePayload(
            nowMs = nowMs,
            courseId = "preview",
            courseName = session.title,
            location = session.location,
            startTimeText = session.startTimeText,
            endTimeText = session.endTimeText,
            classStartMs = session.classStartMs,
            classEndMs = session.classEndMs,
            leadMinutes = session.leadMinutes
        )
        return base.copy(id = LiveNotificationManager.PREVIEW_CLASS_ID)
    }

    fun buildSignature(
        config: LiveNotifyConfig,
        primary: LiveEventPayload,
        alternate: LiveEventPayload?,
        accentArgb: Long,
        useFallback: Boolean
    ): LiveNotificationSignature = LiveNotificationSignature(
        primaryId = primary.id,
        chipText = LiveIslandStyleResolver.formatChipText(config.chipMode, primary),
        title = primary.title,
        expandedText = LiveIslandStyleResolver.formatExpandedContentText(primary),
        subText = if (useFallback) "通知栏提醒" else primary.tag,
        progressPercent = primary.progressPercent.coerceIn(0, 100),
        altId = alternate?.id,
        altTitle = alternate?.title?.take(8),
        accentArgb = accentArgb,
        useFallback = useFallback,
        capsuleIconId = config.capsuleIcon.id,
        largeIconMode = config.largeIconMode.name,
        customLargeIconPath = config.customLargeIconPath,
        progressStyle = config.progressStyle.name,
        trackerMode = config.trackerMode.name
    )

    fun shouldPostNotification(
        previous: LiveNotificationSignature?,
        next: LiveNotificationSignature,
        forceRepost: Boolean = false
    ): Boolean {
        if (forceRepost || previous == null) return true
        return previous != next
    }

    fun shouldRunForegroundWindow(
        action: LiveNotificationAction,
        hasActivePreview: Boolean
    ): Boolean = when (action) {
        is LiveNotificationAction.Show -> true
        LiveNotificationAction.KeepPreview -> hasActivePreview
        LiveNotificationAction.KeepDismissed,
        LiveNotificationAction.Cancel -> false
    }

    /**
     * 若系统广播或 Handler 在整点前最后 500ms 内略微提前触发（如 08:05:59.700），
     * 归一到该整点后 100ms，避免 ceil((startMs - nowMs) / 60s) 卡在上一分钟数字。
     */
    fun normalizeTickNowMs(rawNowMs: Long): Long {
        val mod = rawNowMs % MINUTE_MS
        return if (mod >= MINUTE_MS - EARLY_JITTER_WINDOW_MS) {
            ((rawNowMs + EARLY_JITTER_WINDOW_MS + 100L) / MINUTE_MS) * MINUTE_MS + 100L
        } else {
            rawNowMs
        }
    }

    fun resolveNextBoundaryMs(
        nowMs: Long,
        activeClass: ActiveClassWindow?,
        activeUrgentTask: TaskEntity?,
        previewSession: PreviewLiveSession?,
        inClassProgress: Boolean
    ): Long? {
        val candidates = buildList {
            if (activeClass != null) {
                if (!activeClass.inClass && activeClass.classStartMs > nowMs) {
                    add(activeClass.classStartMs)
                }
                val endMs = if (inClassProgress) activeClass.classEndMs else activeClass.classStartMs
                if (endMs > nowMs) add(endMs)
            }
            activeUrgentTask?.dueEpochMs?.takeIf { it > nowMs }?.let(::add)
            if (activeClass == null && activeUrgentTask == null && previewSession != null && previewSession.isActiveAt(nowMs)) {
                if (nowMs < previewSession.classStartMs) {
                    add(previewSession.classStartMs)
                }
                if (previewSession.windowEndMs > nowMs) {
                    add(previewSession.windowEndMs)
                }
            }
        }
        return candidates.minOrNull()
    }

    fun computeNextInteractiveTickDelayMs(
        nowMs: Long,
        isScreenInteractive: Boolean,
        refreshMode: LiveRefreshMode,
        nextBoundaryMs: Long?
    ): Long? {
        if (!isScreenInteractive) return null
        val boundaryTargetMs = nextBoundaryMs?.takeIf { it > nowMs }?.let { it + TICK_OFFSET_MS }
        val targetMs: Long? = when (refreshMode) {
            LiveRefreshMode.REALTIME -> {
                val nextMinMs = ((nowMs / MINUTE_MS) + 1L) * MINUTE_MS + TICK_OFFSET_MS
                if (boundaryTargetMs != null) minOf(nextMinMs, boundaryTargetMs) else nextMinMs
            }

            LiveRefreshMode.BALANCED -> {
                val remToBoundary = if (nextBoundaryMs != null) nextBoundaryMs - nowMs else Long.MAX_VALUE
                if (remToBoundary <= FIVE_MINUTES_MS) {
                    val nextMinMs = ((nowMs / MINUTE_MS) + 1L) * MINUTE_MS + TICK_OFFSET_MS
                    if (boundaryTargetMs != null) minOf(nextMinMs, boundaryTargetMs) else nextMinMs
                } else {
                    val next5mMs = ((nowMs / FIVE_MINUTES_MS) + 1L) * FIVE_MINUTES_MS + TICK_OFFSET_MS
                    val enterFinal5mMs = nextBoundaryMs?.let { it - FIVE_MINUTES_MS + TICK_OFFSET_MS }
                    listOfNotNull(next5mMs, enterFinal5mMs, boundaryTargetMs)
                        .filter { it > nowMs }
                        .minOrNull()
                }
            }

            LiveRefreshMode.POWER_SAVER -> boundaryTargetMs
        }
        return targetMs?.let { (it - nowMs).coerceAtLeast(MIN_DELAY_MS) }
    }
}
