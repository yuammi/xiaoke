package cn.wust.campus.guard

import cn.wust.campus.ui.navigation.MainTab
import cn.wust.campus.ui.navigation.NavRouteCodec
import cn.wust.campus.ui.navigation.SubRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NavigationStateGuardTest {

    @Test
    fun navRouteCodec_roundTripsAllTabsAndSubRoutesSafely() {
        for (tab in MainTab.entries) {
            assertEquals(tab, NavRouteCodec.decodeTab(NavRouteCodec.encodeTab(tab)))
        }
        assertEquals(MainTab.TODAY, NavRouteCodec.decodeTab("unknown_tab"))
        assertEquals(MainTab.TODAY, NavRouteCodec.decodeTab(null))

        val allRoutes = listOf(
            SubRoute.Grades,
            SubRoute.MajorProgress,
            SubRoute.Exams,
            SubRoute.SchoolBus,
            SubRoute.CampusCustomize,
            SubRoute.ScheduleSettings(0),
            SubRoute.ScheduleSettings(1),
            SubRoute.ScheduleSettings(2),
            SubRoute.ScheduleSettings(3),
            SubRoute.WidgetSettings,
            SubRoute.AppSettings,
            SubRoute.LiveNotifySettings,
            SubRoute.AboutCommunity,
            SubRoute.DeveloperMode
        )

        val encoded = NavRouteCodec.encodeStack(allRoutes)
        val decoded = NavRouteCodec.decodeStack(encoded)
        assertEquals(allRoutes, decoded)

        // Malformed or retired tokens are ignored safely instead of crashing
        assertNull(NavRouteCodec.decodeRoute("non_existent_route"))
        assertNull(NavRouteCodec.decodeRoute("labs"))
        assertNull(NavRouteCodec.decodeRoute("level_exams"))
        assertNull(NavRouteCodec.decodeRoute("portal_notices"))
        assertEquals(
            listOf(SubRoute.AppSettings, SubRoute.AboutCommunity),
            NavRouteCodec.decodeStack(listOf("app_settings", "corrupt_token", "labs", "about_community"))
        )
        assertEquals(
            SubRoute.ScheduleSettings(3),
            NavRouteCodec.decodeRoute("schedule_settings:99")
        )
    }

    @Test
    fun mainActivity_usesRememberSaveableForTabAndSubRouteStack() {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        val srcRoot = if (File(cwd, "src/main").exists()) File(cwd, "src/main") else File(cwd, "app/src/main")
        val mainSrc = File(srcRoot, "java/cn/wust/campus/MainActivity.kt").readText()

        assertTrue("MainActivity must import rememberSaveable", mainSrc.contains("rememberSaveable"))
        assertTrue("MainActivity must use NavRouteCodec to save/restore navigation state", mainSrc.contains("NavRouteCodec"))
        assertTrue(
            "startTabInitialized must survive config changes via rememberSaveable",
            mainSrc.contains("var startTabInitialized by rememberSaveable")
        )
        assertTrue(
            "activeTab must survive config changes via rememberSaveable",
            mainSrc.contains("var activeTab by rememberSaveable")
        )
        assertTrue(
            "subRouteStack must survive config changes via rememberSaveable",
            mainSrc.contains("var subRouteStack by rememberSaveable")
        )
        assertTrue(
            "MainActivity must resolve initial startTab via NavRouteCodec.resolveStartTab gated on isStateLoaded",
            mainSrc.contains("NavRouteCodec.resolveStartTab(")
        )
    }

    @Test
    fun startTabResolution_waitsForStateLoadedBeforeLockingInitialTab() {
        // Frame 1: DataStore has not emitted yet (isStateLoaded = false, default startTab = TODAY).
        // Must NOT mark startTabInitialized = true yet!
        val frame1 = NavRouteCodec.resolveStartTab(
            isStateLoaded = false,
            startTabInitialized = false,
            configuredStartTab = cn.wust.campus.data.prefs.StartTab.TODAY,
            currentActiveTab = MainTab.TODAY
        )
        org.junit.Assert.assertFalse(
            "DataStore 未加载完成前绝不可提前锁定 startTabInitialized = true",
            frame1.initialized
        )

        // Frame 2: DataStore finishes loading user's configured StartTab.SCHEDULE (isStateLoaded = true).
        val frame2 = NavRouteCodec.resolveStartTab(
            isStateLoaded = true,
            startTabInitialized = frame1.initialized,
            configuredStartTab = cn.wust.campus.data.prefs.StartTab.SCHEDULE,
            currentActiveTab = frame1.activeTab
        )
        assertTrue(frame2.initialized)
        assertEquals(MainTab.SCHEDULE, frame2.activeTab)

        // Subsequent in-session tab switch or config change (startTabInitialized = true): preserve user's currentActiveTab
        val frame3 = NavRouteCodec.resolveStartTab(
            isStateLoaded = true,
            startTabInitialized = frame2.initialized,
            configuredStartTab = cn.wust.campus.data.prefs.StartTab.SCHEDULE,
            currentActiveTab = MainTab.PROFILE
        )
        assertTrue(frame3.initialized)
        assertEquals(MainTab.PROFILE, frame3.activeTab)

        // Also check StartTab.CAMPUS mapping
        val campusBoot = NavRouteCodec.resolveStartTab(
            isStateLoaded = true,
            startTabInitialized = false,
            configuredStartTab = cn.wust.campus.data.prefs.StartTab.CAMPUS,
            currentActiveTab = MainTab.TODAY
        )
        assertTrue(campusBoot.initialized)
        assertEquals(MainTab.CAMPUS, campusBoot.activeTab)
    }
}
