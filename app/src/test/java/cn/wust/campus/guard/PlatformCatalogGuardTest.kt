package cn.wust.campus.guard

import cn.wust.campus.data.SampleDataSeeder
import cn.wust.campus.domain.TaskSemantics
import cn.wust.campus.platforms.ChaoxingAdapter
import cn.wust.campus.platforms.PlatformCatalog
import cn.wust.campus.platforms.XigeeAdapter
import cn.wust.campus.platforms.YuketangAdapter
import cn.wust.campus.platforms.ZhihuishuAdapter
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlatformCatalogGuardTest {

    @Test
    fun allLearningAdapters_matchPlatformCatalogWithUniqueOrders() {
        val client = OkHttpClient()
        val adapters = listOf(
            ChaoxingAdapter(client),
            XigeeAdapter(client),
            YuketangAdapter(client),
            ZhihuishuAdapter(client)
        )
        assertEquals(
            PlatformCatalog.learningPlatforms.map { it.id },
            adapters.sortedBy { it.displayOrder }.map { it.platformId }
        )
        val orders = adapters.map { it.displayOrder }.toSet()
        assertEquals("Every adapter must have a unique displayOrder", adapters.size, orders.size)

        for (adapter in adapters) {
            val desc = PlatformCatalog.find(adapter.platformId)
            assertNotNull("Missing PlatformCatalog entry for ${adapter.platformId}", desc)
            assertEquals(desc!!.displayName, adapter.displayName)
            assertEquals(desc.shortName, adapter.shortName)
            assertEquals(desc.actionLabel, adapter.actionLabel)
            assertEquals(desc.shortName, TaskSemantics.sourceLabel(adapter.platformId))
            assertEquals(desc.actionLabel, TaskSemantics.sourceActionLabel(adapter.platformId))
        }
        assertEquals("手动", TaskSemantics.sourceLabel("manual"))
        assertEquals("标记完成", TaskSemantics.sourceActionLabel("manual"))

        val defaults = SampleDataSeeder.defaultPlatforms()
        assertEquals(PlatformCatalog.allPlatforms.map { it.id }, defaults.map { it.id })
    }

    @Test
    fun uiScreensAndTaskSemantics_delegateToPlatformCatalogInsteadOfHardcoding() {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        val srcRoot = if (File(cwd, "src/main").exists()) File(cwd, "src/main") else File(cwd, "app/src/main")

        val todaySrc = File(srcRoot, "java/cn/wust/campus/ui/today/TodayScreen.kt").readText()
        val profileSrc = File(srcRoot, "java/cn/wust/campus/ui/profile/ProfileScreen.kt").readText()
        val semanticsSrc = File(srcRoot, "java/cn/wust/campus/domain/TaskSemantics.kt").readText()

        assertTrue("TodayScreen must build filter chips from PlatformCatalog", todaySrc.contains("PlatformCatalog"))
        assertTrue("ProfileScreen must sort platforms via PlatformCatalog", profileSrc.contains("PlatformCatalog"))
        assertTrue("TaskSemantics must delegate labels to PlatformCatalog", semanticsSrc.contains("PlatformCatalog"))
    }

    @Test
    fun perTargetSyncState_isolatesWustFromLearningPlatformSync() {
        val chaoxingSyncState = cn.wust.campus.ui.state.MainUiState(syncingIds = setOf("chaoxing"))
        org.junit.Assert.assertFalse(
            "同步学习通时绝不可误标武科大教务为同步中",
            chaoxingSyncState.isWustSyncing
        )
        assertTrue(chaoxingSyncState.isPlatformSyncing("chaoxing", "connected"))
        assertTrue(
            "首次网页登录完成后的单平台首轮同步（status 尚未切到 connected）也必须显示同步中",
            chaoxingSyncState.isPlatformSyncing("chaoxing", "unlinked")
        )
        org.junit.Assert.assertFalse(chaoxingSyncState.isPlatformSyncing("xigee", "connected"))
        assertTrue(chaoxingSyncState.isAnyLearningPlatformSyncing)

        val allPlatformsSyncState = cn.wust.campus.ui.state.MainUiState(
            syncingIds = setOf(cn.wust.campus.ui.state.SYNC_TARGET_ALL_PLATFORMS)
        )
        org.junit.Assert.assertFalse(
            "点击学习平台「全部同步」时绝不可误标武科大教务为同步中",
            allPlatformsSyncState.isWustSyncing
        )
        assertTrue(allPlatformsSyncState.isSyncingAllPlatforms)
        assertTrue(allPlatformsSyncState.isPlatformSyncing("chaoxing", "connected"))
        org.junit.Assert.assertFalse(
            "点击「全部同步」时未登录的平台不应被误标为同步中",
            allPlatformsSyncState.isPlatformSyncing("yuketang", "unlinked")
        )

        val wustOnlyState = cn.wust.campus.ui.state.MainUiState(
            syncingIds = setOf(cn.wust.campus.ui.state.SYNC_TARGET_WUST)
        )
        assertTrue(wustOnlyState.isWustSyncing)
        org.junit.Assert.assertFalse(
            "同步武科大教务时不应误标学习通为同步中",
            wustOnlyState.isPlatformSyncing("chaoxing", "connected")
        )
        org.junit.Assert.assertFalse(wustOnlyState.isAnyLearningPlatformSyncing)

        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        val srcRoot = if (File(cwd, "src/main").exists()) File(cwd, "src/main") else File(cwd, "app/src/main")
        val profileSrc = File(srcRoot, "java/cn/wust/campus/ui/profile/ProfileScreen.kt").readText()
        assertTrue(
            "ProfileScreen 教务卡片必须使用独立的 uiState.isWustSyncing",
            profileSrc.contains("uiState.isWustSyncing")
        )
        assertTrue(
            "ProfileScreen 单平台行必须独立展示该平台自身的同步中状态",
            profileSrc.contains("uiState.isPlatformSyncing(p.id, p.status)")
        )
    }
}
