package cn.wust.campus.guard

import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseWeekEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.HolidayRuleEntity
import cn.wust.campus.data.db.TaskEntity
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.domain.DailyAgendaResolver
import cn.wust.campus.domain.TermPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

class DailyAgendaAndWidgetGuardTest {

    private val periods = WustCampusPresets.periodsFor(WustCampusPresets.HUANGJIAHU)

    private fun sampleCourse(
        id: String,
        name: String,
        dayOfWeek: Int,
        startSection: Int,
        span: Int = 2,
        weeks: List<Int> = (1..16).toList()
    ): CourseWithWeeks = CourseWithWeeks(
        course = CourseEntity(
            id = id,
            tableId = "t1",
            name = name,
            dayOfWeek = dayOfWeek,
            startSection = startSection,
            sectionSpan = span,
            location = "教一 1205"
        ),
        weeks = weeks.map { CourseWeekEntity(id, it) },
        bindings = emptyList()
    )

    @Test
    fun resolveDayAgenda_respectsRestDayAndMakeupDayHolidays() {
        val mondayClass = sampleCourse("c_mon", "操作系统", dayOfWeek = 1, startSection = 1)
        val wednesdayClass = sampleCourse("c_wed", "计算机网络", dayOfWeek = 3, startSection = 5)
        val courses = listOf(mondayClass, wednesdayClass)

        val holidays = listOf(
            HolidayRuleEntity("h_rest", "2026-10-01", "rest", "国庆节", null),
            HolidayRuleEntity("h_makeup", "2026-10-10", "makeup", "国庆调休", sourceDayOfWeek = 3)
        )

        // 2026-09-07 is Monday of Week 1; 2026-10-01 is Thursday of Week 4 (rest day)
        val restDay = DailyAgendaResolver.resolveDayAgenda(
            date = LocalDate.of(2026, 10, 1),
            semesterStartDate = "2026-09-07",
            totalWeeks = 20,
            courses = courses,
            holidays = holidays
        )
        assertTrue(restDay.isRestDay)
        assertEquals("放假 · 国庆节", restDay.holidayBadge)
        assertTrue("Rest day must hide all classes", restDay.courses.isEmpty())

        // 2026-10-10 is Saturday of Week 5, remapped to Wednesday's courses
        val makeupDay = DailyAgendaResolver.resolveDayAgenda(
            date = LocalDate.of(2026, 10, 10),
            semesterStartDate = "2026-09-07",
            totalWeeks = 20,
            courses = courses,
            holidays = holidays
        )
        assertTrue(makeupDay.isMakeupDay)
        assertEquals(3, makeupDay.effectiveDayOfWeek)
        assertEquals("补课 · 国庆调休", makeupDay.holidayBadge)
        assertEquals(listOf("计算机网络"), makeupDay.courses.map { it.course.name })
    }

    @Test
    fun remainingCourseWindows_filtersEndedMorningClassesInAfternoon() {
        val morning = sampleCourse("c_am", "高等数学", dayOfWeek = 1, startSection = 1, span = 2) // 08:20-10:00
        val afternoon = sampleCourse("c_pm", "操作系统", dayOfWeek = 1, startSection = 5, span = 2) // 14:00-15:40
        val evening = sampleCourse("c_ev", "科技史", dayOfWeek = 1, startSection = 9, span = 2) // 18:40-20:20
        val dayCourses = listOf(morning, afternoon, evening)

        // At 08:50: morning class is in progress
        val atMorning = DailyAgendaResolver.pickNextOrCurrentCourse(dayCourses, periods, LocalTime.of(8, 50))
        assertNotNull(atMorning)
        assertEquals("高等数学", atMorning!!.item.course.name)
        assertTrue(atMorning.isInProgress)

        // At 12:30: morning class is over; next must be afternoon class, NOT morning class
        val atNoon = DailyAgendaResolver.remainingCourseWindows(dayCourses, periods, LocalTime.of(12, 30))
        assertEquals(listOf("操作系统", "科技史"), atNoon.map { it.item.course.name })
        assertFalse(atNoon.first().isInProgress)

        // At 21:00: all classes ended
        val atNight = DailyAgendaResolver.pickNextOrCurrentCourse(dayCourses, periods, LocalTime.of(21, 0))
        assertNull(atNight)
    }

    @Test
    fun resolveDayAgenda_vacationOrBeforeStartReturnsEmptyCourses() {
        val c = sampleCourse("c1", "概率论", dayOfWeek = 1, startSection = 1)
        val beforeStart = DailyAgendaResolver.resolveDayAgenda(
            date = LocalDate.of(2026, 9, 1),
            semesterStartDate = "2026-09-07",
            totalWeeks = 20,
            courses = listOf(c),
            holidays = emptyList()
        )
        assertEquals(TermPhase.BEFORE_START, beforeStart.termStatus.phase)
        assertTrue(beforeStart.courses.isEmpty())
    }

    @Test
    fun sortPendingTasksForWidget_putsUrgentAndEarliestFirstAndExcludesHandled() {
        val now = 1_800_000_000_000L
        val h = 3_600_000L
        val tasks = listOf(
            TaskEntity("t_done", "chaoxing", "作业", "已交作业", dueBucket = "urgent", dueEpochMs = now + 1 * h, platformStatus = "submitted"),
            TaskEntity("t_local", "xigee", "实验", "本地已标", dueBucket = "urgent", dueEpochMs = now + 2 * h, localDone = true),
            TaskEntity("t_week", "manual", "作业", "普通待办", dueBucket = "week", dueEpochMs = now + 48 * h, platformStatus = "manual"),
            TaskEntity("t_urg_late", "chaoxing", "测验", "紧急较晚", dueBucket = "urgent", dueEpochMs = now + 10 * h),
            TaskEntity("t_urg_early", "xigee", "实验", "紧急较早", dueBucket = "urgent", dueEpochMs = now + 4 * h)
        )
        val sorted = DailyAgendaResolver.sortPendingTasksForWidget(tasks, nowMs = now)
        assertEquals(listOf("t_urg_early", "t_urg_late", "t_week"), sorted.map { it.id })
    }

    @Test
    fun widgetsAndTodayScreen_shareDailyAgendaResolverAndHolidayRules() {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        val srcRoot = if (File(cwd, "src/main").exists()) File(cwd, "src/main") else File(cwd, "app/src/main")
        val widgetsSrc = File(srcRoot, "java/cn/wust/campus/widget/Widgets.kt").readText()
        val todaySrc = File(srcRoot, "java/cn/wust/campus/ui/today/TodayScreen.kt").readText()

        assertTrue("Widgets.kt must delegate to DailyAgendaResolver", widgetsSrc.contains("DailyAgendaResolver"))
        assertTrue("Widgets.kt must load HolidayRuleEntity via getHolidays()", widgetsSrc.contains("getHolidays()"))
        assertTrue("Widgets.kt must filter courses by LocalTime", widgetsSrc.contains("LocalTime"))
        assertTrue("TodayScreen.kt must delegate to DailyAgendaResolver", todaySrc.contains("DailyAgendaResolver"))
        assertFalse(
            "TodayScreen.kt should not keep duplicate private pickNextOrCurrentCourse",
            todaySrc.contains("private fun pickNextOrCurrentCourse")
        )
    }
}
