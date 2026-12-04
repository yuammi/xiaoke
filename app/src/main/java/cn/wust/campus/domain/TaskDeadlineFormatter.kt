package cn.wust.campus.domain

import cn.wust.campus.data.db.TaskEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.ceil

enum class TaskUrgency {
    OVERDUE,
    URGENT,
    UPCOMING,
    HANDLED
}

data class TaskDeadlinePresentation(
    val label: String,
    val urgency: TaskUrgency,
    val isUrgent: Boolean,
    val isOverdue: Boolean,
    val remainingMs: Long?
)

/**
 * 待办截止时间离线动态计算单一真源（纯 Kotlin，零 Android 依赖）：
 * - 所有已解析出绝对截止时间戳（dueEpochMs）的未处理待办，均依据本地系统时间 nowMs 实时计算剩余时长、
 *   24 小时内紧急待办归类与超时状态；即使离线或平台登录态失效也能准确倒计时。
 * - 无明确截止时间戳（dueEpochMs == null）的任务回退展示原平台静态标签，绝不伪造倒计时。
 */
object TaskDeadlineFormatter {
    const val MINUTE_MS: Long = 60_000L
    const val HOUR_MS: Long = 3_600_000L
    const val DAY_MS: Long = 86_400_000L
    const val URGENT_WINDOW_MS: Long = 24L * HOUR_MS

    private val DETAIL_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val SHORT_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")

    fun resolve(
        task: TaskEntity,
        nowMs: Long = System.currentTimeMillis(),
        compact: Boolean = false
    ): TaskDeadlinePresentation {
        val state = TaskSemantics.displayState(task)
        if (state != TaskDisplayState.PENDING) {
            val handledLabel = when (state) {
                TaskDisplayState.PLATFORM_SUBMITTED ->
                    if (task.dueLabel == "待批阅") "待批阅" else "平台已交"
                TaskDisplayState.LOCAL_MARKED -> "本地已标"
                TaskDisplayState.MANUAL_DONE -> "已完成"
                TaskDisplayState.PENDING -> ""
            }
            return TaskDeadlinePresentation(
                label = handledLabel,
                urgency = TaskUrgency.HANDLED,
                isUrgent = false,
                isOverdue = false,
                remainingMs = null
            )
        }

        val dueMs = task.dueEpochMs
        if (dueMs != null) {
            val remMs = dueMs - nowMs
            val label = if (compact) formatCompactBadge(remMs) else formatRemainingLabel(remMs)
            return when {
                remMs <= 0L -> TaskDeadlinePresentation(
                    label = label,
                    urgency = TaskUrgency.OVERDUE,
                    isUrgent = false,
                    isOverdue = true,
                    remainingMs = remMs
                )
                remMs <= URGENT_WINDOW_MS -> TaskDeadlinePresentation(
                    label = label,
                    urgency = TaskUrgency.URGENT,
                    isUrgent = true,
                    isOverdue = false,
                    remainingMs = remMs
                )
                else -> TaskDeadlinePresentation(
                    label = label,
                    urgency = TaskUrgency.UPCOMING,
                    isUrgent = false,
                    isOverdue = false,
                    remainingMs = remMs
                )
            }
        }

        val fallbackLabel = task.dueLabel.ifBlank { task.dueExact.ifBlank { "待完成" } }
        val fallbackUrgent = task.dueBucket == "urgent"
        return TaskDeadlinePresentation(
            label = fallbackLabel,
            urgency = if (fallbackUrgent) TaskUrgency.URGENT else TaskUrgency.UPCOMING,
            isUrgent = fallbackUrgent,
            isOverdue = false,
            remainingMs = null
        )
    }

    fun isUrgent(task: TaskEntity, nowMs: Long = System.currentTimeMillis()): Boolean =
        resolve(task, nowMs = nowMs).isUrgent

    fun isOverdue(task: TaskEntity, nowMs: Long = System.currentTimeMillis()): Boolean =
        resolve(task, nowMs = nowMs).isOverdue

    fun formatRemainingLabel(remainingMs: Long): String {
        if (remainingMs <= 0L) return "已截止"
        val totalMinutes = ceil(remainingMs.toDouble() / MINUTE_MS).toLong().coerceAtLeast(1L)
        return when {
            totalMinutes < 60L -> "剩 ${totalMinutes} 分钟"
            totalMinutes < 24L * 60L -> {
                val hours = totalMinutes / 60L
                val mins = totalMinutes % 60L
                when {
                    hours < 6L && mins >= 10L -> "剩 ${hours} 小时 ${mins} 分"
                    mins >= 45L && hours < 23L -> "剩 ${hours + 1} 小时"
                    else -> "剩 ${hours} 小时"
                }
            }
            totalMinutes < 48L * 60L -> {
                val remHours = (totalMinutes / 60L) - 24L
                if (remHours > 0L) "剩 1 天 ${remHours} 小时" else "剩 1 天"
            }
            else -> "剩 ${totalMinutes / (24L * 60L)} 天"
        }
    }

