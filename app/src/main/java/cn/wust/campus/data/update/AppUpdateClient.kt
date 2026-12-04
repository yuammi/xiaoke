package cn.wust.campus.data.update

import cn.wust.campus.domain.AppUpdateCheckOutcome
import cn.wust.campus.domain.AppUpdateEndpointConfig
import cn.wust.campus.domain.AppUpdateEngine
import cn.wust.campus.domain.AppUpdateReleaseInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * 轻量级无 Cookie 更新检查客户端。
 * - 短超时（4s 连接 / 5s 读取 / 6s 总超时），绝不阻塞启动或主界面；
 * - 强制使用 `CookieJar.NO_COOKIES`，与教务及学习平台会话物理隔离。
 */
class AppUpdateClient(
    baseClient: OkHttpClient,
    private val allowLoopbackHttpForTest: Boolean = false
) {
    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .cookieJar(CookieJar.NO_COOKIES)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun checkForUpdate(
        config: AppUpdateEndpointConfig,
        currentVersionCode: Int,
        currentVersionName: String,
        channel: String,
        apiLevel: Int,
        telemetryEnabled: Boolean,
        localSeed: String?,
        ignoredVersionCode: Int,
        today: LocalDate = LocalDate.now()
    ): AppUpdateCheckOutcome = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!config.isConfigured) {
            return@withContext AppUpdateCheckOutcome.NotConfigured(config.releasesPageUrl)
        }

        val url = AppUpdateEngine.buildCheckUrl(
            endpointUrl = config.endpointUrl,
            versionCode = currentVersionCode,
            versionName = currentVersionName,
            channel = channel,
            apiLevel = apiLevel,
            telemetryEnabled = telemetryEnabled,
            localSeed = localSeed,
            today = today,
            allowLoopbackHttp = allowLoopbackHttpForTest
        ) ?: return@withContext AppUpdateCheckOutcome.Failed("更新服务地址不可用", now)

        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", "XiaoKe/$currentVersionName")
            .build()

        runCatching {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@runCatching AppUpdateCheckOutcome.Failed("更新服务暂时不可用（HTTP ${resp.code}）", now)
                }
                val body = resp.body?.string()?.trim().orEmpty()
                if (body.isEmpty()) {
                    return@runCatching AppUpdateCheckOutcome.Failed("更新服务返回为空", now)
                }
                val release = json.decodeFromString(AppUpdateReleaseInfo.serializer(), body)
                AppUpdateEngine.evaluateUpdate(
                    release = release,
                    currentVersionCode = currentVersionCode,
                    currentVersionName = currentVersionName,
                    ignoredVersionCode = ignoredVersionCode,
                    checkedAtEpochMs = now
                )
            }
        }.getOrElse {
            AppUpdateCheckOutcome.Failed("暂时无法连接更新服务，请稍后重试", now)
        }
    }
}
