package cn.wust.campus.guard

import cn.wust.campus.data.backup.BackupSerializer
import cn.wust.campus.data.backup.IcsExporter
import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseTableEntity
import cn.wust.campus.data.db.CourseWeekEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.HolidayRuleEntity
import cn.wust.campus.data.db.TaskEntity
import cn.wust.campus.data.prefs.AppIconPreset
import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.domain.TaskSemantics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupPrivacyGuardTest {

    @Test
    fun backupRoundTrip_preservesScheduleAndManualTasks_andExcludesAllCredentialsAndExternalTasks() {
        val table = CourseTableEntity(
            id = "tbl-1",
            name = "2026-2027 第一学期",
            semesterStartDate = "2026-09-07",
            totalWeeks = 20,
            campusPreset = WustCampusPresets.HUANGJIAHU
        )
        val courses = listOf(
            CourseWithWeeks(
                course = CourseEntity("c1", "tbl-1", "操作系统", "张明", "教一 1205", 2, 5, 2, "blue"),
                weeks = listOf(1, 3, 5).map { CourseWeekEntity("c1", it) },
                bindings = emptyList()
            )
        )
        val tasks = listOf(
            TaskEntity("m1", "manual", "作业", "复习第三章", platformStatus = TaskSemantics.STATUS_MANUAL, localDone = true),
            TaskEntity("cx1", "chaoxing", "作业", "外部学习通作业", platformStatus = TaskSemantics.STATUS_UNSUBMITTED, localDone = false)
        )
        val holidays = listOf(HolidayRuleEntity("h1", "2026-10-01", "rest", "国庆节", null))

        val json = BackupSerializer.exportJson(
            table = table,
            periods = WustCampusPresets.periodsFor(WustCampusPresets.HUANGJIAHU),
            courses = courses,
            holidays = holidays,
            tasks = tasks,
            settings = AppSettings(showWeekend = true, appIcon = AppIconPreset.NAVY)
        )

        val lower = json.lowercase()
        listOf("cookie", "password", "passwd", "jsessionid", "token", "secret", "外部学习通作业").forEach { forbidden ->
            assertFalse("Backup JSON must not contain '$forbidden'", lower.contains(forbidden))
        }

        val parsed = BackupSerializer.parseJson(json)
        assertEquals("tbl-1", parsed.table.id)
        assertEquals(12, parsed.periods.size)
        assertEquals(1, parsed.courses.size)
        assertEquals(listOf(1, 3, 5), parsed.courses[0].weeks)
        assertEquals(1, parsed.manualTasks.size)
        assertEquals("复习第三章", parsed.manualTasks[0].title)
        assertTrue(parsed.showWeekend)
        assertEquals(AppIconPreset.NAVY, parsed.appIcon)
    }

    @Test
    fun icsExporter_generatesDiscreteWeekEventsWithOfficialPeriodTimes() {
        val table = CourseTableEntity("t1", "测试课表", semesterStartDate = "2026-09-07")
        val periods = WustCampusPresets.periodsFor(WustCampusPresets.HUANGJIAHU)
        val courses = listOf(
            CourseWithWeeks(
                course = CourseEntity("c1", "t1", "数据结构", "王教授", "教一 1203", 1, 1, 2),
                weeks = listOf(1, 3).map { CourseWeekEntity("c1", it) },
                bindings = emptyList()
            )
        )

        val ics = IcsExporter.buildIcs(table, periods, courses)
        assertTrue(ics.contains("BEGIN:VCALENDAR"))
        assertTrue(ics.contains("DTSTART;TZID=Asia/Shanghai:20260907T082000"))
        assertTrue(ics.contains("DTEND;TZID=Asia/Shanghai:20260907T100000"))
        assertTrue(ics.contains("DTSTART;TZID=Asia/Shanghai:20260921T082000"))
        assertTrue(ics.contains("SUMMARY:数据结构"))
        assertTrue(ics.contains("END:VCALENDAR"))
    }
}
