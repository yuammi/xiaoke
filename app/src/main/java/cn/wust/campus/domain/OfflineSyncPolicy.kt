package cn.wust.campus.domain

import cn.wust.campus.data.db.PlatformAccountEntity
import cn.wust.campus.data.db.TaskEntity
import cn.wust.campus.data.prefs.SyncInterval
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class TodaySyncFooterInfo(
    val syncTimeLine: String?,
    val boundaryNote: String,
    val isStale: Boolean
)

/**
 * 离线优先同步展示策略：
 * - 武科大教务属于「学期初导入、平时离线使用、出成绩/考场时按需更新」的数据源，
 *   本地已有课表或成绩时绝不在首页弹出过期提醒；
 * - 学业平台断开后用户在首页点关闭，即持久化静默直至该平台重新连接成功（或被停用），
 *   切页、杀后台与重启 App 不再反复弹出横幅；再次连接后若未来又断开，作为新一轮事件提醒一次；
 * - 回到应用前台时，若距上次学习平台同步超过阈值且网络符合用户偏好，则无感静默补刷，
 *   并在「我的」「今日」底部与登录提示处以克制微文案说明同步延迟与覆盖边界，不弹窗打扰。
 */
object OfflineSyncPolicy {
    const val FOREGROUND_AUTO_REFRESH_MIN_AGE_MS: Long = 30L * 60L * 1000L
    const val STALE_SYNC_HINT_THRESHOLD_MS: Long = 12L * 60L * 60L * 1000L

    const val PROFILE_PLATFORM_SUBTITLE = "快捷汇总常见待办，受同步时机与页面格式影响，请以官方为准"
    const val TODAY_PLATFORM_BOUNDARY_NOTE = "聚合待办仅供参考，可能有延迟或未覆盖项，重要截止请以原平台为准"
    const val WEB_LOGIN_PLATFORM_HINT = "登录后快捷同步常见待办，实际安排请以原平台为准"
    const val AUTO_SYNC_POWER_SAVE_NOTE =
        "按所选频率更新已启用且已登录的学习平台，受系统省电策略影响后台同步可能延迟，回到应用可刷新最新待办；武科大教务仅在你手动更新时联网"

    private val hhmmFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    fun visibleExpiredPlatforms(
        platforms: List<PlatformAccountEntity>,
        hasLocalWustData: Boolean,
        dismissedIds: Set<String>
    ): List<PlatformAccountEntity> = platforms.filter { account ->
        if (account.status != "expired") return@filter false
        if (account.id in dismissedIds) return@filter false
        if (account.id == "wust" && hasLocalWustData) return@filter false
        true
    }

    /**
     * 当平台重新登录恢复 `connected`、退出变为 `unlinked` 或在设置中被停用时，
     * 自动清理对应的首页过期静默记录；冷启动 Room 尚未发射数据（空列表）时原样保留。
     */
    fun pruneDismissedExpiredIds(
        dismissedIds: Set<String>,
        platforms: List<PlatformAccountEntity>,
        enabledLearningPlatforms: Set<String>? = null
    ): Set<String> {
        if (dismissedIds.isEmpty() || platforms.isEmpty()) return dismissedIds
        val activeExpiredIds = platforms.asSequence()
            .filter { it.status == "expired" }
            .filter { account ->
                account.id == "wust" || enabledLearningPlatforms == null || account.id in enabledLearningPlatforms
            }
            .map { it.id }
            .toSet()
        return dismissedIds.intersect(activeExpiredIds)
    }

    /**
     * 首页横幅已关闭后，仅在用户主动切到该已断开平台的筛选标签时提供极轻重登提示；
     * 若顶部横幅已在展示同一平台，避免重复出现。
     */
    fun selectedFilterExpiredPlatform(
        activeFilter: String,
        platforms: List<PlatformAccountEntity>,
        visibleBannerPlatformId: String?
    ): PlatformAccountEntity? {
        if (activeFilter == "all" || activeFilter == "urgent" || activeFilter == "manual") return null
        if (activeFilter == visibleBannerPlatformId) return null
        return platforms.firstOrNull { it.id == activeFilter && it.status == "expired" }
    }

    fun buildSyncAllPlatformsFeedback(
        syncedCount: Int,
        newlyExpiredNames: List<String>,
        alreadyExpiredEnabledNames: List<String>,
        failedCount: Int
    ): String = when {
        syncedCount > 0 -> "已同步 $syncedCount 个平台的待办"
        newlyExpiredNames.isNotEmpty() -> "${newlyExpiredNames.first()}已断开，请重新登录"
        alreadyExpiredEnabledNames.isNotEmpty() -> "${alreadyExpiredEnabledNames.first()}已断开，请重新登录"
        failedCount > 0 -> "同步未完成，请稍后再试"
        else -> "还没有已登录的学业平台"
    }

