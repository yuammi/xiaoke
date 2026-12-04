package cn.wust.campus.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import cn.wust.campus.data.prefs.AppThemeContrast
import cn.wust.campus.data.prefs.AppThemeMode
import cn.wust.campus.data.prefs.AppThemePalette
import cn.wust.campus.data.prefs.AppThemeStyle
import cn.wust.campus.data.prefs.CoursePalettePreset
import com.materialkolor.toColorScheme

private val OliveLight = lightColorScheme(
    primary = Color(0xFF635B1F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE9DFA0),
    onPrimaryContainer = Color(0xFF1E1B00),
    secondary = Color(0xFF615D42),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8E2BE),
    onSecondaryContainer = Color(0xFF1D1A06),
    tertiary = Color(0xFF3E6655),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC0ECD6),
    onTertiaryContainer = Color(0xFF002116),
    background = Color(0xFFFAF8F0),
    onBackground = Color(0xFF1D1C16),
    surface = Color(0xFFFDFBF4),
    onSurface = Color(0xFF1D1C16),
    surfaceContainerLow = Color(0xFFF3F0E6),
    surfaceContainerHigh = Color(0xFFE9E5D8),
    onSurfaceVariant = Color(0xFF4A4739),
    outlineVariant = Color(0xFFCCC6B4),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

private val OliveDark = darkColorScheme(
    primary = Color(0xFFD0C585),
    onPrimary = Color(0xFF342E00),
    primaryContainer = Color(0xFF4B4408),
    onPrimaryContainer = Color(0xFFE9DFA0),
    secondary = Color(0xFFCBC6A3),
    onSecondary = Color(0xFF332F18),
    secondaryContainer = Color(0xFF49452C),
    onSecondaryContainer = Color(0xFFE8E2BE),
    tertiary = Color(0xFFA5D0BB),
    onTertiary = Color(0xFF0C3728),
    tertiaryContainer = Color(0xFF264E3E),
    onTertiaryContainer = Color(0xFFC0ECD6),
    background = Color(0xFF14130E),
    onBackground = Color(0xFFE7E2D5),
    surface = Color(0xFF1D1B16),
    onSurface = Color(0xFFE7E2D5),
    surfaceContainerLow = Color(0xFF25231C),
    surfaceContainerHigh = Color(0xFF302E26),
    onSurfaceVariant = Color(0xFFCBC6B4),
    outlineVariant = Color(0xFF484538),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val OceanLight = lightColorScheme(
    primary = Color(0xFF216487),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC7E7FF),
    onPrimaryContainer = Color(0xFF001E2E),
    secondaryContainer = Color(0xFFD4E5F5),
    onSecondaryContainer = Color(0xFF0E1D2A),
    tertiaryContainer = Color(0xFFE5DEFF),
    onTertiaryContainer = Color(0xFF1C1736),
    background = Color(0xFFF6FAFE),
    surface = Color(0xFFFCFDFF),
    surfaceContainerLow = Color(0xFFEEF4FA),
    surfaceContainerHigh = Color(0xFFE3ECF5),
    onSurface = Color(0xFF171C20),
    onSurfaceVariant = Color(0xFF42484E),
    outlineVariant = Color(0xFFC2C8CE)
)

private val OceanDark = darkColorScheme(
    primary = Color(0xFF91CEF4),
    onPrimary = Color(0xFF00344D),
    primaryContainer = Color(0xFF004C6D),
    onPrimaryContainer = Color(0xFFC7E7FF),
    secondaryContainer = Color(0xFF374857),
    onSecondaryContainer = Color(0xFFD4E5F5),
    background = Color(0xFF101417),
    surface = Color(0xFF181D21),
    surfaceContainerLow = Color(0xFF20262B),
    surfaceContainerHigh = Color(0xFF2B3137),
    onSurface = Color(0xFFE0E3E8),
    onSurfaceVariant = Color(0xFFC0C7CE)
)

private val ForestLight = lightColorScheme(
    primary = Color(0xFF39693B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFBAF0B6),
    onPrimaryContainer = Color(0xFF002106),
    secondaryContainer = Color(0xFFD5E8D0),
    onSecondaryContainer = Color(0xFF111F0F),
    background = Color(0xFFF6FBF3),
    surface = Color(0xFFFCFFFA),
    surfaceContainerLow = Color(0xFFEEF5EB),
    surfaceContainerHigh = Color(0xFFE3ECDF),
    onSurface = Color(0xFF181D17),
    onSurfaceVariant = Color(0xFF424940),
    outlineVariant = Color(0xFFC2C9BE)
)

private val ForestDark = darkColorScheme(
    primary = Color(0xFF9FD49C),
    onPrimary = Color(0xFF06390F),
    primaryContainer = Color(0xFF215025),
    onPrimaryContainer = Color(0xFFBAF0B6),
    secondaryContainer = Color(0xFF3B4B39),
    onSecondaryContainer = Color(0xFFD5E8D0),
    background = Color(0xFF101510),
    surface = Color(0xFF181E17),
    surfaceContainerLow = Color(0xFF20271F),
    surfaceContainerHigh = Color(0xFF2A3229),
    onSurface = Color(0xFFE0E4DC),
    onSurfaceVariant = Color(0xFFC0C9BE)
)

