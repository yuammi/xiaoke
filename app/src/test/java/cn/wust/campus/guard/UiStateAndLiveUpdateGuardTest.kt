package cn.wust.campus.guard

import cn.wust.campus.data.prefs.AppIconPreset
import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.data.prefs.CampusCardConfig
import cn.wust.campus.data.prefs.OemLiveProfile
import cn.wust.campus.data.prefs.defaultCampusCards
import cn.wust.campus.data.prefs.detectOemLiveProfile
import cn.wust.campus.data.prefs.sanitizeCampusCards
import cn.wust.campus.domain.ScheduleDateUtils
import cn.wust.campus.notify.LiveNotificationManager
import cn.wust.campus.ui.profile.AppIconManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiStateAndLiveUpdateGuardTest {

    @Test
    fun campusCards_excludeRemovedModules_andSanitizeLegacyPersistedLists() {
        val defaults = defaultCampusCards()
        val defaultIds = defaults.map { it.id }
        for (removed in listOf("rooms", "calendar", "labs", "level_exams", "portal_notice")) {
            assertFalse("Campus default cards must not contain $removed", defaultIds.contains(removed))
        }
        assertEquals(
            listOf("grades", "major_progress", "exams", "school_bus"),
            defaultIds
        )

        val legacyPersisted = listOf(
            CampusCardConfig("exams", "考试安排", "full", true),
            CampusCardConfig("rooms", "教室占用视图", "half", true),
            CampusCardConfig("labs", "实验预约", "half", true),
            CampusCardConfig("level_exams", "等级考试", "half", true),
            CampusCardConfig("portal_notice", "教务公告", "full", true),
            CampusCardConfig("calendar", "校历", "full", true),
            CampusCardConfig("grades", "成绩与绩点", "full", false)
        )
        val sanitized = sanitizeCampusCards(legacyPersisted)
        assertEquals(
            listOf("exams", "grades", "major_progress", "school_bus"),
            sanitized.map { it.id }
        )
        assertFalse(sanitized.first { it.id == "grades" }.visible)

        val onlyRemoved = listOf(
            CampusCardConfig("rooms", "教室占用视图", "half", true),
            CampusCardConfig("labs", "实验预约", "half", true),
            CampusCardConfig("level_exams", "等级考试", "half", true),
            CampusCardConfig("portal_notice", "教务公告", "full", true)
        )
        assertEquals(defaults, sanitizeCampusCards(onlyRemoved))
    }

    @Test
    fun parseRemarkLines_splitsMultilineAndSemicolonRemarksCleanly() {
        val raw = "工程实践实训（示例） 17-18周\r\n\n创新创业基础（示例） 1-16周；体育俱乐部（示例） 线上"
        val items = ScheduleDateUtils.parseRemarkLines(raw)
        assertEquals(
            listOf(
                "工程实践实训（示例） 17-18周",
                "创新创业基础（示例） 1-16周",
                "体育俱乐部（示例） 线上"
            ),
            items
        )
        assertTrue(ScheduleDateUtils.parseRemarkLines("   \n ; ").isEmpty())
    }

    @Test
    fun liveNotificationHelpers_formatCompactChipAndDetectOemProfile() {
        assertEquals("android.requestPromotedOngoing", LiveNotificationManager.EXTRA_REQUEST_PROMOTED_ONGOING)

        val chip1 = LiveNotificationManager.formatShortChipText("25 分钟后", "操作系统")
        assertEquals("25分后", chip1)
        assertTrue(chip1.length <= 6)

        val chip2 = LiveNotificationManager.formatShortChipText("剩 5 小时", "实验三")
        assertEquals("剩5小时", chip2)
        assertTrue(chip2.length <= 6)

        val chipFallback = LiveNotificationManager.formatShortChipText("   ", "数据结构与算法设计")
        assertEquals("数据结构与算", chipFallback)
        assertTrue(chipFallback.length <= 6)

        assertEquals(OemLiveProfile.COLOROS, detectOemLiveProfile("OPPO"))
        assertEquals(OemLiveProfile.COLOROS, detectOemLiveProfile("OnePlus"))
        assertEquals(OemLiveProfile.HYPEROS, detectOemLiveProfile("Xiaomi"))
        assertEquals(OemLiveProfile.ORIGINOS, detectOemLiveProfile("vivo"))
        assertEquals(OemLiveProfile.MAGICOS, detectOemLiveProfile("HONOR"))
        assertEquals(OemLiveProfile.HARMONYOS, detectOemLiveProfile("HUAWEI"))
        assertEquals(OemLiveProfile.ANDROID16, detectOemLiveProfile("Google"))
        assertEquals(OemLiveProfile.ANDROID16, detectOemLiveProfile(null))
    }

    @Test
    fun appIconPresets_coverEightColorsWithMossDefaultAndSafeAliasNames() {
        assertEquals(8, AppIconPreset.entries.size)
        assertEquals(AppIconPreset.MOSS, AppSettings().appIcon)
        assertEquals(
            listOf("moss", "amber", "sky", "peach", "lavender", "terracotta", "navy", "charcoal"),
            AppIconPreset.entries.map { it.id }
        )
        assertEquals(8, AppIconPreset.entries.map { it.aliasName }.toSet().size)
        assertEquals("cn.wust.campus.MainActivityAliasMoss", AppIconManager.aliasClassName(AppIconPreset.MOSS))
        assertEquals("cn.wust.campus.MainActivityAliasCharcoal", AppIconManager.aliasClassName(AppIconPreset.CHARCOAL))
        AppIconPreset.entries.forEach { preset ->
            assertTrue(AppIconManager.aliasClassName(preset).startsWith("cn.wust.campus.MainActivityAlias"))
        }
    }
}
