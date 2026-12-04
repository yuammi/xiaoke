package cn.wust.campus.guard

import cn.wust.campus.data.prefs.ScheduleStyleConfig
import cn.wust.campus.domain.ScheduleCourseCardFormatter
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ScheduleAppearanceAndCardGuardTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: break
        }
        return dir
    }

    @Test
    fun defaultScheduleStyle_doesNotShowLocationAtByDefault() {
        val style = ScheduleStyleConfig()
        assertFalse("课程卡片默认不应显示 @ 符号", style.showLocationAt)
    }

    @Test
    fun legacySettingsJson_withRemoveLocationAtFalse_upgradesToNoAtPrefixWhilePreservingOtherSettings() {
        val legacyJson = """
            {
              "bgPreset": "lake_blue",
              "bgBlurDp": 4,
              "bgScrimPercent": 24,
              "blockAlphaPercent": 88,
              "cornerRadiusDp": 16,
              "rowHeightDp": 68,
              "hideGridLines": true,
              "hideSectionTime": true,
              "removeLocationAt": false,
              "showTeacher": true
            }
        """.trimIndent()
        val json = Json { ignoreUnknownKeys = true }
        val decoded = json.decodeFromString(ScheduleStyleConfig.serializer(), legacyJson)

        assertFalse("升级老配置后默认不显示 @ 符号", decoded.showLocationAt)
        assertEquals("lake_blue", decoded.bgPreset)
        assertEquals(4, decoded.bgBlurDp)
        assertEquals(24, decoded.bgScrimPercent)
        assertEquals(88, decoded.blockAlphaPercent)
        assertEquals(16, decoded.cornerRadiusDp)
        assertEquals(68, decoded.rowHeightDp)
        assertTrue(decoded.hideGridLines)
        assertTrue(decoded.hideSectionTime)
        assertTrue(decoded.showTeacher)
    }

    @Test
    fun formatLocation_omitsAtByDefault_stripsExistingAt_andAvoidsDoubleAt() {
        assertEquals("主楼306", ScheduleCourseCardFormatter.formatLocation("主楼306", showLocationAt = false))
        assertEquals("教一 1205", ScheduleCourseCardFormatter.formatLocation("@教一 1205", showLocationAt = false))
        assertEquals("主楼306", ScheduleCourseCardFormatter.formatLocation("＠主楼306", showLocationAt = false))
        assertEquals("@教一1205", ScheduleCourseCardFormatter.formatLocation("教一1205", showLocationAt = true))
        assertEquals("@教一1205", ScheduleCourseCardFormatter.formatLocation("@教一1205", showLocationAt = true))
        assertEquals("", ScheduleCourseCardFormatter.formatLocation("   ", showLocationAt = true))
        assertEquals("", ScheduleCourseCardFormatter.formatLocation("@", showLocationAt = false))
    }

    @Test
    fun locationSizing_adaptsForLongClassrooms_andRailNarrowsWhenSectionTimeHidden() {
        val shortSize = ScheduleCourseCardFormatter.locationFontSizeSp("主楼306", 1.0f)
        val mediumSize = ScheduleCourseCardFormatter.locationFontSizeSp("教四楼4102", 1.0f)
        val longSize = ScheduleCourseCardFormatter.locationFontSizeSp("黄家湖教一楼1205", 1.0f)
        assertTrue("长教室名应适度缩字号以完整展示不折叠", longSize < shortSize)
        assertTrue("中等教室名不应大于短教室名", mediumSize <= shortSize)

        val singleSpanSize = ScheduleCourseCardFormatter.locationFontSizeSp("教一1205", 1.0f, sectionSpan = 1)
        assertTrue("单节矮卡教室字号应更紧凑避免挤压标题", singleSpanSize < shortSize)
        assertFalse(
            "单节卡片同时有教室时不强行塞入教师行以防文字被裁切",
            ScheduleCourseCardFormatter.shouldShowTeacher(
                sectionSpan = 1,
                showTeacher = true,
                hasTeacher = true,
                hasLocation = true
            )
        )
        assertTrue(
            "两节及以上卡片开启显示教师时应正常展示教师",
            ScheduleCourseCardFormatter.shouldShowTeacher(
                sectionSpan = 2,
                showTeacher = true,
                hasTeacher = true,
                hasLocation = true
            )
        )

        val railWithTime = ScheduleCourseCardFormatter.sectionRailWidthDp(hideSectionTime = false)
        val railNoTime = ScheduleCourseCardFormatter.sectionRailWidthDp(hideSectionTime = true)
        assertTrue("隐藏节次时间后左侧列应更窄以释放课程卡片宽度", railNoTime < railWithTime)
    }

    @Test
    fun appearanceSettingsPreview_isPinnedAndReusesSharedTimetableComponents() {
        val root = repoRoot()
        val settingsSrc = File(root, "app/src/main/java/cn/wust/campus/ui/profile/ScheduleSettingsScreen.kt").readText()
        val scheduleSrc = File(root, "app/src/main/java/cn/wust/campus/ui/schedule/ScheduleScreen.kt").readText()
        val vmSrc = File(root, "app/src/main/java/cn/wust/campus/ui/state/MainViewModel.kt").readText()

        assertTrue(
            "课表外观实时预览必须复用 ScheduleBackgroundLayer 以实时呈现背景/模糊/遮罩",
            settingsSrc.contains("ScheduleBackgroundLayer(")
        )
        assertTrue(
            "课表外观实时预览必须复用 ScheduleCourseCardContent 以确保与主课表卡片所见即所得",
            settingsSrc.contains("ScheduleCourseCardContent(")
        )
        assertTrue(
            "课表外观实时预览应遵循应用的 themeMode 设置",
            settingsSrc.contains("AppThemeMode")
        )

        val appearanceIdx = settingsSrc.indexOf("private fun AppearanceSettingsTab(")
        assertTrue(appearanceIdx >= 0)
        val appearanceBody = settingsSrc.substring(appearanceIdx)
        val previewIdx = appearanceBody.indexOf("ScheduleAppearanceLivePreview(")
        val lazyColIdx = appearanceBody.indexOf("LazyColumn(")
        assertTrue("实时预览应固定在滚动列表上方", previewIdx in 0 until lazyColIdx)

        val cardFnIdx = scheduleSrc.indexOf("internal fun ScheduleCourseCardContent(")
        assertTrue("ScheduleScreen 应抽取共享 ScheduleCourseCardContent", cardFnIdx >= 0)
        val cardFnEnd = scheduleSrc.indexOf("\n@OptIn", cardFnIdx + 1)
            .takeIf { it > 0 }
            ?: scheduleSrc.indexOf("\n@Composable", cardFnIdx + 1).takeIf { it > 0 }
            ?: scheduleSrc.length
        val cardBody = scheduleSrc.substring(cardFnIdx, cardFnEnd)
        val locationBlockIdx = cardBody.indexOf("if (locationText.isNotBlank())")
        assertTrue("ScheduleCourseCardContent 应包含独立教室展示块", locationBlockIdx >= 0)
        val locationSection = cardBody.substring(locationBlockIdx)
        assertFalse(
            "课程卡片中的教室信息不得使用 TextOverflow.Ellipsis 折叠",
            locationSection.contains("TextOverflow.Ellipsis")
        )

        val updateStyleIdx = vmSrc.indexOf("fun updateScheduleStyle(")
        assertTrue(updateStyleIdx >= 0)
        val updateStyleSnippet = vmSrc.substring(updateStyleIdx, (updateStyleIdx + 220).coerceAtMost(vmSrc.length))
        assertTrue(
            "updateScheduleStyle 属于纯外观写入，应走 updateAppearanceSettings 避免重排闹钟与后台任务",
            updateStyleSnippet.contains("updateAppearanceSettings")
        )
    }
}
