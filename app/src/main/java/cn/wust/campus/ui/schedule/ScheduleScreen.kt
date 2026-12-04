package cn.wust.campus.ui.schedule

import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyRowItems
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.wust.campus.data.db.CourseBindingEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.PeriodTimeEntity
import cn.wust.campus.data.db.RemotePlatformCourseEntity
import cn.wust.campus.data.db.ScheduleTweakEntity
import cn.wust.campus.data.prefs.AppThemeMode
import cn.wust.campus.data.prefs.ScheduleStyleConfig
import cn.wust.campus.domain.DayColumn
import cn.wust.campus.domain.ScheduleBlockInput
import cn.wust.campus.domain.ScheduleCourseCardFormatter
import cn.wust.campus.domain.ScheduleDateUtils
import cn.wust.campus.domain.ScheduleLayoutEngine
import cn.wust.campus.domain.ScheduleTweakEngine
import cn.wust.campus.domain.TaskSemantics
import cn.wust.campus.domain.TweakKind
import cn.wust.campus.ui.components.AppCompactTonalButton
import cn.wust.campus.ui.components.AppOutlinedButton
import cn.wust.campus.ui.components.AppPrimaryButton
import cn.wust.campus.ui.components.AppSegmentedChoiceRow
import cn.wust.campus.ui.components.AppWeekdayPillRow
import cn.wust.campus.ui.components.UiTokens
import cn.wust.campus.ui.state.MainUiState
import cn.wust.campus.ui.theme.CourseColorPalettes
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

enum class ScheduleQuickTarget {
    SETTINGS,
    PERIODS,
    APPEARANCE,
    HOLIDAYS,
    WIDGETS
}

private data class CourseEditorDraft(
    val existing: CourseWithWeeks? = null,
    val prefillDay: Int = 1,
    val prefillStartSection: Int = 1
)

private data class SingleTweakDraft(
    val courseWithWeeks: CourseWithWeeks,
    val existingTweak: ScheduleTweakEntity? = null,
    val sourceWeek: Int
)

