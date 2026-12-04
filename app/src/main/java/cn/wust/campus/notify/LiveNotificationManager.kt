package cn.wust.campus.notify

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import cn.wust.campus.MainActivity
import cn.wust.campus.R
import cn.wust.campus.data.prefs.AppIconPreset
import cn.wust.campus.data.prefs.LiveIslandAccent
import cn.wust.campus.data.prefs.LiveIslandChipMode
import cn.wust.campus.data.prefs.LiveIslandProgressStyle
import cn.wust.campus.data.prefs.LiveNotifyConfig
import cn.wust.campus.data.prefs.LiveNotifyPriority
import cn.wust.campus.devtools.DevLogLevel
import cn.wust.campus.devtools.DevTools
import cn.wust.campus.ui.theme.ThemeColorEngine

data class LiveEventPayload(
    val id: String,
    val tag: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val progressPercent: Int,
    val isUrgentTodo: Boolean,
    val targetTimeMillis: Long? = null,
    val location: String = ""
)

/**
 * 纯 Kotlin 灵动岛样式解析器（零 Android 依赖）：
 * 统一解析胶囊短文本（严格 <= 6 字符）、进度条主色及连续/分段节点配色，供通知构造器与设置页实时预览共用。
 */
object LiveIslandStyleResolver {
    private val TIME_REGEX = Regex("""\b(\d{1,2}:\d{2})\b""")
    private const val URGENT_DEFAULT_ARGB: Long = 0xFFD9653BL
    const val DEFAULT_CLASS_ARGB: Long = 0xFF4A7C59L

    fun formatChipText(mode: LiveIslandChipMode, payload: LiveEventPayload): String {
        val countdown = LiveNotificationManager.formatShortChipText(payload.badge, payload.title)
        val raw = when (mode) {
            LiveIslandChipMode.COUNTDOWN -> countdown
            LiveIslandChipMode.COURSE_NAME -> payload.title.replace(" ", "").trim().ifBlank { countdown }
            LiveIslandChipMode.LOCATION -> {
                if (payload.isUrgentTodo) {
                    countdown
                } else {
                    val locCandidate = payload.location.ifBlank {
                        payload.subtitle.substringBefore("·").trim()
                    }
                        .removePrefix("@")
                        .replace(" ", "")
                        .trim()
                    if (locCandidate.isBlank() || locCandidate == "教室未定") countdown else locCandidate
                }
            }
            LiveIslandChipMode.TIME_ONLY -> {
                TIME_REGEX.find(payload.subtitle)?.groupValues?.getOrNull(1)
                    ?: TIME_REGEX.find(payload.badge)?.groupValues?.getOrNull(1)
                    ?: countdown
            }
        }
        return raw.trim().ifBlank { "提醒" }.take(6)
    }

    /**
     * 展开通知卡片副标题（分钟级倒计时优先，不展示令人焦虑的秒级跳动）：
     * 例如「25 分钟后 · 教一 1104 · 08:20 上课」或「剩 30 分 · 教一 1104 · 10:00 下课」。
     */
    fun formatExpandedContentText(payload: LiveEventPayload): String {
        val badge = payload.badge.trim()
        val sub = payload.subtitle.trim()
        return when {
            badge.isBlank() -> sub
            sub.isBlank() -> badge
            sub.contains(badge) -> sub
            else -> "$badge · $sub"
        }
    }

    fun resolveAccentArgb(
        config: LiveNotifyConfig,
        isUrgentTodo: Boolean,
        themePrimaryArgb: Long = DEFAULT_CLASS_ARGB
    ): Long {
        if (config.accent == LiveIslandAccent.FOLLOW_THEME) {
            return if (isUrgentTodo) {
                URGENT_DEFAULT_ARGB
            } else {
                (themePrimaryArgb and 0x00FFFFFFL) or 0xFF000000L
            }
        }
        return config.accent.colorHex ?: DEFAULT_CLASS_ARGB
    }

