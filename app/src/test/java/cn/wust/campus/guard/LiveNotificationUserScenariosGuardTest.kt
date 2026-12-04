package cn.wust.campus.guard

import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseTableEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.HolidayRuleEntity
import cn.wust.campus.data.db.TaskEntity
import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.data.prefs.LiveNotifyConfig
import cn.wust.campus.data.prefs.LiveNotifyPriority
import cn.wust.campus.data.prefs.LiveRefreshMode
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.domain.LiveNotificationAction
import cn.wust.campus.domain.LiveNotificationReconciler
import cn.wust.campus.domain.ReminderPlanner
import cn.wust.campus.domain.TaskSemantics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 面向真实学生日常使用场景的实况通知（灵动岛）端到端行为守卫测试：
 * 覆盖「标为完成立刻消岛」「撤销完成立刻复原」「多待办接力」「课+待办并发切换与完成回退」
 * 「平台同步已交自动消岛」「进入 6 小时窗口自动上岛」「到点过期抗抖动消岛」「关开关/删课/放假消岛」
 * 「收起仅静默当前事件」「测试预览保护」等 12 个真实用户场景。
 */
class LiveNotificationUserScenariosGuardTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val periods = WustCampusPresets.periodsFor(WustCampusPresets.HUANGJIAHU)
    private val table = CourseTableEntity(
        id = "t1",
        name = "2026-2027-1 主课表",
        semesterCode = "2026-2027-1",
        semesterStartDate = "2026-09-07",
        totalWeeks = 20,
        firstDayOfWeek = 1,
        campusPreset = WustCampusPresets.HUANGJIAHU
    )

    private fun epochMs(y: Int, m: Int, d: Int, h: Int, min: Int, sec: Int = 0): Long =
        LocalDateTime.of(y, m, d, h, min, sec).atZone(zone).toInstant().toEpochMilli()

    private fun urgentTask(
        id: String,
        title: String,
        dueMs: Long?,
        source: String = "chaoxing",
        platformStatus: String = "unsubmitted",
        localDone: Boolean = false,
        dueBucket: String = "urgent"
    ) = TaskEntity(
        id = id,
        source = source,
        type = "作业",
        title = title,
        courseName = "数据结构",
        dueEpochMs = dueMs,
        dueBucket = dueBucket,
        dueLabel = "即将截止",
        dueExact = "今晚截止",
        platformStatus = platformStatus,
        localDone = localDone
    )

    private fun mondayMorningCourse() = CourseWithWeeks(
        course = CourseEntity("c_algo", "t1", "数据结构", "示例教师", "教一 1205", dayOfWeek = 1, startSection = 1, sectionSpan = 2),
        weeks = listOf(cn.wust.campus.data.db.CourseWeekEntity("c_algo", 1)),
        bindings = emptyList()
    )

    @Test
    fun scenario01_and_02_markingUrgentTodoDone_cancelsLiveIslandImmediately_andUndoRestoresIt() {
        val now = epochMs(2026, 9, 7, 18, 0)
        val task = urgentTask("t_lab", "实验一报告", dueMs = epochMs(2026, 9, 7, 21, 0))
        val settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, urgentTodoAlert = true))

        // 1. 未完成时：应上岛展示该紧急待办
        val planBefore = ReminderPlanner.planNext(now, zone, table, emptyList(), periods, emptyList(), listOf(task), settings)
        assertNotNull(planBefore.activeUrgentTask)
        val actionBefore = LiveNotificationReconciler.decideAction(
            liveEnabled = true,
            classEvent = null,
            urgentTodoEvent = ReminderPlanner.buildUrgentTaskLivePayload(now, planBefore.activeUrgentTask!!),
            priority = settings.liveNotify.priority,
            preferredEventId = null,
            dismissedEventId = null,
            isPreviewOnlyActive = false,
            forceCancelIfIdle = false
        )
        assertTrue(actionBefore is LiveNotificationAction.Show)
        assertEquals("todo_t_lab", (actionBefore as LiveNotificationAction.Show).primary.id)

        // 2. 用户在 App 内标为完成（localDone = true）：必须立刻 Cancel 消岛，绝不滞留
        val toggled = TaskSemantics.toggle(task)
        assertTrue(toggled.changed)
        assertTrue(TaskSemantics.isHandled(toggled.updatedTask))

        val planAfterDone = ReminderPlanner.planNext(now, zone, table, emptyList(), periods, emptyList(), listOf(toggled.updatedTask), settings)
        assertNull("Completed urgent task must NOT remain active", planAfterDone.activeUrgentTask)
        assertNull("No idle refresh alarm after completing the only urgent task", planAfterDone.nextLiveRefreshAtMs)

        val actionAfterDone = LiveNotificationReconciler.decideAction(
            liveEnabled = true,
            classEvent = null,
            urgentTodoEvent = null,
            priority = settings.liveNotify.priority,
            preferredEventId = null,
            dismissedEventId = null,
            isPreviewOnlyActive = false,
            forceCancelIfIdle = false
        )
        assertEquals("Live Island MUST cancel immediately when completed", LiveNotificationAction.Cancel, actionAfterDone)

        // 3. 用户点「撤销」反悔恢复未完成：灵动岛立即恢复展示
        val planAfterUndo = ReminderPlanner.planNext(now, zone, table, emptyList(), periods, emptyList(), listOf(task), settings)
        assertNotNull(planAfterUndo.activeUrgentTask)
        val actionAfterUndo = LiveNotificationReconciler.decideAction(
            liveEnabled = true,
            classEvent = null,
            urgentTodoEvent = ReminderPlanner.buildUrgentTaskLivePayload(now, planAfterUndo.activeUrgentTask!!),
            priority = settings.liveNotify.priority,
            preferredEventId = null,
            dismissedEventId = null,
            isPreviewOnlyActive = false,
            forceCancelIfIdle = false
        )
        assertTrue(actionAfterUndo is LiveNotificationAction.Show)
        assertEquals("todo_t_lab", (actionAfterUndo as LiveNotificationAction.Show).primary.id)
    }

    @Test
    fun scenario03_multipleUrgentTodos_completingFirstHandsOffToSecond_thenCancelsWhenAllDone() {
        val now = epochMs(2026, 9, 7, 18, 0)
        val t1 = urgentTask("t1", "紧急作业 A", dueMs = epochMs(2026, 9, 7, 19, 0))
        val t2 = urgentTask("t2", "紧急作业 B", dueMs = epochMs(2026, 9, 7, 21, 0))
        val settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, urgentTodoAlert = true))

        val p1 = ReminderPlanner.planNext(now, zone, table, emptyList(), periods, emptyList(), listOf(t1, t2), settings)
        assertEquals("t1", p1.activeUrgentTask?.id)

        // 完成 t1 -> 无缝切到 t2
        val p2 = ReminderPlanner.planNext(now, zone, table, emptyList(), periods, emptyList(), listOf(t1.copy(localDone = true), t2), settings)
        assertEquals("t2", p2.activeUrgentTask?.id)

        // 完成 t2 -> 清空消岛
        val p3 = ReminderPlanner.planNext(now, zone, table, emptyList(), periods, emptyList(), listOf(t1.copy(localDone = true), t2.copy(localDone = true)), settings)
        assertNull(p3.activeUrgentTask)
        assertEquals(
            LiveNotificationAction.Cancel,
            LiveNotificationReconciler.decideAction(true, null, null, settings.liveNotify.priority, null, null, false, false)
        )
    }

    @Test
    fun scenario04_and_05_concurrentClassAndTodo_preservesUserSwitch_andFallsBackToClassWhenTodoDone() {
        val now = epochMs(2026, 9, 7, 8, 30) // 上课中（08:20-10:00）
        val course = mondayMorningCourse()
        val task = urgentTask("t_quiz", "随堂测验", dueMs = epochMs(2026, 9, 7, 11, 0))
        val settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, inClassProgress = true, urgentTodoAlert = true, priority = LiveNotifyPriority.CLASS_FIRST))

        val planBoth = ReminderPlanner.planNext(now, zone, table, listOf(course), periods, emptyList(), listOf(task), settings)
        val classPayload = ReminderPlanner.buildClassLivePayload(now, planBoth.activeClassWindow!!)
        val todoPayload = ReminderPlanner.buildUrgentTaskLivePayload(now, planBoth.activeUrgentTask!!)

        // 默认上课优先：主事件=课程，次事件=待办
        val initial = LiveNotificationReconciler.decideAction(
            liveEnabled = true,
            classEvent = classPayload,
            urgentTodoEvent = todoPayload,
            priority = LiveNotifyPriority.CLASS_FIRST,
            preferredEventId = null,
            dismissedEventId = null,
            isPreviewOnlyActive = false,
            forceCancelIfIdle = false
        ) as LiveNotificationAction.Show
        assertEquals(classPayload.id, initial.primary.id)
        assertEquals(todoPayload.id, initial.alternate?.id)

        // 用户点了「切至：随堂测验」，1 分钟后静默刷新必须尊重用户选择，保持待办在主位
        val afterRefresh = LiveNotificationReconciler.decideAction(
            liveEnabled = true,
            classEvent = classPayload,
            urgentTodoEvent = todoPayload,
            priority = LiveNotifyPriority.CLASS_FIRST,
            preferredEventId = todoPayload.id,
            dismissedEventId = null,
            isPreviewOnlyActive = false,
            forceCancelIfIdle = false
        ) as LiveNotificationAction.Show
        assertEquals("Periodic refresh must preserve user's switched event", todoPayload.id, afterRefresh.primary.id)
        assertEquals(classPayload.id, afterRefresh.alternate?.id)
        assertFalse(afterRefresh.clearPreferredId)

        // 用户把随堂测验标完成 -> 自动清除置顶偏好并切回纯课程，且不再有「切至」次事件
        val planTodoDone = ReminderPlanner.planNext(now, zone, table, listOf(course), periods, emptyList(), listOf(task.copy(localDone = true)), settings)
        assertNull(planTodoDone.activeUrgentTask)
        val afterTodoDone = LiveNotificationReconciler.decideAction(
            liveEnabled = true,
            classEvent = classPayload,
            urgentTodoEvent = null,
            priority = LiveNotifyPriority.CLASS_FIRST,
            preferredEventId = todoPayload.id,
            dismissedEventId = null,
            isPreviewOnlyActive = false,
            forceCancelIfIdle = false
        ) as LiveNotificationAction.Show
        assertEquals(classPayload.id, afterTodoDone.primary.id)
        assertNull("Completed todo must be removed from alternate switch button", afterTodoDone.alternate)
        assertTrue("Stale preferredEventId must be cleared after todo completion", afterTodoDone.clearPreferredId)
    }

    @Test
    fun scenario06_and_07_platformSyncedSubmitted_orArchivedRemoved_clearsLiveIsland() {
        val now = epochMs(2026, 9, 7, 18, 0)
        val submittedOnPlatform = urgentTask(
            id = "cx_1",
            title = "已提交的作业",
            dueMs = epochMs(2026, 9, 7, 21, 0),
            platformStatus = "submitted",
            localDone = false
        )
        val settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, urgentTodoAlert = true))

        val planSubmitted = ReminderPlanner.planNext(now, zone, table, emptyList(), periods, emptyList(), listOf(submittedOnPlatform), settings)
        assertNull("Platform-submitted task must not show on Live Island", planSubmitted.activeUrgentTask)

        val planArchivedEmpty = ReminderPlanner.planNext(now, zone, table, emptyList(), periods, emptyList(), emptyList(), settings)
        assertNull(planArchivedEmpty.activeUrgentTask)
        assertEquals(
            LiveNotificationAction.Cancel,
            LiveNotificationReconciler.decideAction(true, null, null, settings.liveNotify.priority, null, null, false, false)
        )
    }

    @Test
    fun scenario08_futureTaskBeyond6h_schedulesEntryWakeupAt6hBeforeDue_andCancelsIfDoneEarly() {
        val morning = epochMs(2026, 9, 7, 8, 0)
        val dueNight = epochMs(2026, 9, 7, 22, 0)
        val sixHoursBeforeDue = epochMs(2026, 9, 7, 16, 0)
        val task = urgentTask("t_night", "今晚十点作业", dueMs = dueNight, dueBucket = "week")
        val settings = AppSettings(
            notify24h = false,
            notify3h = false,
            liveNotify = LiveNotifyConfig(enabled = true, urgentTodoAlert = true, refreshMode = LiveRefreshMode.BALANCED)
        )

        // 08:00 尚在 6 小时外，不上岛，但必须排程在 16:00 附近（带 +2s 抗提前抖动）自动唤醒上岛
        val planMorning = ReminderPlanner.planNext(morning, zone, table, emptyList(), periods, emptyList(), listOf(task), settings)
        assertNull(planMorning.activeUrgentTask)
        assertNotNull(planMorning.nextLiveRefreshAtMs)
        assertTrue(
            "Entry wakeup must be right at or just after dueMs - 6h so urgent todo enters Live Island automatically",
            planMorning.nextLiveRefreshAtMs!! in sixHoursBeforeDue..(sixHoursBeforeDue + 5_000L)
        )

        // 若 AlarmManager 提前 2 秒在 15:59:58 唤醒 -> 绝不能返回 null 漏掉上岛，必须排程到 16:00 之后补触发
        val twoSecondsBeforeEntry = epochMs(2026, 9, 7, 15, 59, 58)
        val planEarlyEntry = ReminderPlanner.planNext(twoSecondsBeforeEntry, zone, table, emptyList(), periods, emptyList(), listOf(task), settings)
        assertNull(planEarlyEntry.activeUrgentTask)
        assertNotNull("Early alarm wakeup 2s before 6h entry must still schedule follow-up wakeup", planEarlyEntry.nextLiveRefreshAtMs)
        assertTrue(planEarlyEntry.nextLiveRefreshAtMs!! > sixHoursBeforeDue)

        // 若用户在 14:00 提前完成了 -> 不再安排 16:00 唤醒（0 唤醒）
        val planDoneEarly = ReminderPlanner.planNext(
            epochMs(2026, 9, 7, 14, 0),
            zone,
            table,
            emptyList(),
            periods,
            emptyList(),
            listOf(task.copy(localDone = true)),
            settings
        )
        assertNull(planDoneEarly.nextLiveRefreshAtMs)
    }

    @Test
    fun scenario09_urgentTaskNearAndPastDeadline_resistsEarlyJitter_andClearsAfterExpiry() {
        val dueMs = epochMs(2026, 9, 7, 22, 0, 0)
        val task = urgentTask("t_due", "踩点截止作业", dueMs = dueMs)
        val settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, urgentTodoAlert = true, refreshMode = LiveRefreshMode.POWER_SAVER))

        // 闹钟因系统抖动提前 2 秒在 21:59:58 触发 -> 必须排程到截止后（>= 22:00:02）完成收起，而不是返回 null 卡死在岛上
        val twoSecondsEarly = epochMs(2026, 9, 7, 21, 59, 58)
        val planEarly = ReminderPlanner.planNext(twoSecondsEarly, zone, table, emptyList(), periods, emptyList(), listOf(task), settings)
        assertNotNull("Must still schedule post-deadline cleanup even if alarm woke 2s early", planEarly.nextLiveRefreshAtMs)
        assertTrue(
            "Cleanup wakeup must be strictly after dueMs so next wakeup observes expired task",
            planEarly.nextLiveRefreshAtMs!! > dueMs
        )

        // 到达 22:00:02 -> 任务已截止，activeUrgentTask 为 null，触发 Cancel 收起
        val twoSecondsLate = epochMs(2026, 9, 7, 22, 0, 2)
        val planLate = ReminderPlanner.planNext(twoSecondsLate, zone, table, emptyList(), periods, emptyList(), listOf(task), settings)
        assertNull(planLate.activeUrgentTask)
        assertNull(planLate.nextLiveRefreshAtMs)
    }

    @Test
    fun scenario10_11_12_togglesDismissHolidayDeleteAndPreviewProtection_behaveAccurately() {
        val now = epochMs(2026, 9, 7, 8, 5) // 课前 15 分钟
        val course = mondayMorningCourse()
        val task = urgentTask("t_a", "待办 A", dueMs = epochMs(2026, 9, 7, 11, 0))
        val settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, leadMinutes = 30, urgentTodoAlert = true))

        // 场景 10：关闭总开关 -> 立刻 Cancel（哪怕当前有预览或有活跃任务）
        val offAction = LiveNotificationReconciler.decideAction(
            liveEnabled = false,
            classEvent = null,
            urgentTodoEvent = ReminderPlanner.buildUrgentTaskLivePayload(now, task),
            priority = LiveNotifyPriority.CLASS_FIRST,
            preferredEventId = null,
            dismissedEventId = null,
            isPreviewOnlyActive = true,
            forceCancelIfIdle = false
        )
        assertEquals(LiveNotificationAction.Cancel, offAction)

        // 场景 11：用户收起 todo_t_a 后静默，但新事件 todo_t_b 到来应正常展示
        val dismissedA = LiveNotificationReconciler.decideAction(
            liveEnabled = true,
            classEvent = null,
            urgentTodoEvent = ReminderPlanner.buildUrgentTaskLivePayload(now, task),
            priority = LiveNotifyPriority.URGENT_TODO_FIRST,
            preferredEventId = null,
            dismissedEventId = "todo_t_a",
            isPreviewOnlyActive = false,
            forceCancelIfIdle = false
        )
        assertEquals(LiveNotificationAction.KeepDismissed, dismissedA)

        val newTaskB = urgentTask("t_b", "更紧急的待办 B", dueMs = epochMs(2026, 9, 7, 9, 30))
        val showNewB = LiveNotificationReconciler.decideAction(
            liveEnabled = true,
            classEvent = null,
            urgentTodoEvent = ReminderPlanner.buildUrgentTaskLivePayload(now, newTaskB),
            priority = LiveNotifyPriority.URGENT_TODO_FIRST,
            preferredEventId = null,
            dismissedEventId = "todo_t_a",
            isPreviewOnlyActive = false,
            forceCancelIfIdle = false
        )
        assertTrue(showNewB is LiveNotificationAction.Show)
        assertEquals("todo_t_b", (showNewB as LiveNotificationAction.Show).primary.id)

        // 场景 12a：今天被设为放假 -> 活跃课程窗口立即消失 -> Cancel
        val holiday = HolidayRuleEntity("h1", "2026-09-07", "rest", "临时调休放假", null)
        val planHoliday = ReminderPlanner.planNext(now, zone, table, listOf(course), periods, listOf(holiday), emptyList(), settings)
        assertNull(planHoliday.activeClassWindow)

        // 场景 12b：纯测试预览在无业务事件且未强制清理时保留，强制清理时取消
        assertEquals(
            LiveNotificationAction.KeepPreview,
            LiveNotificationReconciler.decideAction(true, null, null, LiveNotifyPriority.CLASS_FIRST, null, null, isPreviewOnlyActive = true, forceCancelIfIdle = false)
        )
        assertEquals(
            LiveNotificationAction.Cancel,
            LiveNotificationReconciler.decideAction(true, null, null, LiveNotifyPriority.CLASS_FIRST, null, null, isPreviewOnlyActive = true, forceCancelIfIdle = true)
        )

        // 源码接线守卫：确认 ReminderScheduler、LiveNotificationManager 与 MainViewModel 均已接入完整清理链路
        val root = File(System.getProperty("user.dir") ?: ".").let { cwd ->
            if (File(cwd, "src/main").exists()) cwd else File(cwd, "app")
        }
        val schedulerSrc = File(root, "src/main/java/cn/wust/campus/notify/ReminderScheduler.kt").readText()
        assertTrue("ReminderScheduler must delegate decisions to LiveNotificationReconciler", schedulerSrc.contains("LiveNotificationReconciler.decideAction"))
        assertTrue("ReminderScheduler must reconcile deadline notifications", schedulerSrc.contains("reconcileDeadlineNotifications"))
        val mgrSrc = File(root, "src/main/java/cn/wust/campus/notify/LiveNotificationManager.kt").readText()
        assertTrue("LiveNotificationManager must expose cancelDeadlineNotification", mgrSrc.contains("fun cancelDeadlineNotification"))
        assertTrue("LiveNotificationManager must expose reconcileDeadlineNotifications", mgrSrc.contains("fun reconcileDeadlineNotifications"))
        val vmSrc = File(root, "src/main/java/cn/wust/campus/ui/state/MainViewModel.kt").readText()
        assertTrue("MainViewModel.toggleTask must cancel deadline notification when task is handled", vmSrc.contains("cancelDeadlineNotification"))
    }

    @Test
    fun scenario13_manualUrgentTaskWithoutTimestamp_showsOnIsland_andCancelsImmediatelyWhenCheckedDone() {
        val now = epochMs(2026, 9, 7, 15, 0)
        val manualNoDate = urgentTask(
            id = "manual_1",
            title = "找导员签字",
            dueMs = null,
            source = "manual",
            platformStatus = TaskSemantics.STATUS_MANUAL,
            localDone = false,
            dueBucket = "urgent"
        )
        val settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, urgentTodoAlert = true))

        val planPending = ReminderPlanner.planNext(now, zone, table, emptyList(), periods, emptyList(), listOf(manualNoDate), settings)
        assertEquals("manual_1", planPending.activeUrgentTask?.id)

        val done = TaskSemantics.toggle(manualNoDate).updatedTask
        val planDone = ReminderPlanner.planNext(now, zone, table, emptyList(), periods, emptyList(), listOf(done), settings)
        assertNull("Completed manual urgent task without dueEpochMs must clear immediately", planDone.activeUrgentTask)
        assertEquals(
            LiveNotificationAction.Cancel,
            LiveNotificationReconciler.decideAction(true, null, null, settings.liveNotify.priority, null, null, false, false)
        )
    }

    @Test
    fun scenario14_dismissedUrgentTodo_schedulesSingleHandoverForSecondTask_andZeroWakeupsIfAlone() {
        val now = epochMs(2026, 9, 7, 18, 0)
        val t1Due = epochMs(2026, 9, 7, 19, 0)
        val t1 = urgentTask("t1", "紧急作业 A", dueMs = t1Due)
        val t2 = urgentTask("t2", "紧急作业 B", dueMs = epochMs(2026, 9, 7, 21, 0))
        val settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, urgentTodoAlert = true, refreshMode = LiveRefreshMode.REALTIME))

        // 仅 t1 一条待办时收起 -> 0 次后台唤醒
        val planAlone = ReminderPlanner.planNext(now, zone, table, emptyList(), periods, emptyList(), listOf(t1), settings)
        assertNull("Dismissing sole urgent task must schedule zero background wakeups", planAlone.nextDismissedWakeupAtMs)

        // 有 t2 排队接力时收起 t1 -> 仅在 t1 截止后（> 19:00）唤醒一次接力展示 t2，期间不每分钟打扰
        val planPair = ReminderPlanner.planNext(now, zone, table, emptyList(), periods, emptyList(), listOf(t1, t2), settings)
        assertNotNull("Must schedule single handover wakeup for second urgent task after dismissed first expires", planPair.nextDismissedWakeupAtMs)
        assertTrue(planPair.nextDismissedWakeupAtMs!! > t1Due)
    }

    @Test
    fun scenario15_and_16_classStartEarlyJitter_andDismissingSwitchedEventWithoutBounceBack() {
        val course = mondayMorningCourse() // 08:20-10:00, lead 30m -> trigger 07:50:00
        val settings = AppSettings(liveNotify = LiveNotifyConfig(enabled = true, leadMinutes = 30, urgentTodoAlert = true, priority = LiveNotifyPriority.CLASS_FIRST))

        // 场景 15：闹钟提前 2 秒在 07:49:58 唤醒 -> 绝不能跳过今天的课，必须补排到 07:50 之后
        val twoSecBeforeClassTrigger = epochMs(2026, 9, 7, 7, 49, 58)
        val planEarlyClass = ReminderPlanner.planNext(twoSecBeforeClassTrigger, zone, table, listOf(course), periods, emptyList(), emptyList(), settings)
        assertNotNull("Early alarm 2s before class lead trigger must not drop today's class", planEarlyClass.nextClassReminder)
        assertEquals("c_algo", planEarlyClass.nextClassReminder!!.courseId)
        assertTrue(planEarlyClass.nextClassReminder!!.triggerAtMs > epochMs(2026, 9, 7, 7, 50, 0))

        // 场景 16：课中并发切至待办后点「收起」-> 保持静默不立刻反弹回课程；一旦待办完成则平滑恢复课程
        val inClassNow = epochMs(2026, 9, 7, 8, 30)
        val task = urgentTask("t_quiz", "随堂测验", dueMs = epochMs(2026, 9, 7, 11, 0))
        val planBoth = ReminderPlanner.planNext(inClassNow, zone, table, listOf(course), periods, emptyList(), listOf(task), settings)
        val classPayload = ReminderPlanner.buildClassLivePayload(inClassNow, planBoth.activeClassWindow!!)
        val todoPayload = ReminderPlanner.buildUrgentTaskLivePayload(inClassNow, planBoth.activeUrgentTask!!)

        val stayDismissed = LiveNotificationReconciler.decideAction(
            liveEnabled = true,
            classEvent = classPayload,
            urgentTodoEvent = todoPayload,
            priority = LiveNotifyPriority.CLASS_FIRST,
            preferredEventId = todoPayload.id,
            dismissedEventId = todoPayload.id,
            isPreviewOnlyActive = false,
            forceCancelIfIdle = false
        )
        assertEquals("Dismissing switched todo must NOT bounce back to class immediately", LiveNotificationAction.KeepDismissed, stayDismissed)

        val recoverClassAfterDone = LiveNotificationReconciler.decideAction(
            liveEnabled = true,
            classEvent = classPayload,
            urgentTodoEvent = null,
            priority = LiveNotifyPriority.CLASS_FIRST,
            preferredEventId = todoPayload.id,
            dismissedEventId = todoPayload.id,
            isPreviewOnlyActive = false,
            forceCancelIfIdle = false
        ) as LiveNotificationAction.Show
        assertEquals(classPayload.id, recoverClassAfterDone.primary.id)
        assertTrue(recoverClassAfterDone.clearPreferredId)
    }
}
