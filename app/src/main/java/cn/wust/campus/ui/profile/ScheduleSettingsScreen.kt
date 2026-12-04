package cn.wust.campus.ui.profile

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseWeekEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.HolidayRuleEntity
import cn.wust.campus.data.db.PeriodTimeEntity
import cn.wust.campus.data.db.ScheduleTweakEntity
import cn.wust.campus.data.prefs.AppThemeMode
import cn.wust.campus.data.prefs.CoursePalettePreset
import cn.wust.campus.data.prefs.FontScaleOption
import cn.wust.campus.data.prefs.ScheduleStyleConfig
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.domain.DayTweakMode
import cn.wust.campus.domain.HolidayNoticeParser
import cn.wust.campus.domain.HolidayRangeGrouper
import cn.wust.campus.domain.HolidayRuleGroup
import cn.wust.campus.domain.ParsedHolidayNoticeResult
import cn.wust.campus.domain.ScheduleCourseCardFormatter
import cn.wust.campus.domain.ScheduleDateUtils
import cn.wust.campus.ui.components.AppCompactTabRow
import cn.wust.campus.domain.ScheduleTweakEngine
import cn.wust.campus.domain.TweakKind
import cn.wust.campus.ui.components.AppCompactTonalButton
import cn.wust.campus.ui.components.AppOutlinedButton
import cn.wust.campus.ui.components.AppPrimaryButton
import cn.wust.campus.ui.components.AppSegmentedChoiceRow
import cn.wust.campus.ui.components.AppWeekdayPillRow
import cn.wust.campus.ui.components.UiTokens
import cn.wust.campus.ui.schedule.ScheduleBackgroundLayer
import cn.wust.campus.ui.schedule.ScheduleCourseCardContent
import cn.wust.campus.ui.schedule.SingleCourseTweakSheet
import cn.wust.campus.ui.state.MainUiState
import cn.wust.campus.ui.theme.CourseColorPalettes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleSettingsScreen(
    uiState: MainUiState,
    initialTab: Int = 0,
    onBack: () -> Unit,
    onSwitchTable: (String) -> Unit,
    onCreateTable: (String) -> Unit,
    onSetSemesterStart: (LocalDate?) -> Unit,
    onSetCurrentWeek: (Int?) -> Unit,
    onSetTotalWeeks: (Int) -> Unit,
    onSetFirstDayOfWeek: (Int) -> Unit,
    onToggleShowWeekend: (Boolean) -> Unit,
    onToggleShowNonCurrentWeek: (Boolean) -> Unit,
    onApplyCampusPreset: (String) -> Unit,
    onUpdatePeriod: (Int, String, String) -> Unit,
    onUpdateStyle: ((ScheduleStyleConfig) -> ScheduleStyleConfig) -> Unit,
    onSaveHolidayRange: (
        startDate: LocalDate,
        endDate: LocalDate,
        type: String,
        name: String,
        sourceDay: Int?,
        replaceIds: List<String>
    ) -> Unit,
    onDeleteHolidayGroup: (HolidayRuleGroup) -> Unit,
    onApplyParsedHolidayNotice: (ParsedHolidayNoticeResult) -> Unit,
    onTweakSingleCourse: (
        original: CourseWithWeeks,
        existingTweak: ScheduleTweakEntity?,
        fromWeek: Int,
        targetWeek: Int,
        targetDayOfWeek: Int,
        targetStartSection: Int,
        targetSectionSpan: Int,
        targetLocation: String,
        targetTeacher: String
    ) -> Unit,
    onCancelSingleCourseWeek: (
        original: CourseWithWeeks,
        existingTweak: ScheduleTweakEntity?,
        targetWeek: Int
    ) -> Unit,
    onApplyDayTweak: (
        mode: DayTweakMode,
        fromWeek: Int,
        fromDayOfWeek: Int,
        toWeek: Int,
        toDayOfWeek: Int,
        fromDateLabel: String,
        toDateLabel: String
    ) -> Unit,
    onRevertTweak: (ScheduleTweakEntity, Boolean) -> Unit,
    onRevertAllTweaks: () -> Unit,
    onExportIcs: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    var showNewTableDialog by remember { mutableStateOf(false) }
    var editingPeriod by remember { mutableStateOf<PeriodTimeEntity?>(null) }
    var showHolidayDialog by remember { mutableStateOf(false) }
    var editingHolidayGroup by remember { mutableStateOf<HolidayRuleGroup?>(null) }
    var lastHolidaySeedDate by remember { mutableStateOf<LocalDate?>(null) }
    var showNoticeImportDialog by remember { mutableStateOf(false) }
    var editingSingleTweak by remember { mutableStateOf<ScheduleTweakEntity?>(null) }

    val darkTheme = when (uiState.settings.themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val bgImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onUpdateStyle { it.copy(customBgUri = uri.toString(), bgPreset = "none") }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("课表设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            AppCompactTabRow(
                selectedTabIndex = selectedTab,
                tabs = listOf("学期", "作息", "外观", "调课"),
                onSelect = { selectedTab = it }
            )

            when (selectedTab) {
                0 -> SemesterSettingsTab(
                    uiState = uiState,
                    onSwitchTable = onSwitchTable,
                    onOpenNewTable = { showNewTableDialog = true },
                    onSetSemesterStart = onSetSemesterStart,
                    onSetCurrentWeek = onSetCurrentWeek,
                    onSetTotalWeeks = onSetTotalWeeks,
                    onSetFirstDayOfWeek = onSetFirstDayOfWeek,
                    onToggleShowWeekend = onToggleShowWeekend,
                    onToggleShowNonCurrentWeek = onToggleShowNonCurrentWeek,
                    onExportIcs = onExportIcs
                )
                1 -> PeriodsSettingsTab(
                    uiState = uiState,
                    onApplyCampusPreset = onApplyCampusPreset,
                    onEditPeriod = { editingPeriod = it }
                )
                2 -> AppearanceSettingsTab(
                    style = uiState.settings.scheduleStyle,
                    periods = uiState.periods,
                    showWeekend = uiState.settings.showWeekend,
                    darkTheme = darkTheme,
                    onUpdateStyle = onUpdateStyle,
                    onPickCustomImage = { bgImagePicker.launch(arrayOf("image/*")) }
                )
                3 -> TweakAndHolidayTab(
                    uiState = uiState,
                    onOpenNoticeImport = { showNoticeImportDialog = true },
                    onApplyDayTweak = onApplyDayTweak,
                    onEditSingleTweak = { editingSingleTweak = it },
                    onRevertTweak = onRevertTweak,
                    onRevertAllTweaks = onRevertAllTweaks,
                    onOpenAddHoliday = {
                        editingHolidayGroup = null
                        showHolidayDialog = true
                    },
                    onOpenEditHolidayGroup = { group ->
                        editingHolidayGroup = group
                        showHolidayDialog = true
                    },
                    onDeleteHolidayGroup = onDeleteHolidayGroup
                )
            }
        }
    }

    if (showNewTableDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewTableDialog = false },
            title = { Text("新建课表") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("课表名称") },
                    placeholder = { Text("例如：2026-2027 第二学期") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreateTable(name.trim())
                            showNewTableDialog = false
                        }
                    },
                    enabled = name.isNotBlank()
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showNewTableDialog = false }) { Text("取消") }
            }
        )
    }

    editingPeriod?.let { p ->
        var start by remember(p) { mutableStateOf(p.startTime) }
        var end by remember(p) { mutableStateOf(p.endTime) }
        AlertDialog(
            onDismissRequest = { editingPeriod = null },
            title = { Text("编辑第 ${p.number} 节时间") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = start,
                        onValueChange = { start = it },
                        label = { Text("上课时间 (HH:mm)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = end,
                        onValueChange = { end = it },
                        label = { Text("下课时间 (HH:mm)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val timeRegex = Regex("""^\d{2}:\d{2}$""")
                    if (timeRegex.matches(start.trim()) && timeRegex.matches(end.trim())) {
                        onUpdatePeriod(p.number, start.trim(), end.trim())
                        editingPeriod = null
                    }
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editingPeriod = null }) { Text("取消") }
            }
        )
    }

    editingSingleTweak?.let { tw ->
        val fallbackEntity = ScheduleTweakEngine.decodeSnapshot(tw.snapshotJson).singleCourseSnapshot?.toEntity()
            ?: CourseEntity(
                id = tw.tweakedCourseId ?: tw.originCourseId,
                tableId = tw.tableId,
                name = tw.courseName,
                teacher = tw.toTeacher.ifBlank { tw.fromTeacher },
                location = tw.toLocation.ifBlank { tw.fromLocation },
                dayOfWeek = tw.toDayOfWeek ?: tw.fromDayOfWeek,
                startSection = tw.toStartSection ?: tw.fromStartSection,
                sectionSpan = tw.toSectionSpan ?: tw.fromSectionSpan
            )
        val matchedCourse = tw.tweakedCourseId?.let { tid -> uiState.courses.firstOrNull { it.course.id == tid } }
            ?: uiState.courses.firstOrNull { it.course.id == tw.originCourseId }
            ?: CourseWithWeeks(
                course = fallbackEntity,
                weeks = listOf(CourseWeekEntity(fallbackEntity.id, tw.toWeek ?: tw.fromWeek)),
                bindings = emptyList()
            )
        SingleCourseTweakSheet(
            courseWithWeeks = matchedCourse,
            existingTweak = tw,
            sourceWeek = tw.fromWeek,
            totalWeeks = uiState.activeTable.totalWeeks.coerceAtLeast(1),
            currentWeek = uiState.termStatus.currentWeek,
            onDismiss = { editingSingleTweak = null },
            onConfirmMove = { targetWeek, targetDay, targetStart, targetSpan, targetLocation, targetTeacher ->
                onTweakSingleCourse(
                    matchedCourse,
                    tw,
                    tw.fromWeek,
                    targetWeek,
                    targetDay,
                    targetStart,
                    targetSpan,
                    targetLocation,
                    targetTeacher
                )
                editingSingleTweak = null
            },
            onConfirmCancelWeek = {
                onCancelSingleCourseWeek(matchedCourse, tw, tw.fromWeek)
                editingSingleTweak = null
            },
            onRevert = {
                onRevertTweak(tw, false)
                editingSingleTweak = null
            }
        )
    }

    if (showHolidayDialog) {
        HolidayRangeEditDialog(
            existing = editingHolidayGroup,
            seedDate = lastHolidaySeedDate,
            semesterStartDate = uiState.activeTable.semesterStartDate,
            totalWeeks = uiState.activeTable.totalWeeks,
            onDismiss = {
                showHolidayDialog = false
                editingHolidayGroup = null
            },
            onSave = { startD, endD, type, name, sourceDay, replaceIds ->
                lastHolidaySeedDate = endD.plusDays(1)
                onSaveHolidayRange(startD, endD, type, name, sourceDay, replaceIds)
                showHolidayDialog = false
                editingHolidayGroup = null
            }
        )
    }

    if (showNoticeImportDialog) {
        HolidayNoticeImportDialog(
            uiState = uiState,
            onDismiss = { showNoticeImportDialog = false },
            onApply = { parsed ->
                onApplyParsedHolidayNotice(parsed)
                showNoticeImportDialog = false
            }
        )
    }
}

@Composable
private fun SemesterSettingsTab(
    uiState: MainUiState,
    onSwitchTable: (String) -> Unit,
    onOpenNewTable: () -> Unit,
    onSetSemesterStart: (LocalDate?) -> Unit,
    onSetCurrentWeek: (Int?) -> Unit,
    onSetTotalWeeks: (Int) -> Unit,
    onSetFirstDayOfWeek: (Int) -> Unit,
    onToggleShowWeekend: (Boolean) -> Unit,
    onToggleShowNonCurrentWeek: (Boolean) -> Unit,
    onExportIcs: () -> Unit
) {
    var dateInput by remember(uiState.activeTable.semesterStartDate) {
        mutableStateOf(uiState.activeTable.semesterStartDate ?: LocalDate.now().toString())
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SettingsGroupCard("多课表管理") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    uiState.tables.forEach { tbl ->
                        FilterChip(
                            selected = tbl.id == uiState.activeTable.id,
                            onClick = { onSwitchTable(tbl.id) },
                            label = { Text(tbl.name, maxLines = 1, softWrap = false) }
                        )
                    }
                }
                AppOutlinedButton(
                    text = "新建课表",
                    onClick = onOpenNewTable,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            SettingsGroupCard("开学日期与当前周次") {
                Text(
                    "当前状态：${ScheduleDateUtils.formatShortStatus(uiState.termStatus)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = dateInput,
                        onValueChange = { dateInput = it },
                        label = { Text("第一周周一 (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    AppPrimaryButton(
                        text = "应用",
                        onClick = {
                            runCatching { LocalDate.parse(dateInput.trim()) }.getOrNull()?.let(onSetSemesterStart)
                        }
                    )
                }
                Text("快速设置当前为第几周", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = uiState.termStatus.currentWeek == null,
                        onClick = { onSetCurrentWeek(null) },
                        label = { Text("假期中", maxLines = 1, softWrap = false) }
                    )
                    for (w in 1..uiState.activeTable.totalWeeks) {
                        FilterChip(
                            selected = uiState.termStatus.currentWeek == w,
                            onClick = { onSetCurrentWeek(w) },
                            label = { Text("第${w}周", maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }
        }

        item {
            SettingsGroupCard("学期总周数与显示") {
                Text("本学期总周数：${uiState.activeTable.totalWeeks} 周", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = uiState.activeTable.totalWeeks.toFloat(),
                    onValueChange = { onSetTotalWeeks(it.roundToInt()) },
                    valueRange = 16f..24f,
                    steps = 7
                )
                Text("每周起始日", style = MaterialTheme.typography.labelLarge)
                AppSegmentedChoiceRow(
                    options = listOf(1 to "周一起始", 7 to "周日起始"),
                    selected = uiState.activeTable.firstDayOfWeek,
                    onSelect = onSetFirstDayOfWeek
                )
                SettingsSwitchRow(
                    title = "显示周六和周日",
                    checked = uiState.settings.showWeekend,
                    onCheckedChange = onToggleShowWeekend
                )
                SettingsSwitchRow(
                    title = "显示非本周课程（斜纹灰显）",
                    checked = uiState.settings.showNonCurrentWeek,
                    onCheckedChange = onToggleShowNonCurrentWeek
                )
            }
        }

        item {
            SettingsGroupCard("日历导出") {
                AppOutlinedButton(
                    text = "导出本学期课表到系统日历 (.ics)",
                    onClick = onExportIcs,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun PeriodsSettingsTab(
    uiState: MainUiState,
    onApplyCampusPreset: (String) -> Unit,
    onEditPeriod: (PeriodTimeEntity) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SettingsGroupCard("校区作息预设") {
                AppSegmentedChoiceRow(
                    options = listOf(
                        WustCampusPresets.HUANGJIAHU to "黄家湖校区",
                        WustCampusPresets.QINGSHAN to "青山校区"
                    ),
                    selected = uiState.activeTable.campusPreset,
                    onSelect = onApplyCampusPreset
                )
                Text(
                    "点按任意小节可单独调整上下课时间。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(uiState.periods, key = { it.number }) { p ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEditPeriod(p) },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("第 ${p.number} 节", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${p.startTime} - ${p.endTime}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

private data class PreviewCourseItem(
    val dayIndex: Int,
    val startSection: Int,
    val sectionSpan: Int,
    val name: String,
    val location: String,
    val teacher: String,
    val colorKey: String
)

private val AppearancePreviewCourses = listOf(
    PreviewCourseItem(0, 1, 2, "高等数学", "主楼306", "李老师", "mint"),
    PreviewCourseItem(1, 1, 2, "数据结构与算法", "教四楼4102", "王老师", "blue"),
    PreviewCourseItem(2, 1, 1, "大学英语", "教一1205", "张老师", "amber"),
    PreviewCourseItem(3, 1, 2, "有机化学实验", "黄家湖教一楼1205", "陈老师", "pink")
)

@Composable
private fun AppearanceSettingsTab(
    style: ScheduleStyleConfig,
    periods: List<PeriodTimeEntity>,
    showWeekend: Boolean,
    darkTheme: Boolean,
    onUpdateStyle: ((ScheduleStyleConfig) -> ScheduleStyleConfig) -> Unit,
    onPickCustomImage: () -> Unit
) {
    var draftStyle by remember { mutableStateOf(style) }
    var isDraggingSlider by remember { mutableStateOf(false) }

    LaunchedEffect(style, isDraggingSlider) {
        if (!isDraggingSlider) {
            draftStyle = style
        }
    }

    val hasBackground = !draftStyle.customBgUri.isNullOrBlank() || draftStyle.bgPreset != "none"
    val isModified = draftStyle != ScheduleStyleConfig()

    Column(modifier = Modifier.fillMaxSize()) {
        // 顶部吸顶实时预览：复用主课表的背景层与课程卡片组件，所见即所得
        ScheduleAppearanceLivePreview(
            style = draftStyle,
            periods = periods,
            showWeekend = showWeekend,
            darkTheme = darkTheme,
            showReset = isModified,
            onReset = {
                val defaults = ScheduleStyleConfig()
                draftStyle = defaults
                onUpdateStyle { defaults }
            }
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SettingsGroupCard("课表背景") {
                    AppSegmentedChoiceRow(
                        options = listOf(
                            "none" to "纯色",
                            "warm_mist" to "暖雾",
                            "lake_blue" to "湖蓝",
                            "sunset_rose" to "晚霞"
                        ),
                        selected = if (draftStyle.customBgUri.isNullOrBlank()) draftStyle.bgPreset else "",
                        onSelect = { key ->
                            draftStyle = draftStyle.copy(bgPreset = key, customBgUri = null)
                            onUpdateStyle { it.copy(bgPreset = key, customBgUri = null) }
                        }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppOutlinedButton(
                            text = if (draftStyle.customBgUri.isNullOrBlank()) "从相册选择背景图" else "更换背景图",
                            onClick = onPickCustomImage,
                            modifier = Modifier.weight(1f)
                        )
                        if (!draftStyle.customBgUri.isNullOrBlank()) {
                            TextButton(
                                onClick = {
                                    draftStyle = draftStyle.copy(customBgUri = null)
                                    onUpdateStyle { it.copy(customBgUri = null) }
                                }
                            ) {
                                Text("清除", maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (hasBackground) {
                        SliderSettingRow(
                            label = "背景模糊",
                            valueText = "${draftStyle.bgBlurDp} dp",
                            value = draftStyle.bgBlurDp.toFloat(),
                            valueRange = 0f..12f,
                            onValueChange = { v ->
                                isDraggingSlider = true
                                draftStyle = draftStyle.copy(bgBlurDp = v.roundToInt())
                            },
                            onValueChangeFinished = {
                                isDraggingSlider = false
                                val committed = draftStyle.bgBlurDp
                                onUpdateStyle { it.copy(bgBlurDp = committed) }
                            }
                        )
                        SliderSettingRow(
                            label = "背景遮罩",
                            valueText = "${draftStyle.bgScrimPercent}%",
                            value = draftStyle.bgScrimPercent.toFloat(),
                            valueRange = 0f..65f,
                            onValueChange = { v ->
                                isDraggingSlider = true
                                draftStyle = draftStyle.copy(bgScrimPercent = v.roundToInt())
                            },
                            onValueChangeFinished = {
                                isDraggingSlider = false
                                val committed = draftStyle.bgScrimPercent
                                onUpdateStyle { it.copy(bgScrimPercent = committed) }
                            }
                        )
                    }
                }
            }

            item {
                SettingsGroupCard("课程卡片") {
                    SliderSettingRow(
                        label = "卡片不透明度",
                        valueText = "${draftStyle.blockAlphaPercent}%",
                        value = draftStyle.blockAlphaPercent.toFloat(),
                        valueRange = 55f..100f,
                        onValueChange = { v ->
                            isDraggingSlider = true
                            draftStyle = draftStyle.copy(blockAlphaPercent = v.roundToInt())
                        },
                        onValueChangeFinished = {
                            isDraggingSlider = false
                            val committed = draftStyle.blockAlphaPercent
                            onUpdateStyle { it.copy(blockAlphaPercent = committed) }
                        }
                    )
                    SliderSettingRow(
                        label = "卡片圆角",
                        valueText = "${draftStyle.cornerRadiusDp} dp",
                        value = draftStyle.cornerRadiusDp.toFloat(),
                        valueRange = 4f..18f,
                        onValueChange = { v ->
                            isDraggingSlider = true
                            draftStyle = draftStyle.copy(cornerRadiusDp = v.roundToInt())
                        },
                        onValueChangeFinished = {
                            isDraggingSlider = false
                            val committed = draftStyle.cornerRadiusDp
                            onUpdateStyle { it.copy(cornerRadiusDp = committed) }
                        }
                    )
                    SliderSettingRow(
                        label = "单节高度",
                        valueText = "${draftStyle.rowHeightDp} dp",
                        value = draftStyle.rowHeightDp.toFloat(),
                        valueRange = 48f..76f,
                        onValueChange = { v ->
                            isDraggingSlider = true
                            draftStyle = draftStyle.copy(rowHeightDp = v.roundToInt())
                        },
                        onValueChangeFinished = {
                            isDraggingSlider = false
                            val committed = draftStyle.rowHeightDp
                            onUpdateStyle { it.copy(rowHeightDp = committed) }
                        }
                    )

                    Text("字号大小", style = MaterialTheme.typography.labelLarge)
                    AppSegmentedChoiceRow(
                        options = FontScaleOption.entries.map { it to it.displayName },
                        selected = draftStyle.fontScale,
                        onSelect = { opt ->
                            draftStyle = draftStyle.copy(fontScale = opt)
                            onUpdateStyle { it.copy(fontScale = opt) }
                        }
                    )

                    Text("课程色板", style = MaterialTheme.typography.labelLarge)
                    AppSegmentedChoiceRow(
                        options = CoursePalettePreset.entries.map { it to it.displayName },
                        selected = draftStyle.palettePreset,
                        onSelect = { preset ->
                            draftStyle = draftStyle.copy(palettePreset = preset)
                            onUpdateStyle { it.copy(palettePreset = preset) }
                        }
                    )

                    SettingsSwitchRow("隐藏网格线", draftStyle.hideGridLines) { v ->
                        draftStyle = draftStyle.copy(hideGridLines = v)
                        onUpdateStyle { it.copy(hideGridLines = v) }
                    }
                    SettingsSwitchRow("隐藏左侧节次时间", draftStyle.hideSectionTime) { v ->
                        draftStyle = draftStyle.copy(hideSectionTime = v)
                        onUpdateStyle { it.copy(hideSectionTime = v) }
                    }
                    SettingsSwitchRow("教室前显示 @ 符号", draftStyle.showLocationAt) { v ->
                        draftStyle = draftStyle.copy(showLocationAt = v)
                        onUpdateStyle { it.copy(showLocationAt = v) }
                    }
                    SettingsSwitchRow("卡片内显示教师姓名", draftStyle.showTeacher) { v ->
                        draftStyle = draftStyle.copy(showTeacher = v)
                        onUpdateStyle { it.copy(showTeacher = v) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleAppearanceLivePreview(
    style: ScheduleStyleConfig,
    periods: List<PeriodTimeEntity>,
    showWeekend: Boolean,
    darkTheme: Boolean,
    showReset: Boolean,
    onReset: () -> Unit
) {
    val dayLabels = if (showWeekend) {
        listOf("一", "二", "三", "四", "五", "六", "日")
    } else {
        listOf("一", "二", "三", "四", "五")
    }
    val railWidth = ScheduleCourseCardFormatter.sectionRailWidthDp(style.hideSectionTime).dp
    val rowHeight = style.rowHeightDp.coerceIn(48, 76).dp
    val gridHeight = rowHeight * 2
    val gridLineColor = MaterialTheme.colorScheme.outlineVariant.copy(
        alpha = if (style.hideGridLines) 0f else 0.45f
    )
    val cardAlpha = (style.blockAlphaPercent / 100f).coerceIn(0.45f, 1f)
    val corner = style.cornerRadiusDp.dp
    val p1 = periods.firstOrNull { it.number == 1 }
    val p2 = periods.firstOrNull { it.number == 2 }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "实时预览",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (showReset) {
                    TextButton(
                        onClick = onReset,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text("恢复默认", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp + gridHeight)
                        .clip(RoundedCornerShape(16.dp))
                ) {
                    ScheduleBackgroundLayer(
                        style = style,
                        darkTheme = darkTheme,
                        modifier = Modifier.matchParentSize()
                    )

                    Column(modifier = Modifier.fillMaxSize()) {
                        // 迷你星期头
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(24.dp)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.width(railWidth),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "周",
                                    fontSize = 9.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            dayLabels.forEachIndexed { idx, label ->
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        label,
                                        fontSize = 10.sp,
                                        fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Medium,
                                        color = if (idx == 0) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                        // 2 节实时网格 + 课程卡片
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(gridHeight)
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(railWidth)
                                    .fillMaxHeight()
                            ) {
                                listOf(1 to p1, 2 to p2).forEach { (sec, period) ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(rowHeight),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            "$sec",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (!style.hideSectionTime) {
                                            Text(
                                                period?.startTime ?: if (sec == 1) "08:20" else "09:15",
                                                fontSize = 8.5.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                lineHeight = 10.sp
                                            )
                                            Text(
                                                period?.endTime ?: if (sec == 1) "09:05" else "10:00",
                                                fontSize = 8.5.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                                lineHeight = 10.sp
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                dayLabels.indices.forEach { dayIdx ->
                                    val course = AppearancePreviewCourses.firstOrNull { it.dayIndex == dayIdx }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    ) {
                                        Column(modifier = Modifier.fillMaxSize()) {
                                            repeat(2) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(rowHeight)
                                                        .border(0.4.dp, gridLineColor)
                                                )
                                            }
                                        }
                                        if (course != null) {
                                            val pair = CourseColorPalettes.resolve(
                                                style.palettePreset,
                                                course.colorKey,
                                                darkTheme
                                            )
                                            val cardHeight = rowHeight * course.sectionSpan
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(cardHeight)
                                                    .padding(horizontal = 1.dp, vertical = 1.dp)
                                                    .clip(RoundedCornerShape(corner))
                                                    .background(pair.bg.copy(alpha = cardAlpha))
                                            ) {
                                                ScheduleCourseCardContent(
                                                    courseName = course.name,
                                                    location = course.location,
                                                    teacher = course.teacher,
                                                    sectionSpan = course.sectionSpan,
                                                    style = style,
                                                    effectiveFg = pair.fg
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TweakAndHolidayTab(
    uiState: MainUiState,
    onOpenNoticeImport: () -> Unit,
    onApplyDayTweak: (
        mode: DayTweakMode,
        fromWeek: Int,
        fromDayOfWeek: Int,
        toWeek: Int,
        toDayOfWeek: Int,
        fromDateLabel: String,
        toDateLabel: String
    ) -> Unit,
    onEditSingleTweak: (ScheduleTweakEntity) -> Unit,
    onRevertTweak: (ScheduleTweakEntity, Boolean) -> Unit,
    onRevertAllTweaks: () -> Unit,
    onOpenAddHoliday: () -> Unit,
    onOpenEditHolidayGroup: (HolidayRuleGroup) -> Unit,
    onDeleteHolidayGroup: (HolidayRuleGroup) -> Unit
) {
    val totalWeeks = uiState.activeTable.totalWeeks.coerceAtLeast(1)
    val startDateStr = uiState.activeTable.semesterStartDate
    val hasSemesterDate = !startDateStr.isNullOrBlank()

    var subSection by remember { mutableStateOf("tweak") } // "tweak" | "holiday"
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val groupedHolidays = remember(uiState.holidays, startDateStr, totalWeeks) {
        HolidayRangeGrouper.groupRules(uiState.holidays, startDateStr, totalWeeks)
    }

    val defaultFromWeek = uiState.selectedWeek.coerceIn(1, totalWeeks)
    val defaultFromDay = LocalDate.now().dayOfWeek.value
    val defaultToDay = if (defaultFromDay < 7) defaultFromDay + 1 else 1
    val defaultToWeek = if (defaultFromDay < 7) defaultFromWeek else (defaultFromWeek + 1).coerceAtMost(totalWeeks)

    var fromWeek by remember(uiState.activeTable.id) { mutableIntStateOf(defaultFromWeek) }
    var fromDay by remember(uiState.activeTable.id) { mutableIntStateOf(defaultFromDay) }
    var toWeek by remember(uiState.activeTable.id) { mutableIntStateOf(defaultToWeek) }
    var toDay by remember(uiState.activeTable.id) { mutableIntStateOf(defaultToDay) }
    var toSlotTouched by remember(uiState.activeTable.id) { mutableStateOf(false) }
    var dayMode by remember { mutableStateOf(DayTweakMode.MERGE) }
    var showRevertAllConfirm by remember { mutableStateOf(false) }

    var pickingTarget by remember { mutableStateOf<String?>(null) } // "from" | "to"
    var dateRangeNotice by remember { mutableStateOf<String?>(null) }
    var editingDayBanner by remember { mutableStateOf<String?>(null) }

    val fromDate = remember(startDateStr, fromWeek, fromDay) {
        ScheduleDateUtils.weekAndDayToDate(startDateStr, fromWeek, fromDay)
    }
    val toDate = remember(startDateStr, toWeek, toDay) {
        ScheduleDateUtils.weekAndDayToDate(startDateStr, toWeek, toDay)
    }

    val fromCourses = remember(uiState.courses, fromWeek, fromDay) {
        uiState.courses
            .filter { it.course.dayOfWeek == fromDay && fromWeek in it.weekNumbers }
            .sortedBy { it.course.startSection }
    }
    val toCourses = remember(uiState.courses, toWeek, toDay) {
        uiState.courses
            .filter { it.course.dayOfWeek == toDay && toWeek in it.weekNumbers }
            .sortedBy { it.course.startSection }
    }

    val fromDateLabel = fromDate?.let { "${it.monthValue}月${it.dayOfMonth}日 ${ScheduleDateUtils.formatDayShort(fromDay)}" }
        ?: "第${fromWeek}周 ${ScheduleDateUtils.formatDayShort(fromDay)}"
    val toDateLabel = toDate?.let { "${it.monthValue}月${it.dayOfMonth}日 ${ScheduleDateUtils.formatDayShort(toDay)}" }
        ?: "第${toWeek}周 ${ScheduleDateUtils.formatDayShort(toDay)}"

    val sameSlot = fromWeek == toWeek && fromDay == toDay
    val canApplyDayTweak = !sameSlot && when (dayMode) {
        DayTweakMode.MERGE -> fromCourses.isNotEmpty()
        DayTweakMode.OVERWRITE -> fromCourses.isNotEmpty() || toCourses.isNotEmpty()
        DayTweakMode.EXCHANGE -> fromCourses.isNotEmpty() || toCourses.isNotEmpty()
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 顶部一键识别学校放假调休通知入口
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenNoticeImport)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "粘贴放假调休通知",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            "自动识别多天放假停课与跨周补课，确认后一键生效",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.82f)
                        )
                    }
                    AppCompactTonalButton(
                        text = "粘贴识别",
                        onClick = onOpenNoticeImport
                    )
                }
            }
        }

        item {
            val holidayTabLabel = if (groupedHolidays.isEmpty()) {
                "放假停课"
            } else {
                "放假停课 (${groupedHolidays.size})"
            }
            AppSegmentedChoiceRow(
                options = listOf("tweak" to "调课补课", "holiday" to holidayTabLabel),
                selected = subSection,
                onSelect = { subSection = it }
            )
        }

        if (subSection == "tweak") {
            item {
                SettingsGroupCard("按天调课 / 调休补课") {
                    editingDayBanner?.let { banner ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    banner,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { editingDayBanner = null },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(26.dp)
                                ) {
                                    Text("知道了", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    // 双日期选择卡片（明确「被调原日期 → 补课目标日」方向）
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TweakSlotPickerCard(
                            label = "被调原日期",
                            primaryText = fromDate?.let { "${it.monthValue}月${it.dayOfMonth}日" } ?: "第 $fromWeek 周",
                            secondaryText = if (fromDate != null) {
                                "第 $fromWeek 周 · ${ScheduleDateUtils.formatDayShort(fromDay)}"
                            } else {
                                ScheduleDateUtils.formatDayShort(fromDay)
                            },
                            onClick = {
                                dateRangeNotice = null
                                pickingTarget = "from"
                            },
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                val w = fromWeek
                                val d = fromDay
                                fromWeek = toWeek
                                fromDay = toDay
                                toWeek = w
                                toDay = d
                                toSlotTouched = true
                            }
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = "对调原日期与目标日期")
                        }
                        TweakSlotPickerCard(
                            label = "补课目标日",
                            primaryText = toDate?.let { "${it.monthValue}月${it.dayOfMonth}日" } ?: "第 $toWeek 周",
                            secondaryText = if (toDate != null) {
                                "第 $toWeek 周 · ${ScheduleDateUtils.formatDayShort(toDay)}"
                            } else {
                                ScheduleDateUtils.formatDayShort(toDay)
                            },
                            onClick = {
                                dateRangeNotice = null
                                pickingTarget = "to"
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    val existingFromDayTweak = remember(uiState.tweaks, fromWeek, fromDay) {
                        uiState.tweaks.firstOrNull {
                            it.kind == TweakKind.DAY_MOVE.id &&
                                it.fromWeek == fromWeek &&
                                it.fromDayOfWeek == fromDay
                        }
                    }

                    // 口语化直观效果确认（防止把「9月20日补10月6日的课」选反，并区分“刚调走”与“原本无课”）
                    when {
                        sameSlot -> {
                            Text(
                                "原日期和目标日期相同，换一天即可",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        fromCourses.isEmpty() && existingFromDayTweak != null -> {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "已完成：${existingFromDayTweak.title}（可在下方修改或还原）",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                        fromCourses.isEmpty() && dayMode == DayTweakMode.MERGE -> {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "${fromDateLabel} 原无排课，${toDateLabel} 无需补课",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                        fromCourses.isEmpty() && dayMode == DayTweakMode.OVERWRITE && toCourses.isNotEmpty() -> {
                            Text(
                                "注意：${fromDateLabel} 原无排课，选择「覆盖」将清空 ${toDateLabel} 的 ${toCourses.size} 门课",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        dayMode == DayTweakMode.EXCHANGE -> {
                            Text(
                                "效果：${fromDateLabel} 与 ${toDateLabel} 的课程互相交换",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        fromCourses.isNotEmpty() -> {
                            Text(
                                "效果：${toDateLabel} 补上原 ${fromDateLabel} 的 ${fromCourses.size} 门课",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    dateRangeNotice?.let { notice ->
                        Text(
                            notice,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    DayCoursesPreviewCard(
                        title = "原日期课程（$fromDateLabel）",
                        courses = fromCourses
                    )

                    AppSegmentedChoiceRow(
                        options = DayTweakMode.entries.map { it to it.label },
                        selected = dayMode,
                        onSelect = { dayMode = it }
                    )
                    Text(
                        dayMode.hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    DayCoursesPreviewCard(
                        title = "目标日当前课程（$toDateLabel）",
                        courses = toCourses
                    )

                    AppPrimaryButton(
                        text = "应用整天调课",
                        onClick = {
                            editingDayBanner = null
                            onApplyDayTweak(
                                dayMode,
                                fromWeek,
                                fromDay,
                                toWeek,
                                toDay,
                                fromDateLabel,
                                toDateLabel
                            )
                        },
                        enabled = canApplyDayTweak,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "生效中的调课（${uiState.tweaks.size}）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (uiState.tweaks.size >= 2) {
                        TextButton(
                            onClick = { showRevertAllConfirm = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("全部还原", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            if (uiState.tweaks.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "暂无调课记录。在课表点任意课程可单周调课，或在此按具体日期调动整天课程。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                items(uiState.tweaks, key = { it.id }) { tw ->
                    TweakRecordCard(
                        tweak = tw,
                        onEdit = {
                            when (TweakKind.fromId(tw.kind)) {
                                TweakKind.SINGLE_MOVE, TweakKind.SINGLE_CANCEL -> onEditSingleTweak(tw)
                                TweakKind.DAY_MOVE -> {
                                    onRevertTweak(tw, true)
                                    fromWeek = tw.fromWeek.coerceIn(1, totalWeeks)
                                    fromDay = tw.fromDayOfWeek.coerceIn(1, 7)
                                    toWeek = (tw.toWeek ?: tw.fromWeek).coerceIn(1, totalWeeks)
                                    toDay = (tw.toDayOfWeek ?: tw.fromDayOfWeek).coerceIn(1, 7)
                                    toSlotTouched = true
                                    dayMode = DayTweakMode.fromId(tw.mode)
                                    editingDayBanner = "已撤销原整天调课并回填，调整后重新应用"
                                    scope.launch { listState.animateScrollToItem(0) }
                                }
                            }
                        },
                        onRevert = { onRevertTweak(tw, false) }
                    )
                }
            }
        } else {
            item {
                AppPrimaryButton(
                    text = "添加放假停课日期",
                    onClick = onOpenAddHoliday,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (groupedHolidays.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "暂无放假规则。支持一次添加连续多天放假（如国庆 10月1日–10月10日），放假期间自动隐藏课程并静默课前提醒；跨周补课请在「调课补课」中按具体日期设置。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                items(groupedHolidays, key = { it.key }) { g ->
                    val dateSummary = if (g.dayCount > 1) {
                        "${g.startDate} 至 ${g.endDate}（共 ${g.dayCount} 天）"
                    } else {
                        val d = runCatching { LocalDate.parse(g.startDate) }.getOrNull()
                        val dowText = d?.let { " ${ScheduleDateUtils.formatDayShort(it.dayOfWeek.value)}" }.orEmpty()
                        "${g.startDate}$dowText"
                    }
                    val typeLabel = if (g.type == "rest") {
                        "放假停课"
                    } else {
                        "按${ScheduleDateUtils.formatDayShort(g.sourceDayOfWeek ?: 1)}补课"
                    }
                    val fullMeta = listOf(dateSummary, g.weekSpanLabel, typeLabel)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")

                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenEditHolidayGroup(g) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(g.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                                Text(
                                    fullMeta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onOpenEditHolidayGroup(g) }) {
                                Icon(Icons.Default.Edit, contentDescription = "编辑规则")
                            }
                            IconButton(onClick = { onDeleteHolidayGroup(g) }) {
                                Icon(Icons.Default.Delete, contentDescription = "删除规则")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRevertAllConfirm) {
        AlertDialog(
            onDismissRequest = { showRevertAllConfirm = false },
            title = { Text("还原全部调课？") },
            text = { Text("将按时间逆序恢复全部 ${uiState.tweaks.size} 项调课与单周停课记录，放假停课规则不受影响。") },
            confirmButton = {
                Button(
                    onClick = {
                        showRevertAllConfirm = false
                        onRevertAllTweaks()
                    }
                ) { Text("确认还原") }
            },
            dismissButton = {
                TextButton(onClick = { showRevertAllConfirm = false }) { Text("取消") }
            }
        )
    }

    // 日期选择器（有开学日期时用 Material 3 DatePickerDialog，自动联动月份并在顶部展示第几周）
    pickingTarget?.let { slot ->
        val isFrom = slot == "from"
        if (hasSemesterDate) {
            val initialDate = when {
                isFrom -> fromDate ?: LocalDate.now()
                toSlotTouched -> toDate ?: fromDate ?: LocalDate.now()
                else -> fromDate ?: toDate ?: LocalDate.now()
            }
            val initialMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val pickerState = rememberDatePickerState(
                initialSelectedDateMillis = initialMillis,
                initialDisplayedMonthMillis = initialMillis
            )
            val previewDate = pickerState.selectedDateMillis?.let {
                Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
            } ?: initialDate
            val previewMapped = ScheduleDateUtils.dateToWeekAndDay(startDateStr, totalWeeks, previewDate)

            DatePickerDialog(
                onDismissRequest = { pickingTarget = null },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val pickedMillis = pickerState.selectedDateMillis
                            if (pickedMillis != null) {
                                val picked = Instant.ofEpochMilli(pickedMillis).atZone(ZoneOffset.UTC).toLocalDate()
                                val mapped = ScheduleDateUtils.dateToWeekAndDay(startDateStr, totalWeeks, picked)
                                if (mapped != null) {
                                    if (isFrom) {
                                        fromWeek = mapped.first
                                        fromDay = mapped.second
                                    } else {
                                        toWeek = mapped.first
                                        toDay = mapped.second
                                        toSlotTouched = true
                                    }
                                    dateRangeNotice = null
                                } else {
                                    dateRangeNotice = "$picked 不在本学期第 1–$totalWeeks 周范围内"
                                }
                            }
                            pickingTarget = null
                        }
                    ) { Text("确定") }
                },
                dismissButton = {
                    TextButton(onClick = { pickingTarget = null }) { Text("取消") }
                }
            ) {
                DatePicker(
                    state = pickerState,
                    title = {
                        Text(
                            if (isFrom) "选择被调原日期（原定上课日）" else "选择补课目标日（实际去上课）",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)
                        )
                    },
                    headline = {
                        val headlineText = if (previewMapped != null) {
                            "${previewDate.monthValue}月${previewDate.dayOfMonth}日 · 第 ${previewMapped.first} 周 ${ScheduleDateUtils.formatDayShort(previewMapped.second)}"
                        } else {
                            "$previewDate · 不在本学期范围"
                        }
                        Text(
                            headlineText,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (previewMapped != null) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp)
                        )
                    },
                    showModeToggle = false
                )
            }
        } else {
            WeekDayPickerDialog(
                title = if (isFrom) "选择被调原时间" else "选择补课目标时间",
                totalWeeks = totalWeeks,
                initialWeek = if (isFrom) fromWeek else toWeek,
                initialDay = if (isFrom) fromDay else toDay,
                onDismiss = { pickingTarget = null },
                onConfirm = { w, d ->
                    if (isFrom) {
                        fromWeek = w
                        fromDay = d
                    } else {
                        toWeek = w
                        toDay = d
                        toSlotTouched = true
                    }
                    pickingTarget = null
                }
            )
        }
    }
}

@Composable
private fun TweakSlotPickerCard(
    label: String,
    primaryText: String,
    secondaryText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    Icons.Default.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                primaryText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false
            )
            Text(
                secondaryText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DayCoursesPreviewCard(
    title: String,
    courses: List<CourseWithWeeks>
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (courses.isEmpty()) {
                Text(
                    "当天无课",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                )
            } else {
                courses.forEach { cw ->
                    val c = cw.course
                    val room = c.location.trim().trimStart('@', '＠')
                    val meta = listOf(
                        ScheduleDateUtils.formatSectionRange(c.startSection, c.sectionSpan),
                        room
                    ).filter { it.isNotBlank() }.joinToString(" · ")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            c.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            meta,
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
}

@Composable
private fun TweakRecordCard(
    tweak: ScheduleTweakEntity,
    onEdit: () -> Unit,
    onRevert: () -> Unit
) {
    val kind = TweakKind.fromId(tweak.kind)
    val badgeBg = when (kind) {
        TweakKind.SINGLE_MOVE -> MaterialTheme.colorScheme.primaryContainer
        TweakKind.SINGLE_CANCEL -> MaterialTheme.colorScheme.errorContainer
        TweakKind.DAY_MOVE -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val badgeFg = when (kind) {
        TweakKind.SINGLE_MOVE -> MaterialTheme.colorScheme.onPrimaryContainer
        TweakKind.SINGLE_CANCEL -> MaterialTheme.colorScheme.onErrorContainer
        TweakKind.DAY_MOVE -> MaterialTheme.colorScheme.onTertiaryContainer
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(shape = RoundedCornerShape(6.dp), color = badgeBg) {
                    Text(
                        kind.badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    if (kind == TweakKind.DAY_MOVE) tweak.title else tweak.courseName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            if (kind == TweakKind.DAY_MOVE) {
                Text(
                    tweak.courseName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "原：${ScheduleTweakEngine.formatSingleFromLine(tweak)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "现：${ScheduleTweakEngine.formatSingleToLine(tweak)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        if (kind == TweakKind.SINGLE_CANCEL) "改调时间" else "修改",
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                AppCompactTonalButton(
                    text = if (kind == TweakKind.SINGLE_CANCEL) "恢复" else "还原",
                    onClick = onRevert
                )
            }
        }
    }
}

@Composable
private fun WeekDayPickerDialog(
    title: String,
    totalWeeks: Int,
    initialWeek: Int,
    initialDay: Int,
    onDismiss: () -> Unit,
    onConfirm: (week: Int, dayOfWeek: Int) -> Unit
) {
    var week by remember(initialWeek) { mutableIntStateOf(initialWeek.coerceIn(1, totalWeeks)) }
    var day by remember(initialDay) { mutableIntStateOf(initialDay.coerceIn(1, 7)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("选择周次", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (w in 1..totalWeeks) {
                        FilterChip(
                            selected = week == w,
                            onClick = { week = w },
                            label = { Text("第${w}周", maxLines = 1, softWrap = false) }
                        )
                    }
                }
                Text("选择星期", style = MaterialTheme.typography.labelLarge)
                AppWeekdayPillRow(
                    selectedDay = day,
                    onSelect = { day = it }
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(week, day) }) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HolidayRangeEditDialog(
    existing: HolidayRuleGroup?,
    seedDate: LocalDate?,
    semesterStartDate: String?,
    totalWeeks: Int,
    onDismiss: () -> Unit,
    onSave: (
        startDate: LocalDate,
        endDate: LocalDate,
        type: String,
        name: String,
        sourceDay: Int?,
        replaceIds: List<String>
    ) -> Unit
) {
    val defaultStart = existing?.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        ?: seedDate
        ?: LocalDate.now()
    val defaultEnd = existing?.endDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        ?: defaultStart

    var name by remember(existing?.key) { mutableStateOf(existing?.name.orEmpty()) }
    var startDate by remember(existing?.key) { mutableStateOf(defaultStart) }
    var endDate by remember(existing?.key) { mutableStateOf(defaultEnd) }
    var spanMode by remember(existing?.key) {
        mutableStateOf(if (existing == null || existing.dayCount > 1) "range" else "single")
    }
    val type = existing?.type ?: "rest"
    var sourceDay by remember(existing?.key) { mutableIntStateOf(existing?.sourceDayOfWeek ?: 5) }
    var pickingEndpoint by remember { mutableStateOf<String?>(null) } // "start" | "end"

    val effectiveEnd = if (type == "rest" && spanMode == "range") maxOf(startDate, endDate) else startDate
    val totalDays = ChronoUnit.DAYS.between(startDate, effectiveEnd) + 1L
    val presets = remember { listOf("国庆节", "中秋节", "劳动节", "端午节", "清明节", "元旦", "运动会") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "添加放假停课日期" else "编辑放假规则") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (type == "rest") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { preset ->
                            FilterChip(
                                selected = name.trim() == preset,
                                onClick = { name = preset },
                                label = { Text(preset, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称（可选）") },
                    placeholder = { Text("留空默认显示「放假停课」") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (type == "rest") {
                    AppSegmentedChoiceRow(
                        options = listOf("range" to "连续多天", "single" to "单日放假"),
                        selected = spanMode,
                        onSelect = { mode ->
                            spanMode = mode
                            if (mode == "single") {
                                endDate = startDate
                            }
                        }
                    )

                    if (spanMode == "range") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TweakSlotPickerCard(
                                label = "开始日期",
                                primaryText = "${startDate.monthValue}月${startDate.dayOfMonth}日",
                                secondaryText = ScheduleDateUtils.formatDayShort(startDate.dayOfWeek.value),
                                onClick = { pickingEndpoint = "start" },
                                modifier = Modifier.weight(1f)
                            )
                            TweakSlotPickerCard(
                                label = "结束日期",
                                primaryText = "${effectiveEnd.monthValue}月${effectiveEnd.dayOfMonth}日",
                                secondaryText = ScheduleDateUtils.formatDayShort(effectiveEnd.dayOfWeek.value),
                                onClick = { pickingEndpoint = "end" },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            "共 $totalDays 天放假停课（起止当天均停课）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { pickingEndpoint = "start" }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("放假日期", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        "$startDate · ${ScheduleDateUtils.formatDayShort(startDate.dayOfWeek.value)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Icon(Icons.Default.CalendarMonth, contentDescription = "选择日期", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                } else {
                    Text("按周几课表补课（旧规则兼容）", style = MaterialTheme.typography.labelMedium)
                    AppWeekdayPillRow(
                        selectedDay = sourceDay,
                        onSelect = { sourceDay = it },
                        days = listOf(1, 2, 3, 4, 5),
                        prefixWeekChar = true
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        startDate,
                        effectiveEnd,
                        type,
                        name.trim(),
                        if (type == "makeup") sourceDay else null,
                        existing?.ruleIds.orEmpty()
                    )
                }
            ) { Text(if (existing == null) "添加" else "保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )

    pickingEndpoint?.let { ep ->
        val isStart = ep == "start"
        val initDate = if (isStart) startDate else maxOf(startDate, endDate)
        val initMillis = initDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initMillis,
            initialDisplayedMonthMillis = initMillis
        )
        val previewDate = pickerState.selectedDateMillis?.let {
            Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
        } ?: initDate
        val previewWeek = ScheduleDateUtils.dateToWeekAndDay(semesterStartDate, totalWeeks, previewDate)?.first

        DatePickerDialog(
            onDismissRequest = { pickingEndpoint = null },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            if (isStart) {
                                startDate = picked
                                if (endDate.isBefore(picked) || spanMode == "single") {
                                    endDate = picked
                                }
                            } else {
                                if (picked.isBefore(startDate)) {
                                    endDate = startDate
                                    startDate = picked
                                } else {
                                    endDate = picked
                                }
                            }
                        }
                        pickingEndpoint = null
                    }
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { pickingEndpoint = null }) { Text("取消") }
            }
        ) {
            DatePicker(
                state = pickerState,
                title = {
                    Text(
                        if (isStart) "选择开始日期" else "选择结束日期",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)
                    )
                },
                headline = {
                    val weekSuffix = previewWeek?.let { " · 第 $it 周" }.orEmpty()
                    Text(
                        "${previewDate.monthValue}月${previewDate.dayOfMonth}日 ${ScheduleDateUtils.formatDayShort(previewDate.dayOfWeek.value)}$weekSuffix",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp)
                    )
                },
                showModeToggle = false
            )
        }
    }
}

@Composable
private fun HolidayNoticeImportDialog(
    uiState: MainUiState,
    onDismiss: () -> Unit,
    onApply: (ParsedHolidayNoticeResult) -> Unit
) {
    val context = LocalContext.current
    var noticeText by remember { mutableStateOf("") }

    val candidateNotices = remember(uiState.portalNotices) {
        uiState.portalNotices.filter { n ->
            val text = "${n.title} ${n.detail}"
            text.contains("放假") || text.contains("调休") || text.contains("停课")
        }.take(3)
    }

    val parsed = remember(
        noticeText,
        uiState.activeTable.semesterStartDate,
        uiState.activeTable.totalWeeks,
        uiState.courses,
        uiState.tweaks
    ) {
        HolidayNoticeParser.parseAndResolve(
            rawText = noticeText,
            semesterStartDate = uiState.activeTable.semesterStartDate,
            totalWeeks = uiState.activeTable.totalWeeks,
            courses = uiState.courses,
            existingTweaks = uiState.tweaks
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("识别放假调休通知") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppCompactTonalButton(
                        text = "从剪贴板粘贴",
                        onClick = {
                            val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                            val clipText = cm?.primaryClip?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)
                                ?.coerceToText(context)
                                ?.toString()
                                .orEmpty()
                            if (clipText.isNotBlank()) {
                                noticeText = clipText
                            }
                        }
                    )
                    if (noticeText.isNotBlank()) {
                        TextButton(
                            onClick = { noticeText = "" },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("清空", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                if (candidateNotices.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        candidateNotices.forEach { n ->
                            FilterChip(
                                selected = false,
                                onClick = { noticeText = "${n.title}\n${n.detail}" },
                                label = { Text(n.title.take(12), maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = noticeText,
                    onValueChange = { noticeText = it },
                    label = { Text("通知内容") },
                    placeholder = {
                        Text("粘贴学校或年级群发布的放假调休通知，例如：\n10月1日至10月10日放假停课，9月20日补原10月6日的课程…")
                    },
                    minLines = 4,
                    maxLines = 7,
                    modifier = Modifier.fillMaxWidth()
                )

                if (noticeText.isNotBlank()) {
                    if (parsed.isEmpty) {
                        Text(
                            "未识别到明确的放假日期或补课对应关系，请检查是否包含「X月X日放假/停课」或「X月X日补X月X日的课程」。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "识别结果预览",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )

                                if (parsed.restRanges.isNotEmpty()) {
                                    Text(
                                        "放假停课（共 ${parsed.totalRestDays} 天）",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    parsed.restRanges.forEach { r ->
                                        val spanText = if (r.dayCount > 1) {
                                            "${r.startDate.monthValue}月${r.startDate.dayOfMonth}日–${r.endDate.monthValue}月${r.endDate.dayOfMonth}日（${r.dayCount} 天）"
                                        } else {
                                            "${r.startDate.monthValue}月${r.startDate.dayOfMonth}日（1 天）"
                                        }
                                        val meta = listOf(r.name, spanText, r.weekSpanLabel)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · ")
                                        Text(
                                            "• $meta",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                if (parsed.makeups.isNotEmpty()) {
                                    Text(
                                        "调休补课（${parsed.makeups.size} 组）",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    parsed.makeups.forEach { m ->
                                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            Text(
                                                "• ${m.toLabel} 补 原 ${m.fromLabel}",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                color = if (m.isActionable) {
                                                    MaterialTheme.colorScheme.onSurface
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                            Text(
                                                "  ${m.statusNote}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (m.isActionable) {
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
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(parsed) },
                enabled = !parsed.isEmpty
            ) { Text("一键应用") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
internal fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun SliderSettingRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String? = null,
    onValueChangeFinished: (() -> Unit)? = null,
    onValueChange: (Float) -> Unit
) {
    Column {
        if (valueText != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, style = MaterialTheme.typography.bodyMedium)
                Text(
                    valueText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        } else {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange
        )
    }
}
