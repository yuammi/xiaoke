package cn.wust.campus.guard

import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseTableEntity
import cn.wust.campus.data.db.CourseWeekEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.HolidayRuleEntity
import cn.wust.campus.data.db.TaskEntity
import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.data.prefs.LiveNotifyConfig
import cn.wust.campus.data.prefs.LiveRefreshMode
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.domain.ReminderPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

class ReminderPlannerGuardTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val periods = WustCampusPresets.periodsFor(WustCampusPresets.HUANGJIAHU)
    private val table = CourseTableEntity(
        id = "t1",
        name = "2026-2027-1 主课表",
        semesterCode = "2026-2027-1",
        semesterStartDate = "2026-09-07",
        totalWeeks = 20
    )

    private fun ms(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute, second).atZone(zone).toInstant().toEpochMilli()

    private fun course(id: String, name: String, dow: Int, startSec: Int, weeks: List<Int> = (1..16).toList()): CourseWithWeeks =
        CourseWithWeeks(
            course = CourseEntity(id, "t1", name, location = "教一 1205", dayOfWeek = dow, startSection = startSec, sectionSpan = 2),
            weeks = weeks.map { CourseWeekEntity(id, it) },
            bindings = emptyList()
        )

    @Test
    fun planNext_schedulesClassReminderAtExactLeadTimeAndSkipsRestHoliday() {
        val monClass = course("c_mon", "操作系统", dow = 1, startSec = 1) // 08:20-10:00
        val tueClass = course("c_tue", "计算机网络", dow = 2, startSec = 5) // 14:00-15:40

        // Monday 2026-09-07 at 07:00, lead 30 min -> expects 07:50 trigger, zero active window/refresh
        val plan = ReminderPlanner.planNext(
            nowMs = ms(2026, 9, 7, 7, 0),
            zoneId = zone,
            table = table,
            courses = listOf(monClass, tueClass),
            periods = periods,
            holidays = emptyList(),
            tasks = emptyList(),
            settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, leadMinutes = 30))
        )
        assertNull(plan.activeClassWindow)
        assertNull(plan.nextLiveRefreshAtMs)
        assertNotNull(plan.nextClassReminder)
        assertEquals("操作系统", plan.nextClassReminder!!.courseName)
        assertEquals(ms(2026, 9, 7, 7, 50), plan.nextClassReminder!!.triggerAtMs)

        // If Monday 2026-09-07 is marked as rest holiday -> must skip Monday and schedule Tuesday 13:30!
        val holidayPlan = ReminderPlanner.planNext(
            nowMs = ms(2026, 9, 7, 7, 0),
            zoneId = zone,
            table = table,
            courses = listOf(monClass, tueClass),
            periods = periods,
            holidays = listOf(HolidayRuleEntity("h1", "2026-09-07", "rest", "中秋放假", null)),
            tasks = emptyList(),
            settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, leadMinutes = 30))
        )
        assertNotNull(holidayPlan.nextClassReminder)
        assertEquals("计算机网络", holidayPlan.nextClassReminder!!.courseName)
        assertEquals(ms(2026, 9, 8, 13, 30), holidayPlan.nextClassReminder!!.triggerAtMs)
    }

    @Test
    fun planNext_computesActiveClassWindowAndChainedRefreshAcrossAllModes() {
        val monClass = course("c_mon", "操作系统", dow = 1, startSec = 1) // 08:20-10:00

        // 08:05（开课前 15 分钟）：REALTIME 每 1 分钟，BALANCED 每 5 分钟，POWER_SAVER 仅在开课点 08:20 切换
        val preRealtime = ReminderPlanner.planNext(
            nowMs = ms(2026, 9, 7, 8, 5),
            zoneId = zone,
            table = table,
            courses = listOf(monClass),
            periods = periods,
            holidays = emptyList(),
            tasks = emptyList(),
            settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, leadMinutes = 30, refreshMode = LiveRefreshMode.REALTIME))
        )
        assertNotNull(preRealtime.activeClassWindow)
        assertFalse(preRealtime.activeClassWindow!!.inClass)
        assertEquals(ms(2026, 9, 7, 8, 6), preRealtime.nextLiveRefreshAtMs)
        assertEquals(ms(2026, 9, 7, 10, 0), preRealtime.nextClassEndMs)

        val preBalanced = ReminderPlanner.planNext(
            nowMs = ms(2026, 9, 7, 8, 5),
            zoneId = zone,
            table = table,
            courses = listOf(monClass),
            periods = periods,
            holidays = emptyList(),
            tasks = emptyList(),
            settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, leadMinutes = 30, refreshMode = LiveRefreshMode.BALANCED))
        )
        assertEquals(ms(2026, 9, 7, 8, 10), preBalanced.nextLiveRefreshAtMs)

        val preBalancedFinal5 = ReminderPlanner.planNext(
            nowMs = ms(2026, 9, 7, 8, 17),
            zoneId = zone,
            table = table,
            courses = listOf(monClass),
            periods = periods,
            holidays = emptyList(),
            tasks = emptyList(),
            settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, leadMinutes = 30, refreshMode = LiveRefreshMode.BALANCED))
        )
        assertEquals(ms(2026, 9, 7, 8, 18), preBalancedFinal5.nextLiveRefreshAtMs)

        val preSaver = ReminderPlanner.planNext(
            nowMs = ms(2026, 9, 7, 8, 5),
            zoneId = zone,
            table = table,
            courses = listOf(monClass),
            periods = periods,
            holidays = emptyList(),
            tasks = emptyList(),
            settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, leadMinutes = 30, refreshMode = LiveRefreshMode.POWER_SAVER))
        )
        assertEquals(ms(2026, 9, 7, 8, 20), preSaver.nextLiveRefreshAtMs)

        // 08:20 准点开课：自动切为上课进度；POWER_SAVER 在课中不再唤醒，只等 10:00 下课收起
        val inClassRealtime = ReminderPlanner.planNext(
            nowMs = ms(2026, 9, 7, 8, 20),
            zoneId = zone,
            table = table,
            courses = listOf(monClass),
            periods = periods,
            holidays = emptyList(),
            tasks = emptyList(),
            settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, leadMinutes = 30, inClassProgress = true, refreshMode = LiveRefreshMode.REALTIME))
        )
        assertNotNull(inClassRealtime.activeClassWindow)
        assertTrue(inClassRealtime.activeClassWindow!!.inClass)
        assertEquals(ms(2026, 9, 7, 8, 21), inClassRealtime.nextLiveRefreshAtMs)

        val inClassSaver = ReminderPlanner.planNext(
            nowMs = ms(2026, 9, 7, 8, 20),
            zoneId = zone,
            table = table,
            courses = listOf(monClass),
            periods = periods,
            holidays = emptyList(),
            tasks = emptyList(),
            settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, leadMinutes = 30, inClassProgress = true, refreshMode = LiveRefreshMode.POWER_SAVER))
        )
        assertTrue(inClassSaver.activeClassWindow!!.inClass)
        assertNull("POWER_SAVER should not schedule mid-class wakeups", inClassSaver.nextLiveRefreshAtMs)
        assertEquals(ms(2026, 9, 7, 10, 0), inClassSaver.nextClassEndMs)

        // 若关闭「显示课中进度」，08:20 准点不再处于活跃窗口，课前窗口的结束点应为 08:20
        val noInClass = ReminderPlanner.planNext(
            nowMs = ms(2026, 9, 7, 8, 20),
            zoneId = zone,
            table = table,
            courses = listOf(monClass),
            periods = periods,
            holidays = emptyList(),
            tasks = emptyList(),
            settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, leadMinutes = 30, inClassProgress = false))
        )
        assertNull(noInClass.activeClassWindow)
        assertNull(noInClass.nextLiveRefreshAtMs)

        val preNoInClass = ReminderPlanner.planNext(
            nowMs = ms(2026, 9, 7, 8, 10),
            zoneId = zone,
            table = table,
            courses = listOf(monClass),
            periods = periods,
            holidays = emptyList(),
            tasks = emptyList(),
            settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, leadMinutes = 30, inClassProgress = false))
        )
        assertEquals(ms(2026, 9, 7, 8, 20), preNoInClass.nextClassEndMs)

        // 最后 30 秒内让位给 nextClassEndMs，避免与下课收起闹钟撞车
        val finalSeconds = ReminderPlanner.planNext(
            nowMs = ms(2026, 9, 7, 9, 59, 30),
            zoneId = zone,
            table = table,
            courses = listOf(monClass),
            periods = periods,
            holidays = emptyList(),
            tasks = emptyList(),
            settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, leadMinutes = 30, refreshMode = LiveRefreshMode.REALTIME))
        )
        assertNull(finalSeconds.nextLiveRefreshAtMs)
        assertEquals(ms(2026, 9, 7, 10, 0), finalSeconds.nextClassEndMs)
    }

    @Test
    fun planNext_plans24hAnd3hDeadlinesAndSkipsHandledTasksOrDisabledToggles() {
        val now = ms(2026, 9, 7, 10, 0)
        val taskDueIn5h = TaskEntity(
            id = "t_5h",
            source = "xigee",
            type = "实验",
            title = "实验一",
            courseName = "操作系统",
            dueEpochMs = now + 5 * 3_600_000L, // 3h trigger is at now + 2h
            dueBucket = "urgent"
        )
        val taskDueIn30h = TaskEntity(
            id = "t_30h",
            source = "chaoxing",
            type = "作业",
            title = "第 2 章作业",
            courseName = "计算机网络",
            dueEpochMs = now + 30 * 3_600_000L, // 24h trigger is at now + 6h
            dueBucket = "week"
        )
        val taskHandled = TaskEntity(
            id = "t_done",
            source = "chaoxing",
            type = "作业",
            title = "已完成作业",
            courseName = "概率论",
            dueEpochMs = now + 4 * 3_600_000L, // would be now + 1h if not handled!
            dueBucket = "urgent",
            localDone = true
        )

        val plan = ReminderPlanner.planNext(
            nowMs = now,
            zoneId = zone,
            table = table,
            courses = emptyList(),
            periods = periods,
            holidays = emptyList(),
            tasks = listOf(taskDueIn5h, taskDueIn30h, taskHandled),
            settings = AppSettings(notify24h = true, notify3h = true)
        )
        assertNotNull(plan.nextDeadlineReminder)
        assertEquals("t_5h", plan.nextDeadlineReminder!!.taskId)
        assertEquals(3, plan.nextDeadlineReminder!!.leadHours)
        assertEquals(now + 2 * 3_600_000L, plan.nextDeadlineReminder!!.triggerAtMs)
        assertEquals("t_5h", plan.activeUrgentTask?.id)
        // 无课但有 5h 紧急待办时，REALTIME 应按 15 分钟刷新
        assertEquals(now + 15 * 60_000L, plan.nextLiveRefreshAtMs)

        // When user disables 3h toggle, must fall back to 24h reminder for t_30h
        val only24h = ReminderPlanner.planNext(
            nowMs = now,
            zoneId = zone,
            table = table,
            courses = emptyList(),
            periods = periods,
            holidays = emptyList(),
            tasks = listOf(taskDueIn5h, taskDueIn30h, taskHandled),
            settings = AppSettings(notify24h = true, notify3h = false)
        )
        assertNotNull(only24h.nextDeadlineReminder)
        assertEquals("t_30h", only24h.nextDeadlineReminder!!.taskId)
        assertEquals(24, only24h.nextDeadlineReminder!!.leadHours)

        // When user disables both 24h & 3h and live notifications -> zero alarms planned
        val disabledAll = ReminderPlanner.planNext(
            nowMs = now,
            zoneId = zone,
            table = table,
            courses = listOf(course("c1", "操作系统", 1, 1)),
            periods = periods,
            holidays = emptyList(),
            tasks = listOf(taskDueIn5h, taskDueIn30h),
            settings = AppSettings(
                notify24h = false,
                notify3h = false,
                liveNotify = LiveNotifyConfig(enabled = false, fallbackOngoing = false, urgentTodoAlert = false)
            )
        )
        assertNull(disabledAll.nextClassReminder)
        assertNull(disabledAll.nextDeadlineReminder)
        assertNull(disabledAll.activeUrgentTask)
        assertNull(disabledAll.nextLiveRefreshAtMs)
    }

    @Test
    fun manifestRegistersReminderAndBootReceivers() {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        val srcRoot = if (File(cwd, "src/main").exists()) File(cwd, "src/main") else File(cwd, "app/src/main")
        val manifest = File(srcRoot, "AndroidManifest.xml").readText()
        assertTrue("Manifest must register ReminderTriggerReceiver", manifest.contains(".notify.ReminderTriggerReceiver"))
        assertTrue("Manifest must register BootCompletedReceiver", manifest.contains(".notify.BootCompletedReceiver"))
        assertTrue("Manifest must handle BOOT_COMPLETED", manifest.contains("android.intent.action.BOOT_COMPLETED"))
    }
}
