package cn.wust.campus.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import cn.wust.campus.WustCampusApp
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.devtools.DevLogLevel
import cn.wust.campus.devtools.DevTools
import cn.wust.campus.domain.ReminderPlanner
import java.time.ZoneId

/**
 * 后台提醒定时调度器：
 * 通过 AlarmManager 精确（或省电兜底）排程下一次课前实况、下课自动收起与待办截止提醒。
 * 绝不因为缺少 SCHEDULE_EXACT_ALARM 权限崩溃——无精确闹钟权限时自动退化为 setAndAllowWhileIdle。
 */
object ReminderScheduler {
    private const val TAG = "ReminderScheduler"
    private const val REQ_CLASS_REMINDER = 301
    private const val REQ_CLASS_END = 302
    private const val REQ_DEADLINE_REMINDER = 303
    private const val REQ_LIVE_REFRESH = 304

    fun cancelLiveRefresh(context: Context) {
        val app = context.applicationContext ?: return
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        cancelPending(app, am, REQ_LIVE_REFRESH, ReminderTriggerReceiver.ACTION_LIVE_REFRESH)
    }

    suspend fun rescheduleAll(
        context: Context,
        syncActiveLive: Boolean = true,
        cancelIfIdle: Boolean = false,
        overrideNowMs: Long? = null,
        forceRepost: Boolean = false
    ) {
        val app = context.applicationContext as? WustCampusApp ?: return
        val graph = app.graph
        val settings = graph.settingsRepo.getSettings()
        val scheduleDao = graph.db.scheduleDao()
        val todoDao = graph.db.todoAndPlatformDao()

        val table = scheduleDao.getTable(settings.activeTableId)
        val courses = if (table != null) scheduleDao.getCoursesWithWeeks(table.id) else emptyList()
        val periods = scheduleDao.getPeriods().ifEmpty {
            WustCampusPresets.periodsFor(table?.campusPreset ?: WustCampusPresets.HUANGJIAHU)
        }
        val holidays = scheduleDao.getHolidays()
        val tasks = cn.wust.campus.platforms.PlatformCatalog.filterEnabledTasks(
            todoDao.getAllTasks(),
            settings.enabledLearningPlatforms
        )

        val nowMs = overrideNowMs ?: System.currentTimeMillis()
        val plan = ReminderPlanner.planNext(
            nowMs = nowMs,
            zoneId = ZoneId.systemDefault(),
            table = table,
            courses = courses,
            periods = periods,
            holidays = holidays,
            tasks = tasks,
            settings = settings
        )

        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val liveEnabled = settings.liveNotify.enabled || settings.liveNotify.fallbackOngoing

        val pendingTaskIds = tasks
            .asSequence()
            .filter { !cn.wust.campus.domain.TaskSemantics.isHandled(it) }
            .filter { it.dueEpochMs == null || it.dueEpochMs > nowMs }
            .map { it.id }
            .toSet()
        graph.liveNotificationManager.reconcileDeadlineNotifications(pendingTaskIds)

        val activePreviewSession = LiveNotificationStateStore.getActivePreviewSession(app, nowMs)
        val isPreviewOnlyActive = LiveNotificationStateStore.isPreviewOnlyActive(app) && activePreviewSession != null

        val classEvent = plan.activeClassWindow?.let { ReminderPlanner.buildClassLivePayload(nowMs, it) }
        val urgentEvent = plan.activeUrgentTask?.let { ReminderPlanner.buildUrgentTaskLivePayload(nowMs, it) }
        val action = cn.wust.campus.domain.LiveNotificationReconciler.decideAction(
            liveEnabled = liveEnabled,
            classEvent = classEvent,
            urgentTodoEvent = urgentEvent,
            priority = settings.liveNotify.priority,
            preferredEventId = LiveNotificationStateStore.getPreferred(app),
            dismissedEventId = LiveNotificationStateStore.getDismissedEventId(app, nowMs),
            isPreviewOnlyActive = isPreviewOnlyActive,
            forceCancelIfIdle = cancelIfIdle
        )
        val activeDismissed = action is cn.wust.campus.domain.LiveNotificationAction.KeepDismissed
        val shouldKeepService = cn.wust.campus.domain.LiveWindowEngine.shouldRunForegroundWindow(
            action = action,
            hasActivePreview = activePreviewSession != null
        )
        val nextBoundaryMs = cn.wust.campus.domain.LiveWindowEngine.resolveNextBoundaryMs(
            nowMs = nowMs,
            activeClass = plan.activeClassWindow,
            activeUrgentTask = plan.activeUrgentTask,
            previewSession = activePreviewSession,
            inClassProgress = settings.liveNotify.inClassProgress
        )

        if (syncActiveLive) {
            when (action) {
                is cn.wust.campus.domain.LiveNotificationAction.Show -> {
                    if (action.clearPreferredId) {
                        LiveNotificationStateStore.clearPreferred(app)
                    }
                    val postRes = graph.liveNotificationManager.showLiveNotification(
                        config = settings.liveNotify,
                        primary = action.primary,
                        alternate = action.alternate,
                        appIcon = settings.appIcon,
                        themePrimaryArgb = LiveIslandIconRenderer.resolveThemePrimaryArgb(settings),
                        forceRepost = forceRepost
                    )
                    if (postRes.posted && shouldKeepService) {
                        LiveWindowForegroundService.syncActiveWindow(
                            context = app,
                            refreshMode = settings.liveNotify.refreshMode,
                            nextBoundaryMs = nextBoundaryMs
                        )
                    } else {
                        LiveWindowForegroundService.stop(app)
                    }
                }
                cn.wust.campus.domain.LiveNotificationAction.KeepDismissed -> {
                    LiveWindowForegroundService.stop(app)
                }
                cn.wust.campus.domain.LiveNotificationAction.KeepPreview -> {
                    if (activePreviewSession != null) {
                        val previewPayload = cn.wust.campus.domain.LiveWindowEngine.buildPreviewPayload(
                            nowMs = nowMs,
                            session = activePreviewSession
                        )
                        val postRes = graph.liveNotificationManager.showLiveNotification(
                            config = settings.liveNotify,
                            primary = previewPayload,
                            alternate = null,
                            forceFallback = activePreviewSession.forceFallback,
                            appIcon = settings.appIcon,
                            themePrimaryArgb = LiveIslandIconRenderer.resolveThemePrimaryArgb(settings),
                            forceRepost = forceRepost
                        )
                        if (postRes.posted) {
                            LiveWindowForegroundService.syncActiveWindow(
                                context = app,
                                refreshMode = settings.liveNotify.refreshMode,
                                nextBoundaryMs = nextBoundaryMs
                            )
                        } else {
                            LiveWindowForegroundService.stop(app)
                        }
                    } else {
                        graph.liveNotificationManager.cancelAll()
                    }
                }
                cn.wust.campus.domain.LiveNotificationAction.Cancel -> {
                    LiveNotificationStateStore.clearPreferred(app)
                    graph.liveNotificationManager.cancelAll()
                }
            }
        } else if (!shouldKeepService) {
            LiveWindowForegroundService.stop(app)
        }

        val previewFallbackAlarmMs = if (action is cn.wust.campus.domain.LiveNotificationAction.KeepPreview && activePreviewSession != null) {
            maxOf(activePreviewSession.windowEndMs + 2_000L, nowMs + 6_000L)
        } else {
            null
        }
        val nextRefreshMs = when {
            activeDismissed -> plan.nextDismissedWakeupAtMs
            plan.nextLiveRefreshAtMs != null && previewFallbackAlarmMs != null ->
                minOf(plan.nextLiveRefreshAtMs, previewFallbackAlarmMs)
            else -> plan.nextLiveRefreshAtMs ?: previewFallbackAlarmMs
        }
        if (liveEnabled && nextRefreshMs != null && nextRefreshMs > nowMs + 5_000L) {
            val pi = buildSimpleActionPendingIntent(app, REQ_LIVE_REFRESH, ReminderTriggerReceiver.ACTION_LIVE_REFRESH)
            scheduleAlarmCompat(am, nextRefreshMs, pi)
            DevTools.log(
                DevLogLevel.INFO,
                TAG,
                "Scheduled live refresh (${settings.liveNotify.refreshMode.name}, dismissed=$activeDismissed) at $nextRefreshMs"
            )
        } else {
            cancelPending(app, am, REQ_LIVE_REFRESH, ReminderTriggerReceiver.ACTION_LIVE_REFRESH)
        }

        val classRem = plan.nextClassReminder
        if (classRem != null) {
            val pi = buildClassReminderPendingIntent(app, classRem.courseId, classRem.courseName, classRem.location, classRem.startTimeText, classRem.endTimeText, classRem.classStartMs, classRem.classEndMs, classRem.leadMinutes)
            val triggerAtMs = maxOf(classRem.triggerAtMs + 1_000L, nowMs + 6_000L)
            scheduleAlarmCompat(am, triggerAtMs, pi)
            DevTools.log(DevLogLevel.INFO, TAG, "Scheduled class reminder '${classRem.courseName}' at $triggerAtMs")
        } else {
            cancelPending(app, am, REQ_CLASS_REMINDER, ReminderTriggerReceiver.ACTION_CLASS_REMINDER)
        }

        val classEndMs = plan.nextClassEndMs
        if (classEndMs != null && classEndMs > nowMs) {
            val cleanupAtMs = maxOf(classEndMs + 2_000L, nowMs + 6_000L)
            val pi = buildSimpleActionPendingIntent(app, REQ_CLASS_END, ReminderTriggerReceiver.ACTION_CLASS_END)
            scheduleAlarmCompat(am, cleanupAtMs, pi)
        } else {
            cancelPending(app, am, REQ_CLASS_END, ReminderTriggerReceiver.ACTION_CLASS_END)
        }

        val deadline = plan.nextDeadlineReminder
        if (deadline != null) {
            val pi = buildDeadlinePendingIntent(app, deadline.taskId, deadline.leadHours)
            scheduleAlarmCompat(am, deadline.triggerAtMs, pi)
            DevTools.log(DevLogLevel.INFO, TAG, "Scheduled ${deadline.leadHours}h deadline reminder for '${deadline.taskTitle}' at ${deadline.triggerAtMs}")
        } else {
            cancelPending(app, am, REQ_DEADLINE_REMINDER, ReminderTriggerReceiver.ACTION_DEADLINE_REMINDER)
        }
    }

