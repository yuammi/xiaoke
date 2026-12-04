package cn.wust.campus.platforms

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cn.wust.campus.WustCampusApp
import cn.wust.campus.data.prefs.SyncInterval
import cn.wust.campus.devtools.DevLogLevel
import cn.wust.campus.devtools.DevTools
import cn.wust.campus.widget.WidgetRefresher
import java.util.concurrent.TimeUnit

/**
 * WorkManager 后台周期只读同步器：
 * 按用户设置的频率与 Wi-Fi 约束拉取已连接学业平台的最新待办，并刷新桌面小组件。
 */
class PlatformSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? WustCampusApp ?: return Result.success()
        return runCatching {
            val summary = app.graph.platformSyncManager.syncAllConnected()
            DevTools.log(
                DevLogLevel.INFO,
                TAG,
                "Background sync complete: synced=${summary.syncedPlatforms.size}, expired=${summary.expiredPlatforms.size}"
            )
            WidgetRefresher.refreshAll(applicationContext)
            cn.wust.campus.notify.ReminderScheduler.rescheduleAll(applicationContext)
            Result.success()
        }.getOrElse { err ->
            DevTools.log(DevLogLevel.WARN, TAG, "Background sync retry: ${err.message}", err)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "PlatformSyncWorker"
        private const val UNIQUE_WORK_NAME = "xiaoke_periodic_platform_sync"

        fun schedule(
            context: Context,
            interval: SyncInterval,
            wifiOnly: Boolean,
            hasEnabledPlatforms: Boolean = true
        ) {
            val wm = WorkManager.getInstance(context)
            if (!hasEnabledPlatforms || interval == SyncInterval.MANUAL || interval.hours <= 0L) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<PlatformSyncWorker>(interval.hours, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }
    }
}
