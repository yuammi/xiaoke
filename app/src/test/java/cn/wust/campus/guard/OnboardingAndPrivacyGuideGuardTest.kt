package cn.wust.campus.guard

import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.domain.OnboardingPolicy
import cn.wust.campus.domain.SpotlightTourStep
import cn.wust.campus.ui.navigation.MainTab
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OnboardingAndPrivacyGuideGuardTest {

    private val lenientJson = Json { ignoreUnknownKeys = true }

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: break
        }
        return dir
    }

    @Test
    fun onboardingPolicy_showsOnFreshInstall_skipsStartupFlash_andProtectsUpgradingUsers() {
        val defaults = AppSettings()
        assertEquals(0, defaults.welcomeOnboardingVersion)
        assertEquals(0, defaults.spotlightTourVersion)

        val legacy = lenientJson.decodeFromString(AppSettings.serializer(), """{"showWeekend": true}""")
        assertTrue(legacy.showWeekend)
        assertEquals(0, legacy.welcomeOnboardingVersion)

        // 1. DataStore/Room 尚未加载完成时绝不抢跑闪屏
        assertFalse(
            "首帧状态未就绪时不得闪出欢迎页",
            OnboardingPolicy.shouldShowWelcomeOnboarding(
                isStateLoaded = false,
                welcomeOnboardingVersion = 0,
                hasExistingUserData = false,
                isReplayingWelcome = false,
                isWebLoginActive = false
            )
        )

        // 2. 全新安装用户状态就绪后应展示欢迎与隐私引导
        assertFalse(
            OnboardingPolicy.shouldAutoCompleteForExistingUser(
                welcomeOnboardingVersion = 0,
                hasLocalCourses = false,
                hasLocalGrades = false,
                hasLinkedPlatform = false
            )
        )
        assertTrue(
            "全新安装应展示欢迎与隐私引导",
            OnboardingPolicy.shouldShowWelcomeOnboarding(
                isStateLoaded = true,
                welcomeOnboardingVersion = 0,
                hasExistingUserData = false,
                isReplayingWelcome = false,
                isWebLoginActive = false
            )
        )

        // 3. 已有本地课表/成绩/平台连接的老用户热升级时静默标记完成，绝不弹窗拦路
        assertTrue(
            OnboardingPolicy.shouldAutoCompleteForExistingUser(
                welcomeOnboardingVersion = 0,
                hasLocalCourses = true,
                hasLocalGrades = false,
                hasLinkedPlatform = false
            )
        )
        assertFalse(
            "老用户已有本地数据时不得自动弹出首次引导",
            OnboardingPolicy.shouldShowWelcomeOnboarding(
                isStateLoaded = true,
                welcomeOnboardingVersion = 0,
                hasExistingUserData = true,
                isReplayingWelcome = false,
                isWebLoginActive = false
            )
        )

        // 4. 老用户主动点击「使用与隐私引导」重看时正常打开，且在登录 WebView 打开期间自动让路
        assertTrue(
            OnboardingPolicy.shouldShowWelcomeOnboarding(
                isStateLoaded = true,
                welcomeOnboardingVersion = OnboardingPolicy.CURRENT_ONBOARDING_VERSION,
                hasExistingUserData = true,
                isReplayingWelcome = true,
                isWebLoginActive = false
            )
        )
        assertFalse(
            "WebView 登录进行中不得遮挡网页",
            OnboardingPolicy.shouldShowWelcomeOnboarding(
                isStateLoaded = true,
                welcomeOnboardingVersion = 0,
                hasExistingUserData = false,
                isReplayingWelcome = true,
                isWebLoginActive = true
            )
        )
    }

    @Test
    fun spotlightTour_progressesAcrossTabsPredictably_andSupportsSkip() {
        val steps = SpotlightTourStep.entries
        assertEquals(3, steps.size)
        assertEquals(MainTab.TODAY, SpotlightTourStep.TODAY_OVERVIEW.targetTab)
        assertEquals(MainTab.SCHEDULE, SpotlightTourStep.SCHEDULE_TOOLS.targetTab)
        assertEquals(MainTab.PROFILE, SpotlightTourStep.PROFILE_PRIVACY.targetTab)

        assertEquals(SpotlightTourStep.SCHEDULE_TOOLS, OnboardingPolicy.nextSpotlightStep(SpotlightTourStep.TODAY_OVERVIEW))
        assertEquals(SpotlightTourStep.PROFILE_PRIVACY, OnboardingPolicy.nextSpotlightStep(SpotlightTourStep.SCHEDULE_TOOLS))
        assertNull(OnboardingPolicy.nextSpotlightStep(SpotlightTourStep.PROFILE_PRIVACY))
    }

    @Test
    fun onboardingCopy_highlightsPrivacyDifferentiators_withoutBannedJargon() {
        val pages = OnboardingPolicy.welcomePages
        assertEquals("欢迎引导应为精炼 3 页", 3, pages.size)

        val allCopy = buildString {
            pages.forEach { p ->
                appendLine(p.title)
                appendLine(p.subtitle)
                p.highlights.forEach { h ->
                    appendLine(h.title)
                    appendLine(h.description)
                }
            }
            SpotlightTourStep.entries.forEach { s ->
                appendLine(s.title)
                appendLine(s.description)
            }
        }

        assertTrue("应突出 Android Keystore 本机加密优势", allCopy.contains("Keystore"))
        assertTrue("应突出官方网页本人登录、无第三方中转服务器", allCopy.contains("中转服务器") || allCopy.contains("官方网页"))
        assertTrue("应突出断网离线可用优势", allCopy.contains("离线") || allCopy.contains("断网"))

        val bannedTerms = listOf(
            "紧迫 DDL", "数据契约", "占位提示", "Mock 数据", "Material You",
            "不替签", "不刷课", "不触碰", "自动播放", "代提交", "（只读）", "只读同步",
            "不保存密码", "合成示例", "降级策略"
        )
        bannedTerms.forEach { banned ->
            assertFalse("引导文案严禁包含禁用词 '$banned'", allCopy.contains(banned))
        }
    }

    @Test
    fun buildAndUiSources_integrateHorizontalPagerAndSkydovesBalloon_withReplayEntries() {
        val root = repoRoot()
        val toml = File(root, "gradle/libs.versions.toml").readText()
        val appGradle = File(root, "app/build.gradle.kts").readText()
        assertTrue("libs.versions.toml 应声明 skydoves balloon-compose 依赖", toml.contains("com.github.skydoves") && toml.contains("balloon-compose"))
        assertTrue("app/build.gradle.kts 应引入 balloon.compose", appGradle.contains("libs.balloon.compose"))

        val welcomeFile = File(root, "app/src/main/java/cn/wust/campus/ui/onboarding/WelcomeOnboardingOverlay.kt")
        val spotlightFile = File(root, "app/src/main/java/cn/wust/campus/ui/onboarding/OnboardingSpotlight.kt")
        assertTrue("WelcomeOnboardingOverlay.kt 应存在", welcomeFile.exists())
        assertTrue("OnboardingSpotlight.kt 应存在", spotlightFile.exists())

        val welcomeSrc = welcomeFile.readText()
        val spotlightSrc = spotlightFile.readText()
        assertTrue("全屏欢迎页应使用官方 HorizontalPager", welcomeSrc.contains("HorizontalPager"))
        assertTrue("全屏欢迎页应展示用户体验改进计划透明开关", welcomeSrc.contains("用户体验改进计划"))
        assertTrue("聚光灯组件应使用 skydoves Balloon 与 BalloonOverlayRoundRect", spotlightSrc.contains("com.skydoves.balloon") && spotlightSrc.contains("BalloonOverlayRoundRect"))

        val aboutSrc = File(root, "app/src/main/java/cn/wust/campus/ui/profile/AboutCommunityScreen.kt").readText()
        val settingsSrc = File(root, "app/src/main/java/cn/wust/campus/ui/profile/AppSettingsScreen.kt").readText()
        assertTrue("关于页应提供「使用与隐私引导」重看入口", aboutSrc.contains("使用与隐私引导"))
        assertTrue("应用设置应提供「使用与隐私引导」重看入口", settingsSrc.contains("使用与隐私引导"))
    }

    @Test
    fun onboardingHeroCardsAndHeadlines_preventNarrowClippingAndSingleCharWidows() {
        OnboardingPolicy.welcomePages.forEach { page ->
            assertTrue(
                "引导主标题 '${page.title}' 过长（${page.title.length} 字），在 360dp 屏易折出孤字，请控制在 12 字以内",
                page.title.length <= 12
            )
        }

        val welcomeSrc = File(
            repoRoot(),
            "app/src/main/java/cn/wust/campus/ui/onboarding/WelcomeOnboardingOverlay.kt"
        ).readText()
        assertTrue(
            "PrivacyArchitectureHeroCard 应采用双层布局并在下方居中展示「HTTPS 直连 · 无中转服务器」，避免 3 列挤压裁切节点文字",
            welcomeSrc.contains("HTTPS 直连 · 无中转服务器")
        )
        val archFn = welcomeSrc.substringAfter("private fun ArchitectureNodeCard(")
            .substringBefore("@Composable")
        assertTrue(
            "ArchitectureNodeCard 必须居中且允许 2 行自然折行，禁止裸 maxLines = 1 硬裁切",
            archFn.contains("TextAlign.Center") && archFn.contains("maxLines = 2")
        )
    }
}