private data class ExpandedCourseStack(
    val dayLabel: String,
    val weekNumber: Int,
    val startSection: Int,
    val endSection: Int,
    val courseIds: List<String>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    uiState: MainUiState,
    onSelectWeek: (Int) -> Unit,
    onToggleShowWeekend: () -> Unit,
    onOpenQuickTarget: (ScheduleQuickTarget) -> Unit,
    onOpenWustImport: () -> Unit,
    onExportIcs: () -> Unit,
    onSaveCourse: (
        existing: CourseWithWeeks?,
        name: String,
        teacher: String,
        location: String,
        dayOfWeek: Int,
        startSection: Int,
        sectionSpan: Int,
        weeks: List<Int>,
        colorKey: String,
        singleWeekOnly: Boolean,
        targetWeek: Int
    ) -> Unit,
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
    onRevertTweak: (ScheduleTweakEntity) -> Unit,
    onDeleteCourse: (CourseWithWeeks) -> Unit,
    onPrioritizeCourse: (targetCourseId: String, stackCourseIds: List<String>) -> Unit,
    onResetCoursePriority: (courseId: String) -> Unit,
    onBindRemoteCourse: (localCourseId: String, remote: RemotePlatformCourseEntity) -> Unit,
    onUnbindRemoteCourse: (CourseBindingEntity) -> Unit,
    activeSpotlightStep: cn.wust.campus.domain.SpotlightTourStep? = null,
    onNextSpotlight: () -> Unit = {},
    onSkipSpotlight: () -> Unit = {}
) {
    val totalWeeks = uiState.activeTable.totalWeeks.coerceAtLeast(1)
    val pagerState = rememberPagerState(
        initialPage = (uiState.selectedWeek - 1).coerceIn(0, totalWeeks - 1),
        pageCount = { totalWeeks }
    )
    val scope = rememberCoroutineScope()

    LaunchedEffect(uiState.selectedWeek, totalWeeks) {
        val targetPage = (uiState.selectedWeek - 1).coerceIn(0, totalWeeks - 1)
        if (pagerState.currentPage != targetPage) {
            pagerState.animateScrollToPage(targetPage)
        }
    }
    LaunchedEffect(pagerState.settledPage) {
        val w = pagerState.settledPage + 1
        if (w != uiState.selectedWeek) {
            onSelectWeek(w)
        }
    }

    var menuExpanded by remember { mutableStateOf(false) }
    var showWeekPicker by remember { mutableStateOf(false) }
    var expandedStack by remember { mutableStateOf<ExpandedCourseStack?>(null) }
    var detailCourseId by remember { mutableStateOf<String?>(null) }
    var bindingsCourseId by remember { mutableStateOf<String?>(null) }
    var editorDraft by remember { mutableStateOf<CourseEditorDraft?>(null) }
    var tweakDraft by remember { mutableStateOf<SingleTweakDraft?>(null) }

    val tweakedCourseIds = remember(uiState.tweaks) {
        ScheduleTweakEngine.collectTweakedCourseIds(uiState.tweaks)
    }
    val makeupTargetSlots = remember(uiState.tweaks) {
        ScheduleTweakEngine.collectMakeupTargetSlots(uiState.tweaks)
    }

    val darkTheme = when (uiState.settings.themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val isCurrentWeek = uiState.termStatus.currentWeek == uiState.selectedWeek

    Scaffold(
        contentWindowInsets = UiTokens.ZeroInsets,
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                ) {
                    cn.wust.campus.ui.onboarding.OnboardingSpotlightAnchor(
                        step = cn.wust.campus.domain.SpotlightTourStep.SCHEDULE_TOOLS,
                        activeStep = activeSpotlightStep,
                        onNext = onNextSpotlight,
                        onSkip = onSkipSpotlight,
                        cutoutCornerRadius = 16.dp,
                        alignBottom = true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(
                                    onClick = { onSelectWeek(uiState.selectedWeek - 1) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "上一周")
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier
                                        .height(36.dp)
                                        .clickable { showWeekPicker = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Text(
                                            "第${uiState.selectedWeek}周",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        if (isCurrentWeek) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    "本周",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { onSelectWeek(uiState.selectedWeek + 1) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "下一周")
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier
                                        .height(34.dp)
                                        .widthIn(min = 46.dp)
                                        .clickable(onClick = onToggleShowWeekend)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 10.dp)
                                    ) {
                                        Text(
                                            if (uiState.settings.showWeekend) "7天" else "5天",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        editorDraft = CourseEditorDraft(existing = null, prefillDay = 1, prefillStartSection = 1)
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "添加课程")
                                }
                                Box {
                                    IconButton(
                                        onClick = { menuExpanded = true },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "课表菜单")
                                    }
                                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                        DropdownMenuItem(
                                            text = { Text("课表设置") },
                                            onClick = { menuExpanded = false; onOpenQuickTarget(ScheduleQuickTarget.SETTINGS) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("作息时间") },
                                            onClick = { menuExpanded = false; onOpenQuickTarget(ScheduleQuickTarget.PERIODS) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("课表外观") },
                                            onClick = { menuExpanded = false; onOpenQuickTarget(ScheduleQuickTarget.APPEARANCE) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("调课与调休") },
                                            onClick = { menuExpanded = false; onOpenQuickTarget(ScheduleQuickTarget.HOLIDAYS) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("桌面小组件") },
                                            onClick = { menuExpanded = false; onOpenQuickTarget(ScheduleQuickTarget.WIDGETS) }
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text("导入武科大课表") },
                                            onClick = { menuExpanded = false; onOpenWustImport() }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("导出日历 .ics") },
                                            onClick = { menuExpanded = false; onExportIcs() }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            ScheduleBackgroundLayer(style = uiState.settings.scheduleStyle, darkTheme = darkTheme)

            Column(modifier = Modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f)
                ) { page ->
                    val weekNumber = page + 1
                    val columns = remember(
                        uiState.activeTable.semesterStartDate,
                        weekNumber,
                        uiState.settings.showWeekend,
                        uiState.activeTable.firstDayOfWeek,
                        uiState.holidays
                    ) {
                        ScheduleDateUtils.buildWeekColumns(
                            semesterStartDate = uiState.activeTable.semesterStartDate,
                            selectedWeek = weekNumber,
                            showWeekend = uiState.settings.showWeekend,
                            firstDayOfWeek = uiState.activeTable.firstDayOfWeek,
                            holidays = uiState.holidays
                        )
                    }
                    WeekGridPage(
                        weekNumber = weekNumber,
                        columns = columns,
                        courses = uiState.courses,
                        tweakedCourseIds = tweakedCourseIds,
                        makeupTargetSlots = makeupTargetSlots,
                        periods = uiState.periods,
                        style = uiState.settings.scheduleStyle,
                        showNonCurrentWeek = uiState.settings.showNonCurrentWeek,
                        darkTheme = darkTheme,
                        onCourseClick = { detailCourseId = it.course.id },
                        onStackClick = { expandedStack = it },
                        onEmptySlotClick = { dow, sec ->
                            editorDraft = CourseEditorDraft(
                                existing = null,
                                prefillDay = dow,
                                prefillStartSection = sec
                            )
                        }
                    )
                }

                if (uiState.activeTable.remark.isNotBlank()) {
                    ExpandableRemarkBar(remark = uiState.activeTable.remark)
                }
            }
        }
    }

    if (showWeekPicker) {
        WeekPickerSheet(
            totalWeeks = totalWeeks,
            selectedWeek = uiState.selectedWeek,
            currentWeek = uiState.termStatus.currentWeek,
            onDismiss = { showWeekPicker = false },
            onSelect = { w ->
                showWeekPicker = false
                onSelectWeek(w)
                scope.launch { pagerState.animateScrollToPage((w - 1).coerceIn(0, totalWeeks - 1)) }
            }
        )
    }

    expandedStack?.let { stack ->
        val idSet = stack.courseIds.toSet()
        val liveInputs = remember(uiState.courses, stack) {
            uiState.courses
                .filter { it.course.id in idSet }
                .map { cw ->
                    ScheduleBlockInput(
                        courseWithWeeks = cw,
                        inCurrentWeek = stack.weekNumber in cw.weekNumbers
                    )
                }
        }
        val liveOrdered = remember(liveInputs) {
            ScheduleLayoutEngine.stackDayBlocks(liveInputs).flatMap { it.items }
        }
        if (liveOrdered.isEmpty()) {
            expandedStack = null
        } else {
            StackedCoursesSheet(
                dayLabel = stack.dayLabel,
                startSection = stack.startSection,
                endSection = stack.endSection,
                items = liveOrdered,
                tweakedCourseIds = tweakedCourseIds,
                periods = uiState.periods,
                style = uiState.settings.scheduleStyle,
                darkTheme = darkTheme,
                onDismiss = { expandedStack = null },
                onSelectCourse = { cw ->
                    expandedStack = null
                    detailCourseId = cw.course.id
                },
                onPrioritizeCourse = onPrioritizeCourse,
                onResetCoursePriority = onResetCoursePriority
            )
        }
    }

    detailCourseId?.let { cid ->
        val cw = uiState.courses.firstOrNull { it.course.id == cid }
        if (cw == null) {
            detailCourseId = null
        } else {
            val activeTweak = remember(uiState.tweaks, cw.course.id) {
                ScheduleTweakEngine.findActiveTweakForCourse(uiState.tweaks, cw.course.id)
            }
            val singleMoveTweak = activeTweak?.takeIf { it.kind == TweakKind.SINGLE_MOVE.id }
            val originCourse = remember(uiState.courses, singleMoveTweak, cw.course.id) {
                singleMoveTweak?.let { tw ->
                    uiState.courses.firstOrNull { it.course.id == tw.originCourseId && it.course.id != cw.course.id }
                }
            }
            val overlappingSiblings = remember(uiState.courses, cw) {
                val cs = cw.course.startSection
                val ce = cs + cw.course.sectionSpan
                uiState.courses.filter { other ->
                    other.course.dayOfWeek == cw.course.dayOfWeek &&
                        other.course.startSection < ce &&
                        (other.course.startSection + other.course.sectionSpan) > cs
                }
            }
            CourseDetailSheet(
                courseWithWeeks = cw,
                activeTweak = activeTweak,
                originCourse = originCourse,
                overlappingSiblings = overlappingSiblings,
                periods = uiState.periods,
                selectedWeek = uiState.selectedWeek,
                onDismiss = { detailCourseId = null },
                onPrioritize = {
                    onPrioritizeCourse(cw.course.id, overlappingSiblings.map { it.course.id })
                },
                onResetPriority = { onResetCoursePriority(cw.course.id) },
                onEditAll = {
                    detailCourseId = null
                    editorDraft = CourseEditorDraft(existing = cw)
                },
                onOpenTweak = {
                    detailCourseId = null
                    tweakDraft = SingleTweakDraft(
                        courseWithWeeks = cw,
                        existingTweak = singleMoveTweak,
                        sourceWeek = singleMoveTweak?.fromWeek ?: uiState.selectedWeek
                    )
                },
                onRevertTweak = { tw ->
                    detailCourseId = null
                    onRevertTweak(tw)
                },
                onOpenOriginCourse = { orig ->
                    detailCourseId = orig.course.id
                },
                onManageBindings = {
                    detailCourseId = null
                    bindingsCourseId = cw.course.id
                },
                onDelete = {
                    detailCourseId = null
                    onDeleteCourse(cw)
                }
            )
        }
    }

    bindingsCourseId?.let { cid ->
        val cw = uiState.courses.firstOrNull { it.course.id == cid }
        if (cw == null) {
            bindingsCourseId = null
        } else {
            CourseBindingsSheet(
                courseWithWeeks = cw,
                allRemoteCourses = uiState.remoteCourses,
                onDismiss = { bindingsCourseId = null },
                onBind = { remote -> onBindRemoteCourse(cw.course.id, remote) },
                onUnbind = onUnbindRemoteCourse
            )
        }
    }

    tweakDraft?.let { draft ->
        SingleCourseTweakSheet(
            courseWithWeeks = draft.courseWithWeeks,
            existingTweak = draft.existingTweak,
            sourceWeek = draft.sourceWeek,
            totalWeeks = totalWeeks,
            currentWeek = uiState.termStatus.currentWeek,
            onDismiss = { tweakDraft = null },
            onConfirmMove = { targetWeek, targetDay, targetStart, targetSpan, targetLocation, targetTeacher ->
                onTweakSingleCourse(
                    draft.courseWithWeeks,
                    draft.existingTweak,
                    draft.sourceWeek,
                    targetWeek,
                    targetDay,
                    targetStart,
                    targetSpan,
                    targetLocation,
                    targetTeacher
                )
                tweakDraft = null
            },
            onConfirmCancelWeek = {
                onCancelSingleCourseWeek(
                    draft.courseWithWeeks,
                    draft.existingTweak,
                    draft.sourceWeek
                )
                tweakDraft = null
            },
            onRevert = draft.existingTweak?.let { tw ->
                {
                    onRevertTweak(tw)
                    tweakDraft = null
                }
            }
        )
    }

    editorDraft?.let { draft ->
        CourseEditSheet(
            draft = draft,
            totalWeeks = totalWeeks,
            onDismiss = { editorDraft = null },
            onSave = { name, teacher, location, day, startSec, span, weeks, colorKey ->
                onSaveCourse(
                    draft.existing,
                    name,
                    teacher,
                    location,
                    day,
                    startSec,
                    span,
                    weeks,
                    colorKey,
                    false,
                    uiState.selectedWeek
                )
                editorDraft = null
            }
        )
    }
}