    /**
     * 决定返回前台时是否静默补刷已连接的学习平台：
     * - 严格尊重「仅手动」与「仅在 Wi-Fi 下自动同步」；
     * - 仅在存在已启用且状态为 `connected` 的学习平台时触发，绝不静默弹出登录页；
     * - 距上次同步未满 30 分钟时不重复打扰网络。
     */
    fun shouldAutoRefreshOnResume(
        syncInterval: SyncInterval,
        wifiOnlySync: Boolean,
        isNetworkAvailable: Boolean,
        isUnmeteredNetwork: Boolean,
        enabledLearningPlatforms: Set<String>,
        platforms: List<PlatformAccountEntity>,
        lastSyncEpochMs: Long,
        nowMs: Long,
        isAlreadySyncingLearningPlatform: Boolean
    ): Boolean {
        if (syncInterval == SyncInterval.MANUAL) return false
        if (isAlreadySyncingLearningPlatform) return false
        if (!isNetworkAvailable) return false
        if (wifiOnlySync && !isUnmeteredNetwork) return false
        if (enabledLearningPlatforms.isEmpty()) return false
        val hasConnectedPlatform = platforms.any { account ->
            account.id != "wust" &&
                account.id in enabledLearningPlatforms &&
                account.status == "connected"
        }
        if (!hasConnectedPlatform) return false
        if (lastSyncEpochMs > 0L && (nowMs - lastSyncEpochMs) < FOREGROUND_AUTO_REFRESH_MIN_AGE_MS) {
            return false
        }
        return true
    }

    /**
     * 生成「今日」待办列表底部的克制注脚（仅涉及学习平台待办时展示，不使用中圆点分割）：
     * - 位于所有待办卡片下方，不抢占首屏焦点，不弹窗打扰；
     * - 超过 12 小时未同步时仅温和提示「点右上角可刷新」。
     */
    fun resolveTodaySyncFooter(
        activeFilter: String,
        enabledLearningPlatforms: Set<String>,
        platforms: List<PlatformAccountEntity>,
        tasks: List<TaskEntity>,
        lastPlatformSyncEpochMs: Long,
        legacyLastSyncText: String,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): TodaySyncFooterInfo? {
        if (activeFilter == "manual" || enabledLearningPlatforms.isEmpty()) return null
        val hasLinkedPlatform = platforms.any { account ->
            account.id != "wust" &&
                account.id in enabledLearningPlatforms &&
                (account.status == "connected" || account.status == "expired")
        }
        val hasPlatformTask = tasks.any { it.source != "manual" && it.source in enabledLearningPlatforms }
        if (!hasLinkedPlatform && !hasPlatformTask) return null

        val (syncTimeLine, isStale) = when {
            lastPlatformSyncEpochMs > 0L -> {
                val elapsedMs = (nowMs - lastPlatformSyncEpochMs).coerceAtLeast(0L)
                val stale = elapsedMs >= STALE_SYNC_HINT_THRESHOLD_MS
                val line = when {
                    elapsedMs < 60_000L -> "刚刚已同步"
                    elapsedMs < 60L * 60_000L -> "${elapsedMs / 60_000L} 分钟前同步"
                    !stale -> {
                        val syncZoned = Instant.ofEpochMilli(lastPlatformSyncEpochMs).atZone(zoneId)
                        val nowZoned = Instant.ofEpochMilli(nowMs).atZone(zoneId)
                        val hhmm = syncZoned.format(hhmmFormatter)
                        when (syncZoned.toLocalDate()) {
                            nowZoned.toLocalDate() -> "今天 $hhmm 同步"
                            nowZoned.toLocalDate().minusDays(1) -> "昨天 $hhmm 同步"
                            else -> "${syncZoned.monthValue} 月 ${syncZoned.dayOfMonth} 日 $hhmm 同步"
                        }
                    }
                    elapsedMs < 24L * 60L * 60_000L -> {
                        val hours = (elapsedMs / 3_600_000L).coerceAtLeast(12L)
                        "距上次同步已超过 $hours 小时，点右上角可刷新"
                    }
                    else -> {
                        val days = (elapsedMs / 86_400_000L).coerceAtLeast(1L)
                        "上次同步已是 $days 天前，点右上角可刷新"
                    }
                }
                line to stale
            }
            legacyLastSyncText.isNotBlank() && legacyLastSyncText != "未同步" -> {
                "上次同步：$legacyLastSyncText" to false
            }
            else -> null to false
        }

        return TodaySyncFooterInfo(
            syncTimeLine = syncTimeLine,
            boundaryNote = TODAY_PLATFORM_BOUNDARY_NOTE,
            isStale = isStale
        )
    }
}
