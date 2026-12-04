package cn.wust.campus.domain

import cn.wust.campus.data.db.HolidayRuleEntity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class TermPhase { ACTIVE, BEFORE_START, VACATION }

data class TermStatus(
    val phase: TermPhase,
    val currentWeek: Int?,
    val daysUntilStart: Long
)

data class DayColumn(
    val dayOfWeek: Int, // 1..7
    val date: LocalDate,
    val label: String,
    val isToday: Boolean,
    val holiday: HolidayRuleEntity?
)

object ScheduleDateUtils {
    private val weekDayLabels = arrayOf("", "一", "二", "三", "四", "五", "六", "日")

    fun alignToMonday(date: LocalDate): LocalDate = date.with(DayOfWeek.MONDAY)

    fun computeTermStatus(
        semesterStartDate: String?,
        totalWeeks: Int,
        today: LocalDate = LocalDate.now()
    ): TermStatus {
        val start = semesterStartDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return TermStatus(TermPhase.VACATION, null, 0L)
        val aligned = alignToMonday(start)
        val diffDays = ChronoUnit.DAYS.between(aligned, today)
        if (diffDays < 0) {
            return TermStatus(TermPhase.BEFORE_START, null, -diffDays)
        }
        val week = (diffDays / 7L).toInt() + 1
        return if (week in 1..totalWeeks) {
            TermStatus(TermPhase.ACTIVE, week, 0L)
        } else {
            TermStatus(TermPhase.VACATION, null, 0L)
        }
    }

    fun inferStartDateFromWeek(currentWeek: Int, today: LocalDate = LocalDate.now()): LocalDate {
        val safeWeek = currentWeek.coerceAtLeast(1)
        val thisMonday = alignToMonday(today)
        return thisMonday.minusWeeks((safeWeek - 1).toLong())
    }

    fun buildWeekColumns(
        semesterStartDate: String?,
        selectedWeek: Int,
        showWeekend: Boolean,
        firstDayOfWeek: Int,
        holidays: List<HolidayRuleEntity>,
        today: LocalDate = LocalDate.now()
    ): List<DayColumn> {
        val baseMonday = semesterStartDate
            ?.let { runCatching { alignToMonday(LocalDate.parse(it)) }.getOrNull() }
            ?: alignToMonday(today)
        val weekMonday = baseMonday.plusWeeks((selectedWeek - 1).toLong())
        val holidayMap = holidays.associateBy { it.date }
        val order = when {
            !showWeekend -> listOf(1, 2, 3, 4, 5)
            firstDayOfWeek == 7 -> listOf(7, 1, 2, 3, 4, 5, 6)
            else -> listOf(1, 2, 3, 4, 5, 6, 7)
        }
        return order.map { dow ->
            val offset = if (firstDayOfWeek == 7 && dow == 7) -1L else (dow - 1).toLong()
            val d = weekMonday.plusDays(offset)
            DayColumn(
                dayOfWeek = dow,
                date = d,
                label = weekDayLabels[dow],
                isToday = d == today,
                holiday = holidayMap[d.toString()]
            )
        }
    }

    fun formatWeeksSummary(weeks: List<Int>): String {
        val sorted = weeks.distinct().filter { it >= 1 }.sorted()
        if (sorted.isEmpty()) return "未设置周次"
        if (sorted.size == 1) return "第 ${sorted.first()} 周"
        val first = sorted.first()
        val last = sorted.last()
        val expectedOddEvenCount = (last - first) / 2 + 1
        if (sorted.all { it % 2 == 1 } && sorted.size == expectedOddEvenCount) {
            return "$first-$last 单周"
        }
        if (sorted.all { it % 2 == 0 } && sorted.size == expectedOddEvenCount) {
            return "$first-$last 双周"
        }
        val parts = mutableListOf<String>()
        var start = sorted[0]
        var prev = sorted[0]
        for (i in 1 until sorted.size) {
            val w = sorted[i]
            if (w == prev + 1) {
                prev = w
            } else {
                parts += if (start == prev) "$start" else "$start-$prev"
                start = w
                prev = w
            }
        }
        parts += if (start == prev) "$start" else "$start-$prev"
        return "${parts.joinToString(", ")} 周"
    }

    fun formatShortStatus(termStatus: TermStatus): String = when (termStatus.phase) {
        TermPhase.ACTIVE -> "第 ${termStatus.currentWeek} 周"
        TermPhase.BEFORE_START -> "距开学 ${termStatus.daysUntilStart} 天"
        TermPhase.VACATION -> "假期中"
    }

    /**
     * 将日历日期映射为（第几周, 周几 1..7）；未设开学日期或超出学期范围时返回 null。
     */
    fun dateToWeekAndDay(
        semesterStartDate: String?,
        totalWeeks: Int,
        date: LocalDate
    ): Pair<Int, Int>? {
        val start = semesterStartDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val aligned = alignToMonday(start)
        val diffDays = ChronoUnit.DAYS.between(aligned, date)
        if (diffDays < 0L) return null
        val week = (diffDays / 7L).toInt() + 1
        if (week !in 1..totalWeeks.coerceAtLeast(1)) return null
        return week to date.dayOfWeek.value
    }

    /**
     * 将（第几周, 周几 1..7）反向换算为日历日期；未设开学日期时返回 null。
     */
    fun weekAndDayToDate(
        semesterStartDate: String?,
        weekNumber: Int,
        dayOfWeek: Int
    ): LocalDate? {
        val start = semesterStartDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val aligned = alignToMonday(start)
        return aligned
            .plusWeeks((weekNumber.coerceAtLeast(1) - 1).toLong())
            .plusDays((dayOfWeek.coerceIn(1, 7) - 1).toLong())
    }

    fun formatDayShort(dayOfWeek: Int): String = "周${weekDayLabels.getOrElse(dayOfWeek) { "一" }}"

    fun formatSectionRange(startSection: Int, sectionSpan: Int): String {
        val start = startSection.coerceIn(1, 12)
        val end = (start + sectionSpan.coerceAtLeast(1) - 1).coerceAtMost(12)
        return if (start == end) "第 $start 节" else "第 $start-$end 节"
    }

    /**
     * 将课表备注字段拆分为干净的备注课程条目列表，供课表底栏可展开视图展示。
     */
    fun parseRemarkLines(remark: String): List<String> = remark
        .replace("\r\n", "\n")
        .split('\n', '；', ';')
        .map { it.trim() }
        .filter { it.isNotBlank() }
}
