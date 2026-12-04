package cn.wust.campus.ui.profile

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cn.wust.campus.BuildConfig
import cn.wust.campus.R
import cn.wust.campus.data.prefs.AppIconPreset
import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.data.prefs.AppThemeContrast
import cn.wust.campus.data.prefs.AppThemeMode
import cn.wust.campus.data.prefs.AppThemePalette
import cn.wust.campus.data.prefs.AppThemeStyle
import cn.wust.campus.data.prefs.FontScaleOption
import cn.wust.campus.data.prefs.LiveNotifyConfig
import cn.wust.campus.data.prefs.LiveNotifyPriority
import cn.wust.campus.data.prefs.OemLiveProfile
import cn.wust.campus.data.prefs.StartTab
import cn.wust.campus.data.prefs.SyncInterval
import cn.wust.campus.data.prefs.WidgetStyleConfig
import cn.wust.campus.devtools.DevTools
import cn.wust.campus.notify.LivePermissionState
import cn.wust.campus.ui.components.AppCompactTonalButton
import cn.wust.campus.ui.components.AppOutlinedButton
import cn.wust.campus.ui.components.AppPrimaryButton
import cn.wust.campus.ui.components.AppSegmentedChoiceRow
import cn.wust.campus.ui.components.AutoFitSingleLineText
import cn.wust.campus.ui.components.EqualActionButtonsRow
import cn.wust.campus.ui.components.UiTokens
import cn.wust.campus.ui.state.MainUiState
import cn.wust.campus.ui.theme.ThemeColorEngine
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppSettingsScreen(
    uiState: MainUiState,
    listState: LazyListState = rememberLazyListState(),
    onBack: () -> Unit,
    onOpenLiveNotify: () -> Unit,
    onOpenAboutCommunity: () -> Unit,
    onOpenDeveloperMode: () -> Unit,
    onSetThemeMode: (AppThemeMode) -> Unit,
    onSetThemePalette: (AppThemePalette) -> Unit,
    onSetCustomThemeSeed: (Long) -> Unit,
    onSetThemeChromaPercent: (Int) -> Unit,
    onSetThemeStyle: (AppThemeStyle) -> Unit,
    onSetThemeContrast: (AppThemeContrast) -> Unit,
    onSetAmoledPureBlack: (Boolean) -> Unit,
    onResetThemeCustomization: () -> Unit,
    onSetAppIcon: (AppIconPreset) -> Unit,
    onSetStartTab: (StartTab) -> Unit,
    onSetSyncInterval: (SyncInterval) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onCheckUpdate: () -> Unit,
    onSetAutoCheckUpdate: (Boolean) -> Unit,
    onSetUserExperienceProgram: (Boolean) -> Unit,
    onSetShowStudentInfo: (Boolean) -> Unit = {},
    onSetLearningPlatformEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onReplayOnboarding: () -> Unit = {},
    onBuildBackupJson: () -> String,
    onRestoreBackupJson: (String) -> Unit,
    onClearCache: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var pendingRestoreJson by remember { mutableStateOf<String?>(null) }
    var showIconPicker by remember { mutableStateOf(false) }
    var showThemeCustomizer by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val json = onBuildBackupJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                onShowMessage("已导出本地备份文件")
            }.onFailure {
                onShowMessage("导出失败：${it.message}")
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.onSuccess { text ->
                if (!text.isNullOrBlank()) {
                    pendingRestoreJson = text
                }
            }.onFailure {
                onShowMessage("无法读取该文件")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("应用设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SettingsGroupCard("主题与启动页") {
                    Text("深浅外观", style = MaterialTheme.typography.labelLarge)
                    AppSegmentedChoiceRow(
                        options = listOf(
                            AppThemeMode.SYSTEM to "跟随系统",
                            AppThemeMode.LIGHT to "浅色",
                            AppThemeMode.DARK to "深色"
                        ),
                        selected = uiState.settings.themeMode,
                        onSelect = onSetThemeMode
                    )

                    Text("主题色板", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AppThemePalette.entries.forEach { pal ->
                            FilterChip(
                                selected = uiState.settings.themePalette == pal,
                                onClick = {
                                    onSetThemePalette(pal)
                                    if (pal == AppThemePalette.CUSTOM) {
                                        showThemeCustomizer = true
                                    }
                                },
                                label = { Text(pal.displayName, maxLines = 1, softWrap = false) }
                            )
                        }
                    }

                    val chroma = uiState.settings.themeChromaPercent
                    val style = uiState.settings.themeStyle
                    val summaryParts = buildList {
                        if (uiState.settings.themePalette == AppThemePalette.CUSTOM) {
                            add(ThemeColorEngine.formatHexRgb(uiState.settings.customThemeSeedHex))
                        }
                        if (style != AppThemeStyle.TONAL_SPOT) {
                            add(style.displayName)
                        }
                        if (chroma < ThemeColorEngine.MAX_CHROMA_PERCENT) {
                            add("${ThemeColorEngine.chromaLabel(chroma)} $chroma%")
                        }
                        if (uiState.settings.themeContrast != AppThemeContrast.DEFAULT) {
                            add(uiState.settings.themeContrast.displayName)
                        }
                        if (uiState.settings.amoledPureBlack) {
                            add("纯黑")
                        }
                    }
                    val colorSummary = summaryParts.joinToString(" · ").ifBlank { "默认" }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showThemeCustomizer = true }
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "色彩调节",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false
                        )
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .border(2.dp, MaterialTheme.colorScheme.primaryContainer, CircleShape)
                            )
                            Text(
                                colorSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showIconPicker = true }
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("应用图标", style = MaterialTheme.typography.labelLarge)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconThumb(
                                preset = uiState.settings.appIcon,
                                size = 28.dp,
                                cornerRadius = 7.dp
                            )
                            Text(
                                uiState.settings.appIcon.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Text("启动默认页面", style = MaterialTheme.typography.labelLarge)
                    AppSegmentedChoiceRow(
                        options = StartTab.entries.map { it to it.displayName },
                        selected = uiState.settings.startTab,
                        onSelect = onSetStartTab
                    )
                }
            }

            item {
                Card(
                    shape = UiTokens.CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenLiveNotify)
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            // 仅在入口处标注一次「实况通知（灵动岛）」
                            Text("实况通知（灵动岛）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (uiState.settings.liveNotify.enabled) "已开启" else "已关闭",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }

            item(key = "enabled_platforms") {
                SettingsGroupCard("启用的学习平台") {
                    Text(
                        "关闭用不到的平台后，「我的」和「今日」不再显示对应入口与待办，后台也不会同步",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    cn.wust.campus.platforms.PlatformCatalog.learningPlatforms.forEach { platform ->
                        SettingsSwitchRow(
                            title = platform.displayName,
                            checked = platform.id in uiState.settings.enabledLearningPlatforms
                        ) { enabled ->
                            onSetLearningPlatformEnabled(platform.id, enabled)
                        }
                    }
                }
            }

            item {
                SettingsGroupCard("提醒与自动同步") {
                    Text("自动同步频率", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SyncInterval.entries.forEach { interval ->
                            FilterChip(
                                selected = uiState.settings.syncInterval == interval,
                                onClick = { onSetSyncInterval(interval) },
                                label = { Text(interval.displayName, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                    Text(
                        text = if (uiState.settings.syncInterval == SyncInterval.MANUAL) {
                            "不后台联网，已导入的课表、成绩和待办倒计时都能离线用"
                        } else {
                            cn.wust.campus.domain.OfflineSyncPolicy.AUTO_SYNC_POWER_SAVE_NOTE
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (uiState.settings.syncInterval != SyncInterval.MANUAL) {
                        SettingsSwitchRow(
                            title = "仅在 Wi-Fi 下自动同步",
                            checked = uiState.settings.wifiOnlySync
                        ) { v -> onUpdateSettings { it.copy(wifiOnlySync = v) } }
                    }
                    SettingsSwitchRow(
                        title = "待办截止前 24 小时提醒",
                        checked = uiState.settings.notify24h
                    ) { v -> onUpdateSettings { it.copy(notify24h = v) } }
                    SettingsSwitchRow(
                        title = "待办截止前 3 小时提醒",
                        checked = uiState.settings.notify3h
                    ) { v -> onUpdateSettings { it.copy(notify3h = v) } }
                }
            }

            item {
                SettingsGroupCard("本地备份与恢复") {
                    Text(
                        "包含课表、作息、手动待办与外观设置，不含账号凭证及姓名学号",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (uiState.settings.lastBackupTime.isNotBlank()) {
                        Text(
                            "最近导出：${uiState.settings.lastBackupTime}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    EqualActionButtonsRow(
                        primaryText = "导出备份",
                        onPrimaryClick = { exportBackupLauncher.launch("xiaoke-backup.json") },
                        secondaryText = "从备份恢复",
                        onSecondaryClick = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) }
                    )
                    HorizontalDivider()
                    AppOutlinedButton(
                        text = "清理本地缓存",
                        onClick = onClearCache,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item(key = "update_and_privacy") {
                SettingsGroupCard("更新与隐私") {
                    SettingsSwitchRow(
                        title = "在「我的」页面显示姓名与学号",
                        subtitle = "仅加密保存在本机，不写入备份文件",
                        checked = uiState.settings.showStudentInfo,
                        onCheckedChange = onSetShowStudentInfo
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !uiState.isCheckingUpdate, onClick = onCheckUpdate)
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("检查更新", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                text = when {
                                    uiState.isCheckingUpdate -> "正在检查新版本..."
                                    uiState.availableUpdate != null -> "发现新版本 v${uiState.availableUpdate.latestVersionName}"
                                    else -> "当前版本 v${BuildConfig.VERSION_NAME}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        when {
                            uiState.isCheckingUpdate -> {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            uiState.availableUpdate != null -> {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "新版本",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            else -> {
                                Icon(
                                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    SettingsSwitchRow(
                        title = "自动检查更新",
                        subtitle = "每天最多静默检查一次，不强制弹窗",
                        checked = uiState.settings.autoCheckUpdate,
                        onCheckedChange = onSetAutoCheckUpdate
                    )

                    SettingsSwitchRow(
                        title = "用户体验改进计划",
                        subtitle = "附带匿名去重标识与系统版本，用于统计活跃人数",
                        checked = uiState.settings.userExperienceProgram,
                        onCheckedChange = onSetUserExperienceProgram
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onReplayOnboarding)
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "使用与隐私引导",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "了解本机加密机制与主页功能指引",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showPrivacyDialog = true }
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "查看隐私保护说明",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (DevTools.isEnabled) {
                item(key = "dev_mode_entry") {
                    Card(
                        shape = UiTokens.CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenDeveloperMode)
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "开发者模式（Debug）",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    "查看与导出运行日志、所有网络请求 HAR 1.2 / JSON 与 ZIP 调试包",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    shape = UiTokens.CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenAboutCommunity)
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIconThumb(
                            preset = uiState.settings.appIcon,
                            size = 38.dp,
                            cornerRadius = 10.dp
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "官方社区与开源仓库 · v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showIconPicker) {
        AppIconPickerSheet(
            currentPreset = uiState.settings.appIcon,
            onDismiss = { showIconPicker = false },
            onApply = { picked ->
                showIconPicker = false
                onSetAppIcon(picked)
            }
        )
    }

    if (showThemeCustomizer) {
        ThemeCustomizationSheet(
            themeMode = uiState.settings.themeMode,
            currentPalette = uiState.settings.themePalette,
            currentSeedHex = uiState.settings.customThemeSeedHex,
            currentChromaPercent = uiState.settings.themeChromaPercent,
            currentStyle = uiState.settings.themeStyle,
            currentContrast = uiState.settings.themeContrast,
            currentAmoled = uiState.settings.amoledPureBlack,
            scheduleBgUri = uiState.settings.scheduleStyle.customBgUri,
            onDismiss = { showThemeCustomizer = false },
            onSelectCustomSeed = onSetCustomThemeSeed,
            onChangeChromaPercent = onSetThemeChromaPercent,
            onChangeStyle = onSetThemeStyle,
            onChangeContrast = onSetThemeContrast,
            onChangeAmoled = onSetAmoledPureBlack,
            onResetTheme = onResetThemeCustomization
        )
    }

    if (showPrivacyDialog) {
        PrivacyProgramDialog(
            enabled = uiState.settings.userExperienceProgram,
            onDismiss = { showPrivacyDialog = false }
        )
    }

    pendingRestoreJson?.let { raw ->
        AlertDialog(
            onDismissRequest = { pendingRestoreJson = null },
            title = { Text("确认覆盖当前课表与设置") },
            text = {
                Text("恢复后会替换当前课表、作息、手动待办与外观设置，不影响账号登录。")
            },
            confirmButton = {
                Button(onClick = {
                    onRestoreBackupJson(raw)
                    pendingRestoreJson = null
                }) { Text("确认恢复") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreJson = null }) { Text("取消") }
            }
        )
    }
}

@Composable
internal fun AppIconThumb(
    preset: AppIconPreset,
    size: Dp,
    cornerRadius: Dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .drawBehind {
                val radius = max(this.size.width, this.size.height) * 1.05f
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color(preset.lightHex),
                            0.56f to Color(preset.bgHex),
                            1.0f to Color(preset.darkHex)
                        ),
                        center = Offset(this.size.width * 0.80f, this.size.height * 0.18f),
                        radius = radius
                    )
                )
            }
            .border(0.75.dp, Color.Black.copy(alpha = 0.08f), shape)
    ) {
        Image(
            painter = painterResource(R.drawable.app_icon_preview_fg),
            contentDescription = preset.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppIconPickerSheet(
    currentPreset: AppIconPreset,
    onDismiss: () -> Unit,
    onApply: (AppIconPreset) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draft by remember(currentPreset) { mutableStateOf(currentPreset) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "应用图标",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            // 桌面实景预览卡片
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AppIconThumb(
                            preset = draft,
                            size = 56.dp,
                            cornerRadius = 14.dp
                        )
                        Text(
                            stringResource(R.string.app_name),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            if (draft == AppIconPreset.MOSS) "${draft.displayName}（默认）" else draft.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "切换后桌面图标会在几秒内生效",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 8 款配色 4×2 网格
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppIconPreset.entries.chunked(4).forEach { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowPresets.forEach { item ->
                            val selected = item == draft
                            val isCurrent = item == currentPreset
                            Surface(
                                onClick = { draft = item },
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                    }
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(contentAlignment = Alignment.TopEnd) {
                                        AppIconThumb(
                                            preset = item,
                                            size = 46.dp,
                                            cornerRadius = 11.dp
                                        )
                                        if (isCurrent) {
                                            Box(
                                                modifier = Modifier
                                                    .offset(x = 3.dp, y = (-3).dp)
                                                    .size(16.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "当前图标",
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                            }
                                        }
                                    }
                                    AutoFitSingleLineText(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消", maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = { onApply(draft) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("应用图标", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LiveNotificationSettingsScreen(
    config: LiveNotifyConfig,
    appIcon: AppIconPreset,
    themePrimaryArgb: Long,
    permissionState: LivePermissionState,
    onBack: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onOpenPromotedSettings: () -> Unit,
    onUpdateConfig: ((LiveNotifyConfig) -> LiveNotifyConfig) -> Unit,
    onPickCustomImage: (Uri) -> Unit,
    onClearCustomImage: () -> Unit,
    onTestLive: () -> Unit,
    onTestFallback: () -> Unit,
    onCancelAll: () -> Unit
) {
    val context = LocalContext.current
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        onRefreshPermissions()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        onRefreshPermissions()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("实况通知") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                LiveIslandPreviewCard(
                    config = config,
                    appIcon = appIcon,
                    themePrimaryArgb = themePrimaryArgb,
                    onSendPreview = onTestLive
                )
            }

            item {
                LiveIslandStyleCustomizerCard(
                    config = config,
                    themePrimaryArgb = themePrimaryArgb,
                    onUpdateConfig = onUpdateConfig,
                    onPickCustomImage = onPickCustomImage,
                    onClearCustomImage = onClearCustomImage
                )
            }

            item {
                SettingsGroupCard("状态与触发条件") {
                    SettingsSwitchRow(
                        title = "开启实况通知",
                        subtitle = "在上课前和紧急待办临近时持续展示倒计时与进度",
                        checked = config.enabled
                    ) { v -> onUpdateConfig { it.copy(enabled = v) } }

                    Text("课前提醒提前时间", style = MaterialTheme.typography.labelLarge)
                    AppSegmentedChoiceRow(
                        options = listOf(15 to "15 分钟", 30 to "30 分钟", 45 to "45 分钟"),
                        selected = config.leadMinutes,
                        onSelect = { mins -> onUpdateConfig { it.copy(leadMinutes = mins) } }
                    )

                    SettingsSwitchRow(
                        title = "显示课中进度",
                        checked = config.inClassProgress
                    ) { v -> onUpdateConfig { it.copy(inClassProgress = v) } }

                    Text("进度刷新频率", style = MaterialTheme.typography.labelLarge)
                    AppSegmentedChoiceRow(
                        options = cn.wust.campus.data.prefs.LiveRefreshMode.entries.map { it to it.displayName },
                        selected = config.refreshMode,
                        onSelect = { mode -> onUpdateConfig { it.copy(refreshMode = mode) } }
                    )
                    Text(
                        config.refreshMode.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    SettingsSwitchRow(
                        title = "6 小时内紧急待办提醒",
                        checked = config.urgentTodoAlert
                    ) { v -> onUpdateConfig { it.copy(urgentTodoAlert = v) } }
                }
            }

            item {
                SettingsGroupCard("并发优先级") {
                    Text(
                        "同时出现课前提醒与紧急待办时，优先展示哪一条（通知栏内仍可一键切换）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LiveNotifyPriority.entries.forEach { p ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onUpdateConfig { it.copy(priority = p) } },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = config.priority == p,
                                onClick = { onUpdateConfig { it.copy(priority = p) } }
                            )
                            Text(p.displayName, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            item {
                SettingsGroupCard("显示兼容") {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OemLiveProfile.entries.forEach { profile ->
                            FilterChip(
                                selected = config.oemProfile == profile,
                                onClick = { onUpdateConfig { it.copy(oemProfile = profile) } },
                                label = { Text(profile.label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            config.oemProfile.fallbackNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    SettingsSwitchRow(
                        title = "顶部胶囊不可用时，改用通知栏提醒",
                        checked = config.fallbackOngoing
                    ) { v -> onUpdateConfig { it.copy(fallbackOngoing = v) } }
                    SettingsSwitchRow(
                        title = "手环与手表兼容模式",
                        subtitle = "改用标准通知，方便手表和手环同步",
                        checked = config.wearableCompat
                    ) { v -> onUpdateConfig { it.copy(wearableCompat = v) } }
                }
            }

            item {
                SettingsGroupCard("系统权限检查") {
                    PermissionStatusRow(
                        title = "通知权限",
                        granted = permissionState.notificationGranted,
                        onAction = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    )
                                }
                            }
                        }
                    )
                    if (permissionState.isAndroid16OrAbove) {
                        PermissionStatusRow(
                            title = "实时通知权限（顶部胶囊 / 流体云）",
                            granted = permissionState.promotedNotificationGranted,
                            onAction = onOpenPromotedSettings
                        )
                    }
                    PermissionStatusRow(
                        title = "精确闹钟权限（准时课前提醒）",
                        granted = permissionState.exactAlarmGranted,
                        onAction = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                                }
                            }
                        }
                    )
                    PermissionStatusRow(
                        title = "后台无限制（防系统清理）",
                        granted = permissionState.batteryUnrestricted,
                        onAction = {
                            val openedBatteryList = runCatching {
                                val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                if (batteryIntent.resolveActivity(context.packageManager) != null) {
                                    context.startActivity(batteryIntent)
                                    true
                                } else {
                                    false
                                }
                            }.getOrDefault(false)
                            if (!openedBatteryList) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                            .setData(Uri.fromParts("package", context.packageName, null))
                                    )
                                }
                            }
                        }
                    )
                }
            }

            item {
                SettingsGroupCard("即时测试") {
                    EqualActionButtonsRow(
                        primaryText = "发送实况通知",
                        onPrimaryClick = onTestLive,
                        secondaryText = "通知栏回退",
                        onSecondaryClick = onTestFallback
                    )
                    AppOutlinedButton(
                        text = "收起当前通知",
                        onClick = onCancelAll,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    granted: Boolean,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (granted) {
            Text("已开启", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
        } else {
            AppCompactTonalButton(text = "去开启", onClick = onAction)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetSettingsScreen(
    style: WidgetStyleConfig,
    onBack: () -> Unit,
    onUpdateStyle: ((WidgetStyleConfig) -> WidgetStyleConfig) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("桌面小组件") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SettingsGroupCard("2×1 简洁下节课预览") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = (style.alphaPercent / 100f).coerceIn(0.4f, 1f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("小科 · 下一节课", style = MaterialTheme.typography.labelSmall)
                            Text("操作系统", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (style.hideLocation) "14:00 - 15:40" else "14:00 - 15:40 · 教一 1205",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            item {
                SettingsGroupCard("4×2 今日议程预览") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = (style.alphaPercent / 100f).coerceIn(0.4f, 1f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("今日课程与紧急待办", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (style.hideLocation) "08:20 数据结构" else "08:20 数据结构 · 教一 1203",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                if (style.hideLocation) "14:00 操作系统" else "14:00 操作系统 · 教一 1205",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text("紧急待办：学习通 · 操作系统实验二报告", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            item {
                SettingsGroupCard("独立外观设置") {
                    SliderSettingRow("背景不透明度：${style.alphaPercent}%", style.alphaPercent.toFloat(), 45f..100f) { v ->
                        onUpdateStyle { it.copy(alphaPercent = v.roundToInt()) }
                    }

                    Text("独立明暗", style = MaterialTheme.typography.labelLarge)
                    AppSegmentedChoiceRow(
                        options = listOf("follow" to "跟随应用", "light" to "浅色", "dark" to "深色"),
                        selected = style.themeMode,
                        onSelect = { k -> onUpdateStyle { it.copy(themeMode = k) } }
                    )

                    Text("小组件字号", style = MaterialTheme.typography.labelLarge)
                    AppSegmentedChoiceRow(
                        options = FontScaleOption.entries.map { it to it.displayName },
                        selected = style.fontScale,
                        onSelect = { opt -> onUpdateStyle { it.copy(fontScale = opt) } }
                    )

                    SettingsSwitchRow(
                        title = "隐藏教室地点以精简版面",
                        checked = style.hideLocation
                    ) { v -> onUpdateStyle { it.copy(hideLocation = v) } }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "在手机桌面长按空白处，进入「小组件」即可添加「下节课 (2×1)」或「今日议程 (4×2)」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