@Composable
internal fun ScheduleBackgroundLayer(
    style: ScheduleStyleConfig,
    darkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val blurMod = if (style.bgBlurDp > 0) Modifier.blur(style.bgBlurDp.dp) else Modifier
    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
    ) {
        when {
            !style.customBgUri.isNullOrBlank() -> {
                AsyncImage(
                    model = Uri.parse(style.customBgUri),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(blurMod)
                )
            }
            style.bgPreset == "warm_mist" -> {
                PresetGradientWithAccents(
                    colors = if (darkTheme) listOf(Color(0xFF2B2418), Color(0xFF1A1E19))
                    else listOf(Color(0xFFF6E7C1), Color(0xFFE1ECE0)),
                    orbTop = if (darkTheme) Color(0xFF5A4523).copy(alpha = 0.55f) else Color(0xFFEFC67A).copy(alpha = 0.50f),
                    orbBottom = if (darkTheme) Color(0xFF284130).copy(alpha = 0.45f) else Color(0xFFAED3B5).copy(alpha = 0.42f),
                    modifier = Modifier
                        .fillMaxSize()
                        .then(blurMod)
                )
            }
            style.bgPreset == "lake_blue" -> {
                PresetGradientWithAccents(
                    colors = if (darkTheme) listOf(Color(0xFF142736), Color(0xFF1B1F2E))
                    else listOf(Color(0xFFC9E6FB), Color(0xFFE5ECFC)),
                    orbTop = if (darkTheme) Color(0xFF1F4F73).copy(alpha = 0.55f) else Color(0xFF7EC0F2).copy(alpha = 0.48f),
                    orbBottom = if (darkTheme) Color(0xFF333966).copy(alpha = 0.45f) else Color(0xFFB3C3F5).copy(alpha = 0.42f),
                    modifier = Modifier
                        .fillMaxSize()
                        .then(blurMod)
                )
            }
            style.bgPreset == "sunset_rose" -> {
                PresetGradientWithAccents(
                    colors = if (darkTheme) listOf(Color(0xFF331D27), Color(0xFF241B16))
                    else listOf(Color(0xFFFAD2E0), Color(0xFFFFE8C8)),
                    orbTop = if (darkTheme) Color(0xFF6B2D45).copy(alpha = 0.55f) else Color(0xFFF49AB8).copy(alpha = 0.46f),
                    orbBottom = if (darkTheme) Color(0xFF593822).copy(alpha = 0.45f) else Color(0xFFF7C58B).copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxSize()
                        .then(blurMod)
                )
            }
        }

        val hasBg = !style.customBgUri.isNullOrBlank() || style.bgPreset != "none"
        if (hasBg && style.bgScrimPercent > 0) {
            val scrimColor = MaterialTheme.colorScheme.surface
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scrimColor.copy(alpha = (style.bgScrimPercent / 100f).coerceIn(0f, 0.75f)))
            )
        }
    }
}

@Composable
private fun PresetGradientWithAccents(
    colors: List<Color>,
    orbTop: Color,
    orbBottom: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(Brush.verticalGradient(colors))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val maxSide = size.maxDimension.coerceAtLeast(1f)
            val topCenter = Offset(size.width * 0.84f, size.height * 0.16f)
            val topRadius = maxSide * 0.56f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(orbTop, orbTop.copy(alpha = 0f)),
                    center = topCenter,
                    radius = topRadius
                ),
                radius = topRadius,
                center = topCenter
            )
            val bottomCenter = Offset(size.width * 0.16f, size.height * 0.86f)
            val bottomRadius = maxSide * 0.62f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(orbBottom, orbBottom.copy(alpha = 0f)),
                    center = bottomCenter,
                    radius = bottomRadius
                ),
                radius = bottomRadius,
                center = bottomCenter
            )
        }
    }
}

