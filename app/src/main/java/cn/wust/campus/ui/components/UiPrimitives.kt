package cn.wust.campus.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

object UiTokens {
    val ButtonHeight = 44.dp
    val CompactButtonHeight = 36.dp
    val ButtonShape = RoundedCornerShape(14.dp)
    val CompactButtonShape = RoundedCornerShape(12.dp)
    val CardShape = RoundedCornerShape(20.dp)
    val SmallCardShape = RoundedCornerShape(16.dp)
    val ZeroInsets = WindowInsets(0, 0, 0, 0)
}

@Composable
fun AutoFitSingleLineText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.labelMedium,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign = TextAlign.Center,
    minFontSize: TextUnit = 9.5.sp
) {
    val baseSize = if (style.fontSize.isSpecified) style.fontSize else 12.sp
    var currentSize by remember(text, baseSize) { mutableStateOf(baseSize) }
    var readyToDraw by remember(text, baseSize) { mutableStateOf(false) }

    Text(
        text = text,
        style = style.copy(fontSize = currentSize),
        color = color,
        fontWeight = fontWeight,
        textAlign = textAlign,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.drawWithContent {
            if (readyToDraw) drawContent()
        },
        onTextLayout = { result ->
            if (result.hasVisualOverflow && currentSize > minFontSize) {
                val nextSize = (currentSize.value * 0.9f).coerceAtLeast(minFontSize.value).sp
                if (nextSize < currentSize) {
                    currentSize = nextSize
                } else {
                    readyToDraw = true
                }
            } else {
                readyToDraw = true
            }
        }
    )
}

@Composable
fun AppPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = UiTokens.ButtonShape,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        modifier = modifier.height(UiTokens.ButtonHeight)
    ) {
        AutoFitSingleLineText(
            text = text,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
fun AppOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = UiTokens.ButtonShape,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        modifier = modifier.height(UiTokens.ButtonHeight)
    ) {
        AutoFitSingleLineText(
            text = text,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
fun AppCompactTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shape = UiTokens.CompactButtonShape,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        modifier = modifier
            .height(UiTokens.CompactButtonHeight)
            .widthIn(min = 72.dp)
    ) {
        AutoFitSingleLineText(
            text = text,
            style = MaterialTheme.typography.labelMedium
        )
    }
}

@Composable
fun EqualActionButtonsRow(
    primaryText: String,
    onPrimaryClick: () -> Unit,
    secondaryText: String,
    onSecondaryClick: () -> Unit,
    modifier: Modifier = Modifier,
    primaryEnabled: Boolean = true,
    secondaryEnabled: Boolean = true
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AppPrimaryButton(
            text = primaryText,
            onClick = onPrimaryClick,
            enabled = primaryEnabled,
            modifier = Modifier.weight(1f)
        )
        AppOutlinedButton(
            text = secondaryText,
            onClick = onSecondaryClick,
            enabled = secondaryEnabled,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * 紧凑型 Material 3 胶囊分段选择条：
 * 相比原生 SegmentedButton 固定 24dp 左右内边距导致 4 项中文选项截断为「应用... / 配色...」，
 * 此处为 4 项及以上自动收紧至 4dp 横向留白并配合 AutoFitSingleLineText，保证各类屏宽与系统大字号下完整呈现。
 */
@Composable
fun <T> AppSegmentedChoiceRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return
    val horizontalPadding = if (options.size >= 4) 4.dp else 8.dp
    val borderColor = MaterialTheme.colorScheme.outline

    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, (value, label) ->
                val isSelected = value == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
                        )
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelect(value) }
                        )
                        .padding(horizontal = horizontalPadding),
                    contentAlignment = Alignment.Center
                ) {
                    AutoFitSingleLineText(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
                if (index < options.lastIndex) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(borderColor)
                    )
                }
            }
        }
    }
}

/**
 * 紧凑型标签栏：
 * Material 3 原生 Tab(text = ...) 内置 32dp 水平留白，在 360dp 屏 3 栏标签中会把「毕业学分 (0)」截断为「毕业学...」。
 * 此组件使用自定义 content 槽（仅保留 4dp 水平留白）+ AutoFitSingleLineText，确保所有标签及计数完整可读。
 */
@Composable
fun AppCompactTabRow(
    selectedTabIndex: Int,
    tabs: List<String>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (tabs.isEmpty()) return
    TabRow(
        selectedTabIndex = selectedTabIndex.coerceIn(0, tabs.lastIndex),
        modifier = modifier.fillMaxWidth()
    ) {
        tabs.forEachIndexed { index, title ->
            val selected = index == selectedTabIndex
            Tab(
                selected = selected,
                onClick = { onSelect(index) }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AutoFitSingleLineText(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

/**
 * 等宽星期选择行：单屏完整展示 5 天或 7 天，避免 FilterChip 横向滚动裁切「周六 / 周日 / 周五」。
 */
@Composable
fun AppWeekdayPillRow(
    selectedDay: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    days: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
    prefixWeekChar: Boolean = false
) {
    val labels = arrayOf("", "一", "二", "三", "四", "五", "六", "日")
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        days.forEach { dow ->
            val selected = dow == selectedDay
            val text = if (prefixWeekChar) "周${labels[dow]}" else labels[dow]
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
                border = if (selected) null else BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clickable { onSelect(dow) }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
