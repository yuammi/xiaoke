package cn.wust.campus.guard

import cn.wust.campus.data.backup.BackupSerializer
import cn.wust.campus.data.db.CourseTableEntity
import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.data.prefs.AppThemeContrast
import cn.wust.campus.data.prefs.AppThemePalette
import cn.wust.campus.data.prefs.AppThemeStyle
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.ui.theme.ThemeColorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MaterialKolor HCT 主题引擎：全色相/风格/对比度/AMOLED 纯黑、图片量化取色与备份往返守卫测试。
 */
class ThemeColorEngineGuardTest {

    @Test
    fun buildPaletteFromSeed_maintainsReadableContrastAcrossAllHuesAndChromaLevels() {
        val chromaLevels = listOf(15, 35, 60, 80, 100)
        for (hue in 0 until 360 step 30) {
            val seed = ThemeColorEngine.hslToArgb(hue.toFloat(), 0.70f, 0.50f)
            for (chroma in chromaLevels) {
                for (dark in listOf(false, true)) {
                    val p = ThemeColorEngine.buildPaletteFromSeed(
                        seedArgb = seed,
                        dark = dark,
                        chromaPercent = chroma
                    )
                    val primaryContrast = ThemeColorEngine.contrastRatio(p.primary, p.onPrimary)
                    val containerContrast = ThemeColorEngine.contrastRatio(p.primaryContainer, p.onPrimaryContainer)
                    val secContainerContrast = ThemeColorEngine.contrastRatio(p.secondaryContainer, p.onSecondaryContainer)
                    val surfaceContrast = ThemeColorEngine.contrastRatio(p.surface, p.onSurface)

                    assertTrue(
                        "Primary contrast too low ($primaryContrast) for hue=$hue chroma=$chroma dark=$dark",
                        primaryContrast >= 4.5
                    )
                    assertTrue(
                        "PrimaryContainer contrast too low ($containerContrast) for hue=$hue chroma=$chroma dark=$dark",
                        containerContrast >= 4.5
                    )
                    assertTrue(
                        "SecondaryContainer contrast too low ($secContainerContrast) for hue=$hue chroma=$chroma dark=$dark",
                        secContainerContrast >= 4.5
                    )
                    assertTrue(
                        "Surface contrast too low ($surfaceContrast) for hue=$hue chroma=$chroma dark=$dark",
                        surfaceContrast >= 7.0
                    )
                }
            }
        }
    }

    @Test
    fun materialKolorStylesContrastAndAmoled_produceDistinctAndValidPalettes() {
        val seed = 0xFF3B78A8L

        val neutral = ThemeColorEngine.buildPaletteFromSeed(seed, dark = false, style = AppThemeStyle.NEUTRAL)
        val vibrant = ThemeColorEngine.buildPaletteFromSeed(seed, dark = false, style = AppThemeStyle.VIBRANT)
        val mono = ThemeColorEngine.buildPaletteFromSeed(seed, dark = false, style = AppThemeStyle.MONOCHROME)

        assertTrue(
            "Neutral style should be calmer than Vibrant style",
            ThemeColorEngine.argbToHsl(neutral.primary).s < ThemeColorEngine.argbToHsl(vibrant.primary).s
        )
        assertTrue(
            "Monochrome style must produce near-zero saturation",
            ThemeColorEngine.argbToHsl(mono.primary).s <= 0.05f
        )

        val defaultDark = ThemeColorEngine.buildPaletteFromSeed(seed, dark = true, isAmoled = false)
        val amoledDark = ThemeColorEngine.buildPaletteFromSeed(seed, dark = true, isAmoled = true)
        assertEquals(0xFF000000L, amoledDark.background)
        assertEquals(0xFF000000L, amoledDark.surface)
        assertNotEquals(defaultDark.background, amoledDark.background)

        val defaultContrast = ThemeColorEngine.buildPaletteFromSeed(seed, dark = false, contrast = AppThemeContrast.DEFAULT)
        val highContrast = ThemeColorEngine.buildPaletteFromSeed(seed, dark = false, contrast = AppThemeContrast.HIGH)
        assertTrue(
            "High contrast primary must meet WCAG AAA (>= 7.0)",
            ThemeColorEngine.contrastRatio(highContrast.primary, highContrast.onPrimary) >= 7.0
        )
        assertTrue(
            "High contrast ratio should exceed default contrast",
            ThemeColorEngine.contrastRatio(highContrast.primary, highContrast.onPrimary) >
                ThemeColorEngine.contrastRatio(defaultContrast.primary, defaultContrast.onPrimary)
        )
    }

    @Test
    fun extractSeedColorsFromPixels_quantizesDominantColorsFromImagePixels() {
        val pixels = IntArray(400) { idx ->
            when {
                idx < 260 -> 0xFF2E6B52.toInt() // dominant forest green
                idx < 360 -> 0xFF4A78A8.toInt() // secondary slate blue
                else -> 0xFFE6C88A.toInt()      // warm accent
            }
        }
        val extracted = ThemeColorEngine.extractSeedColorsFromPixels(pixels, maxColors = 4)
        assertTrue("Expected at least 1 extracted seed color", extracted.isNotEmpty())
        assertTrue("All extracted colors must be opaque ARGB", extracted.all { (it ushr 24) == 0xFFL })
    }

