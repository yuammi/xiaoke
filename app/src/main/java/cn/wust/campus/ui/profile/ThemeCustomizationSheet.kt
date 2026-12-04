package cn.wust.campus.ui.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.wust.campus.data.prefs.AppThemeContrast
import cn.wust.campus.data.prefs.AppThemeMode
import cn.wust.campus.data.prefs.AppThemePalette
import cn.wust.campus.data.prefs.AppThemeStyle
import cn.wust.campus.ui.components.AppCompactTonalButton
import cn.wust.campus.ui.components.AppPrimaryButton
import cn.wust.campus.ui.components.AppSegmentedChoiceRow
import cn.wust.campus.ui.theme.ThemeColorEngine
import cn.wust.campus.ui.theme.WustCampusTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ThemeCustomizationSheet(
    themeMode: AppThemeMode,
    currentPalette: AppThemePalette,
    currentSeedHex: Long,
    currentChromaPercent: Int,
    currentStyle: AppThemeStyle,
    currentContrast: AppThemeContrast,
    currentAmoled: Boolean,
    scheduleBgUri: String?,
    onDismiss: () -> Unit,
    onSelectCustomSeed: (Long) -> Unit,
    onChangeChromaPercent: (Int) -> Unit,
    onChangeStyle: (AppThemeStyle) -> Unit,
    onChangeContrast: (AppThemeContrast) -> Unit,
    onChangeAmoled: (Boolean) -> Unit,
    onResetTheme: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var draftPalette by remember(currentPalette) { mutableStateOf(currentPalette) }
    var draftSeedHex by remember(currentSeedHex) { mutableLongStateOf(currentSeedHex) }
    var draftChroma by remember(currentChromaPercent) {
        mutableIntStateOf(
            currentChromaPercent.coerceIn(
                ThemeColorEngine.MIN_CHROMA_PERCENT,
                ThemeColorEngine.MAX_CHROMA_PERCENT
            )
        )
    }
    var draftStyle by remember(currentStyle) { mutableStateOf(currentStyle) }
    var draftContrast by remember(currentContrast) { mutableStateOf(currentContrast) }
    var draftAmoled by remember(currentAmoled) { mutableStateOf(currentAmoled) }
    var draftHue by remember(currentSeedHex) { mutableFloatStateOf(ThemeColorEngine.hueOf(currentSeedHex)) }
    var hexInput by remember(currentSeedHex) { mutableStateOf(ThemeColorEngine.formatHexRgb(currentSeedHex)) }
    var hexError by remember { mutableStateOf(false) }
    var extractedColors by remember { mutableStateOf<List<Long>>(emptyList()) }

    LaunchedEffect(
        currentPalette,
        currentSeedHex,
        currentChromaPercent,
        currentStyle,
        currentContrast,
        currentAmoled
    ) {
        draftPalette = currentPalette
        draftSeedHex = currentSeedHex
        draftChroma = currentChromaPercent.coerceIn(
            ThemeColorEngine.MIN_CHROMA_PERCENT,
            ThemeColorEngine.MAX_CHROMA_PERCENT
        )
        draftStyle = currentStyle
        draftContrast = currentContrast
        draftAmoled = currentAmoled
        draftHue = ThemeColorEngine.hueOf(currentSeedHex)
        hexInput = ThemeColorEngine.formatHexRgb(currentSeedHex)
        hexError = false
    }

    fun applyPickedSeed(argb: Long) {
        draftPalette = AppThemePalette.CUSTOM
        draftSeedHex = argb
        draftHue = ThemeColorEngine.hueOf(argb)
        hexInput = ThemeColorEngine.formatHexRgb(argb)
        hexError = false
        onSelectCustomSeed(argb)
    }

    fun extractFromUri(uri: Uri) {
        scope.launch {
            val colors = withContext(Dispatchers.IO) { extractSeedColorsFromUri(context, uri) }
            if (colors.isNotEmpty()) {
                extractedColors = colors
                applyPickedSeed(colors.first())
            }
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            extractFromUri(uri)
        }
    }

    val isCustomized = draftPalette == AppThemePalette.CUSTOM ||
        draftChroma != ThemeColorEngine.MAX_CHROMA_PERCENT ||
        draftStyle != AppThemeStyle.TONAL_SPOT ||
        draftContrast != AppThemeContrast.DEFAULT ||
        draftAmoled

    val spectrumColors = remember(draftChroma) {
        val factor = draftChroma / 100f
        (0..360 step 30).map { deg ->
            Color(ThemeColorEngine.hslToArgb(deg.toFloat(), (0.68f * factor).coerceIn(0.12f, 0.72f), 0.54f))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "主题配色",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (isCustomized) {
                    TextButton(
                        onClick = {
                            draftPalette = AppThemePalette.OLIVE
                            draftSeedHex = ThemeColorEngine.DEFAULT_SEED_ARGB
                            draftChroma = ThemeColorEngine.MAX_CHROMA_PERCENT
                            draftStyle = AppThemeStyle.TONAL_SPOT
                            draftContrast = AppThemeContrast.DEFAULT
                            draftAmoled = false
                            draftHue = ThemeColorEngine.hueOf(ThemeColorEngine.DEFAULT_SEED_ARGB)
                            hexInput = ThemeColorEngine.formatHexRgb(ThemeColorEngine.DEFAULT_SEED_ARGB)
                            hexError = false
                            extractedColors = emptyList()
                            onResetTheme()
                        }
                    ) {
                        Text("恢复默认", maxLines = 1, softWrap = false)
                    }
                }
            }

            // 实时配色预览卡片（基于 MaterialKolor HCT 即时渲染）
            WustCampusTheme(
                themeMode = themeMode,
                palette = draftPalette,
                customSeedHex = draftSeedHex,
                chromaPercent = draftChroma,
                themeStyle = draftStyle,
                themeContrast = draftContrast,
                amoledPureBlack = draftAmoled
            ) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "操作系统",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "教一 1205 · 14:00",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                        maxLines = 1
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    Text(
                                        if (draftPalette == AppThemePalette.CUSTOM) {
                                            ThemeColorEngine.formatHexRgb(draftSeedHex)
                                        } else {
                                            draftPalette.displayName
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    "${draftStyle.displayName} · $draftChroma%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    "今日待办",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 配色风格（MaterialKolor PaletteStyle）
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("配色风格", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AppThemeStyle.entries.forEach { st ->
                        FilterChip(
                            selected = draftStyle == st,
                            onClick = {
                                draftStyle = st
                                onChangeStyle(st)
                            },
                            label = { Text(st.displayName, maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }

            // 色彩浓度（HCT Chroma 感知缩放）
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("色彩浓度", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "${ThemeColorEngine.chromaLabel(draftChroma)} · $draftChroma%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                val activePreset = ThemeColorEngine.chromaPresets
                    .minByOrNull { abs(it.first - draftChroma) }
                    ?.takeIf { abs(it.first - draftChroma) <= 4 }
                    ?.first
                AppSegmentedChoiceRow(
                    options = ThemeColorEngine.chromaPresets,
                    selected = activePreset ?: -1,
                    onSelect = { pct ->
                        draftChroma = pct
                        onChangeChromaPercent(pct)
                    }
                )
                Slider(
                    value = draftChroma.toFloat(),
                    onValueChange = {
                        draftChroma = it.roundToInt().coerceIn(
                            ThemeColorEngine.MIN_CHROMA_PERCENT,
                            ThemeColorEngine.MAX_CHROMA_PERCENT
                        )
                    },
                    onValueChangeFinished = { onChangeChromaPercent(draftChroma) },
                    valueRange = ThemeColorEngine.MIN_CHROMA_PERCENT.toFloat()..ThemeColorEngine.MAX_CHROMA_PERCENT.toFloat()
                )
            }

            // 对比度 & AMOLED 纯黑深色
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("对比度", style = MaterialTheme.typography.labelLarge)
                AppSegmentedChoiceRow(
                    options = AppThemeContrast.entries.map { it to it.displayName },
                    selected = draftContrast,
                    onSelect = { c ->
                        draftContrast = c
                        onChangeContrast(c)
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("深色模式纯黑背景", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "OLED 屏幕在深色下使用纯黑底色",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = draftAmoled,
                        onCheckedChange = { checked ->
                            draftAmoled = checked
                            onChangeAmoled(checked)
                        }
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            // 自定义主色：图片取色 + 12 款色卡 + 色相条 + Hex 输入
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("自定义主色", style = MaterialTheme.typography.labelLarge)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!scheduleBgUri.isNullOrBlank()) {
                            TextButton(
                                onClick = {
                                    runCatching { Uri.parse(scheduleBgUri) }.getOrNull()?.let(::extractFromUri)
                                }
                            ) {
                                Text("取壁纸色", maxLines = 1, softWrap = false)
                            }
                        }
                        AppCompactTonalButton(
                            text = "从图片取色",
                            onClick = { imagePickerLauncher.launch("image/*") }
                        )
                    }
                }

                if (extractedColors.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "已提取",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        extractedColors.forEach { argb ->
                            val selected = draftPalette == AppThemePalette.CUSTOM &&
                                (draftSeedHex and 0x00FFFFFFL) == (argb and 0x00FFFFFFL)
                            val checkTint = if (ThemeColorEngine.relativeLuminance(argb) > 0.42) Color(0xFF1A1A1A) else Color.White
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                                        shape = CircleShape
                                    )
                                    .clickable { applyPickedSeed(argb) },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = checkTint,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ThemeColorEngine.curatedSwatches.chunked(6).forEach { rowSwatches ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            rowSwatches.forEach { swatch ->
                                val selected = draftPalette == AppThemePalette.CUSTOM &&
                                    (draftSeedHex and 0x00FFFFFFL) == (swatch.argb and 0x00FFFFFFL)
                                val displayArgb = ThemeColorEngine.scaleArgbChroma(swatch.argb, draftChroma)
                                val checkTint = if (ThemeColorEngine.relativeLuminance(displayArgb) > 0.42) {
                                    Color(0xFF1A1A1A)
                                } else {
                                    Color.White
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { applyPickedSeed(swatch.argb) }
                                        .padding(horizontal = 2.dp, vertical = 2.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(Color(displayArgb))
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.onSurface
                                                } else {
                                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                                                },
                                                shape = CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = swatch.name,
                                                tint = checkTint,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        swatch.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }

                // 色相滑块 + 光谱色带
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("色相", style = MaterialTheme.typography.labelMedium)
                        Text(
                            "${draftHue.roundToInt()}°",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Brush.horizontalGradient(spectrumColors))
                    )
                    Slider(
                        value = draftHue,
                        onValueChange = { hue ->
                            draftHue = hue
                            val nextSeed = ThemeColorEngine.withHue(draftSeedHex, hue)
                            draftPalette = AppThemePalette.CUSTOM
                            draftSeedHex = nextSeed
                            hexInput = ThemeColorEngine.formatHexRgb(nextSeed)
                            hexError = false
                        },
                        onValueChangeFinished = {
                            onSelectCustomSeed(draftSeedHex)
                        },
                        valueRange = 0f..360f
                    )
                }

                // Hex 精确色值输入
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { raw ->
                            hexInput = raw.uppercase().take(7)
                            hexError = false
                        },
                        label = { Text("色值") },
                        placeholder = { Text("#5B7C99") },
                        singleLine = true,
                        isError = hexError,
                        supportingText = if (hexError) {
                            { Text("格式如 #5B7C99") }
                        } else null,
                        modifier = Modifier.weight(1f)
                    )
                    AppCompactTonalButton(
                        text = "应用",
                        onClick = {
                            val parsed = ThemeColorEngine.parseHexColorOrNull(hexInput)
                            if (parsed == null) {
                                hexError = true
                            } else {
                                applyPickedSeed(parsed)
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            AppPrimaryButton(
                text = "完成",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun extractSeedColorsFromUri(context: Context, uri: Uri): List<Long> {
    return runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        val maxDim = max(boundsOpts.outWidth, boundsOpts.outHeight)
        if (maxDim <= 0) return emptyList()

        var sample = 1
        while (maxDim / (sample * 2) >= 128) {
            sample *= 2
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return emptyList()

        val scaled = if (decoded.width > 96 || decoded.height > 96) {
            Bitmap.createScaledBitmap(decoded, 96, 96, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        val pixels = IntArray(scaled.width * scaled.height)
        scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
        scaled.recycle()
        ThemeColorEngine.extractSeedColorsFromPixels(pixels, maxColors = 4)
    }.getOrDefault(emptyList())
}
