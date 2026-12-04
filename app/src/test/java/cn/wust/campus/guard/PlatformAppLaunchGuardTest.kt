package cn.wust.campus.guard

import cn.wust.campus.platforms.PlatformCatalog
import cn.wust.campus.platforms.PlatformLaunchResolver
import cn.wust.campus.platforms.PlatformLaunchTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 学业平台「优先拉起官方 App，未安装自动网页兜底」与 Android 11+ `<queries>` 可见性守卫测试。
 */
class PlatformAppLaunchGuardTest {

    private fun resolveSrcMain(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        return if (File(cwd, "src/main").exists()) File(cwd, "src/main") else File(cwd, "app/src/main")
    }

    @Test
    fun resolve_prefersInstalledPlatformApp_andKeepsWebFallbackUrl() {
        val target = PlatformLaunchResolver.resolve(
            source = "chaoxing",
            originUrl = "https://i.chaoxing.com/course/123",
            isPackageInstalled = { it == "com.chaoxing.mobile" }
        )
        assertEquals(
            PlatformLaunchTarget.App(
                packageName = "com.chaoxing.mobile",
                fallbackUrl = "https://i.chaoxing.com/course/123"
            ),
            target
        )

        val yktTarget = PlatformLaunchResolver.resolve(
            source = "yuketang",
            originUrl = "https://www.yuketang.cn/v2/web/studentLog/1",
            isPackageInstalled = { it == "com.xuetangx.ykt" }
        )
        assertEquals(
            PlatformLaunchTarget.App(
                packageName = "com.xuetangx.ykt",
                fallbackUrl = "https://www.yuketang.cn/v2/web/studentLog/1"
            ),
            yktTarget
        )

        val zhsTarget = PlatformLaunchResolver.resolve(
            source = "zhihuishu",
            originUrl = "https://www.zhihuishu.com/course/1",
            isPackageInstalled = { it == "com.able.wisdomtree" }
        )
        assertEquals(
            PlatformLaunchTarget.App(
                packageName = "com.able.wisdomtree",
                fallbackUrl = "https://www.zhihuishu.com/course/1"
            ),
            zhsTarget
        )
    }

    @Test
    fun resolve_fallsBackToWebWhenAppNotInstalled_orWhenPlatformIsWebOnly() {
        val cxFallback = PlatformLaunchResolver.resolve(
            source = "chaoxing",
            originUrl = "https://i.chaoxing.com/course/123",
            isPackageInstalled = { false }
        )
        assertEquals(
            PlatformLaunchTarget.Web("https://i.chaoxing.com/course/123"),
            cxFallback
        )

        val cxDefaultWeb = PlatformLaunchResolver.resolve(
            source = "chaoxing",
            originUrl = "",
            isPackageInstalled = { false }
        )
        assertEquals(
            PlatformLaunchTarget.Web(PlatformCatalog.CHAOXING.fallbackWebUrl),
            cxDefaultWeb
        )

        val xigeeWeb = PlatformLaunchResolver.resolve(
            source = "xigee",
            originUrl = "https://course.educg.net/index/courselist.jsp?courseID=9",
            isPackageInstalled = { true }
        )
        assertEquals(
            PlatformLaunchTarget.Web("https://course.educg.net/index/courselist.jsp?courseID=9"),
            xigeeWeb
        )

        val manualUnavailable = PlatformLaunchResolver.resolve(
            source = "manual",
            originUrl = "",
            isPackageInstalled = { true }
        )
        assertEquals(PlatformLaunchTarget.Unavailable, manualUnavailable)
    }

    @Test
    fun resolve_allowsLaunchingInstalledAppEvenWhenOriginUrlIsBlank() {
        val target = PlatformLaunchResolver.resolve(
            source = "chaoxing",
            originUrl = "",
            isPackageInstalled = { it == "com.chaoxing.mobile" }
        )
        assertEquals(
            PlatformLaunchTarget.App(
                packageName = "com.chaoxing.mobile",
                fallbackUrl = PlatformCatalog.CHAOXING.fallbackWebUrl
            ),
            target
        )
    }

    @Test
    fun manifestDeclaresQueriesForAllPlatformPackages_andTodayScreenUsesLauncher() {
        val srcMain = resolveSrcMain()
        val manifest = File(srcMain, "AndroidManifest.xml").readText()
        val allPackages = PlatformCatalog.allPlatforms.flatMap { it.androidPackageNames }.distinct()
        assertTrue("Expected at least 3 learning platform packages", allPackages.size >= 3)
        assertTrue("Manifest must declare <queries> block for Android 11+ package visibility", manifest.contains("<queries>"))
        for (pkg in allPackages) {
            assertTrue(
                "AndroidManifest.xml <queries> must declare <package android:name=\"$pkg\" />",
                manifest.contains("""<package android:name="$pkg"""")
            )
        }

        val todaySrc = File(srcMain, "java/cn/wust/campus/ui/today/TodayScreen.kt").readText()
        assertTrue(
            "TodayScreen TaskDetailSheet must delegate platform opening to PlatformAppLauncher",
            todaySrc.contains("PlatformAppLauncher")
        )
    }
}
