package cn.wust.campus.notify

import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import cn.wust.campus.WustCampusApp
import cn.wust.campus.data.prefs.LiveRefreshMode
import cn.wust.campus.devtools.DevLogLevel
import cn.wust.campus.devtools.DevTools
import cn.wust.campus.domain.LiveWindowEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 窗口级轻前台服务（有课/紧急待办/预览时运行，无课时 0 驻留）：
 * 1. 直接复用 `LiveNotificationManager.NOTIFICATION_ID` 认领同一条流体云/灵动岛通知，绝不产生第二条多余常驻通知；
 * 2. 防止 OPPO ColorOS（Hans）、小米 HyperOS（Millet）等系统在返回桌面后冻结缓存进程导致倒计时与进度停滞；
 * 3. 亮屏时监听系统 `ACTION_TIME_TICK` 并配对齐整点的 `Handler` 精确刷新；灭屏（`ACTION_SCREEN_OFF`）立即暂停内存定时器（0 唤醒），
 *    亮屏（`ACTION_SCREEN_ON` / `ACTION_USER_PRESENT`）瞬间补刷到当前分钟；
 * 4. 课程结束、待办完成或用户点击「收起」时立即 `stopForeground + stopSelf` 彻底退出。
 */
class LiveWindowForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var receiverRegistered = false

    @Volatile
    private var currentRefreshMode: LiveRefreshMode = LiveRefreshMode.REALTIME

    @Volatile
    private var currentNextBoundaryMs: Long? = null

    private val interactiveTickRunnable = Runnable {
        triggerWindowRefresh(reason = "handler_tick", normalizeMinuteJitter = true)
    }

    private val systemEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_TIME_TICK -> {
                    triggerWindowRefresh(reason = "time_tick", normalizeMinuteJitter = true)
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    triggerWindowRefresh(reason = "screen_on", normalizeMinuteJitter = false)
                }
                Intent.ACTION_SCREEN_OFF -> {
                    mainHandler.removeCallbacks(interactiveTickRunnable)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        registerSystemReceiverIfNeeded()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        activeInstance = this
        val initialNotif = LiveNotificationManager.lastPostedNotification
            ?: LiveNotificationManager(this).buildBootstrapNotification()
        val promotedOk = enterForegroundSafely(initialNotif)
        if (!promotedOk) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_STOP) {
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        intent?.getStringExtra(EXTRA_REFRESH_MODE)?.let { rawMode ->
            runCatching { LiveRefreshMode.valueOf(rawMode) }.getOrNull()?.let { currentRefreshMode = it }
        }
        if (intent?.hasExtra(EXTRA_NEXT_BOUNDARY_MS) == true) {
            currentNextBoundaryMs = intent.getLongExtra(EXTRA_NEXT_BOUNDARY_MS, -1L).takeIf { it > 0L }
        }

        registerSystemReceiverIfNeeded()
        scheduleNextInteractiveTick()
        if (intent?.getBooleanExtra(EXTRA_SKIP_IMMEDIATE_RECONCILE, false) != true) {
            triggerWindowRefresh(reason = "start_command", normalizeMinuteJitter = false)
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val app = applicationContext as? WustCampusApp ?: return
        serviceScope.launch {
            runCatching {
                ReminderScheduler.rescheduleAll(app, syncActiveLive = true, cancelIfIdle = false)
            }
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(interactiveTickRunnable)
        unregisterSystemReceiverIfNeeded()
        if (activeInstance === this) {
            activeInstance = null
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun enterForegroundSafely(notification: Notification): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    LiveNotificationManager.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(LiveNotificationManager.NOTIFICATION_ID, notification)
            }
            true
        }.onFailure { err ->
            DevTools.log(DevLogLevel.WARN, TAG, "startForeground rejected: ${err.message}")
        }.getOrDefault(false)
    }

    private fun triggerWindowRefresh(reason: String, normalizeMinuteJitter: Boolean) {
        val app = applicationContext as? WustCampusApp ?: run {
            stopForegroundAndSelf()
            return
        }
        serviceScope.launch {
            refreshMutex.withLock {
                runCatching {
                    val rawNow = System.currentTimeMillis()
                    val effectiveNow = if (normalizeMinuteJitter) {
                        LiveWindowEngine.normalizeTickNowMs(rawNow)
                    } else {
                        rawNow
                    }
                    ReminderScheduler.rescheduleAll(
                        context = app,
                        syncActiveLive = true,
                        cancelIfIdle = false,
                        overrideNowMs = effectiveNow
                    )
                }.onFailure { err ->
                    DevTools.log(DevLogLevel.WARN, TAG, "Refresh ($reason) failed: ${err.message}")
                }
            }
        }
    }

    internal fun updateScheduleParams(refreshMode: LiveRefreshMode, nextBoundaryMs: Long?) {
        currentRefreshMode = refreshMode
        currentNextBoundaryMs = nextBoundaryMs
        mainHandler.post { scheduleNextInteractiveTick() }
    }

    private fun scheduleNextInteractiveTick() {
        mainHandler.removeCallbacks(interactiveTickRunnable)
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isInteractive = pm?.isInteractive ?: true
        val nowMs = System.currentTimeMillis()
        val delayMs = LiveWindowEngine.computeNextInteractiveTickDelayMs(
            nowMs = nowMs,
            isScreenInteractive = isInteractive,
            refreshMode = currentRefreshMode,
            nextBoundaryMs = currentNextBoundaryMs
        )
        if (delayMs != null) {
            mainHandler.postDelayed(interactiveTickRunnable, delayMs)
        }
    }

    internal fun stopForegroundAndSelf() {
        mainHandler.removeCallbacks(interactiveTickRunnable)
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
        if (activeInstance === this) {
            activeInstance = null
        }
    }

    private fun registerSystemReceiverIfNeeded() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                systemEventReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }.onFailure { err ->
            DevTools.log(DevLogLevel.WARN, TAG, "Failed to register tick receiver: ${err.message}")
        }
    }

    private fun unregisterSystemReceiverIfNeeded() {
        if (!receiverRegistered) return
        runCatching { unregisterReceiver(systemEventReceiver) }
        receiverRegistered = false
    }

    companion object {
        private const val TAG = "LiveWindowFGS"
        const val ACTION_START_OR_SYNC = "app.xiaoke.schedule.ACTION_LIVE_WINDOW_SYNC"
        const val ACTION_STOP = "app.xiaoke.schedule.ACTION_LIVE_WINDOW_STOP"
        private const val EXTRA_SKIP_IMMEDIATE_RECONCILE = "skip_immediate_reconcile"
        private const val EXTRA_REFRESH_MODE = "refresh_mode"
        private const val EXTRA_NEXT_BOUNDARY_MS = "next_boundary_ms"

        @Volatile
        private var activeInstance: LiveWindowForegroundService? = null

        val isRunning: Boolean
            get() = activeInstance != null

        fun syncActiveWindow(
            context: Context,
            refreshMode: LiveRefreshMode,
            nextBoundaryMs: Long?
        ) {
            val app = context.applicationContext ?: return
            val running = activeInstance
            if (running != null) {
                running.updateScheduleParams(refreshMode, nextBoundaryMs)
                return
            }
            val intent = Intent(app, LiveWindowForegroundService::class.java).apply {
                action = ACTION_START_OR_SYNC
                putExtra(EXTRA_SKIP_IMMEDIATE_RECONCILE, true)
                putExtra(EXTRA_REFRESH_MODE, refreshMode.name)
                putExtra(EXTRA_NEXT_BOUNDARY_MS, nextBoundaryMs ?: -1L)
            }
            runCatching {
                ContextCompat.startForegroundService(app, intent)
            }.onFailure { err ->
                // Android 12+ 极少数受限后台场景若不允许拉起 FGS，保留已通过 nm.notify 发送的通知与 AlarmManager 链路，绝不崩溃
                DevTools.log(DevLogLevel.INFO, TAG, "Deferred FGS start until foreground/exact-alarm exemption: ${err.message}")
            }
        }

        fun stop(context: Context) {
            val running = activeInstance
            if (running != null) {
                running.stopForegroundAndSelf()
                return
            }
            val app = context.applicationContext ?: return
            runCatching {
                app.stopService(Intent(app, LiveWindowForegroundService::class.java))
            }
        }
    }
}