@Composable
private fun WeekGridPage(
    weekNumber: Int,
    columns: List<DayColumn>,
    courses: List<CourseWithWeeks>,
    tweakedCourseIds: Set<String>,
    makeupTargetSlots: Set<Pair<Int, Int>>,
    periods: List<PeriodTimeEntity>,
    style: ScheduleStyleConfig,
    showNonCurrentWeek: Boolean,
    darkTheme: Boolean,
    onCourseClick: (CourseWithWeeks) -> Unit,
    onStackClick: (ExpandedCourseStack) -> Unit,
    onEmptySlotClick: (dayOfWeek: Int, startSection: Int) -> Unit
) {
    val railWidth = ScheduleCourseCardFormatter.sectionRailWidthDp(style.hideSectionTime).dp
    val rowHeight = style.rowHeightDp.coerceIn(48, 76).dp
    val breakHeight = 20.dp

    fun sectionTopOffset(section: Int): Dp {
        var top = rowHeight * (section - 1)
        if (section >= 5) top += breakHeight
        if (section >= 9) top += breakHeight
        return top
    }

    fun blockHeight(startSection: Int, span: Int): Dp {
        val endSection = (startSection + span - 1).coerceAtMost(12)
        var h = rowHeight * (endSection - startSection + 1)
        if (startSection <= 4 && endSection >= 5) h += breakHeight
        if (startSection <= 8 && endSection >= 9) h += breakHeight
        return h
    }

    val totalGridHeight = rowHeight * 12 + breakHeight * 2
    val gridLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (style.hideGridLines) 0f else 0.45f)

    Column(modifier = Modifier.fillMaxSize()) {
        // Day header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.width(railWidth), contentAlignment = Alignment.Center) {
                Text(
                    "${columns.firstOrNull()?.date?.monthValue ?: ""}月",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
            columns.forEach { col ->
                val isRestCol = col.holiday?.type == "rest"
                val isMakeupCol = !isRestCol && (
                    col.holiday?.type == "makeup" ||
                        (weekNumber to col.dayOfWeek) in makeupTargetSlots
                    )
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            col.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (col.isToday) FontWeight.Bold else FontWeight.Medium,
                            color = if (col.isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                        if (isRestCol || isMakeupCol) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = if (isRestCol) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                }
                            ) {
                                Text(
                                    if (isRestCol) "休" else "补",
                                    fontSize = 8.5.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isRestCol) {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 0.5.dp)
                                )
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (col.isToday) MaterialTheme.colorScheme.primary else Color.Transparent
                    ) {
                        Text(
                            "${col.date.dayOfMonth}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (col.isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        // Scrollable 12-period body
        Row(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            // Left section rail
            Column(
                modifier = Modifier
                    .width(railWidth)
                    .height(totalGridHeight)
            ) {
                for (sec in 1..12) {
                    val p = periods.firstOrNull { it.number == sec }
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
                        if (!style.hideSectionTime && p != null) {
                            Text(
                                p.startTime,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 11.sp
                            )
                            Text(
                                p.endTime,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                lineHeight = 11.sp
                            )
                        }
                    }
                    if (sec == 4) {
                        BreakDividerLabel("午休", breakHeight)
                    } else if (sec == 8) {
                        BreakDividerLabel("晚休", breakHeight)
                    }
                }
            }

            // Day columns canvas
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(totalGridHeight)
            ) {
                columns.forEach { col ->
                    val effectiveDow = if (col.holiday?.type == "makeup" && col.holiday.sourceDayOfWeek != null) {
                        col.holiday.sourceDayOfWeek
                    } else {
                        col.dayOfWeek
                    }
                    val isRestDay = col.holiday?.type == "rest"
                    val isMakeupDay = col.holiday?.type == "makeup"

                    val dayInputs = remember(courses, effectiveDow, weekNumber, showNonCurrentWeek, isRestDay) {
                        if (isRestDay) emptyList()
                        else courses
                            .filter { it.course.dayOfWeek == effectiveDow }
                            .mapNotNull { cw ->
                                val inWeek = weekNumber in cw.weekNumbers
                                if (!inWeek && !showNonCurrentWeek) null
                                else ScheduleBlockInput(
                                    courseWithWeeks = cw,
                                    inCurrentWeek = inWeek,
                                    isRest = false,
                                    isMakeup = isMakeupDay
                                )
                            }
                    }
                    val stacked = remember(dayInputs) { ScheduleLayoutEngine.stackDayBlocks(dayInputs) }

                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(
                                if (isRestDay) {
                                    Modifier.background(
                                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.12f)
                                    )
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        val colWidth = maxWidth

                        // Clickable empty slots + break dividers
                        Column(modifier = Modifier.fillMaxSize()) {
                            for (sec in 1..12) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(rowHeight)
                                        .border(0.4.dp, gridLineColor)
                                        .clickable { onEmptySlotClick(col.dayOfWeek, sec) }
                                )
                                if (sec == 4 || sec == 8) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(breakHeight)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f))
                                    )
                                }
                            }
                        }

                        if (isRestDay) {
                            val restTitle = col.holiday?.name?.trim()?.takeIf { it.isNotBlank() } ?: "放假"
                            Box(
                                modifier = Modifier
                                    .offset(x = 0.dp, y = sectionTopOffset(1))
                                    .width(colWidth)
                                    .height(blockHeight(1, 2))
                                    .padding(horizontal = 1.5.dp, vertical = 2.dp)
                                    .clip(RoundedCornerShape(style.cornerRadiusDp.dp))
                                    .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.58f))
                                    .border(
                                        0.7.dp,
                                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f),
                                        RoundedCornerShape(style.cornerRadiusDp.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        restTitle,
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "停课",
                                        fontSize = 9.sp,
                                        lineHeight = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }

                        // Course blocks (overlapping courses render as full-width stacked deck; tap to expand)
                        val alpha = (style.blockAlphaPercent / 100f).coerceIn(0.45f, 1f)
                        val corner = style.cornerRadiusDp.dp
                        val stackEdgeColor = MaterialTheme.colorScheme.surface

                        stacked.forEach { stack ->
                            val primaryInput = stack.primary
                            val c = primaryInput.courseWithWeeks.course
                            val yOffset = sectionTopOffset(stack.startSection)
                            val h = blockHeight(stack.startSection, stack.sectionSpan)
                            val colorPair = CourseColorPalettes.resolve(style.palettePreset, c.colorKey, darkTheme)
                            val effectiveBg = if (primaryInput.inCurrentWeek) {
                                colorPair.bg.copy(alpha = alpha)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.62f)
                            }
                            val effectiveFg = if (primaryInput.inCurrentWeek) {
                                colorPair.fg
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            val secondBg = stack.items.getOrNull(1)?.let { second ->
                                if (second.inCurrentWeek) {
                                    CourseColorPalettes.resolve(style.palettePreset, second.courseWithWeeks.course.colorKey, darkTheme)
                                        .bg.copy(alpha = (alpha * 0.86f).coerceIn(0.45f, 0.92f))
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.82f)
                                }
                            }
                            val thirdBg = stack.items.getOrNull(2)?.let { third ->
                                if (third.inCurrentWeek) {
                                    CourseColorPalettes.resolve(style.palettePreset, third.courseWithWeeks.course.colorKey, darkTheme)
                                        .bg.copy(alpha = (alpha * 0.72f).coerceIn(0.38f, 0.80f))
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.64f)
                                }
                            }
                            val frontBottomPad = when {
                                !stack.isStacked -> 1.5.dp
                                stack.items.size >= 3 -> 8.dp
                                else -> 5.5.dp
                            }

                            Box(
                                modifier = Modifier
                                    .offset(x = 0.dp, y = yOffset)
                                    .width(colWidth)
                                    .height(h)
                                    .clickable {
                                        if (stack.isStacked) {
                                            onStackClick(
                                                ExpandedCourseStack(
                                                    dayLabel = col.label,
                                                    weekNumber = weekNumber,
                                                    startSection = stack.startSection,
                                                    endSection = stack.endSection,
                                                    courseIds = stack.items.map { it.courseWithWeeks.course.id }
                                                )
                                            )
                                        } else {
                                            onCourseClick(primaryInput.courseWithWeeks)
                                        }
                                    }
                            ) {
                                if (thirdBg != null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(start = 6.dp, end = 6.dp, top = 7.dp, bottom = 1.dp)
                                            .clip(RoundedCornerShape(corner))
                                            .background(thirdBg)
                                            .border(0.75.dp, stackEdgeColor.copy(alpha = 0.85f), RoundedCornerShape(corner))
                                    )
                                }
                                if (secondBg != null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(
                                                start = 3.5.dp,
                                                end = 3.5.dp,
                                                top = 4.dp,
                                                bottom = if (thirdBg != null) 4.dp else 1.dp
                                            )
                                            .clip(RoundedCornerShape(corner))
                                            .background(secondBg)
                                            .border(0.9.dp, stackEdgeColor.copy(alpha = 0.9f), RoundedCornerShape(corner))
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(
                                            start = 1.dp,
                                            end = 1.dp,
                                            top = 1.dp,
                                            bottom = frontBottomPad
                                        )
                                        .clip(RoundedCornerShape(corner))
                                        .background(effectiveBg)
                                        .then(
                                            if (stack.isStacked) {
                                                Modifier.border(
                                                    0.8.dp,
                                                    stackEdgeColor.copy(alpha = 0.75f),
                                                    RoundedCornerShape(corner)
                                                )
                                            } else {
                                                Modifier
                                            }
                                        )
                                ) {
                                    if (!primaryInput.inCurrentWeek) {
                                        val stripeColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                            val step = 12.dp.toPx()
                                            var x = -size.height
                                            while (x < size.width + size.height) {
                                                drawLine(
                                                    color = stripeColor,
                                                    start = Offset(x, size.height),
                                                    end = Offset(x + size.height, 0f),
                                                    strokeWidth = 2f
                                                )
                                                x += step
                                            }
                                        }
                                    }
                                    ScheduleCourseCardContent(
                                        courseName = c.name,
                                        location = c.location,
                                        teacher = c.teacher,
                                        sectionSpan = stack.sectionSpan,
                                        style = style,
                                        effectiveFg = effectiveFg,
                                        inCurrentWeek = primaryInput.inCurrentWeek,
                                        stackedCount = stack.items.size,
                                        isTweaked = c.id in tweakedCourseIds ||
                                            stack.items.any { it.inCurrentWeek && it.courseWithWeeks.course.id in tweakedCourseIds }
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

@Composable
internal fun ScheduleCourseCardContent(
    courseName: String,
    location: String,
    teacher: String,
    sectionSpan: Int,
    style: ScheduleStyleConfig,
    effectiveFg: Color,
    inCurrentWeek: Boolean = true,
    stackedCount: Int = 1,
    isTweaked: Boolean = false,
    modifier: Modifier = Modifier
) {
    val scale = style.fontScale.multiplier
    val isSingleSection = sectionSpan <= 1
    val locationText = ScheduleCourseCardFormatter.formatLocation(location, style.showLocationAt)
    val showTeacherLine = ScheduleCourseCardFormatter.shouldShowTeacher(
        sectionSpan = sectionSpan,
        showTeacher = style.showTeacher,
        hasTeacher = teacher.isNotBlank(),
        hasLocation = locationText.isNotBlank()
    )
    val tightTextStyle = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
    val titleMaxLines = ScheduleCourseCardFormatter.courseTitleMaxLines(
        sectionSpan = sectionSpan,
        hasLocation = locationText.isNotBlank(),
        showTeacher = showTeacherLine
    )
    val titleFontSp = (if (isSingleSection) 10.5f else 11.5f) * scale
    val titleLineHeightSp = (if (isSingleSection) 11.8f else 13.2f) * scale
    val pillCorner = (style.cornerRadiusDp * 0.45f).coerceIn(3f, 7f).dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 2.5.dp, vertical = if (isSingleSection) 2.dp else 3.dp),
        verticalArrangement = Arrangement.spacedBy(if (isSingleSection) 1.dp else 2.dp)
    ) {
        if (!inCurrentWeek || stackedCount > 1 || isTweaked) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isTweaked) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = effectiveFg.copy(alpha = 0.18f)
                        ) {
                            Text(
                                "调",
                                fontSize = 8.sp,
                                lineHeight = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = effectiveFg,
                                style = tightTextStyle,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 3.dp, vertical = 0.5.dp)
                            )
                        }
                    }
                    if (!inCurrentWeek) {
                        Text(
                            "非本周",
                            fontSize = (8.5f * scale).sp,
                            lineHeight = (10f * scale).sp,
                            color = effectiveFg.copy(alpha = 0.85f),
                            style = tightTextStyle,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                if (stackedCount > 1) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = effectiveFg.copy(alpha = 0.16f)
                    ) {
                        Text(
                            "${stackedCount}门",
                            fontSize = 8.5.sp,
                            lineHeight = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = effectiveFg,
                            style = tightTextStyle,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }

        // 课程名使用 weight(1f)，让 Compose 先完整测量下方教室区，确保教室永远不被长课名挤出或折叠
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = sectionSpan <= 2),
            contentAlignment = Alignment.TopStart
        ) {
            Text(
                text = courseName,
                fontSize = titleFontSp.sp,
                lineHeight = titleLineHeightSp.sp,
                fontWeight = FontWeight.SemiBold,
                color = effectiveFg,
                style = tightTextStyle,
                maxLines = titleMaxLines,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (showTeacherLine) {
            Text(
                text = teacher,
                fontSize = (9f * scale).sp,
                lineHeight = (10.8f * scale).sp,
                color = effectiveFg.copy(alpha = 0.78f),
                style = tightTextStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (locationText.isNotBlank()) {
            val locationFontSp = ScheduleCourseCardFormatter.locationFontSizeSp(
                locationText = locationText,
                fontScaleMultiplier = scale,
                sectionSpan = sectionSpan
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(pillCorner))
                    .background(effectiveFg.copy(alpha = 0.10f))
                    .padding(horizontal = 2.dp, vertical = if (isSingleSection) 1.dp else 1.5.dp)
            ) {
                Text(
                    text = locationText,
                    fontSize = locationFontSp.sp,
                    lineHeight = (locationFontSp + 1.4f).sp,
                    fontWeight = FontWeight.Medium,
                    color = effectiveFg.copy(alpha = 0.94f),
                    style = tightTextStyle,
                    softWrap = true
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StackedCoursesSheet(
    dayLabel: String,
    startSection: Int,
    endSection: Int,
    items: List<ScheduleBlockInput>,
    tweakedCourseIds: Set<String>,
    periods: List<PeriodTimeEntity>,
    style: ScheduleStyleConfig,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    onSelectCourse: (CourseWithWeeks) -> Unit,
    onPrioritizeCourse: (targetCourseId: String, stackCourseIds: List<String>) -> Unit,
    onResetCoursePriority: (courseId: String) -> Unit
) {
    val sectionTitle = if (startSection == endSection) {
        "第 $startSection 节"
    } else {
        "第 $startSection-$endSection 节"
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "周$dayLabel · $sectionTitle",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "共 ${items.size} 门",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items.forEachIndexed { idx, item ->
                    val cw = item.courseWithWeeks
                    val c = cw.course
                    val endSec = (c.startSection + c.sectionSpan - 1).coerceAtMost(12)
                    val startHm = periods.firstOrNull { it.number == c.startSection }?.startTime ?: ""
                    val endHm = periods.firstOrNull { it.number == endSec }?.endTime ?: ""
                    val secRange = if (c.sectionSpan > 1) "第 ${c.startSection}-$endSec 节" else "第 ${c.startSection} 节"
                    val timeRange = if (startHm.isNotBlank() && endHm.isNotBlank()) "$startHm-$endHm" else ""
                    val cleanLocation = c.location.trim().trimStart('@', '＠')
                    val metaLine = listOf(secRange, timeRange, cleanLocation).filter { it.isNotBlank() }.joinToString(" · ")
                    val weeksLine = listOf(
                        ScheduleDateUtils.formatWeeksSummary(cw.weekNumbers),
                        c.teacher
                    ).filter { it.isNotBlank() }.joinToString(" · ")
                    val accentColor = if (item.inCurrentWeek) {
                        CourseColorPalettes.resolve(style.palettePreset, c.colorKey, darkTheme).bg
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                    val sameGroupItems = items.filter { it.inCurrentWeek == item.inCurrentWeek }
                    val isTopOfGroup = sameGroupItems.firstOrNull()?.courseWithWeeks?.course?.id == c.id
                    val isPinnedTop = idx == 0 && c.displayPriority > 0
                    val isTweaked = c.id in tweakedCourseIds

                    Card(
                        onClick = { onSelectCourse(cw) },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(5.dp)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(accentColor)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        c.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (item.inCurrentWeek) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        }
                                    ) {
                                        Text(
                                            if (item.inCurrentWeek) "本周" else "非本周",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (item.inCurrentWeek) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                    if (isTweaked) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.tertiaryContainer
                                        ) {
                                            Text(
                                                "调课",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    if (isPinnedTop) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer
                                        ) {
                                            Text(
                                                "优先",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    } else if (idx == 0) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer
                                        ) {
                                            Text(
                                                "置顶",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                if (metaLine.isNotBlank()) {
                                    Text(
                                        metaLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (weeksLine.isNotBlank()) {
                                    Text(
                                        weeksLine,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            when {
                                isPinnedTop -> TextButton(
                                    onClick = { onResetCoursePriority(c.id) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text("取消优先", maxLines = 1, softWrap = false)
                                }

                                !isTopOfGroup && sameGroupItems.size > 1 -> AppCompactTonalButton(
                                    text = "设为优先",
                                    onClick = {
                                        onPrioritizeCourse(
                                            c.id,
                                            sameGroupItems.map { it.courseWithWeeks.course.id }
                                        )
                                    }
                                )

                                c.displayPriority > 0 -> TextButton(
                                    onClick = { onResetCoursePriority(c.id) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text("取消优先", maxLines = 1, softWrap = false)
                                }

                                else -> Icon(
                                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BreakDividerLabel(label: String, height: Dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 9.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WeekPickerSheet(
    totalWeeks: Int,
    selectedWeek: Int,
    currentWeek: Int?,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("切换周次", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (currentWeek != null && currentWeek != selectedWeek) {
                    TextButton(onClick = { onSelect(currentWeek) }) {
                        Text("回到本周（第 $currentWeek 周）")
                    }
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 310.dp)
            ) {
                items((1..totalWeeks).toList()) { w ->
                    val selected = w == selectedWeek
                    val isCur = w == currentWeek
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = when {
                            selected -> MaterialTheme.colorScheme.primary
                            isCur -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        modifier = Modifier.clickable { onSelect(w) }
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "$w",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                            if (isCur) {
                                Text(
                                    "本周",
                                    fontSize = 9.sp,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CourseDetailSheet(
    courseWithWeeks: CourseWithWeeks,
    activeTweak: ScheduleTweakEntity?,
    originCourse: CourseWithWeeks?,
    overlappingSiblings: List<CourseWithWeeks>,
    periods: List<PeriodTimeEntity>,
    selectedWeek: Int,
    onDismiss: () -> Unit,
    onPrioritize: () -> Unit,
    onResetPriority: () -> Unit,
    onEditAll: () -> Unit,
    onOpenTweak: () -> Unit,
    onRevertTweak: (ScheduleTweakEntity) -> Unit,
    onOpenOriginCourse: (CourseWithWeeks) -> Unit,
    onManageBindings: () -> Unit,
    onDelete: () -> Unit
) {
    val c = courseWithWeeks.course
    val weekdayName = ScheduleDateUtils.formatDayShort(c.dayOfWeek)
    val endSec = (c.startSection + c.sectionSpan - 1).coerceAtMost(12)
    val startT = periods.firstOrNull { it.number == c.startSection }?.startTime.orEmpty()
    val endT = periods.firstOrNull { it.number == endSec }?.endTime.orEmpty()
    val timeText = if (startT.isNotBlank() && endT.isNotBlank()) "（$startT - $endT）" else ""
    val cleanLocation = c.location.trim().trimStart('@', '＠')
    val isSingleTweak = activeTweak?.kind == TweakKind.SINGLE_MOVE.id
    val isDayTweak = activeTweak?.kind == TweakKind.DAY_MOVE.id
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    c.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (activeTweak != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            if (isDayTweak) "整天调课" else "临时调课",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Text(
                "$weekdayName ${ScheduleDateUtils.formatSectionRange(c.startSection, c.sectionSpan)} $timeText",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                "周次：${ScheduleDateUtils.formatWeeksSummary(courseWithWeeks.weekNumbers)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (cleanLocation.isNotBlank()) {
                Text("教室：$cleanLocation", style = MaterialTheme.typography.bodyMedium)
            }
            if (c.teacher.isNotBlank()) {
                Text("教师：${c.teacher}", style = MaterialTheme.typography.bodyMedium)
            }
            if (c.className.isNotBlank()) {
                Text("教学班：${c.className}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (activeTweak != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (isDayTweak) "来自整天调课" else "原上课安排",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (isDayTweak) {
                                TextButton(
                                    onClick = { onRevertTweak(activeTweak) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(26.dp)
                                ) {
                                    Text("还原整天调课", style = MaterialTheme.typography.labelMedium)
                                }
                            } else if (originCourse != null) {
                                TextButton(
                                    onClick = { onOpenOriginCourse(originCourse) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(26.dp)
                                ) {
                                    Text("查看原课程", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        Text(
                            if (isDayTweak) activeTweak.title else ScheduleTweakEngine.formatSingleFromLine(activeTweak),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            HorizontalDivider()

            if (overlappingSiblings.size > 1) {
                val isHighestPriority = c.displayPriority > 0 && overlappingSiblings.none {
                    it.course.id != c.id && it.course.displayPriority >= c.displayPriority
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("重课展示顺序", style = MaterialTheme.typography.labelLarge)
                        Text(
                            if (isHighestPriority) "当前已优先展示" else "与同时间另外 ${overlappingSiblings.size - 1} 门课重叠",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isHighestPriority) {
                        TextButton(onClick = onResetPriority) {
                            Text("取消优先")
                        }
                    } else {
                        TextButton(onClick = onPrioritize) {
                            Text("设为优先")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("关联学习平台", style = MaterialTheme.typography.labelLarge)
                    Text(
                        if (courseWithWeeks.bindings.isEmpty()) "还没关联学习平台课程"
                        else courseWithWeeks.bindings.joinToString(" · ") {
                            "${TaskSemantics.sourceLabel(it.source)}：${it.remoteCourseName}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onManageBindings) {
                    Text("管理关联")
                }
            }

            val singleTweak = activeTweak?.takeIf { it.kind == TweakKind.SINGLE_MOVE.id }
            if (singleTweak != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AppPrimaryButton(
                        text = "修改调课",
                        onClick = onOpenTweak,
                        modifier = Modifier.weight(1f)
                    )
                    AppOutlinedButton(
                        text = "还原原安排",
                        onClick = { onRevertTweak(singleTweak) },
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedWeek in courseWithWeeks.weekNumbers) {
                        AppPrimaryButton(
                            text = "调课",
                            onClick = onOpenTweak,
                            modifier = Modifier.weight(1f)
                        )
                        AppOutlinedButton(
                            text = "编辑课程",
                            onClick = onEditAll,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        AppPrimaryButton(
                            text = "编辑课程",
                            onClick = onEditAll,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        if (activeTweak != null) "删除本次" else "删除课程",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CourseBindingsSheet(
    courseWithWeeks: CourseWithWeeks,
    allRemoteCourses: List<RemotePlatformCourseEntity>,
    onDismiss: () -> Unit,
    onBind: (RemotePlatformCourseEntity) -> Unit,
    onUnbind: (CourseBindingEntity) -> Unit
) {
    val boundRemoteIds = courseWithWeeks.bindings.map { it.remoteCourseId }.toSet()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "管理「${courseWithWeeks.course.name}」平台关联",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "手动关联后，自动同步不会覆盖",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (courseWithWeeks.bindings.isNotEmpty()) {
                Text("已关联", style = MaterialTheme.typography.labelLarge)
                courseWithWeeks.bindings.forEach { b ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(b.remoteCourseName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${TaskSemantics.sourceLabel(b.source)} · ${if (b.isManual) "手动指定" else "自动匹配"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            AppCompactTonalButton(text = "取消关联", onClick = { onUnbind(b) })
                        }
                    }
                }
            }

            Text("可选平台课程", style = MaterialTheme.typography.labelLarge)
            val candidates = allRemoteCourses.filter { it.id !in boundRemoteIds }
            if (candidates.isEmpty()) {
                Text(
                    "暂无其他可关联的平台课程，请先在「我的」同步学业平台。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                candidates.forEach { remote ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(remote.remoteName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOf(TaskSemantics.sourceLabel(remote.source), remote.teacher)
                                        .filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            AppCompactTonalButton(text = "关联", onClick = { onBind(remote) })
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SingleCourseTweakSheet(
    courseWithWeeks: CourseWithWeeks,
    existingTweak: ScheduleTweakEntity?,
    sourceWeek: Int,
    totalWeeks: Int,
    currentWeek: Int?,
    onDismiss: () -> Unit,
    onConfirmMove: (
        targetWeek: Int,
        targetDayOfWeek: Int,
        targetStartSection: Int,
        targetSectionSpan: Int,
        targetLocation: String,
        targetTeacher: String
    ) -> Unit,
    onConfirmCancelWeek: () -> Unit,
    onRevert: (() -> Unit)? = null
) {
    val c = courseWithWeeks.course
    val originWeek = existingTweak?.fromWeek ?: sourceWeek
    val originDay = existingTweak?.fromDayOfWeek ?: c.dayOfWeek
    val originStart = existingTweak?.fromStartSection ?: c.startSection
    val originSpan = existingTweak?.fromSectionSpan ?: c.sectionSpan
    val originLocation = (existingTweak?.fromLocation ?: c.location).trim().trimStart('@', '＠')
    val originTeacher = existingTweak?.fromTeacher ?: c.teacher

    var mode by remember(existingTweak?.id) {
        mutableStateOf("move")
    }
    var targetWeek by remember(existingTweak?.id, sourceWeek) {
        mutableIntStateOf((existingTweak?.toWeek ?: originWeek).coerceIn(1, totalWeeks.coerceAtLeast(1)))
    }
    var targetDay by remember(existingTweak?.id) {
        mutableIntStateOf((existingTweak?.toDayOfWeek ?: originDay).coerceIn(1, 7))
    }
    var targetStart by remember(existingTweak?.id) {
        mutableIntStateOf((existingTweak?.toStartSection ?: originStart).coerceIn(1, 12))
    }
    var targetSpan by remember(existingTweak?.id) {
        mutableIntStateOf((existingTweak?.toSectionSpan ?: originSpan).coerceIn(1, 4))
    }
    var targetLocation by remember(existingTweak?.id) {
        mutableStateOf(
            (existingTweak?.toLocation?.takeIf { it.isNotBlank() } ?: originLocation)
                .trim()
                .trimStart('@', '＠')
        )
    }
    var targetTeacher by remember(existingTweak?.id) {
        mutableStateOf(existingTweak?.toTeacher?.takeIf { it.isNotBlank() } ?: originTeacher)
    }

    val safeSpan = targetSpan.coerceAtMost((13 - targetStart).coerceIn(1, 4))
    val fromSummary = listOf(
        "第 $originWeek 周",
        ScheduleDateUtils.formatDayShort(originDay),
        ScheduleDateUtils.formatSectionRange(originStart, originSpan),
        originLocation
    ).filter { it.isNotBlank() }.joinToString(" · ")

    val toSummary = if (mode == "cancel") {
        "第 $originWeek 周停课（其余周次不变）"
    } else {
        listOf(
            "第 $targetWeek 周",
            ScheduleDateUtils.formatDayShort(targetDay),
            ScheduleDateUtils.formatSectionRange(targetStart, safeSpan),
            targetLocation.trim()
        ).filter { it.isNotBlank() }.joinToString(" · ")
    }

    val matchesOrigin = targetWeek == originWeek &&
        targetDay == originDay &&
        targetStart == originStart &&
        safeSpan == originSpan &&
        targetLocation.trim() == originLocation &&
        targetTeacher.trim() == originTeacher.trim()

    val isUnchanged = mode == "move" && existingTweak == null && matchesOrigin

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val weekRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = (targetWeek - 2).coerceAtLeast(0)
    )
    val sectionRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = (targetStart - 3).coerceAtLeast(0)
    )
    val weekOptions = remember(totalWeeks) { (1..totalWeeks.coerceAtLeast(1)).toList() }
    val sectionOptions = remember { (1..12).toList() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (existingTweak != null) "修改本次调课" else "临时调课",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        c.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (onRevert != null) {
                    TextButton(onClick = onRevert) {
                        Text("还原原安排")
                    }
                }
            }

            AppSegmentedChoiceRow(
                options = listOf("move" to "调时间 / 教室", "cancel" to "第${originWeek}周停课"),
                selected = mode,
                onSelect = { mode = it }
            )

            // 调前 -> 调后实时对比卡
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "原安排",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            fromSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (mode == "cancel") "调整为" else "调至",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            toSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (mode == "move") {
                Text("目标周次", style = MaterialTheme.typography.labelLarge)
                LazyRow(
                    state = weekRowState,
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    lazyRowItems(weekOptions, key = { it }) { w ->
                        val suffix = when {
                            w == originWeek -> "原"
                            w == currentWeek -> "今"
                            else -> ""
                        }
                        val label = if (suffix.isNotEmpty()) "第${w}周·$suffix" else "第${w}周"
                        FilterChip(
                            selected = targetWeek == w,
                            onClick = { targetWeek = w },
                            label = { Text(label, maxLines = 1, softWrap = false) }
                        )
                    }
                }

                Text("目标星期", style = MaterialTheme.typography.labelLarge)
                AppWeekdayPillRow(
                    selectedDay = targetDay,
                    onSelect = { targetDay = it }
                )

                Text("起始节次", style = MaterialTheme.typography.labelLarge)
                LazyRow(
                    state = sectionRowState,
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    lazyRowItems(sectionOptions, key = { it }) { sec ->
                        FilterChip(
                            selected = targetStart == sec,
                            onClick = { targetStart = sec },
                            label = { Text("第${sec}节", maxLines = 1, softWrap = false) }
                        )
                    }
                }

                Text("持续节数", style = MaterialTheme.typography.labelLarge)
                AppSegmentedChoiceRow(
                    options = listOf(1 to "1 节", 2 to "2 节", 3 to "3 节", 4 to "4 节"),
                    selected = safeSpan,
                    onSelect = { targetSpan = it }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = targetLocation,
                        onValueChange = { targetLocation = it },
                        label = { Text("教室") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = targetTeacher,
                        onValueChange = { targetTeacher = it },
                        label = { Text("教师") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppOutlinedButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                AppPrimaryButton(
                    text = when {
                        mode == "cancel" -> "确认停课"
                        existingTweak != null && matchesOrigin -> "恢复原安排"
                        existingTweak != null -> "保存修改"
                        else -> "确认调课"
                    },
                    onClick = {
                        if (mode == "cancel") {
                            onConfirmCancelWeek()
                        } else {
                            onConfirmMove(
                                targetWeek,
                                targetDay,
                                targetStart,
                                safeSpan,
                                targetLocation.trim(),
                                targetTeacher.trim()
                            )
                        }
                    },
                    enabled = !isUnchanged,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CourseEditSheet(
    draft: CourseEditorDraft,
    totalWeeks: Int,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        teacher: String,
        location: String,
        dayOfWeek: Int,
        startSection: Int,
        sectionSpan: Int,
        weeks: List<Int>,
        colorKey: String
    ) -> Unit
) {
    val existing = draft.existing
    var name by remember { mutableStateOf(existing?.course?.name.orEmpty()) }
    var teacher by remember { mutableStateOf(existing?.course?.teacher.orEmpty()) }
    var location by remember { mutableStateOf(existing?.course?.location.orEmpty().trim().trimStart('@', '＠')) }
    var dayOfWeek by remember { mutableIntStateOf(existing?.course?.dayOfWeek ?: draft.prefillDay) }
    var startSection by remember { mutableIntStateOf(existing?.course?.startSection ?: draft.prefillStartSection) }
    var sectionSpan by remember { mutableIntStateOf(existing?.course?.sectionSpan ?: 2) }
    var colorKey by remember { mutableStateOf(existing?.course?.colorKey ?: "mint") }
    var selectedWeeks by remember {
        mutableStateOf(
            existing?.weekNumbers?.toSet() ?: (1..totalWeeks.coerceAtMost(16)).toSet()
        )
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                if (existing == null) "添加课程" else "编辑课程",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("课程名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("教室") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = teacher,
                    onValueChange = { teacher = it },
                    label = { Text("教师") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Text("星期", style = MaterialTheme.typography.labelLarge)
            AppWeekdayPillRow(
                selectedDay = dayOfWeek,
                onSelect = { dayOfWeek = it }
            )

            Text("起始节次（共 12 节）", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (sec in 1..12) {
                    FilterChip(
                        selected = startSection == sec,
                        onClick = { startSection = sec },
                        label = { Text("第${sec}节", maxLines = 1, softWrap = false) }
                    )
                }
            }

            Text("持续节数", style = MaterialTheme.typography.labelLarge)
            AppSegmentedChoiceRow(
                options = listOf(1 to "1 节", 2 to "2 节", 3 to "3 节", 4 to "4 节"),
                selected = sectionSpan,
                onSelect = { sectionSpan = it }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("上课周次（点选离散周）", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { selectedWeeks = (1..totalWeeks).toSet() },
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) { Text("全选", fontSize = 12.sp) }
                    TextButton(
                        onClick = { selectedWeeks = (1..totalWeeks).filter { it % 2 == 1 }.toSet() },
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) { Text("单周", fontSize = 12.sp) }
                    TextButton(
                        onClick = { selectedWeeks = (1..totalWeeks).filter { it % 2 == 0 }.toSet() },
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) { Text("双周", fontSize = 12.sp) }
                }
            }
            val chunked = (1..totalWeeks).chunked(7)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                chunked.forEach { rowWeeks ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowWeeks.forEach { w ->
                            val active = w in selectedWeeks
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        selectedWeeks = if (active) selectedWeeks - w else selectedWeeks + w
                                    }
                            ) {
                                Text(
                                    "$w",
                                    textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                        repeat(7 - rowWeeks.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Text("色块主题", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CourseColorPalettes.keys.forEach { key ->
                    val pair = CourseColorPalettes.resolve(cn.wust.campus.data.prefs.CoursePalettePreset.SHIGUANG, key, false)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(pair.bg)
                            .border(
                                width = if (colorKey == key) 2.5.dp else 1.dp,
                                color = if (colorKey == key) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape = CircleShape
                            )
                            .clickable { colorKey = key }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppOutlinedButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                AppPrimaryButton(
                    text = "保存",
                    onClick = {
                        onSave(
                            name.trim(),
                            teacher.trim(),
                            location.trim(),
                            dayOfWeek,
                            startSection,
                            sectionSpan,
                            selectedWeeks.sorted(),
                            colorKey
                        )
                    },
                    enabled = name.isNotBlank() && selectedWeeks.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ExpandableRemarkBar(remark: String) {
    val remarkItems = remember(remark) { ScheduleDateUtils.parseRemarkLines(remark) }
    if (remarkItems.isEmpty()) return

    var expanded by rememberSaveable(remark) { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "备注课程 (${remarkItems.size})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false
                )
                if (!expanded) {
                    Text(
                        text = remarkItems.joinToString("；"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起备注课程" else "展开备注课程",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    remarkItems.forEachIndexed { index, item ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "${index + 1}. $item",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
