package cn.wust.campus.ui.profile

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.wust.campus.data.prefs.AppIconPreset
import cn.wust.campus.data.prefs.LiveIslandAccent
import cn.wust.campus.data.prefs.LiveIslandChipMode
import cn.wust.campus.data.prefs.LiveIslandIcon
import cn.wust.campus.data.prefs.LiveIslandLargeIconMode
import cn.wust.campus.data.prefs.LiveIslandProgressStyle
import cn.wust.campus.data.prefs.LiveIslandTrackerMode
import cn.wust.campus.data.prefs.LiveNotifyConfig
import cn.wust.campus.notify.LiveEventPayload
import cn.wust.campus.notify.LiveIslandIconRenderer
import cn.wust.campus.notify.LiveIslandStyleResolver
import cn.wust.campus.ui.components.AppCompactTonalButton
import cn.wust.campus.ui.components.AppSegmentedChoiceRow
import cn.wust.campus.ui.components.AutoFitSingleLineText
import java.io.File

@Composable
internal fun LiveIslandPreviewCard(
    config: LiveNotifyConfig,
    appIcon: AppIconPreset,
    themePrimaryArgb: Long,
    onSendPreview: () -> Unit
) {
    val samplePayload = remember {
        LiveEventPayload(
            id = "preview",
            tag = "课前提醒",
            title = "操作系统",
            subtitle = "教一 1205 · 14:00 上课",
            badge = "25 分钟后",
            progressPercent = 42,
            isUrgentTodo = false,
            location = "教一 1205"
        )
    }
    val chipText = remember(config.chipMode) {
        LiveIslandStyleResolver.formatChipText(config.chipMode, samplePayload)
    }
    val accentArgb = remember(config.accent, themePrimaryArgb) {
        LiveIslandStyleResolver.resolveAccentArgb(config, isUrgentTodo = false, themePrimaryArgb = themePrimaryArgb)
    }
    val accentColor = Color(accentArgb)
    val (segments, points) = remember(config.progressStyle, accentArgb) {
        LiveIslandStyleResolver.buildSegmentSpecs(config.progressStyle, accentArgb)
    }
    val customBitmap = remember(config.customLargeIconPath, config.largeIconMode) {
        val path = config.customLargeIconPath
        if (config.largeIconMode == LiveIslandLargeIconMode.CUSTOM_IMAGE && !path.isNullOrBlank() && File(path).exists()) {
            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
        } else null
    }
    val iconRes = LiveIslandIconRenderer.smallIconRes(config.capsuleIcon)

    SettingsGroupCard("实时预览") {
        // 顶部状态栏胶囊预览
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xFF15171B),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = config.capsuleIcon.displayName,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        chipText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // 展开实况卡片预览
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            "小科 · ${samplePayload.tag}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        chipText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            samplePayload.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            LiveIslandStyleResolver.formatExpandedContentText(samplePayload),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    when (config.largeIconMode) {
                        LiveIslandLargeIconMode.NONE -> Unit
                        LiveIslandLargeIconMode.APP_ICON -> AppIconThumb(
                            preset = appIcon,
                            size = 42.dp,
                            cornerRadius = 11.dp
                        )
                        LiveIslandLargeIconMode.TINTED_BADGE -> Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(accentColor),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(iconRes),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        LiveIslandLargeIconMode.CUSTOM_IMAGE -> {
                            if (customBitmap != null) {
                                Image(
                                    bitmap = customBitmap,
                                    contentDescription = "相册图标",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(11.dp))
                                )
                            } else {
                                AppIconThumb(
                                    preset = appIcon,
                                    size = 42.dp,
                                    cornerRadius = 11.dp
                                )
                            }
                        }
                    }
                }

                // 进度条与滑块图标预览
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    val trackWidth = maxWidth
                    val progressFraction = 0.42f
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        horizontalArrangement = Arrangement.spacedBy(if (segments.size > 1) 2.dp else 0.dp)
                    ) {
                        segments.forEachIndexed { idx, (len, segArgb) ->
                            val active = idx == 0 || (idx == 1 && progressFraction > 0.35f)
                            Box(
                                modifier = Modifier
                                    .weight(len.toFloat())
                                    .height(6.dp)
                                    .background(
                                        if (active) Color(segArgb) else Color(segArgb).copy(alpha = 0.25f)
                                    )
                            )
                        }
                    }

                    points.forEach { (pos, ptArgb) ->
                        val pxOffset = (trackWidth * (pos / 100f) - 4.dp).coerceAtLeast(0.dp)
                        Box(
                            modifier = Modifier
                                .offset(x = pxOffset)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(ptArgb))
                                .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
                        )
                    }

                    when (config.trackerMode) {
                        LiveIslandTrackerMode.NONE -> Unit
                        LiveIslandTrackerMode.DOT -> {
                            val trackerX = (trackWidth * progressFraction - 7.dp).coerceAtLeast(0.dp)
                            Box(
                                modifier = Modifier
                                    .offset(x = trackerX)
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(accentColor)
                                    .border(2.dp, Color.White, CircleShape)
                            )
                        }
                        LiveIslandTrackerMode.CAPSULE_ICON -> {
                            val trackerX = (trackWidth * progressFraction - 10.dp).coerceAtLeast(0.dp)
                            Box(
                                modifier = Modifier
                                    .offset(x = trackerX)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(accentColor)
                                    .border(1.5.dp, Color.White, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(iconRes),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            AppCompactTonalButton(text = "发送实况预览", onClick = onSendPreview)
        }
    }
}

@Composable
internal fun LiveIslandStyleCustomizerCard(
    config: LiveNotifyConfig,
    themePrimaryArgb: Long,
    onUpdateConfig: ((LiveNotifyConfig) -> LiveNotifyConfig) -> Unit,
    onPickCustomImage: (Uri) -> Unit,
    onClearCustomImage: () -> Unit
) {
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            onPickCustomImage(uri)
        }
    }

    val isDefaultStyle = config.capsuleIcon == LiveIslandIcon.CALENDAR &&
        config.largeIconMode == LiveIslandLargeIconMode.APP_ICON &&
        config.chipMode == LiveIslandChipMode.COUNTDOWN &&
        config.accent == LiveIslandAccent.FOLLOW_THEME &&
        config.progressStyle == LiveIslandProgressStyle.SOLID &&
        config.trackerMode == LiveIslandTrackerMode.CAPSULE_ICON

    SettingsGroupCard("胶囊与卡片样式") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("胶囊图标", style = MaterialTheme.typography.labelLarge)
            if (!isDefaultStyle) {
                TextButton(
                    onClick = {
                        onUpdateConfig {
                            it.copy(
                                capsuleIcon = LiveIslandIcon.CALENDAR,
                                largeIconMode = LiveIslandLargeIconMode.APP_ICON,
                                chipMode = LiveIslandChipMode.COUNTDOWN,
                                accent = LiveIslandAccent.FOLLOW_THEME,
                                progressStyle = LiveIslandProgressStyle.SOLID,
                                trackerMode = LiveIslandTrackerMode.CAPSULE_ICON
                            )
                        }
                    }
                ) {
                    Text("恢复默认", maxLines = 1, softWrap = false)
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LiveIslandIcon.entries.chunked(3).forEach { rowIcons ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowIcons.forEach { item ->
                        val selected = config.capsuleIcon == item
                        Surface(
                            onClick = { onUpdateConfig { it.copy(capsuleIcon = item) } },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                }
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(LiveIslandIconRenderer.smallIconRes(item)),
                                    contentDescription = item.displayName,
                                    tint = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                AutoFitSingleLineText(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        Text("胶囊文字", style = MaterialTheme.typography.labelLarge)
        AppSegmentedChoiceRow(
            options = LiveIslandChipMode.entries.map { it to it.displayName },
            selected = config.chipMode,
            onSelect = { mode -> onUpdateConfig { it.copy(chipMode = mode) } }
        )

        Text("展开卡片图标", style = MaterialTheme.typography.labelLarge)
        AppSegmentedChoiceRow(
            options = LiveIslandLargeIconMode.entries.map { it to it.displayName },
            selected = config.largeIconMode,
            onSelect = { mode -> onUpdateConfig { it.copy(largeIconMode = mode) } }
        )

        if (config.largeIconMode == LiveIslandLargeIconMode.CUSTOM_IMAGE) {
            val hasCustomImg = !config.customLargeIconPath.isNullOrBlank() && File(config.customLargeIconPath).exists()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (hasCustomImg) "已选本地图片" else "未选择图片，将暂用应用图标",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasCustomImg) {
                        TextButton(onClick = onClearCustomImage) {
                            Text("清除", maxLines = 1, softWrap = false)
                        }
                    }
                    AppCompactTonalButton(
                        text = if (hasCustomImg) "更换图片" else "选择图片",
                        onClick = { imagePickerLauncher.launch("image/*") }
                    )
                }
            }
        }

        Text("进度条配色", style = MaterialTheme.typography.labelLarge)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LiveIslandAccent.entries.chunked(4).forEach { rowAccents ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    rowAccents.forEach { acc ->
                        val selected = config.accent == acc
                        val swatchColor = Color(acc.colorHex ?: themePrimaryArgb)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onUpdateConfig { it.copy(accent = acc) } }
                                .padding(horizontal = 2.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = acc.displayName,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            AutoFitSingleLineText(
                                text = acc.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    repeat(4 - rowAccents.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Text("进度条样式", style = MaterialTheme.typography.labelLarge)
        AppSegmentedChoiceRow(
            options = LiveIslandProgressStyle.entries.map { it to it.displayName },
            selected = config.progressStyle,
            onSelect = { st -> onUpdateConfig { it.copy(progressStyle = st) } }
        )

        Text("进度滑块图标", style = MaterialTheme.typography.labelLarge)
        AppSegmentedChoiceRow(
            options = LiveIslandTrackerMode.entries.map { it to it.displayName },
            selected = config.trackerMode,
            onSelect = { tm -> onUpdateConfig { it.copy(trackerMode = tm) } }
        )
    }
}
