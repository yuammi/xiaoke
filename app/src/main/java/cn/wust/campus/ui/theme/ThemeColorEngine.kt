package cn.wust.campus.ui.theme

import cn.wust.campus.data.prefs.AppThemeContrast
import cn.wust.campus.data.prefs.AppThemePalette
import cn.wust.campus.data.prefs.AppThemeStyle
import com.materialkolor.dynamiccolor.MaterialDynamicColors
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.scheme.DynamicScheme
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeFidelity
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant
import com.materialkolor.score.Score
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class HslColor(
    val h: Float, // 0..360
    val s: Float, // 0..1
    val l: Float  // 0..1
)

data class ThemeColorSwatch(
    val name: String,
    val argb: Long
)

data class GeneratedThemePalette(
    val primary: Long,
    val onPrimary: Long,
    val primaryContainer: Long,
    val onPrimaryContainer: Long,
    val secondary: Long,
    val onSecondary: Long,
    val secondaryContainer: Long,
    val onSecondaryContainer: Long,
    val tertiary: Long,
    val onTertiary: Long,
    val tertiaryContainer: Long,
    val onTertiaryContainer: Long,
    val background: Long,
    val onBackground: Long,
    val surface: Long,
    val onSurface: Long,
    val surfaceContainerLow: Long,
    val surfaceContainerHigh: Long,
    val surfaceContainerHighest: Long,
    val onSurfaceVariant: Long,
    val outlineVariant: Long,
    val errorContainer: Long,
    val onErrorContainer: Long
)

/**
 * 基于 MaterialKolor (Google HCT 感知色彩模型) 的纯 Kotlin 主题配色引擎：
 * - 支持 6 种 PaletteStyle（标准 / 素雅 / 极简 / 还原 / 鲜明 / 灵动）、3 档对比度与 AMOLED 纯黑深色；
 * - 通过缩放 TonalPalette 的 HCT Chroma 实现 15%..100% 感知均匀的色彩浓度调节，同时保持 Material 3 Tone 对比度；
 * - 通过 QuantizerCelebi + Score 支持从任意图片/课表壁纸提取和谐主色。
 */
object ThemeColorEngine {
    const val DEFAULT_SEED_ARGB: Long = 0xFF5B7C99L
    const val MIN_CHROMA_PERCENT: Int = 15
    const val MAX_CHROMA_PERCENT: Int = 100

    val chromaPresets: List<Pair<Int, String>> = listOf(
        35 to "素雅",
        60 to "柔和",
        80 to "适中",
        100 to "鲜明"
    )

    val curatedSwatches: List<ThemeColorSwatch> = listOf(
        ThemeColorSwatch("雾霭蓝", 0xFF5B7C99L),
        ThemeColorSwatch("豆沙绿", 0xFF5E7A67L),
        ThemeColorSwatch("暖杏米", 0xFF9A7B56L),
        ThemeColorSwatch("藕荷粉", 0xFF9A6B78L),
        ThemeColorSwatch("烟紫灰", 0xFF756894L),
        ThemeColorSwatch("青瓷灰", 0xFF597B7CL),
        ThemeColorSwatch("陶土棕", 0xFF966253L),
        ThemeColorSwatch("海盐青", 0xFF457B8CL),
        ThemeColorSwatch("藤黄暖金", 0xFF8C7238L),
        ThemeColorSwatch("暮山紫", 0xFF695A82L),
        ThemeColorSwatch("石墨灰", 0xFF5B626AL),
        ThemeColorSwatch("珊瑚橘", 0xFFA86454L)
    )

    fun presetSeedArgb(palette: AppThemePalette, customSeedHex: Long): Long = when (palette) {
        AppThemePalette.CUSTOM -> (customSeedHex and 0x00FFFFFFL) or 0xFF000000L
        AppThemePalette.OCEAN -> 0xFF216487L
        AppThemePalette.FOREST -> 0xFF39693BL
        AppThemePalette.ROSE -> 0xFF8C4A5EL
        AppThemePalette.OLIVE, AppThemePalette.DYNAMIC -> 0xFF635B1FL
    }

    fun chromaLabel(chromaPercent: Int): String = when {
        chromaPercent <= 42 -> "素雅"
        chromaPercent <= 68 -> "柔和"
        chromaPercent <= 88 -> "适中"
        else -> "鲜明"
    }

    fun formatHexRgb(argb: Long): String {
        val rgb = (argb and 0x00FFFFFFL).toInt()
        return "#%06X".format(rgb)
    }

