package cn.wust.campus

import android.app.Application
import cn.wust.campus.data.SampleDataSeeder
import cn.wust.campus.data.db.AppDatabase
import cn.wust.campus.data.prefs.CredentialVault
import cn.wust.campus.data.prefs.SettingsRepository
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.data.update.AppUpdateClient
import cn.wust.campus.devtools.DevTools
import cn.wust.campus.notify.LiveNotificationManager
import cn.wust.campus.platforms.ChaoxingAdapter
import cn.wust.campus.platforms.LearningPlatformAdapter
import cn.wust.campus.platforms.PlatformSyncManager
import cn.wust.campus.platforms.XigeeAdapter
import cn.wust.campus.platforms.YuketangAdapter
import cn.wust.campus.platforms.ZhihuishuAdapter
import cn.wust.campus.portal.WustPortalClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppGraph(app: Application) {
    val db: AppDatabase = AppDatabase.build(app)
    val settingsRepo: SettingsRepository = SettingsRepository(app)
    val vault: CredentialVault = CredentialVault(app)
    val liveNotificationManager: LiveNotificationManager = LiveNotificationManager(app)

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .apply {
            DevTools.createOkHttpInterceptor()?.let { addInterceptor(it) }
        }
        .build()

    val appUpdateClient: AppUpdateClient = AppUpdateClient(httpClient)
    val wustPortalClient: WustPortalClient = WustPortalClient(httpClient)

    val platformAdapters: Map<String, LearningPlatformAdapter> = listOf(
        ChaoxingAdapter(httpClient),
        XigeeAdapter(httpClient),
        YuketangAdapter(httpClient),
        ZhihuishuAdapter(httpClient)
    ).associateBy { it.platformId }

    val platformSyncManager: PlatformSyncManager = PlatformSyncManager(
        db = db,
        vault = vault,
        settingsRepo = settingsRepo,
        adapters = platformAdapters
    )
}

class WustCampusApp : Application() {
    lateinit var graph: AppGraph
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        DevTools.init(this)
        graph = AppGraph(this)
        graph.liveNotificationManager.ensureChannels()
        appScope.launch {
            bootstrapDefaults()
        }
    }

    private suspend fun bootstrapDefaults() {
        val scheduleDao = graph.db.scheduleDao()
        val todoDao = graph.db.todoAndPlatformDao()
        todoDao.insertPlatformsIfMissing(SampleDataSeeder.defaultPlatforms())
        if (scheduleDao.getAllTables().isEmpty()) {
            scheduleDao.upsertTable(SampleDataSeeder.defaultTable())
        }
        if (scheduleDao.getPeriods().isEmpty()) {
            scheduleDao.replacePeriods(WustCampusPresets.periodsFor(WustCampusPresets.HUANGJIAHU))
        }
        // 启动自检：若 Android Keystore 密钥失效导致本地密文损坏，自动清理并将「已连接」修正为「已过期」。
        for (account in todoDao.getAllPlatforms()) {
            val readResult = graph.vault.readCookieResult(account.id)
            val reconciled = cn.wust.campus.data.prefs.VaultSessionReconciler.reconcileAccount(account, readResult)
            if (reconciled != null) {
                todoDao.upsertPlatform(reconciled)
            }
        }
        val settings = graph.settingsRepo.getSettings()
        cn.wust.campus.platforms.PlatformSyncWorker.schedule(
            this,
            settings.syncInterval,
            settings.wifiOnlySync,
            hasEnabledPlatforms = settings.enabledLearningPlatforms.isNotEmpty()
        )
        cn.wust.campus.notify.ReminderScheduler.rescheduleAll(this)
    }
}