private val RoseLight = lightColorScheme(
    primary = Color(0xFF8C4A5E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9E2),
    onPrimaryContainer = Color(0xFF3A071B),
    secondaryContainer = Color(0xFFFBDCE2),
    onSecondaryContainer = Color(0xFF2B151A),
    background = Color(0xFFFFF8F8),
    surface = Color(0xFFFFFCFC),
    surfaceContainerLow = Color(0xFFFAEEF0),
    surfaceContainerHigh = Color(0xFFF3E2E5),
    onSurface = Color(0xFF22191B),
    onSurfaceVariant = Color(0xFF514346),
    outlineVariant = Color(0xFFD5C2C6)
)

private val RoseDark = darkColorScheme(
    primary = Color(0xFFFFB1C6),
    onPrimary = Color(0xFF541D30),
    primaryContainer = Color(0xFF703346),
    onPrimaryContainer = Color(0xFFFFD9E2),
    secondaryContainer = Color(0xFF5B3F46),
    onSecondaryContainer = Color(0xFFFBDCE2),
    background = Color(0xFF191113),
    surface = Color(0xFF22191B),
    surfaceContainerLow = Color(0xFF2B2023),
    surfaceContainerHigh = Color(0xFF362A2D),
    onSurface = Color(0xFFEFE0E2),
    onSurfaceVariant = Color(0xFFD5C2C6)
)

data class CourseColorPair(val bg: Color, val fg: Color)

object CourseColorPalettes {
    val keys = listOf("mint", "green", "blue", "amber", "pink", "purple")

    fun resolve(preset: CoursePalettePreset, colorKey: String, dark: Boolean): CourseColorPair {
        return when (preset) {
            CoursePalettePreset.MORANDI -> when (colorKey) {
                "mint" -> if (dark) CourseColorPair(Color(0xFF1F3834), Color(0xFFB7DDD5)) else CourseColorPair(Color(0xFFD8E8E4), Color(0xFF24433E))
                "green" -> if (dark) CourseColorPair(Color(0xFF293827), Color(0xFFC8DEC2)) else CourseColorPair(Color(0xFFE1EBD9), Color(0xFF31442B))
                "blue" -> if (dark) CourseColorPair(Color(0xFF223447), Color(0xFFC2D7EC)) else CourseColorPair(Color(0xFFDCE6F0), Color(0xFF263F57))
                "amber" -> if (dark) CourseColorPair(Color(0xFF403421), Color(0xFFE8D5B7)) else CourseColorPair(Color(0xFFF0E4CF), Color(0xFF524022))
                "pink" -> if (dark) CourseColorPair(Color(0xFF422832), Color(0xFFEDC9D5)) else CourseColorPair(Color(0xFFF0DDE3), Color(0xFF572B3A))
                else -> if (dark) CourseColorPair(Color(0xFF332A42), Color(0xFFD9CDEC)) else CourseColorPair(Color(0xFFE6DFF0), Color(0xFF413259))
            }
            CoursePalettePreset.FRESH -> when (colorKey) {
                "mint" -> if (dark) CourseColorPair(Color(0xFF0E473D), Color(0xFF9DF2E1)) else CourseColorPair(Color(0xFFB8F5E8), Color(0xFF00453B))
                "green" -> if (dark) CourseColorPair(Color(0xFF1D4A1F), Color(0xFFB2F2B5)) else CourseColorPair(Color(0xFFC7F5C8), Color(0xFF114A14))
                "blue" -> if (dark) CourseColorPair(Color(0xFF123F6B), Color(0xFFAED7FF)) else CourseColorPair(Color(0xFFC2E3FF), Color(0xFF073B6B))
                "amber" -> if (dark) CourseColorPair(Color(0xFF543C0A), Color(0xFFFFDE91)) else CourseColorPair(Color(0xFFFFE5A8), Color(0xFF593D00))
                "pink" -> if (dark) CourseColorPair(Color(0xFF5C1E38), Color(0xFFFFBED8)) else CourseColorPair(Color(0xFFFFCFE2), Color(0xFF691136))
                else -> if (dark) CourseColorPair(Color(0xFF3C2366), Color(0xFFDFC7FF)) else CourseColorPair(Color(0xFFE2D1FF), Color(0xFF3D1975))
            }
            CoursePalettePreset.SHIGUANG -> when (colorKey) {
                "mint" -> if (dark) CourseColorPair(Color(0xFF174038), Color(0xFFA7E8DA)) else CourseColorPair(Color(0xFFCFF2EA), Color(0xFF0E4A40))
                "green" -> if (dark) CourseColorPair(Color(0xFF214222), Color(0xFFBDE6BA)) else CourseColorPair(Color(0xFFDDF0D8), Color(0xFF1D4B1F))
                "blue" -> if (dark) CourseColorPair(Color(0xFF193C59), Color(0xFFB5DCFA)) else CourseColorPair(Color(0xFFD4EAFC), Color(0xFF124168))
                "amber" -> if (dark) CourseColorPair(Color(0xFF4A3815), Color(0xFFF5D89B)) else CourseColorPair(Color(0xFFFAE9C6), Color(0xFF5E420C))
                "pink" -> if (dark) CourseColorPair(Color(0xFF4F2435), Color(0xFFF8BDD2)) else CourseColorPair(Color(0xFFFBDCE5), Color(0xFF6B223C))
                else -> if (dark) CourseColorPair(Color(0xFF372752), Color(0xFFDEC7F8)) else CourseColorPair(Color(0xFFE9DDF8), Color(0xFF43276B))
            }
        }
    }
}

