package cn.wust.campus.domain

import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.HolidayRuleEntity
import cn.wust.campus.data.db.PeriodTimeEntity
import cn.wust.campus.data.db.TaskEntity
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class ResolvedDayAgenda(
    val date: LocalDate,
    val termStatus: TermStatus,
    val effectiveDayOfWeek: Int,
    val holidayRule: HolidayRuleEntity?,
    val isRestDay: Boolean,
    val isMakeupDay: Boolean,
    val courses: List<CourseWithWeeks>
) {
    val holidayBadge: String?
        get() = when {
            isRestDay && holidayRule != null ->
                if (holidayRule.name.isNotBlank()) "放假 · ${holidayRule.name}" else "今日放假"
            isMakeupDay && holidayRule != null ->
                if (holidayRule.name.isNotBlank()) "补课 · ${holidayRule.name}" else "调休补课"
            else -> null
        }
}

data class CourseSessionWindow(
    val item: CourseWithWeeks,
    val startTime: LocalTime?,
    val endTime: LocalTime?,
    val startTimeText: String,
    val endTimeText: String,
    val isInProgress: Boolean
)

/**
 * 纯 Kotlin 单日课表与小组件议程解析器（零 Android 依赖）。
 * 供「今日」页、2×1 / 4×2 桌面小组件及后台提醒调度器共用，确保：
 * 1. 严格遵循节假日「放假停课」与「调休按目标星期补课」规则；
 * 2. 按当前时刻自动过滤已下课课程，绝不在下午继续展示已结束的早八课；
 * 3. 待办按紧急度与截止时间稳定排序。
 */
object DailyAgendaResolver {
    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun resolveDayAgenda(
        date: LocalDate,
        semesterStartDate: String?,
        totalWeeks: Int,
        courses: List<CourseWithWeeks>,
        holidays: List<HolidayRuleEntity>
    ): ResolvedDayAgenda {
        val term = ScheduleDateUtils.computeTermStatus(semesterStartDate, totalWeeks, date)
        val rule = holidays.firstOrNull { it.date == date.toString() }
        val isRest = rule?.type == "rest"
        val isMakeup = rule?.type == "makeup"
        val effectiveDow = if (isMakeup) {
            rule?.sourceDayOfWeek?.takeIf { it in 1..7 } ?: date.dayOfWeek.value
        } else {
            date.dayOfWeek.value
        }

        val dayCourses = if (term.phase == TermPhase.ACTIVE && term.currentWeek != null && !isRest) {
            courses
                .filter { it.course.dayOfWeek == effectiveDow && term.currentWeek in it.weekNumbers }
                .sortedWith(
                    compareBy<CourseWithWeeks> { it.course.startSection }
                        .thenByDescending { it.course.displayPriority }
                        .thenByDescending { it.course.sectionSpan }
                        .thenBy { it.course.name }
                )
        } else {
            emptyList()
        }

        return ResolvedDayAgenda(
            date = date,
            termStatus = term,
            effectiveDayOfWeek = effectiveDow,
            holidayRule = rule,
            isRestDay = isRest,
            isMakeupDay = isMakeup,
            courses = dayCourses
        )
    }

    fun remainingCourseWindows(
        dayCourses: List<CourseWithWeeks>,
        periods: List<PeriodTimeEntity>,
        now: LocalTime
    ): List<CourseSessionWindow> {
        if (dayCourses.isEmpty()) return emptyList()
        val periodByNum = periods.associateBy { it.number }
        return dayCourses.mapNotNull { cw ->
            val startP = periodByNum[cw.course.startSection]
            val endSection = cw.course.startSection + cw.course.sectionSpan - 1
            val endP = periodByNum[endSection]
            val startTime = startP?.startTime?.let(::parseTimeOrNull)
            val endTime = endP?.endTime?.let(::parseTimeOrNull)
            if (endTime != null && endTime.isBefore(now)) {
                return@mapNotNull null
            }
            val inProgress = startTime != null && endTime != null &&
                !now.isBefore(startTime) && !endTime.isBefore(now)
            CourseSessionWindow(
                item = cw,
                startTime = startTime,
                endTime = endTime,
                startTimeText = startP?.startTime ?: "第${cw.course.startSection}节",
                endTimeText = endP?.endTime ?: "第${endSection}节",
                isInProgress = inProgress
            )
        }
    }

    fun pickNextOrCurrentCourse(
        dayCourses: List<CourseWithWeeks>,
        periods: List<PeriodTimeEntity>,
        now: LocalTime = LocalTime.now()
    ): CourseSessionWindow? = remainingCourseWindows(dayCourses, periods, now).firstOrNull()

    fun sortPendingTasksForWidget(
        tasks: List<TaskEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): List<TaskEntity> = tasks
        .filter { !TaskSemantics.isHandled(it) }
        .sortedWith(
            compareBy<TaskEntity>(
                { task ->
                    val pres = TaskDeadlineFormatter.resolve(task, nowMs = nowMs)
                    when {
                        pres.isUrgent -> 0
                        !pres.isOverdue -> 1
                        else -> 2
                    }
                },
                { it.dueEpochMs ?: Long.MAX_VALUE },
                { it.title }
            )
        )

    fun parseTimeOrNull(raw: String): LocalTime? =
        runCatching { LocalTime.parse(raw.trim(), timeFormatter) }.getOrNull()
}