    /**
     * 紧凑倒计时短标签（≤ 6 字符，适配桌面小组件窄列与 Android 16 实况通知胶囊）。
     */
    fun formatCompactBadge(remainingMs: Long): String {
        if (remainingMs <= 0L) return "已截止"
        val totalMinutes = ceil(remainingMs.toDouble() / MINUTE_MS).toLong().coerceAtLeast(1L)
        return when {
            totalMinutes < 60L -> "剩 ${totalMinutes} 分"
            totalMinutes < 24L * 60L -> {
                val roundedHours = ((totalMinutes + 29L) / 60L).coerceIn(1L, 23L)
                "剩 ${roundedHours} 小时"
            }
            else -> "剩 ${totalMinutes / (24L * 60L)} 天"
        }
    }

    fun formatShortAbsolute(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): String =
        SHORT_DATE_FMT.format(Instant.ofEpochMilli(epochMs).atZone(zoneId))

    /**
     * 待办详情页展示用的截止时间行：若有绝对时间戳则展示「精确时刻（动态倒计时）」，否则保留原说明。
     */
    fun formatDetailDeadline(
        task: TaskEntity,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String? {
        val dueMs = task.dueEpochMs
        if (dueMs != null) {
            val formattedTime = DETAIL_FMT.format(Instant.ofEpochMilli(dueMs).atZone(zoneId))
            val pres = resolve(task, nowMs = nowMs)
            return if (pres.urgency == TaskUrgency.HANDLED) {
                formattedTime
            } else {
                "$formattedTime（${pres.label}）"
            }
        }
        val raw = task.dueExact.ifBlank { task.dueLabel }.trim()
        if (raw.isBlank()) return null
        return raw.removePrefix("截止时间：").removePrefix("截止时间:").removePrefix("截止").trim()
    }

    /**
     * 解析手动待办常见的自然截止日期文本（如「明天 22:00」「今晚 23:59」「2026-12-01 18:30」「11月28日 20:00」）；
     * 非明确日期描述（如「本周内」）返回 null，保持静态显示而不伪造倒计时。
     */
    fun parseManualDueEpochMs(
        raw: String,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val text = raw.trim()
        if (text.isBlank()) return null
        val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()

        // 1. 完整年月日：2026-12-01 18:30 / 2026/12/1 18:30 / 2026-12-01
        val fullDate = Regex("""(\d{4})[-/年](\d{1,2})[-/月](\d{1,2})日?(?:\s+(\d{1,2})[:：](\d{2}))?""")
            .find(text)
        if (fullDate != null) {
            val y = fullDate.groupValues[1].toIntOrNull() ?: return null
            val m = fullDate.groupValues[2].toIntOrNull() ?: return null
            val d = fullDate.groupValues[3].toIntOrNull() ?: return null
            val hour = fullDate.groupValues[4].toIntOrNull() ?: 23
            val min = fullDate.groupValues[5].toIntOrNull() ?: 59
            return toEpochOrNull(y, m, d, hour, min, zoneId)
        }

        // 2. 相对日期：今天 / 今晚 / 明天 / 后天 + 可选时刻
        val relDate = Regex("""(今天|今日|今晚|明天|明日|明晚|后天)(?:\s*(\d{1,2})[:：](\d{2}))?""")
            .find(text)
        if (relDate != null) {
            val offsetDays = when (relDate.groupValues[1]) {
                "今天", "今日", "今晚" -> 0L
                "明天", "明日", "明晚" -> 1L
                "后天" -> 2L
                else -> 0L
            }
            val date = today.plusDays(offsetDays)
            val hour = relDate.groupValues[2].toIntOrNull() ?: 23
            val min = relDate.groupValues[3].toIntOrNull() ?: 59
            return toEpochOrNull(date.year, date.monthValue, date.dayOfMonth, hour, min, zoneId)
        }

        // 3. 月日：11-28 22:00 / 11/28 22:00 / 11月28日 22:00
        val monthDay = Regex("""(\d{1,2})(?:[-/]|月)(\d{1,2})日?(?:\s+(\d{1,2})[:：](\d{2}))?""")
            .find(text)
        if (monthDay != null) {
            val m = monthDay.groupValues[1].toIntOrNull() ?: return null
            val d = monthDay.groupValues[2].toIntOrNull() ?: return null
            val hour = monthDay.groupValues[3].toIntOrNull() ?: 23
            val min = monthDay.groupValues[4].toIntOrNull() ?: 59
            var candidate = runCatching { LocalDate.of(today.year, m, d) }.getOrNull() ?: return null
            if (candidate.isBefore(today.minusDays(180))) {
                candidate = candidate.plusYears(1)
            }
            return toEpochOrNull(candidate.year, candidate.monthValue, candidate.dayOfMonth, hour, min, zoneId)
        }

        return null
    }

    private fun toEpochOrNull(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        zoneId: ZoneId
    ): Long? = runCatching {
        LocalDateTime.of(LocalDate.of(year, month, day), LocalTime.of(hour, minute))
            .atZone(zoneId)
            .toInstant()
            .toEpochMilli()
    }.getOrNull()
}
