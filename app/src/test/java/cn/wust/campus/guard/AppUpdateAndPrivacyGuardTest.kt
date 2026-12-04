package cn.wust.campus.guard

import cn.wust.campus.data.backup.BackupSerializer
import cn.wust.campus.data.db.CourseTableEntity
import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.data.update.AppUpdateClient
import cn.wust.campus.domain.AppUpdateCheckOutcome
import cn.wust.campus.domain.AppUpdateConfig
import cn.wust.campus.domain.AppUpdateEndpointConfig
import cn.wust.campus.domain.AppUpdateEngine
import cn.wust.campus.domain.AppUpdateReleaseInfo
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class AppUpdateAndPrivacyGuardTest {

    private val lenientJson = Json { ignoreUnknownKeys = true }

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: break
        }
        return dir
    }

    @Test
    fun defaultSettings_enableAutoCheckAndUserExperienceProgram_andUpgradeLegacyJsonSafely() {
        val defaults = AppSettings()
        assertTrue("自动检查更新应默认开启", defaults.autoCheckUpdate)
        assertTrue("用户体验改进计划按产品约定默认开启且可随时关闭", defaults.userExperienceProgram)
        assertEquals(0, defaults.ignoredUpdateVersionCode)

        val legacyJson = """{"showWeekend": true, "notify24h": false}"""
        val decoded = lenientJson.decodeFromString(AppSettings.serializer(), legacyJson)
        assertTrue("旧配置升级后保留用户原有开关", decoded.showWeekend)
        assertFalse("旧配置升级后保留用户关闭的提醒开关", decoded.notify24h)
        assertTrue("旧配置缺少新字段时安全使用默认开启态", decoded.autoCheckUpdate)
        assertTrue("旧配置缺少用户体验计划字段时安全使用默认开启态", decoded.userExperienceProgram)
    }

    @Test
    fun rotatingAnonymousHashes_deduplicateWithinPeriod_andPreventCrossPeriodTracking() {
        val seedA = "550e8400-e29b-41d4-a716-446655440000"
        val seedB = "6ba7b810-9dad-11d1-80b4-00c04fd430c8"
        val d1 = LocalDate.of(2026, 11, 26)
        val d2 = LocalDate.of(2026, 11, 27)
        val nextMonth = LocalDate.of(2026, 12, 1)

        val t1a = AppUpdateEngine.computeRotatingTokens(seedA, d1)
        val t1aAgain = AppUpdateEngine.computeRotatingTokens(seedA, d1)
        val t2a = AppUpdateEngine.computeRotatingTokens(seedA, d2)
        val tNextMonth = AppUpdateEngine.computeRotatingTokens(seedA, nextMonth)
        val t1b = AppUpdateEngine.computeRotatingTokens(seedB, d1)

        assertEquals("同一设备同一天日活哈希应稳定，支持校园网同 IP 精准去重", t1a.dailyHash, t1aAgain.dailyHash)
        assertEquals("同一设备同月月活哈希应稳定", t1a.monthlyHash, t2a.monthlyHash)
        assertNotEquals("跨天日活哈希必须轮换，防止跨天追踪", t1a.dailyHash, t2a.dailyHash)
        assertNotEquals("跨月月活哈希必须轮换，防止跨月追踪", t1a.monthlyHash, tNextMonth.monthlyHash)
        assertNotEquals("不同设备同一天哈希应不同", t1a.dailyHash, t1b.dailyHash)
        assertEquals(16, t1a.dailyHash.length)
        assertEquals(16, t1a.monthlyHash.length)
        assertFalse("日活哈希绝不可包含原始种子", t1a.dailyHash.contains("550e8400"))
        assertFalse("月活哈希绝不可包含原始种子", t1a.monthlyHash.contains("550e8400"))
    }

    @Test
    fun buildCheckUrl_omitsAllTelemetryParamsWhenUserOptedOut_andEnforcesHttps() {
        val endpoint = "https://api.example.org/v1/update"
        val optedInUrl = AppUpdateEngine.buildCheckUrl(
            endpointUrl = endpoint,
            versionCode = 25,
            versionName = "0.7.2",
            channel = "release",
            apiLevel = 36,
            telemetryEnabled = true,
            localSeed = "seed-1234",
            today = LocalDate.of(2026, 11, 26)
        )
        assertTrue(optedInUrl != null && optedInUrl.startsWith("https://api.example.org/v1/update?"))
        assertTrue(optedInUrl!!.contains("vc=25"))
        assertTrue(optedInUrl.contains("vn=0.7.2"))
        assertTrue(optedInUrl.contains("ch=release"))
        assertTrue(optedInUrl.contains("api=36"))
        assertTrue(optedInUrl.contains("dt="))
        assertTrue(optedInUrl.contains("mt="))
        assertFalse("URL 绝不可携带原始种子", optedInUrl.contains("seed-1234"))

        val optedOutUrl = AppUpdateEngine.buildCheckUrl(
            endpointUrl = endpoint,
            versionCode = 25,
            versionName = "0.7.2",
            channel = "release",
            apiLevel = 36,
            telemetryEnabled = false,
            localSeed = "seed-1234",
            today = LocalDate.of(2026, 11, 26)
        )!!
        assertTrue(optedOutUrl.contains("vc=25"))
        assertTrue(optedOutUrl.contains("vn=0.7.2"))
        assertFalse("关闭用户体验计划后严禁携带 dt", optedOutUrl.contains("dt="))
        assertFalse("关闭用户体验计划后严禁携带 mt", optedOutUrl.contains("mt="))
        assertFalse("关闭用户体验计划后严禁携带 api", optedOutUrl.contains("api="))

        // 生产地址拒绝明文 HTTP
        val insecure = AppUpdateEngine.buildCheckUrl(
            endpointUrl = "http://api.example.org/v1/update",
            versionCode = 25,
            versionName = "0.7.2",
            channel = "release",
            apiLevel = 36,
            telemetryEnabled = false,
            localSeed = null
        )
        assertEquals(null, insecure)
    }

    @Test
    fun evaluateUpdate_andAutoCheckThrottle_behavePredictably() {
        val releasesPage = "https://github.com/yuammi/xiaoke/releases"
        val newer = AppUpdateReleaseInfo(
            latestVersionCode = 26,
            latestVersionName = "0.8.0",
            changelog = "新增检查更新",
            downloadUrl = "https://dl.example.org/xiaoke-v0.8.0.apk",
            mirrorUrl = "https://github.com/yuammi/xiaoke/releases/tag/v0.8.0"
        )
        val avail = AppUpdateEngine.evaluateUpdate(
            release = newer,
            currentVersionCode = 25,
            currentVersionName = "0.7.2",
            ignoredVersionCode = 0,
            checkedAtEpochMs = 1000L
        )
        assertTrue(avail is AppUpdateCheckOutcome.UpdateAvailable)
        assertFalse((avail as AppUpdateCheckOutcome.UpdateAvailable).isIgnored)

        val ignored = AppUpdateEngine.evaluateUpdate(
            release = newer,
            currentVersionCode = 25,
            currentVersionName = "0.7.2",
            ignoredVersionCode = 26,
            checkedAtEpochMs = 1000L
        )
        assertTrue((ignored as AppUpdateCheckOutcome.UpdateAvailable).isIgnored)

        val same = AppUpdateEngine.evaluateUpdate(
            release = newer.copy(latestVersionCode = 25, latestVersionName = "0.7.2"),
            currentVersionCode = 25,
            currentVersionName = "0.7.2",
            ignoredVersionCode = 0,
            checkedAtEpochMs = 1000L
        )
        assertTrue(same is AppUpdateCheckOutcome.UpToDate)

        // 不允许 http 明文下载链接
        val httpDownload = AppUpdateEngine.evaluateUpdate(
            release = newer.copy(downloadUrl = "http://evil.example/app.apk", mirrorUrl = ""),
            currentVersionCode = 25,
            currentVersionName = "0.7.2",
            ignoredVersionCode = 0,
            checkedAtEpochMs = 1000L
        )
        assertTrue("缺少安全 HTTPS 下载链接时不应视为可更新", httpDownload is AppUpdateCheckOutcome.Failed)

        val unconfigured = AppUpdateEndpointConfig(endpointUrl = "", releasesPageUrl = releasesPage)
        assertFalse("未配置域名时不触发自动检查", AppUpdateEngine.shouldAutoCheck(true, unconfigured, 0L, 1_000_000L))

        val configured = AppUpdateEndpointConfig(endpointUrl = "https://api.example.org/v1/update", releasesPageUrl = releasesPage)
        assertTrue("首次启动应允许自动检查", AppUpdateEngine.shouldAutoCheck(true, configured, 0L, 1_000_000L))
        assertFalse("24 小时内不重复自动检查", AppUpdateEngine.shouldAutoCheck(true, configured, 1_000_000L, 1_000_000L + 3_600_000L))
        assertTrue("超过 24 小时后允许再次自动检查", AppUpdateEngine.shouldAutoCheck(true, configured, 1_000_000L, 1_000_000L + 86_400_001L))
        assertFalse("用户关闭自动检查时永不自动联网", AppUpdateEngine.shouldAutoCheck(false, configured, 0L, 90_000_000L))
    }

    @Test
    fun updateClient_fetchesFromMockServerWithoutCookies_andRespectsOptOut() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        {
                          "latestVersionCode": 26,
                          "latestVersionName": "0.8.0",
                          "publishedAt": "2026-11-28",
                          "changelog": "1. 优化体验\n2. 修复问题",
                          "downloadUrl": "https://dl.example.org/xiaoke-v0.8.0-release-signed.apk",
                          "mirrorUrl": "https://github.com/yuammi/xiaoke/releases/tag/v0.8.0"
                        }
                        """.trimIndent()
                    )
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "application/json")
                    .setBody("""{"latestVersionCode": 25, "latestVersionName": "0.7.2"}""")
            )

            val client = AppUpdateClient(OkHttpClient(), allowLoopbackHttpForTest = true)
            val endpoint = server.url("/v1/update").toString()

            val res1 = client.checkForUpdate(
                config = AppUpdateEndpointConfig(endpointUrl = endpoint),
                currentVersionCode = 25,
                currentVersionName = "0.7.2",
                channel = "release",
                apiLevel = 36,
                telemetryEnabled = true,
                localSeed = "unit-test-seed",
                ignoredVersionCode = 0
            )
            assertTrue(res1 is AppUpdateCheckOutcome.UpdateAvailable)
            val req1 = server.takeRequest()
            assertEquals("不应携带任何 Cookie", null, req1.getHeader("Cookie"))
            assertTrue(req1.path!!.contains("dt="))
            assertTrue(req1.path!!.contains("mt="))

            val res2 = client.checkForUpdate(
                config = AppUpdateEndpointConfig(endpointUrl = endpoint),
                currentVersionCode = 25,
                currentVersionName = "0.7.2",
                channel = "release",
                apiLevel = 36,
                telemetryEnabled = false,
                localSeed = "unit-test-seed",
                ignoredVersionCode = 0
            )
            assertTrue(res2 is AppUpdateCheckOutcome.UpToDate)
            val req2 = server.takeRequest()
            assertFalse("关闭计划后请求不得含 dt", req2.path!!.contains("dt="))
            assertFalse("关闭计划后请求不得含 mt", req2.path!!.contains("mt="))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun backupExcludesTelemetrySeed_andUiAndCloudflareWorkerFilesExist() {
        val backupJson = BackupSerializer.exportJson(
            table = CourseTableEntity("t1", "测试课表"),
            periods = WustCampusPresets.periodsFor(WustCampusPresets.HUANGJIAHU),
            courses = emptyList(),
            holidays = emptyList(),
            tasks = emptyList(),
            settings = AppSettings(autoCheckUpdate = true, userExperienceProgram = true)
        ).lowercase()
        assertFalse("备份 JSON 绝不可含本地匿名种子", backupJson.contains("local_ux_seed"))
        assertFalse("备份 JSON 绝不可含 token", backupJson.contains("token"))

        val root = repoRoot()
        val appSettingsSrc = File(root, "app/src/main/java/cn/wust/campus/ui/profile/AppSettingsScreen.kt").readText()
        val aboutSrc = File(root, "app/src/main/java/cn/wust/campus/ui/profile/AboutCommunityScreen.kt").readText()
        assertTrue("应用设置应包含「用户体验改进计划」开关", appSettingsSrc.contains("用户体验改进计划"))
        assertTrue("应用设置应包含隐私保护说明入口", appSettingsSrc.contains("隐私保护说明"))
        assertTrue("应用设置应包含检查更新入口", appSettingsSrc.contains("检查更新"))
        assertTrue("关于页应包含检查更新入口", aboutSrc.contains("检查更新"))
    }

    @Test
    fun defaultUpdateEndpoint_usesSameOriginCustomDomainWithoutWorkersDev() {
        val current = AppUpdateConfig.current
        assertEquals("https://xiaoke.xiaokeopen.com/api/v1/update", current.endpointUrl)
        assertFalse(
            "更新接口不得再依赖 workers.dev",
            current.endpointUrl.contains("workers.dev", ignoreCase = true)
        )
        assertTrue(
            "备用发布页应指向公开 GitHub Releases",
            current.releasesPageUrl.startsWith("https://github.com/") && current.releasesPageUrl.endsWith("/releases")
        )
    }
}
