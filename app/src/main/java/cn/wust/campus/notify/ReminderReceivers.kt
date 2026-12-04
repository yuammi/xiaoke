package cn.wust.campus.notify

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import cn.wust.campus.WustCampusApp
import cn.wust.campus.devtools.DevLogLevel
import cn.wust.campus.devtools.DevTools
import cn.wust.campus.domain.TaskDeadlineFormatter
import cn.wust.campus.domain.TaskSemantics
import cn.wust.campus.platforms.PlatformSyncWorker
import cn.wust.campus.widget.WidgetRefresher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 接收 AlarmManager 触发的课前提醒、课程结束收起与待办截止提醒广播。
 * 触发前始终回查最新 Room 数据与用户开关，确保已标完成的待办或已关闭的提醒绝不误推。
 */
class ReminderTriggerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? WustCampusApp ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                handleTrigger(app, intent)
            } catch (t: Throwable) {
                DevTools.log(DevLogLevel.WARN, TAG, "Reminder trigger error: ${t.message}", t)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handleTrigger(app: WustCampusApp, intent: Intent) {
        val graph = app.graph
        val settings = graph.settingsRepo.getSettings()
        val nowMs = System.currentTimeMillis()
        when (intent.action) {
            ACTION_CLASS_REMINDER -> {
                if (!settings.liveNotify.enabled && !settings.liveNotify.fallbackOngoing) {
                    ReminderScheduler.rescheduleAll(app, syncActiveLive = true, cancelIfIdle = true)
                    return
                }
                LiveNotificationStateStore.clearDismissed(app)
                ReminderScheduler.rescheduleAll(app, syncActiveLive = true, cancelIfIdle = false)
                WidgetRefresher.refreshAll(app)
            }

            ACTION_LIVE_REFRESH -> {
                val effectiveNow = cn.wust.campus.domain.LiveWindowEngine.normalizeTickNowMs(nowMs)
                val hasActivePreview = LiveNotificationStateStore.getActivePreviewSession(app, effectiveNow) != null
                ReminderScheduler.rescheduleAll(
                    context = app,
                    syncActiveLive = true,
                    cancelIfIdle = !hasActivePreview,
                    overrideNowMs = effectiveNow
                )
            }

            ACTION_CLASS_END -> {
                ReminderScheduler.rescheduleAll(app, syncActiveLive = true, cancelIfIdle = true)
                WidgetRefresher.refreshAll(app)
            }

            ACTION_DEADLINE_REMINDER -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID).orEmpty()
                val leadHours = intent.getIntExtra(EXTRA_LEAD_HOURS, 3)
                val enabled = if (leadHours >= 24) settings.notify24h else settings.notify3h
                if (enabled && taskId.isNotBlank()) {
                    val task = graph.db.todoAndPlatformDao().getTask(taskId)
                    if (task != null && !TaskSemantics.isHandled(task)) {
                        graph.liveNotificationManager.showDeadlineNotification(
                            taskId = task.id,
                            title = task.title,
                            courseName = task.courseName,
                            sourceLabel = TaskSemantics.sourceLabel(task.source),
                            leadHours = leadHours,
                            dueExact = TaskDeadlineFormatter.formatDetailDeadline(task, nowMs = nowMs)
                                ?: task.dueExact.ifBlank { task.dueLabel }
                        )
                    }
                }
                WidgetRefresher.refreshAll(app)
                ReminderScheduler.rescheduleAll(app, syncActiveLive = true, cancelIfIdle = false)
            }
        }
    }

    companion object {
        private const val TAG = "ReminderTrigger"
        const val ACTION_CLASS_REMINDER = "app.xiaoke.schedule.ACTION_REMINDER_CLASS"
        const val ACTION_CLASS_END = "app.xiaoke.schedule.ACTION_REMINDER_CLASS_END"
        const val ACTION_DEADLINE_REMINDER = "app.xiaoke.schedule.ACTION_REMINDER_DEADLINE"
        const val ACTION_LIVE_REFRESH = "app.xiaoke.schedule.ACTION_REMINDER_LIVE_REFRESH"

        const val EXTRA_COURSE_ID = "course_id"
        const val EXTRA_COURSE_NAME = "course_name"
        const val EXTRA_COURSE_LOCATION = "course_location"
        const val EXTRA_START_TIME_TEXT = "start_time_text"
        const val EXTRA_END_TIME_TEXT = "end_time_text"
        const val EXTRA_CLASS_START_MS = "class_start_ms"
        const val EXTRA_CLASS_END_MS = "class_end_ms"
        const val EXTRA_LEAD_MINUTES = "lead_minutes"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_LEAD_HOURS = "lead_hours"
    }
}

/**
 * 设备重启、应用覆盖升级、时间/时区变化或精确闹钟权限变更后，自动恢复后台提醒、周期同步与桌面小组件。
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in SUPPORTED_ACTIONS) return
        val app = context.applicationContext as? WustCampusApp ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                DevTools.log(DevLogLevel.INFO, TAG, "Rescheduling reminders & widgets on $action")
                val settings = app.graph.settingsRepo.getSettings()
                PlatformSyncWorker.schedule(app, settings.syncInterval, settings.wifiOnlySync)
                ReminderScheduler.rescheduleAll(app)
                WidgetRefresher.refreshAll(app)
            } catch (t: Throwable) {
                DevTools.log(DevLogLevel.WARN, TAG, "Boot reschedule error: ${t.message}", t)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "BootCompletedReceiver"
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        )
    }
}
