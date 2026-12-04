package cn.wust.campus.guard

import cn.wust.campus.data.prefs.AppCommunityConfig
import cn.wust.campus.data.prefs.CommunityAction
import cn.wust.campus.data.prefs.CommunityActionResolver
import cn.wust.campus.data.prefs.CommunityLinksConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CommunityConfigGuardTest {

    @Test
    fun preReleaseEmptyQqConfig_returnsGracefulComingSoonAndCleanSubtitles() {
        val preRelease = CommunityLinksConfig(
            qqGroupNumber = "",
            qqGroupJoinKey = "",
            qqChannelUrl = "",
            githubRepoUrl = "https://github.com/yuammi/xiaoke"
        )
        assertEquals("即将开放", CommunityActionResolver.qqGroupSubtitle(preRelease))
        assertEquals("即将开放", CommunityActionResolver.qqChannelSubtitle(preRelease))
        assertEquals("github.com/yuammi/xiaoke", CommunityActionResolver.githubSubtitle(preRelease))

        val qqAction = CommunityActionResolver.resolveQqGroup(preRelease)
        assertTrue(qqAction is CommunityAction.ComingSoon)
        val channelAction = CommunityActionResolver.resolveQqChannel(preRelease)
        assertTrue(channelAction is CommunityAction.ComingSoon)
        val githubAction = CommunityActionResolver.resolveGithubRepo(preRelease)
        assertTrue(githubAction is CommunityAction.OpenUri)
        assertEquals("https://github.com/yuammi/xiaoke", (githubAction as CommunityAction.OpenUri).primaryUri)
    }

    @Test
    fun configuredQqGroupAndChannel_buildsValidDeepLinksAndShareText() {
        val launched = CommunityLinksConfig(
            websiteUrl = "",
            qqGroupNumber = "987654321",
            qqGroupJoinKey = "sampleKey123",
            qqChannelUrl = "https://pd.qq.com/s/sampleChannel",
            githubRepoUrl = "https://github.com/yuammi/xiaoke",
            issuesUrl = "https://github.com/yuammi/xiaoke/issues",
            releaseDownloadUrl = ""
        )
        assertEquals("群号 987654321", CommunityActionResolver.qqGroupSubtitle(launched))
        assertEquals("版本动态与交流讨论", CommunityActionResolver.qqChannelSubtitle(launched))

        val qqAction = CommunityActionResolver.resolveQqGroup(launched) as CommunityAction.OpenUri
        assertTrue(qqAction.primaryUri.startsWith("mqqopensdkapi://bizAgent/qm/qr?url="))
        assertEquals("987654321", qqAction.fallbackCopyText)

        // Number-only fallback (no join key) uses group profile card deep link
        val numberOnly = launched.copy(qqGroupJoinKey = "")
        val cardAction = CommunityActionResolver.resolveQqGroup(numberOnly) as CommunityAction.OpenUri
        assertTrue(cardAction.primaryUri.contains("uin=987654321"))

        val channelAction = CommunityActionResolver.resolveQqChannel(launched) as CommunityAction.OpenUri
        assertEquals("https://pd.qq.com/s/sampleChannel", channelAction.primaryUri)

        val share = CommunityActionResolver.buildShareText(launched, "0.5.0")
        assertTrue(share.contains("小科"))
        assertTrue(share.contains("987654321"))
        assertTrue(share.contains("https://pd.qq.com/s/sampleChannel"))
        assertTrue(share.contains("https://github.com/yuammi/xiaoke"))
    }

    @Test
    fun defaultConfig_hasValidGithubUrlAndProfileExposesAboutEntry() {
        val current = AppCommunityConfig.current
        assertEquals("https://xiaoke.xiaokeopen.com/", current.websiteUrl)
        assertEquals("", current.releaseDownloadUrl)
        assertTrue(current.githubRepoUrl.startsWith("https://github.com/"))
        assertTrue(
            "默认配置应启用公开仓库 Issues 作为反馈入口",
            current.issuesUrl.startsWith("https://github.com/") && current.issuesUrl.endsWith("/issues")
        )

        val shareWithChannel = CommunityActionResolver.buildShareText(
            current.copy(qqChannelUrl = "https://pd.qq.com/s/sampleChannel"),
            "0.8.0-beta.6"
        )
        assertTrue("分享文案应优先包含官网地址", shareWithChannel.contains("https://xiaoke.xiaokeopen.com/"))
        assertTrue("正式 App 内分享文案允许附带 QQ 频道入口", shareWithChannel.contains("https://pd.qq.com/s/sampleChannel"))
        org.junit.Assert.assertFalse(
            "配置自有官网后，分享给普通同学的文案不应夹带 GitHub 地址",
            shareWithChannel.contains("github.com")
        )

        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        val srcRoot = if (File(cwd, "src/main").exists()) File(cwd, "src/main") else File(cwd, "app/src/main")
        val profileSrc = File(srcRoot, "java/cn/wust/campus/ui/profile/ProfileScreen.kt").readText()
        val aboutFile = File(srcRoot, "java/cn/wust/campus/ui/profile/AboutCommunityScreen.kt")
        assertTrue("AboutCommunityScreen.kt must exist", aboutFile.exists())
        assertTrue("ProfileScreen must expose About & Community entry", profileSrc.contains("onOpenAboutCommunity"))
    }

    @Test
    fun websiteAndQqFeedbackResolution_prefersOfficialWebsiteAndRoutesFeedbackToQqGroup() {
        val publicBetaCfg = CommunityLinksConfig(
            websiteUrl = "https://xiaoke.example.org",
            qqGroupNumber = "888666999",
            qqChannelUrl = "",
            issuesUrl = "",
            githubRepoUrl = "https://github.com/example/xiaoke-open",
            releaseDownloadUrl = ""
        )
        assertEquals("xiaoke.example.org", CommunityActionResolver.websiteSubtitle(publicBetaCfg))
        val webAction = CommunityActionResolver.resolveWebsite(publicBetaCfg) as CommunityAction.OpenUri
        assertEquals("https://xiaoke.example.org", webAction.primaryUri)

        assertEquals("在官方 QQ 群反馈问题与建议", CommunityActionResolver.feedbackSubtitle(publicBetaCfg))
        val fbAction = CommunityActionResolver.resolveFeedback(publicBetaCfg) as CommunityAction.OpenUri
        assertTrue(fbAction.primaryUri.contains("uin=888666999"))
        assertEquals("888666999", fbAction.fallbackCopyText)

        val share = CommunityActionResolver.buildShareText(publicBetaCfg, "0.9.0-beta.1")
        assertTrue(share.contains("https://xiaoke.example.org"))
        assertTrue(share.contains("888666999"))
        org.junit.Assert.assertFalse(
            "配置自有官网后，分享给普通同学的文案不应再夹带 GitHub 链接",
            share.contains("github.com")
        )
    }

    @Test
    fun aboutScreen_hidesEmptyQqChannel_andShowsNonOfficialNonCommercialNotice() {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        val srcRoot = if (File(cwd, "src/main").exists()) File(cwd, "src/main") else File(cwd, "app/src/main")
        val aboutText = File(srcRoot, "java/cn/wust/campus/ui/profile/AboutCommunityScreen.kt").readText()

        assertTrue("未配置 QQ 频道时应自动隐藏频道入口", aboutText.contains("if (config.qqChannelUrl.isNotBlank())"))
        assertTrue(
            "未配置 QQ 群时应自动隐藏 QQ 群入口（不再展示『即将开放』）",
            aboutText.contains("if (config.qqGroupNumber.isNotBlank() || config.qqGroupJoinKey.isNotBlank())")
        )
        org.junit.Assert.assertFalse(
            "未配置 QQ 群时分享副标题不应写死『发送下载链接与群号给身边同学』",
            aboutText.contains("发送下载链接与群号给身边同学")
        )
        assertTrue("关于页应展示免责与许可说明卡片", aboutText.contains("免责与许可说明"))
        assertTrue("关于页应声明非商业协议 PolyForm Noncommercial", aboutText.contains("PolyForm Noncommercial"))
        assertTrue(
            "关于页许可文案应限定禁止第三方商业用途，不自我绑死著作权人",
            aboutText.contains("未经著作权人书面许可，禁止任何第三方")
        )
        org.junit.Assert.assertFalse("关于页不应硬编码『前往 GitHub 提交反馈』", aboutText.contains("前往 GitHub 提交反馈"))

        val channelOnly = CommunityLinksConfig(
            websiteUrl = "https://xiaoke.xiaokeopen.com/",
            qqGroupNumber = "",
            qqGroupJoinKey = "",
            qqChannelUrl = "https://pd.qq.com/s/sampleChannel"
        )
        assertEquals("发送官网与交流频道给身边同学", CommunityActionResolver.shareSubtitle(channelOnly))
        assertEquals(
            "发送官网下载链接给身边同学",
            CommunityActionResolver.shareSubtitle(channelOnly.copy(qqChannelUrl = ""))
        )

        val shareText = CommunityActionResolver.buildShareText(channelOnly, "0.8.1")
        val forbiddenPlatformNames = listOf("学习通", "超星", "希冀", "雨课堂", "智慧树")
        for (brand in forbiddenPlatformNames) {
            org.junit.Assert.assertFalse("分享文案不应点名第三方平台：$brand", shareText.contains(brand))
        }

    }
}