    private fun scheduleAlarmCompat(am: AlarmManager, triggerAtMs: Long, pi: PendingIntent) {
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (canExact) {
            val ok = runCatching {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }.isSuccess
            if (ok) return
        }
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
        }.onFailure { err ->
            DevTools.log(DevLogLevel.WARN, TAG, "Failed to schedule alarm: ${err.message}")
        }
    }

    private fun cancelPending(context: Context, am: AlarmManager, requestCode: Int, action: String) {
        val intent = Intent(context, ReminderTriggerReceiver::class.java).apply { this.action = action }
        val existing = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing != null) {
            am.cancel(existing)
            existing.cancel()
        }
    }

    private fun buildClassReminderPendingIntent(
        context: Context,
        courseId: String,
        courseName: String,
        location: String,
        startTimeText: String,
        endTimeText: String,
        classStartMs: Long,
        classEndMs: Long,
        leadMinutes: Int
    ): PendingIntent {
        val intent = Intent(context, ReminderTriggerReceiver::class.java).apply {
            action = ReminderTriggerReceiver.ACTION_CLASS_REMINDER
            putExtra(ReminderTriggerReceiver.EXTRA_COURSE_ID, courseId)
            putExtra(ReminderTriggerReceiver.EXTRA_COURSE_NAME, courseName)
            putExtra(ReminderTriggerReceiver.EXTRA_COURSE_LOCATION, location)
            putExtra(ReminderTriggerReceiver.EXTRA_START_TIME_TEXT, startTimeText)
            putExtra(ReminderTriggerReceiver.EXTRA_END_TIME_TEXT, endTimeText)
            putExtra(ReminderTriggerReceiver.EXTRA_CLASS_START_MS, classStartMs)
            putExtra(ReminderTriggerReceiver.EXTRA_CLASS_END_MS, classEndMs)
            putExtra(ReminderTriggerReceiver.EXTRA_LEAD_MINUTES, leadMinutes)
        }
        return PendingIntent.getBroadcast(
            context,
            REQ_CLASS_REMINDER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildDeadlinePendingIntent(
        context: Context,
        taskId: String,
        leadHours: Int
    ): PendingIntent {
        val intent = Intent(context, ReminderTriggerReceiver::class.java).apply {
            action = ReminderTriggerReceiver.ACTION_DEADLINE_REMINDER
            putExtra(ReminderTriggerReceiver.EXTRA_TASK_ID, taskId)
            putExtra(ReminderTriggerReceiver.EXTRA_LEAD_HOURS, leadHours)
        }
        return PendingIntent.getBroadcast(
            context,
            REQ_DEADLINE_REMINDER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildSimpleActionPendingIntent(
        context: Context,
        requestCode: Int,
        action: String
    ): PendingIntent {
        val intent = Intent(context, ReminderTriggerReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