    fun parseHexColorOrNull(raw: String): Long? {
        val cleaned = raw.trim()
            .removePrefix("#")
            .removePrefix("0x")
            .removePrefix("0X")
        if (cleaned.length != 6) return null
        val rgb = cleaned.toLongOrNull(16) ?: return null
        return 0xFF000000L or (rgb and 0x00FFFFFFL)
    }

    fun hueOf(argb: Long): Float = argbToHsl(argb).h

    /**
     * 调整种子色色相；若当前为极低饱和的灰阶，自动补足基础饱和度使色相滑动直观可见。
     */
    fun withHue(argb: Long, hueDegrees: Float): Long {
        val normHue = ((hueDegrees % 360f) + 360f) % 360f
        val cur = argbToHsl(argb)
        val s = if (cur.s < 0.34f) 0.46f else cur.s.coerceIn(0.34f, 0.72f)
        val l = cur.l.coerceIn(0.40f, 0.56f)
        return hslToArgb(normHue, s, l)
    }

    fun argbToHsl(argb: Long): HslColor {
        val r = ((argb shr 16) and 0xFFL).toFloat() / 255f
        val g = ((argb shr 8) and 0xFFL).toFloat() / 255f
        val b = (argb and 0xFFL).toFloat() / 255f

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val l = (maxC + minC) / 2f

        if (delta <= 1e-6f) {
            return HslColor(0f, 0f, l)
        }
        val s = delta / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-6f)
        val rawH = when (maxC) {
            r -> ((g - b) / delta) % 6f
            g -> ((b - r) / delta) + 2f
            else -> ((r - g) / delta) + 4f
        }
        val h = ((rawH * 60f) + 360f) % 360f
        return HslColor(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    fun hslToArgb(h: Float, s: Float, l: Float, alpha: Int = 0xFF): Long {
        val hue = ((h % 360f) + 360f) % 360f
        val sat = s.coerceIn(0f, 1f)
        val light = l.coerceIn(0f, 1f)

        val c = (1f - abs(2f * light - 1f)) * sat
        val x = c * (1f - abs(((hue / 60f) % 2f) - 1f))
        val m = light - c / 2f

        val (r1, g1, b1) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m).coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m).coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m).coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val a = alpha.coerceIn(0, 255)
        return ((a.toLong() and 0xFFL) shl 24) or
            ((r.toLong() and 0xFFL) shl 16) or
            ((g.toLong() and 0xFFL) shl 8) or
            (b.toLong() and 0xFFL)
    }

    fun relativeLuminance(argb: Long): Double {
        fun channel(v: Long): Double {
            val srgb = (v and 0xFFL).toDouble() / 255.0
            return if (srgb <= 0.03928) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
        }
        val r = channel(argb shr 16)
        val g = channel(argb shr 8)
        val b = channel(argb)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun contrastRatio(a: Long, b: Long): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val lighter = max(la, lb)
        val darker = min(la, lb)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /**
     * 使用 MaterialKolor HCT 感知模型缩放单色 Chroma，保持色相与人眼感知明度（Tone）稳定；100% 时原样返回。
     */
    fun scaleArgbChroma(argb: Long, chromaPercent: Int): Long {
        val clamped = chromaPercent.coerceIn(MIN_CHROMA_PERCENT, MAX_CHROMA_PERCENT)
        if (clamped >= MAX_CHROMA_PERCENT) return argb
        val alpha = (argb and 0xFF000000L)
        val hct = Hct.fromInt((argb and 0xFFFFFFFFL).toInt())
        val factor = clamped / 100.0
        val scaledRgb = Hct.from(hct.hue, hct.chroma * factor, hct.tone).toInt().toLong() and 0x00FFFFFFL
        return alpha or scaledRgb
    }

    /**
     * 使用 MaterialKolor QuantizerCelebi + Score 从像素数组提取最具代表性的和谐主题种子色。
     */
    fun extractSeedColorsFromPixels(pixels: IntArray, maxColors: Int = 4): List<Long> {
        if (pixels.isEmpty()) return emptyList()
        val quantized = QuantizerCelebi.quantize(pixels, 128)
        if (quantized.isEmpty()) return emptyList()
        val scored = Score.score(
            colorsToPopulation = quantized,
            desired = maxColors.coerceIn(1, 6),
            fallbackColorArgb = DEFAULT_SEED_ARGB.toInt(),
            filter = true
        )
        return scored
            .map { (it.toLong() and 0x00FFFFFFL) or 0xFF000000L }
            .distinct()
    }

    /**
     * 基于 MaterialKolor 构建完整 HCT DynamicScheme，并按 chromaPercent 感知均匀地缩放各 TonalPalette 饱和度。
     */
    fun buildDynamicScheme(
        seedArgb: Long,
        dark: Boolean,
        style: AppThemeStyle = AppThemeStyle.TONAL_SPOT,
        contrast: AppThemeContrast = AppThemeContrast.DEFAULT,
        chromaPercent: Int = MAX_CHROMA_PERCENT
    ): DynamicScheme {
        val opaqueSeed = ((seedArgb and 0x00FFFFFFL) or 0xFF000000L).toInt()
        val sourceHct = Hct.fromInt(opaqueSeed)
        val base: DynamicScheme = when (style) {
            AppThemeStyle.TONAL_SPOT -> SchemeTonalSpot(sourceHct, dark, contrast.value)
            AppThemeStyle.NEUTRAL -> SchemeNeutral(sourceHct, dark, contrast.value)
            AppThemeStyle.MONOCHROME -> SchemeMonochrome(sourceHct, dark, contrast.value)
            AppThemeStyle.FIDELITY -> SchemeFidelity(sourceHct, dark, contrast.value)
            AppThemeStyle.VIBRANT -> SchemeVibrant(sourceHct, dark, contrast.value)
            AppThemeStyle.EXPRESSIVE -> SchemeExpressive(sourceHct, dark, contrast.value)
        }
        val clamped = chromaPercent.coerceIn(MIN_CHROMA_PERCENT, MAX_CHROMA_PERCENT)
        if (clamped >= MAX_CHROMA_PERCENT || style == AppThemeStyle.MONOCHROME) {
            return base
        }
        val factor = clamped / 100.0
        fun TonalPalette.scaled(): TonalPalette = TonalPalette.fromHueAndChroma(hue, chroma * factor)
        return DynamicScheme(
            sourceColorHct = base.sourceColorHct,
            variant = base.variant,
            isDark = base.isDark,
            contrastLevel = base.contrastLevel,
            primaryPalette = base.primaryPalette.scaled(),
            secondaryPalette = base.secondaryPalette.scaled(),
            tertiaryPalette = base.tertiaryPalette.scaled(),
            neutralPalette = base.neutralPalette.scaled(),
            neutralVariantPalette = base.neutralVariantPalette.scaled(),
            errorPalette = base.errorPalette
        )
    }

    fun buildPaletteFromSeed(
        seedArgb: Long,
        dark: Boolean,
        chromaPercent: Int = MAX_CHROMA_PERCENT,
        style: AppThemeStyle = AppThemeStyle.TONAL_SPOT,
        contrast: AppThemeContrast = AppThemeContrast.DEFAULT,
        isAmoled: Boolean = false
    ): GeneratedThemePalette {
        val scheme = buildDynamicScheme(
            seedArgb = seedArgb,
            dark = dark,
            style = style,
            contrast = contrast,
            chromaPercent = chromaPercent
        )
        val mdc = MaterialDynamicColors()
        fun role(dc: com.materialkolor.dynamiccolor.DynamicColor): Long =
            (dc.getArgb(scheme).toLong() and 0x00FFFFFFL) or 0xFF000000L

        val bg = if (dark && isAmoled) 0xFF000000L else role(mdc.background())
        val surf = if (dark && isAmoled) 0xFF000000L else role(mdc.surface())
        val surfLow = if (dark && isAmoled) 0xFF0B0B0DL else role(mdc.surfaceContainerLow())
        val surfHigh = if (dark && isAmoled) 0xFF161619L else role(mdc.surfaceContainerHigh())
        val surfHighest = if (dark && isAmoled) 0xFF202024L else role(mdc.surfaceContainerHighest())

        return GeneratedThemePalette(
            primary = role(mdc.primary()),
            onPrimary = role(mdc.onPrimary()),
            primaryContainer = role(mdc.primaryContainer()),
            onPrimaryContainer = role(mdc.onPrimaryContainer()),
            secondary = role(mdc.secondary()),
            onSecondary = role(mdc.onSecondary()),
            secondaryContainer = role(mdc.secondaryContainer()),
            onSecondaryContainer = role(mdc.onSecondaryContainer()),
            tertiary = role(mdc.tertiary()),
            onTertiary = role(mdc.onTertiary()),
            tertiaryContainer = role(mdc.tertiaryContainer()),
            onTertiaryContainer = role(mdc.onTertiaryContainer()),
            background = bg,
            onBackground = role(mdc.onBackground()),
            surface = surf,
            onSurface = role(mdc.onSurface()),
            surfaceContainerLow = surfLow,
            surfaceContainerHigh = surfHigh,
            surfaceContainerHighest = surfHighest,
            onSurfaceVariant = role(mdc.onSurfaceVariant()),
            outlineVariant = role(mdc.outlineVariant()),
            errorContainer = role(mdc.errorContainer()),
            onErrorContainer = role(mdc.onErrorContainer())
        )
    }
}
