package cn.wust.campus.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import cn.wust.campus.WustCampusApp
import cn.wust.campus.data.prefs.AppIconPreset
import cn.wust.campus.data.prefs.LiveNotifyConfig
import cn.wust.campus.domain.PreviewLiveSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 轻量记录用户手动点击「收起」的当次实况事件，避免活跃窗口内的静默刷新反复打扰；
 * 同时持久化真机预览测试会话，使点击「发送实况通知」后回到桌面仍能真实按分钟刷新与到点收起。
 */
object LiveNotificationStateStore {
    private const val PREF_NAME = "xiaoke_live_runtime_state"
    private const val KEY_DISMISSED_ID = "dismissed_event_id"
    private const val KEY_DISMISSED_UNTIL = "dismissed_until_ms"
    private const val KEY_ACTIVE_ID = "active_event_id"
    private const val KEY_PREVIEW_ONLY = "active_preview_only"
    private const val KEY_PREVIEW_SESSION_JSON = "preview_session_json"
    private const val KEY_PREFERRED_ID = "preferred_event_id"
    private const val DEFAULT_SILENCE_MS = 3L * 3_600_000L
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun markPosted(context: Context, eventId: String, isPreviewOnly: Boolean) {
        val editor = context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE_ID, eventId)
            .putBoolean(KEY_PREVIEW_ONLY, isPreviewOnly)
        if (!isPreviewOnly) {
            editor.remove(KEY_PREVIEW_SESSION_JSON)
        }
        editor.apply()
    }

    fun clearPosted(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_ACTIVE_ID)
            .putBoolean(KEY_PREVIEW_ONLY, false)
            .remove(KEY_PREVIEW_SESSION_JSON)
            .apply()
    }

    fun savePreviewSession(context: Context, session: PreviewLiveSession) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE_ID, LiveNotificationManager.PREVIEW_CLASS_ID)
            .putBoolean(KEY_PREVIEW_ONLY, true)
            .putString(KEY_PREVIEW_SESSION_JSON, json.encodeToString(session))
            .apply()
    }

    fun getActivePreviewSession(
        context: Context,
        nowMs: Long = System.currentTimeMillis()
    ): PreviewLiveSession? {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PREVIEW_SESSION_JSON, null) ?: return null
        val parsed = runCatching { json.decodeFromString<PreviewLiveSession>(raw) }.getOrNull()
        if (parsed == null || !parsed.isActiveAt(nowMs)) {
            clearPreviewSession(context)
            return null
        }
        return parsed
    }

    fun clearPreviewSession(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PREVIEW_SESSION_JSON)
            .apply()
    }

    fun isPreviewOnlyActive(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return !prefs.getString(KEY_ACTIVE_ID, null).isNullOrBlank() &&
            prefs.getBoolean(KEY_PREVIEW_ONLY, false)
    }

    fun hasActiveRealNotification(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return !prefs.getString(KEY_ACTIVE_ID, null).isNullOrBlank() &&
            !prefs.getBoolean(KEY_PREVIEW_ONLY, false)
    }

    fun setPreferred(context: Context, eventId: String?) {
        val ed = context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
        if (eventId.isNullOrBlank()) ed.remove(KEY_PREFERRED_ID) else ed.putString(KEY_PREFERRED_ID, eventId)
        ed.apply()
    }

    fun getPreferred(context: Context): String? =
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PREFERRED_ID, null)

    fun clearPreferred(context: Context) = setPreferred(context, null)

    fun markDismissed(context: Context, eventId: String?, untilMs: Long?) {
        if (eventId.isNullOrBlank()) return
        val now = System.currentTimeMillis()
        val effectiveUntil = untilMs?.takeIf { it > now } ?: (now + DEFAULT_SILENCE_MS)
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DISMISSED_ID, eventId)
            .putLong(KEY_DISMISSED_UNTIL, effectiveUntil)
            .apply()
    }

    fun getDismissedEventId(context: Context, nowMs: Long = System.currentTimeMillis()): String? {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val savedId = prefs.getString(KEY_DISMISSED_ID, null) ?: return null
        val until = prefs.getLong(KEY_DISMISSED_UNTIL, 0L)
        if (nowMs >= until) {
            clearDismissed(context)
            return null
        }
        return savedId
    }

    fun isDismissed(context: Context, eventId: String, nowMs: Long = System.currentTimeMillis()): Boolean =
        getDismissedEventId(context, nowMs) == eventId

    fun clearDismissed(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_DISMISSED_ID)
            .remove(KEY_DISMISSED_UNTIL)
            .apply()
    }
}

class LiveNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = LiveNotificationManager(context)
        when (intent.action) {
            ACTION_DISMISS -> {
                val eventId = intent.getStringExtra(EXTRA_DISMISS_EVENT_ID)
                val untilMs = intent.getLongExtra(EXTRA_DISMISS_UNTIL_MS, -1L).takeIf { it > 0L }
                if (eventId == LiveNotificationManager.PREVIEW_CLASS_ID) {
                    LiveNotificationStateStore.clearPreviewSession(context)
                } else {
                    LiveNotificationStateStore.markDismissed(context, eventId, untilMs)
                }
                manager.cancelAll()
                ReminderScheduler.cancelLiveRefresh(context)
                val app = context.applicationContext as? WustCampusApp
                if (app != null) {
                    val pending = goAsync()
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                        try {
                            ReminderScheduler.rescheduleAll(app, syncActiveLive = false)
                        } catch (_: Throwable) {
                            // Ignore background alarm refresh failure on dismiss
                        } finally {
                            pending.finish()
                        }
                    }
                }
            }
            ACTION_SWITCH_CONCURRENT -> {
                val nextPrimary = LiveEventPayload(
                    id = intent.getStringExtra(EXTRA_ALT_ID) ?: "switched_primary",
                    tag = intent.getStringExtra(EXTRA_ALT_TAG) ?: "实况通知",
                    title = intent.getStringExtra(EXTRA_ALT_TITLE) ?: return,
                    subtitle = intent.getStringExtra(EXTRA_ALT_SUB).orEmpty(),
                    badge = intent.getStringExtra(EXTRA_ALT_BADGE).orEmpty(),
                    progressPercent = intent.getIntExtra(EXTRA_ALT_PROGRESS, 50),
                    isUrgentTodo = intent.getBooleanExtra(EXTRA_ALT_URGENT, false),
                    targetTimeMillis = intent.getLongExtra(EXTRA_ALT_TARGET_MS, -1L).takeIf { it > 0L },
                    location = intent.getStringExtra(EXTRA_ALT_LOCATION).orEmpty()
                )
                val nextAlt = LiveEventPayload(
                    id = intent.getStringExtra(EXTRA_CUR_ID) ?: "switched_alt",
                    tag = intent.getStringExtra(EXTRA_CUR_TAG) ?: "实况通知",
                    title = intent.getStringExtra(EXTRA_CUR_TITLE) ?: return,
                    subtitle = intent.getStringExtra(EXTRA_CUR_SUB).orEmpty(),
                    badge = intent.getStringExtra(EXTRA_CUR_BADGE).orEmpty(),
                    progressPercent = intent.getIntExtra(EXTRA_CUR_PROGRESS, 30),
                    isUrgentTodo = intent.getBooleanExtra(EXTRA_CUR_URGENT, false),
                    targetTimeMillis = intent.getLongExtra(EXTRA_CUR_TARGET_MS, -1L).takeIf { it > 0L },
                    location = intent.getStringExtra(EXTRA_CUR_LOCATION).orEmpty()
                )
                LiveNotificationStateStore.setPreferred(context, nextPrimary.id)
                val forceFallback = intent.getBooleanExtra(EXTRA_FORCE_FALLBACK, false)
                val app = context.applicationContext as? WustCampusApp
                if (app == null) {
                    manager.showLiveNotification(
                        config = LiveNotifyConfig(),
                        primary = nextPrimary,
                        alternate = nextAlt,
                        forceFallback = forceFallback,
                        forceRepost = true
                    )
                    return
                }
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val settings = app.graph.settingsRepo.getSettings()
                        manager.showLiveNotification(
                            config = settings.liveNotify,
                            primary = nextPrimary,
                            alternate = nextAlt,
                            forceFallback = forceFallback,
                            appIcon = settings.appIcon,
                            themePrimaryArgb = LiveIslandIconRenderer.resolveThemePrimaryArgb(settings),
                            forceRepost = true
                        )
                        ReminderScheduler.rescheduleAll(app, syncActiveLive = false)
                    } catch (_: Throwable) {
                        manager.showLiveNotification(
                            config = LiveNotifyConfig(),
                            primary = nextPrimary,
                            alternate = nextAlt,
                            forceFallback = forceFallback,
                            appIcon = AppIconPreset.MOSS,
                            forceRepost = true
                        )
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_DISMISS = "app.xiaoke.schedule.ACTION_DISMISS_LIVE"
        const val ACTION_SWITCH_CONCURRENT = "app.xiaoke.schedule.ACTION_SWITCH_LIVE"
        const val EXTRA_DISMISS_EVENT_ID = "dismiss_event_id"
        const val EXTRA_DISMISS_UNTIL_MS = "dismiss_until_ms"
        const val EXTRA_ALT_ID = "alt_id"
        const val EXTRA_ALT_TITLE = "alt_title"
        const val EXTRA_ALT_SUB = "alt_sub"
        const val EXTRA_ALT_BADGE = "alt_badge"
        const val EXTRA_ALT_TAG = "alt_tag"
        const val EXTRA_ALT_PROGRESS = "alt_progress"
        const val EXTRA_ALT_URGENT = "alt_urgent"
        const val EXTRA_ALT_LOCATION = "alt_location"
        const val EXTRA_ALT_TARGET_MS = "alt_target_ms"
        const val EXTRA_CUR_ID = "cur_id"
        const val EXTRA_CUR_TITLE = "cur_title"
        const val EXTRA_CUR_SUB = "cur_sub"
        const val EXTRA_CUR_BADGE = "cur_badge"
        const val EXTRA_CUR_TAG = "cur_tag"
        const val EXTRA_CUR_PROGRESS = "cur_progress"
        const val EXTRA_CUR_URGENT = "cur_urgent"
        const val EXTRA_CUR_LOCATION = "cur_location"
        const val EXTRA_CUR_TARGET_MS = "cur_target_ms"
        const val EXTRA_FORCE_FALLBACK = "force_fallback"
    }
}