data class SystemBarAppearance(
    val darkTheme: Boolean,
    val isAppearanceLightStatusBars: Boolean,
    val isAppearanceLightNavigationBars: Boolean
)

fun resolveSystemBarAppearance(
    themeMode: AppThemeMode,
    systemDark: Boolean
): SystemBarAppearance {
    val dark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> systemDark
    }
    return SystemBarAppearance(
        darkTheme = dark,
        isAppearanceLightStatusBars = !dark,
        isAppearanceLightNavigationBars = !dark
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun WustCampusTheme(
    themeMode: AppThemeMode,
    palette: AppThemePalette,
    customSeedHex: Long = ThemeColorEngine.DEFAULT_SEED_ARGB,
    chromaPercent: Int = ThemeColorEngine.MAX_CHROMA_PERCENT,
    themeStyle: AppThemeStyle = AppThemeStyle.TONAL_SPOT,
    themeContrast: AppThemeContrast = AppThemeContrast.DEFAULT,
    amoledPureBlack: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val barAppearance = resolveSystemBarAppearance(themeMode = themeMode, systemDark = systemDark)
    val dark = barAppearance.darkTheme
    val context = LocalContext.current
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = context.findActivity() ?: return@SideEffect
            if (activity is ComponentActivity) {
                val statusBarStyle = if (barAppearance.darkTheme) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                val navigationBarStyle = if (barAppearance.darkTheme) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                activity.enableEdgeToEdge(
                    statusBarStyle = statusBarStyle,
                    navigationBarStyle = navigationBarStyle
                )
            }
            WindowCompat.getInsetsController(activity.window, view).apply {
                isAppearanceLightStatusBars = barAppearance.isAppearanceLightStatusBars
                isAppearanceLightNavigationBars = barAppearance.isAppearanceLightNavigationBars
            }
        }
    }
    val clampedChroma = chromaPercent.coerceIn(
        ThemeColorEngine.MIN_CHROMA_PERCENT,
        ThemeColorEngine.MAX_CHROMA_PERCENT
    )
    val usesDefaultPresetProfile =
        themeStyle == AppThemeStyle.TONAL_SPOT &&
            themeContrast == AppThemeContrast.DEFAULT &&
            !amoledPureBlack &&
            clampedChroma >= ThemeColorEngine.MAX_CHROMA_PERCENT

    val colorScheme = remember(
        dark,
        palette,
        customSeedHex,
        clampedChroma,
        themeStyle,
        themeContrast,
        amoledPureBlack,
        context
    ) {
        when {
            palette == AppThemePalette.CUSTOM -> {
                ThemeColorEngine.buildDynamicScheme(
                    seedArgb = customSeedHex,
                    dark = dark,
                    style = themeStyle,
                    contrast = themeContrast,
                    chromaPercent = clampedChroma
                ).toColorScheme(isAmoled = amoledPureBlack)
            }

            palette == AppThemePalette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val dynamicBase = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                if (usesDefaultPresetProfile) {
                    dynamicBase
                } else {
                    val wallpaperSeed = dynamicBase.primary.toArgb().toLong() and 0xFFFFFFFFL
                    ThemeColorEngine.buildDynamicScheme(
                        seedArgb = wallpaperSeed,
                        dark = dark,
                        style = themeStyle,
                        contrast = themeContrast,
                        chromaPercent = clampedChroma
                    ).toColorScheme(isAmoled = amoledPureBlack)
                }
            }

            usesDefaultPresetProfile -> when (palette) {
                AppThemePalette.OCEAN -> if (dark) OceanDark else OceanLight
                AppThemePalette.FOREST -> if (dark) ForestDark else ForestLight
                AppThemePalette.ROSE -> if (dark) RoseDark else RoseLight
                else -> if (dark) OliveDark else OliveLight
            }

            else -> {
                val presetSeed = ThemeColorEngine.presetSeedArgb(palette, customSeedHex)
                ThemeColorEngine.buildDynamicScheme(
                    seedArgb = presetSeed,
                    dark = dark,
                    style = themeStyle,
                    contrast = themeContrast,
                    chromaPercent = clampedChroma
                ).toColorScheme(isAmoled = amoledPureBlack)
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