    @Test
    fun scaleArgbChroma_desaturatesVividPresetColors_andLeaves100PercentUnchanged() {
        val vividColors = listOf(
            0xFF635B1FL, // Olive primary
            0xFF216487L, // Ocean primary
            0xFF39693BL, // Forest primary
            0xFF8C4A5EL  // Rose primary
        )
        for (argb in vividColors) {
            assertEquals(argb, ThemeColorEngine.scaleArgbChroma(argb, 100))
            val muted = ThemeColorEngine.scaleArgbChroma(argb, 35)
            val origSat = ThemeColorEngine.argbToHsl(argb).s
            val mutedSat = ThemeColorEngine.argbToHsl(muted).s
            assertTrue(
                "Expected muted saturation ($mutedSat) < original ($origSat) for 0x${argb.toString(16)}",
                mutedSat < origSat * 0.6f
            )
        }
    }

    @Test
    fun hexParseFormatAndHueShift_behavePredictably() {
        assertEquals(0xFF5B7C99L, ThemeColorEngine.parseHexColorOrNull("#5B7C99"))
        assertEquals(0xFF5B7C99L, ThemeColorEngine.parseHexColorOrNull("5b7c99"))
        assertEquals("#5B7C99", ThemeColorEngine.formatHexRgb(0xFF5B7C99L))
        assertNull(ThemeColorEngine.parseHexColorOrNull("#12345"))
        assertNull(ThemeColorEngine.parseHexColorOrNull("not-a-color"))

        val shifted = ThemeColorEngine.withHue(0xFF5B626AL, 210f)
        val hsl = ThemeColorEngine.argbToHsl(shifted)
        assertTrue("Expected hue near 210, got ${hsl.h}", kotlin.math.abs(hsl.h - 210f) <= 3f)
        assertTrue("Expected shifted saturation >= 0.30, got ${hsl.s}", hsl.s >= 0.30f)

        assertTrue("Expected at least 10 curated swatches", ThemeColorEngine.curatedSwatches.size >= 10)
    }

    @Test
    fun backupRoundTrip_preservesMaterialKolorThemeOptions() {
        val table = CourseTableEntity("t1", "测试课表", semesterStartDate = "2026-09-07")
        val settings = AppSettings(
            themePalette = AppThemePalette.CUSTOM,
            customThemeSeedHex = 0xFF5E7A67L,
            themeChromaPercent = 45,
            themeStyle = AppThemeStyle.NEUTRAL,
            themeContrast = AppThemeContrast.MEDIUM,
            amoledPureBlack = true
        )
        val json = BackupSerializer.exportJson(
            table = table,
            periods = WustCampusPresets.periodsFor(WustCampusPresets.HUANGJIAHU),
            courses = emptyList(),
            holidays = emptyList(),
            tasks = emptyList(),
            settings = settings
        )
        val parsed = BackupSerializer.parseJson(json)
        assertEquals(AppThemePalette.CUSTOM, parsed.themePalette)
        assertEquals(0xFF5E7A67L, parsed.customThemeSeedHex)
        assertEquals(45, parsed.themeChromaPercent)
        assertEquals(AppThemeStyle.NEUTRAL, parsed.themeStyle)
        assertEquals(AppThemeContrast.MEDIUM, parsed.themeContrast)
        assertTrue(parsed.amoledPureBlack)
    }

    @Test
    fun systemBarAppearance_followsInAppThemeOverrideInsteadOfSystemNightMode() {
        // System is in Dark Mode, user forces App Light Mode -> status/nav bar icons MUST be dark (isAppearanceLightStatusBars = true)
        val lightOnSystemDark = cn.wust.campus.ui.theme.resolveSystemBarAppearance(
            themeMode = cn.wust.campus.data.prefs.AppThemeMode.LIGHT,
            systemDark = true
        )
        org.junit.Assert.assertFalse(lightOnSystemDark.darkTheme)
        assertTrue(
            "手机处于暗黑模式而应用切到浅色主题时，必须启用深色状态栏文字（isAppearanceLightStatusBars = true）防止白字融进浅底",
            lightOnSystemDark.isAppearanceLightStatusBars
        )
        assertTrue(lightOnSystemDark.isAppearanceLightNavigationBars)

        // System is in Light Mode, user forces App Dark Mode -> status/nav bar icons MUST be light (isAppearanceLightStatusBars = false)
        val darkOnSystemLight = cn.wust.campus.ui.theme.resolveSystemBarAppearance(
            themeMode = cn.wust.campus.data.prefs.AppThemeMode.DARK,
            systemDark = false
        )
        assertTrue(darkOnSystemLight.darkTheme)
        org.junit.Assert.assertFalse(darkOnSystemLight.isAppearanceLightStatusBars)
        org.junit.Assert.assertFalse(darkOnSystemLight.isAppearanceLightNavigationBars)

        // Follow system mode
        val followDark = cn.wust.campus.ui.theme.resolveSystemBarAppearance(
            themeMode = cn.wust.campus.data.prefs.AppThemeMode.SYSTEM,
            systemDark = true
        )
        assertTrue(followDark.darkTheme)
        org.junit.Assert.assertFalse(followDark.isAppearanceLightStatusBars)

        val cwd = java.io.File(System.getProperty("user.dir") ?: ".").canonicalFile
        val srcRoot = if (java.io.File(cwd, "src/main").exists()) java.io.File(cwd, "src/main") else java.io.File(cwd, "app/src/main")
        val themeSrc = java.io.File(srcRoot, "java/cn/wust/campus/ui/theme/Theme.kt").readText()
        assertTrue(
            "WustCampusTheme must dynamically update isAppearanceLightStatusBars via WindowCompat.getInsetsController",
            themeSrc.contains("isAppearanceLightStatusBars")
        )
        assertTrue(
            "WustCampusTheme must sync SystemBarStyle with in-app theme mode",
            themeSrc.contains("enableEdgeToEdge")
        )
    }
}