    /**
     * 返回 (segments: List<Pair<length, argb>>, points: List<Pair<position, argb>>)，所有分段总长度恒为 100。
     */
    fun buildSegmentSpecs(
        progressStyle: LiveIslandProgressStyle,
        accentArgb: Long
    ): Pair<List<Pair<Int, Long>>, List<Pair<Int, Long>>> {
        val opaque = (accentArgb and 0x00FFFFFFL) or 0xFF000000L
        return when (progressStyle) {
            LiveIslandProgressStyle.SOLID -> listOf(100 to opaque) to emptyList()
            LiveIslandProgressStyle.SEGMENTED -> {
                val hsl = ThemeColorEngine.argbToHsl(opaque)
                val mid = ThemeColorEngine.hslToArgb(
                    hsl.h,
                    (hsl.s * 0.78f).coerceIn(0.08f, 0.85f),
                    (hsl.l + 0.10f).coerceIn(0.28f, 0.72f)
                )
                val tail = ThemeColorEngine.hslToArgb(
                    hsl.h,
                    (hsl.s * 0.56f).coerceIn(0.06f, 0.75f),
                    (hsl.l + 0.18f).coerceIn(0.36f, 0.80f)
                )
                listOf(35 to opaque, 35 to mid, 30 to tail) to listOf(35 to opaque, 70 to opaque)
            }
        }
    }
}

data class LivePermissionState(
    val notificationGranted: Boolean,
    val promotedNotificationGranted: Boolean,
    val isAndroid16OrAbove: Boolean,
    val exactAlarmGranted: Boolean,
    val batteryUnrestricted: Boolean
)

data class LivePostResult(
    val posted: Boolean,
    val usedAndroid16LiveUpdate: Boolean,
    val promotedPermissionGranted: Boolean,
    val hasPromotableCharacteristics: Boolean?
)

/**
 * 实况通知管理器：
 * 1. Android 16 (API 36+) 原生 Live Updates：使用框架 Notification.Builder + Notification.ProgressStyle
 *    + setShortCriticalText + android.requestPromotedOngoing，原生适配 Pixel 状态栏胶囊、OPPO ColorOS 16 流体云等；
 * 2. 提供 canPostPromotedNotifications() 权限校验与 hasPromotableCharacteristics() 自检日志；
 * 3. Android 15 及以下或开启回退/手表兼容时，自动降级为带进度条的通知栏常驻提醒；
 * 4. 支持课前提醒与紧急待办并发时的优先级选择及通知内一键切换。
 */
class LiveNotificationManager(private val context: Context) {

    fun ensureChannels() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val liveChannel = NotificationChannel(
            CHANNEL_LIVE,
            "实况通知（课前与紧急待办）",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "课前倒计时、上课进度与 6 小时内紧急待办"
            setShowBadge(true)
        }
        val fallbackChannel = NotificationChannel(
            CHANNEL_FALLBACK,
            "通知栏常驻提醒",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "系统未开放顶部胶囊时的常驻进度提醒"
            setShowBadge(false)
        }
        val deadlineChannel = NotificationChannel(
            CHANNEL_DEADLINE,
            "待办截止提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "待办截止前 24 小时与 3 小时提醒"
            setShowBadge(true)
        }
        nm.createNotificationChannel(liveChannel)
        nm.createNotificationChannel(fallbackChannel)
        nm.createNotificationChannel(deadlineChannel)
    }

    fun checkPermissions(): LivePermissionState {
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val isApi36 = Build.VERSION.SDK_INT >= 36
        val promotedOk = if (isApi36) {
            runCatching { nm.canPostPromotedNotifications() }.getOrDefault(false)
        } else {
            false
        }
        val alarmOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.canScheduleExactAlarms()
        } else true
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val batteryOk = pm.isIgnoringBatteryOptimizations(context.packageName)
        return LivePermissionState(
            notificationGranted = notifOk,
            promotedNotificationGranted = promotedOk,
            isAndroid16OrAbove = isApi36,
            exactAlarmGranted = alarmOk,
            batteryUnrestricted = batteryOk
        )
    }

    fun buildPromotedSettingsIntent(): Intent {
        if (Build.VERSION.SDK_INT >= 36) {
            for (action in listOf(
                ACTION_MANAGE_APP_PROMOTED_NOTIFICATIONS,
                Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS
            )) {
                val promoIntent = Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                if (promoIntent.resolveActivity(context.packageManager) != null) {
                    return promoIntent
                }
            }
        }
        return Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }

    fun selectPrimaryAndAlt(
        classEvent: LiveEventPayload?,
        urgentTodoEvent: LiveEventPayload?,
        priority: LiveNotifyPriority,
        flipped: Boolean = false
    ): Pair<LiveEventPayload?, LiveEventPayload?> {
        val defaultPair = cn.wust.campus.domain.LiveNotificationReconciler.resolvePrimaryAndAlt(
            classEvent = classEvent,
            urgentTodoEvent = urgentTodoEvent,
            priority = priority
        )
        return if (flipped) defaultPair.second to defaultPair.first else defaultPair
    }

    fun showLiveNotification(
        config: LiveNotifyConfig,
        primary: LiveEventPayload,
        alternate: LiveEventPayload? = null,
        forceFallback: Boolean = false,
        appIcon: AppIconPreset = AppIconPreset.MOSS,
        themePrimaryArgb: Long = LiveIslandStyleResolver.DEFAULT_CLASS_ARGB,
        forceRepost: Boolean = false
    ): LivePostResult {
        ensureChannels()
        val perms = checkPermissions()
        if (!perms.notificationGranted) {
            DevTools.log(DevLogLevel.WARN, TAG, "POST_NOTIFICATIONS not granted; cannot display notification")
            return LivePostResult(
                posted = false,
                usedAndroid16LiveUpdate = false,
                promotedPermissionGranted = perms.promotedNotificationGranted,
                hasPromotableCharacteristics = null
            )
        }

        val useFallback = forceFallback || config.wearableCompat || !config.enabled
        if (useFallback && !config.fallbackOngoing && !forceFallback) {
            cancelAll()
            return LivePostResult(
                posted = false,
                usedAndroid16LiveUpdate = false,
                promotedPermissionGranted = perms.promotedNotificationGranted,
                hasPromotableCharacteristics = null
            )
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val accentArgb = LiveIslandStyleResolver.resolveAccentArgb(config, primary.isUrgentTodo, themePrimaryArgb)
        val nextSignature = cn.wust.campus.domain.LiveWindowEngine.buildSignature(
            config = config,
            primary = primary,
            alternate = alternate,
            accentArgb = accentArgb,
            useFallback = useFallback
        )
        val isActiveInShade = runCatching {
            nm.activeNotifications.any { it.id == NOTIFICATION_ID }
        }.getOrDefault(true)
        val effectivePrevSig = if (isActiveInShade) lastPostedSignature else null
        val isPreviewOnly = primary.id == PREVIEW_CLASS_ID && alternate == null

        if (!cn.wust.campus.domain.LiveWindowEngine.shouldPostNotification(effectivePrevSig, nextSignature, forceRepost)) {
            LiveNotificationStateStore.markPosted(context, primary.id, isPreviewOnly)
            return LivePostResult(
                posted = true,
                usedAndroid16LiveUpdate = !useFallback && Build.VERSION.SDK_INT >= 36,
                promotedPermissionGranted = perms.promotedNotificationGranted,
                hasPromotableCharacteristics = lastPromotableResult
            )
        }

        val openPi = buildOpenPendingIntent()
        val switchPi = alternate?.let { buildSwitchPendingIntent(primary, it, useFallback) }
        val dismissPi = buildDismissPendingIntent(primary.id, primary.targetTimeMillis)

        if (!useFallback && Build.VERSION.SDK_INT >= 36) {
            val notification = buildAndroid16LiveNotification(
                config = config,
                primary = primary,
                alternate = alternate,
                appIcon = appIcon,
                themePrimaryArgb = themePrimaryArgb,
                openPi = openPi,
                switchPi = switchPi,
                dismissPi = dismissPi
            )
            val promotable = runCatching { notification.hasPromotableCharacteristics() }.getOrNull()
            lastPostedNotification = notification
            lastPostedSignature = nextSignature
            lastPromotableResult = promotable
            nm.notify(NOTIFICATION_ID, notification)
            LiveNotificationStateStore.markPosted(context, primary.id, isPreviewOnly)
            DevTools.log(
                DevLogLevel.INFO,
                TAG,
                "Posted Android 16 Live Update (oem=${config.oemProfile.name}, icon=${config.capsuleIcon.id}, large=${config.largeIconMode.name}, chipMode=${config.chipMode.name}, refresh=${config.refreshMode.name}, canPostPromoted=${perms.promotedNotificationGranted}, promotable=$promotable, chip=${LiveIslandStyleResolver.formatChipText(config.chipMode, primary)}, title=${primary.title})"
            )
            return LivePostResult(
                posted = true,
                usedAndroid16LiveUpdate = true,
                promotedPermissionGranted = perms.promotedNotificationGranted,
                hasPromotableCharacteristics = promotable
            )
        }

        val notification = buildCompatOngoingNotification(
            config = config,
            primary = primary,
            alternate = alternate,
            appIcon = appIcon,
            themePrimaryArgb = themePrimaryArgb,
            useFallback = useFallback,
            openPi = openPi,
            switchPi = switchPi,
            dismissPi = dismissPi
        )
        lastPostedNotification = notification
        lastPostedSignature = nextSignature
        lastPromotableResult = null
        nm.notify(NOTIFICATION_ID, notification)
        LiveNotificationStateStore.markPosted(context, primary.id, isPreviewOnly)
        DevTools.log(
            DevLogLevel.INFO,
            TAG,
            "Posted compat ongoing notification (api=${Build.VERSION.SDK_INT}, fallback=$useFallback, oem=${config.oemProfile.name}, title=${primary.title})"
        )
        return LivePostResult(
            posted = true,
            usedAndroid16LiveUpdate = false,
            promotedPermissionGranted = perms.promotedNotificationGranted,
            hasPromotableCharacteristics = null
        )
    }

    internal fun buildBootstrapNotification(): Notification {
        ensureChannels()
        return NotificationCompat.Builder(context, CHANNEL_LIVE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText("正在同步课程进度")
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    @RequiresApi(36)
    private fun buildAndroid16LiveNotification(
        config: LiveNotifyConfig,
        primary: LiveEventPayload,
        alternate: LiveEventPayload?,
        appIcon: AppIconPreset,
        themePrimaryArgb: Long,
        openPi: PendingIntent,
        switchPi: PendingIntent?,
        dismissPi: PendingIntent
    ): Notification {
        val chipText = LiveIslandStyleResolver.formatChipText(config.chipMode, primary)
        val progressValue = primary.progressPercent.coerceIn(0, 100)
        val accentArgb = LiveIslandStyleResolver.resolveAccentArgb(config, primary.isUrgentTodo, themePrimaryArgb)
        val (segments, points) = LiveIslandStyleResolver.buildSegmentSpecs(config.progressStyle, accentArgb)

        val progressStyle = Notification.ProgressStyle()
            .setStyledByProgress(true)
            .setProgress(progressValue)
        for ((len, colorArgb) in segments) {
            progressStyle.addProgressSegment(
                Notification.ProgressStyle.Segment(len).setColor(colorArgb.toInt())
            )
        }
        for ((pos, colorArgb) in points) {
            progressStyle.addProgressPoint(
                Notification.ProgressStyle.Point(pos).setColor(colorArgb.toInt())
            )
        }
        LiveIslandIconRenderer.buildTrackerIcon(context, config, accentArgb)?.let { tracker ->
            progressStyle.setProgressTrackerIcon(tracker)
        }

        val expandedText = LiveIslandStyleResolver.formatExpandedContentText(primary)
        val builder = Notification.Builder(context, CHANNEL_LIVE)
            .setSmallIcon(LiveIslandIconRenderer.smallIconRes(config.capsuleIcon))
            .setColor(accentArgb.toInt())
            .setContentTitle(primary.title)
            .setContentText(expandedText)
            .setSubText(primary.tag)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openPi)
            .setShortCriticalText(chipText)
            .setProgress(100, progressValue, false)
            .setStyle(progressStyle)
            .addExtras(
                Bundle().apply {
                    putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
                }
            )

        LiveIslandIconRenderer.buildLargeIconBitmap(context, config, appIcon, accentArgb)?.let { bmp ->
            builder.setLargeIcon(Icon.createWithBitmap(bmp))
        }

        if (alternate != null && switchPi != null) {
            builder.addAction(
                Notification.Action.Builder(null, "切至：${alternate.title.take(8)}", switchPi).build()
            )
        }
        builder.addAction(
            Notification.Action.Builder(null, "收起", dismissPi).build()
        )
        return builder.build()
    }

    private fun buildCompatOngoingNotification(
        config: LiveNotifyConfig,
        primary: LiveEventPayload,
        alternate: LiveEventPayload?,
        appIcon: AppIconPreset,
        themePrimaryArgb: Long,
        useFallback: Boolean,
        openPi: PendingIntent,
        switchPi: PendingIntent?,
        dismissPi: PendingIntent
    ): Notification {
        val channelId = if (useFallback) CHANNEL_FALLBACK else CHANNEL_LIVE
        val progressValue = primary.progressPercent.coerceIn(0, 100)
        val accentArgb = LiveIslandStyleResolver.resolveAccentArgb(config, primary.isUrgentTodo, themePrimaryArgb)
        val expandedText = LiveIslandStyleResolver.formatExpandedContentText(primary)
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(LiveIslandIconRenderer.smallIconRes(config.capsuleIcon))
            .setColor(accentArgb.toInt())
            .setContentTitle(primary.title)
            .setContentText(expandedText)
            .setSubText(if (useFallback) "通知栏提醒" else primary.tag)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openPi)
            .setPriority(if (useFallback) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .setProgress(100, progressValue, false)

        LiveIslandIconRenderer.buildLargeIconBitmap(context, config, appIcon, accentArgb)?.let { bmp ->
            builder.setLargeIcon(bmp)
        }

        if (alternate != null && switchPi != null) {
            builder.addAction(0, "切至：${alternate.title.take(8)}", switchPi)
        }
        builder.addAction(0, "收起", dismissPi)
        return builder.build()
    }

    private fun buildOpenPendingIntent(): PendingIntent {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildSwitchPendingIntent(
        primary: LiveEventPayload,
        alternate: LiveEventPayload,
        useFallback: Boolean
    ): PendingIntent {
        val switchIntent = Intent(context, LiveNotificationReceiver::class.java).apply {
            action = LiveNotificationReceiver.ACTION_SWITCH_CONCURRENT
            putExtra(LiveNotificationReceiver.EXTRA_ALT_ID, alternate.id)
            putExtra(LiveNotificationReceiver.EXTRA_ALT_TITLE, alternate.title)
            putExtra(LiveNotificationReceiver.EXTRA_ALT_SUB, alternate.subtitle)
            putExtra(LiveNotificationReceiver.EXTRA_ALT_BADGE, alternate.badge)
            putExtra(LiveNotificationReceiver.EXTRA_ALT_TAG, alternate.tag)
            putExtra(LiveNotificationReceiver.EXTRA_ALT_PROGRESS, alternate.progressPercent)
            putExtra(LiveNotificationReceiver.EXTRA_ALT_URGENT, alternate.isUrgentTodo)
            putExtra(LiveNotificationReceiver.EXTRA_ALT_LOCATION, alternate.location)
            putExtra(LiveNotificationReceiver.EXTRA_ALT_TARGET_MS, alternate.targetTimeMillis ?: -1L)
            putExtra(LiveNotificationReceiver.EXTRA_CUR_ID, primary.id)
            putExtra(LiveNotificationReceiver.EXTRA_CUR_TITLE, primary.title)
            putExtra(LiveNotificationReceiver.EXTRA_CUR_SUB, primary.subtitle)
            putExtra(LiveNotificationReceiver.EXTRA_CUR_BADGE, primary.badge)
            putExtra(LiveNotificationReceiver.EXTRA_CUR_TAG, primary.tag)
            putExtra(LiveNotificationReceiver.EXTRA_CUR_PROGRESS, primary.progressPercent)
            putExtra(LiveNotificationReceiver.EXTRA_CUR_URGENT, primary.isUrgentTodo)
            putExtra(LiveNotificationReceiver.EXTRA_CUR_LOCATION, primary.location)
            putExtra(LiveNotificationReceiver.EXTRA_CUR_TARGET_MS, primary.targetTimeMillis ?: -1L)
            putExtra(LiveNotificationReceiver.EXTRA_FORCE_FALLBACK, useFallback)
        }
        return PendingIntent.getBroadcast(
            context,
            101,
            switchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildDismissPendingIntent(eventId: String, targetTimeMillis: Long?): PendingIntent {
        val dismissIntent = Intent(context, LiveNotificationReceiver::class.java).apply {
            action = LiveNotificationReceiver.ACTION_DISMISS
            putExtra(LiveNotificationReceiver.EXTRA_DISMISS_EVENT_ID, eventId)
            putExtra(LiveNotificationReceiver.EXTRA_DISMISS_UNTIL_MS, targetTimeMillis ?: -1L)
        }
        return PendingIntent.getBroadcast(
            context,
            102,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showDeadlineNotification(
        taskId: String,
        title: String,
        courseName: String,
        sourceLabel: String,
        leadHours: Int,
        dueExact: String
    ): Boolean {
        ensureChannels()
        if (!checkPermissions().notificationGranted) {
            DevTools.log(DevLogLevel.WARN, TAG, "POST_NOTIFICATIONS not granted; skipping deadline notification")
            return false
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openPi = buildOpenPendingIntent()
        val body = listOf(courseName, sourceLabel, dueExact)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        val notification = NotificationCompat.Builder(context, CHANNEL_DEADLINE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("距截止还有 $leadHours 小时 · $title")
            .setContentText(body.ifBlank { title })
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addExtras(
                Bundle().apply {
                    putString(EXTRA_DEADLINE_TASK_ID, taskId)
                }
            )
            .build()
        val notifId = DEADLINE_NOTIFICATION_BASE_ID + (taskId.hashCode() and 0x0FFF)
        nm.notify(notifId, notification)
        DevTools.log(DevLogLevel.INFO, TAG, "Posted ${leadHours}h deadline notification for '$title'")
        return true
    }

    fun cancelDeadlineNotification(taskId: String) {
        if (taskId.isBlank()) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notifId = DEADLINE_NOTIFICATION_BASE_ID + (taskId.hashCode() and 0x0FFF)
        nm.cancel(notifId)
    }

    /**
     * 对账通知栏中已发出的 24h/3h 截止提醒：
     * 凡对应待办已在 App 内标完成、平台同步为已提交、被忽略或已过期，立即同步撤销其提醒通知。
     */
    fun reconcileDeadlineNotifications(activePendingTaskIds: Set<String>) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val active = runCatching { nm.activeNotifications }.getOrNull() ?: return
        for (sbn in active) {
            val taggedTaskId = sbn.notification?.extras?.getString(EXTRA_DEADLINE_TASK_ID)
            if (taggedTaskId != null && taggedTaskId !in activePendingTaskIds) {
                nm.cancel(sbn.id)
            }
        }
    }

    fun cancelAll() {
        lastPostedSignature = null
        lastPostedNotification = null
        lastPromotableResult = null
        LiveWindowForegroundService.stop(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID)
        LiveNotificationStateStore.clearPosted(context)
    }

    companion object {
        private const val TAG = "LiveNotification"
        const val PREVIEW_CLASS_ID = "class_preview"
        const val CHANNEL_LIVE = "xiaoke_live_notifications"
        const val CHANNEL_FALLBACK = "xiaoke_ongoing_fallback"
        const val CHANNEL_DEADLINE = "xiaoke_deadline_reminders"
        const val NOTIFICATION_ID = 20261
        private const val DEADLINE_NOTIFICATION_BASE_ID = 21000
        private const val EXTRA_DEADLINE_TASK_ID = "xiaoke_deadline_task_id"
        private const val ACTION_MANAGE_APP_PROMOTED_NOTIFICATIONS =
            "android.settings.MANAGE_APP_PROMOTED_NOTIFICATIONS"

        @Volatile
        internal var lastPostedNotification: Notification? = null

        @Volatile
        internal var lastPostedSignature: cn.wust.campus.domain.LiveNotificationSignature? = null

        @Volatile
        internal var lastPromotableResult: Boolean? = null

        /**
         * Android 16 (API 36) 标准 Promoted Ongoing 请求键；
         * 等同于 API 36.1 的 Notification.EXTRA_REQUEST_PROMOTED_ONGOING。
         */
        const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"

        /**
         * 格式化为 Android 16 状态栏胶囊（Status Chip）短文本（建议 < 7 字符，确保完整展示不被折叠成纯图标）。
         */
        fun formatShortChipText(badge: String, fallbackTitle: String): String {
            val compact = badge
                .replace(" ", "")
                .replace("分钟后", "分后")
                .replace("分钟", "分")
                .trim()
            val candidate = compact.ifBlank { fallbackTitle.replace(" ", "").trim() }.ifBlank { "提醒" }
            return candidate.take(6)
        }
    }
}
