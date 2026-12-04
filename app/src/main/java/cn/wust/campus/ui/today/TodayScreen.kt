package cn.wust.campus.ui.today

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.PeriodTimeEntity
import cn.wust.campus.data.db.TaskEntity
import cn.wust.campus.domain.CourseSessionWindow
import cn.wust.campus.domain.DailyAgendaResolver
import cn.wust.campus.domain.ResolvedDayAgenda
import cn.wust.campus.domain.ScheduleDateUtils
import cn.wust.campus.domain.TaskDeadlineFormatter
import cn.wust.campus.domain.TaskDisplayState
import cn.wust.campus.domain.TaskSemantics
import cn.wust.campus.domain.TermPhase
import cn.wust.campus.platforms.PlatformAppLauncher
import cn.wust.campus.platforms.PlatformLaunchTarget
import cn.wust.campus.ui.components.AppCompactTonalButton
import cn.wust.campus.ui.components.AppOutlinedButton
import cn.wust.campus.ui.components.AppPrimaryButton
import cn.wust.campus.ui.components.AppSegmentedChoiceRow
import cn.wust.campus.ui.components.EqualActionButtonsRow
import cn.wust.campus.ui.components.UiTokens
import cn.wust.campus.ui.state.MainUiState
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    uiState: MainUiState,
    listState: LazyListState = rememberLazyListState(),
    onRefresh: () -> Unit,
    onOpenWustLogin: () -> Unit,
    onLoadSampleData: () -> Unit,
    onOpenPlatformLogin: (String) -> Unit,
    onDismissExpiredPlatform: (String) -> Unit = {},
    onToggleTask: (TaskEntity) -> Unit,
    onIgnoreRemoteCourse: (String) -> Unit,
    onAddManualTask: (title: String, course: CourseEntity?, dueBucket: String, dueLabel: String, dueExact: String) -> Unit,
    onJumpToSchedule: () -> Unit,
    activeSpotlightStep: cn.wust.campus.domain.SpotlightTourStep? = null,
    onNextSpotlight: () -> Unit = {},
    onSkipSpotlight: () -> Unit = {}
) {
    var selectedFilter by remember { mutableStateOf("all") }
    var inspectingTask by remember { mutableStateOf<TaskEntity?>(null) }
    var showAddTaskSheet by remember { mutableStateOf(false) }

    // 本地分钟级时钟驱动：断网或平台登录过期时，待办倒计时、紧急分组与下节课窗口仍实时更新
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            val current = System.currentTimeMillis()
            nowMs = current
            val delayToNextMinute = (60_000L - (current % 60_000L)).coerceAtLeast(1_000L)
            delay(delayToNextMinute)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        nowMs = System.currentTimeMillis()
    }

    val nowZoned = remember(nowMs) {
        Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault())
    }
    val today = nowZoned.toLocalDate()
    val todayDow = today.dayOfWeek.value // 1..7
    val todayLabel = remember(today) {
        val weekday = arrayOf("", "周一", "周二", "周三", "周四", "周五", "周六", "周日")[todayDow]
        "${today.monthValue} 月 ${today.dayOfMonth} 日 · $weekday"
    }

    val dayAgenda = remember(
        today,
        uiState.activeTable.semesterStartDate,
        uiState.activeTable.totalWeeks,
        uiState.courses,
        uiState.holidays
    ) {
        DailyAgendaResolver.resolveDayAgenda(
            date = today,
            semesterStartDate = uiState.activeTable.semesterStartDate,
            totalWeeks = uiState.activeTable.totalWeeks,
            courses = uiState.courses,
            holidays = uiState.holidays
        )
    }

    val nextWindow = remember(dayAgenda.courses, uiState.periods, nowMs) {
        DailyAgendaResolver.pickNextOrCurrentCourse(
            dayAgenda.courses,
            uiState.periods,
            now = nowZoned.toLocalTime()
        )
    }

    val hasLocalWustData = uiState.courses.isNotEmpty() || uiState.grades.isNotEmpty()
    val expiredPlatforms = remember(
        uiState.platforms,
        hasLocalWustData,
        uiState.settings.dismissedExpiredPlatformIds
    ) {
        cn.wust.campus.domain.OfflineSyncPolicy.visibleExpiredPlatforms(
            platforms = uiState.platforms,
            hasLocalWustData = hasLocalWustData,
            dismissedIds = uiState.settings.dismissedExpiredPlatformIds
        )
    }

    val enabledPlatforms = remember(uiState.settings.enabledLearningPlatforms) {
        cn.wust.campus.platforms.PlatformCatalog.enabledLearningPlatforms(
            uiState.settings.enabledLearningPlatforms
        )
    }
    val filterOptions = remember(enabledPlatforms) {
        buildList {
            add("all" to "全部")
            add("urgent" to "紧急待办")
            enabledPlatforms.forEach { p ->
                add(p.id to p.shortName)
            }
            add("manual" to "手动")
        }
    }
    val activeFilter = if (filterOptions.any { it.first == selectedFilter }) selectedFilter else "all"
    val selectedFilterExpiredPlatform = remember(activeFilter, uiState.platforms, expiredPlatforms) {
        cn.wust.campus.domain.OfflineSyncPolicy.selectedFilterExpiredPlatform(
            activeFilter = activeFilter,
            platforms = uiState.platforms,
            visibleBannerPlatformId = expiredPlatforms.firstOrNull()?.id
        )
    }

    val filteredTasks = remember(uiState.tasks, activeFilter, nowMs) {
        uiState.tasks.filter { t ->
            when (activeFilter) {
                "all" -> true
                "urgent" -> TaskDeadlineFormatter.isUrgent(t, nowMs = nowMs) && !TaskSemantics.isHandled(t)
                else -> t.source == activeFilter
            }
        }
    }

    val sortedPending = remember(filteredTasks, nowMs) {
        DailyAgendaResolver.sortPendingTasksForWidget(filteredTasks, nowMs = nowMs)
    }
    val urgentTasks = remember(sortedPending, nowMs) {
        sortedPending.filter { TaskDeadlineFormatter.isUrgent(it, nowMs = nowMs) }
    }
    val upcomingTasks = remember(sortedPending, nowMs) {
        sortedPending.filter { !TaskDeadlineFormatter.isUrgent(it, nowMs = nowMs) }
    }
    val handledTasks = remember(filteredTasks) {
        filteredTasks.filter { TaskSemantics.isHandled(it) }
    }

    Scaffold(
        contentWindowInsets = UiTokens.ZeroInsets,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("今日", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            "$todayLabel · ${ScheduleDateUtils.formatShortStatus(uiState.termStatus)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (enabledPlatforms.isNotEmpty()) {
                        if (uiState.isAnyLearningPlatformSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = 14.dp)
                                    .size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            IconButton(onClick = onRefresh) {
                                Icon(Icons.Default.Refresh, contentDescription = "同步待办")
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddTaskSheet = true },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Icon(Icons.Default.Add, contentDescription = "新建待办")
            }
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "hero") {
                cn.wust.campus.ui.onboarding.OnboardingSpotlightAnchor(
                    step = cn.wust.campus.domain.SpotlightTourStep.TODAY_OVERVIEW,
                    activeStep = activeSpotlightStep,
                    onNext = onNextSpotlight,
                    onSkip = onSkipSpotlight,
                    cutoutCornerRadius = 22.dp,
                    alignBottom = true,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TodayHeroCard(
                        uiState = uiState,
                        dayAgenda = dayAgenda,
                        nextWindow = nextWindow,
                        onOpenWustLogin = onOpenWustLogin,
                        onLoadSampleData = onLoadSampleData,
                        onJumpToSchedule = onJumpToSchedule
                    )
                }
            }

            if (expiredPlatforms.isNotEmpty()) {
                item(key = "expired_banner") {
                    val first = expiredPlatforms.first()
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "${first.displayName}已断开",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "本地待办仍可查看，需要更新时再登录",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            AppCompactTonalButton(
                                text = "登录",
                                onClick = {
                                    if (first.id == "wust") onOpenWustLogin() else onOpenPlatformLogin(first.id)
                                }
                            )
                            IconButton(
                                onClick = { onDismissExpiredPlatform(first.id) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "关闭提示",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            item(key = "filter_chips") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filterOptions.forEach { (key, label) ->
                        FilterChip(
                            selected = activeFilter == key,
                            onClick = { selectedFilter = key },
                            label = { Text(label) }
                        )
                    }
                }
            }

            if (selectedFilterExpiredPlatform != null) {
                item(key = "selected_filter_expired_hint") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${selectedFilterExpiredPlatform.displayName}已断开，本地待办仍可查看",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            AppCompactTonalButton(
                                text = "登录",
                                onClick = { onOpenPlatformLogin(selectedFilterExpiredPlatform.id) }
                            )
                        }
                    }
                }
            }

            if (urgentTasks.isNotEmpty()) {
                item(key = "hdr_urgent") {
                    SectionHeader(
                        title = "紧急待办",
                        count = urgentTasks.size,
                        urgent = true
                    )
                }
                items(urgentTasks, key = { it.id }) { task ->
                    TaskItemCard(
                        task = task,
                        nowMs = nowMs,
                        onToggle = { onToggleTask(task) },
                        onClick = { inspectingTask = task }
                    )
                }
            }

            if (upcomingTasks.isNotEmpty()) {
                item(key = "hdr_upcoming") {
                    SectionHeader(title = "本周待办", count = upcomingTasks.size, urgent = false)
                }
                items(upcomingTasks, key = { it.id }) { task ->
                    TaskItemCard(
                        task = task,
                        nowMs = nowMs,
                        onToggle = { onToggleTask(task) },
                        onClick = { inspectingTask = task }
                    )
                }
            }

            if (handledTasks.isNotEmpty()) {
                item(key = "hdr_handled") {
                    SectionHeader(title = "已处理", count = handledTasks.size, urgent = false)
                }
                items(handledTasks, key = { it.id }) { task ->
                    TaskItemCard(
                        task = task,
                        nowMs = nowMs,
                        onToggle = { onToggleTask(task) },
                        onClick = { inspectingTask = task }
                    )
                }
            }

            if (filteredTasks.isEmpty()) {
                item(key = "empty_todos") {
                    val emptyHint = when {
                        selectedFilterExpiredPlatform != null -> "重新登录后同步最新待办"
                        enabledPlatforms.isEmpty() || activeFilter == "manual" -> "点右下角即可新建个人待办"
                        else -> "可在「我的」登录${enabledPlatforms.joinToString("、") { it.shortName }}，或点右下角新建待办"
                    }
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("当前没有待办", style = MaterialTheme.typography.titleSmall)
                            Text(
                                emptyHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            val syncFooter = cn.wust.campus.domain.OfflineSyncPolicy.resolveTodaySyncFooter(
                activeFilter = activeFilter,
                enabledLearningPlatforms = uiState.settings.enabledLearningPlatforms,
                platforms = uiState.platforms,
                tasks = uiState.tasks,
                lastPlatformSyncEpochMs = uiState.settings.lastPlatformSyncEpochMs,
                legacyLastSyncText = uiState.settings.lastSyncText,
                nowMs = nowMs
            )
            if (syncFooter != null) {
                item(key = "platform_sync_footer") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        syncFooter.syncTimeLine?.let { timeLine ->
                            Text(
                                text = timeLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (syncFooter.isStale) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                },
                                textAlign = TextAlign.Center
                            )
                        }
                        Text(
                            text = syncFooter.boundaryNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    inspectingTask?.let { task ->
        val latest = uiState.tasks.firstOrNull { it.id == task.id } ?: task
        TaskDetailSheet(
            task = latest,
            nowMs = nowMs,
            onDismiss = { inspectingTask = null },
            onToggle = { onToggleTask(latest) },
            onIgnoreRemoteCourse = latest.remoteCourseId
                ?.takeIf { latest.source != "manual" }
                ?.let { rid ->
                    {
                        onIgnoreRemoteCourse(rid)
                        inspectingTask = null
                    }
                }
        )
    }

    if (showAddTaskSheet) {
        AddManualTaskSheet(
            courses = uiState.courses.map { it.course }.distinctBy { it.name },
            onDismiss = { showAddTaskSheet = false },
            onConfirm = { title, course, bucket, dueLabel, dueExact ->
                onAddManualTask(title, course, bucket, dueLabel, dueExact)
                showAddTaskSheet = false
            }
        )
    }
}

@Composable
private fun TodayHeroCard(
    uiState: MainUiState,
    dayAgenda: ResolvedDayAgenda,
    nextWindow: CourseSessionWindow?,
    onOpenWustLogin: () -> Unit,
    onLoadSampleData: () -> Unit,
    onJumpToSchedule: () -> Unit
) {
    val todayCourses = dayAgenda.courses
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when {
                uiState.courses.isEmpty() -> {
                    Text(
                        "还没有导入课表",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        "登录武科大教务，同步本学期课表、成绩与考试安排",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    EqualActionButtonsRow(
                        primaryText = if (uiState.isWustSyncing) "同步中..." else "登录教务",
                        onPrimaryClick = onOpenWustLogin,
                        primaryEnabled = !uiState.isWustSyncing,
                        secondaryText = "先看看效果",
                        onSecondaryClick = onLoadSampleData,
                        secondaryEnabled = !uiState.isWustSyncing,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                uiState.termStatus.phase != TermPhase.ACTIVE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                if (uiState.termStatus.phase == TermPhase.BEFORE_START) {
                                    "距离开学还有 ${uiState.termStatus.daysUntilStart} 天"
                                } else {
                                    "当前处于假期"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                "可在课表页查看任意周次安排，或在课表设置调整开学日期。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        AppCompactTonalButton(text = "看课表", onClick = onJumpToSchedule)
                    }
                }
                dayAgenda.isRestDay -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                dayAgenda.holidayBadge ?: "今日放假",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                "全天无排课",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        AppCompactTonalButton(text = "看课表", onClick = onJumpToSchedule)
                    }
                }
                nextWindow != null -> {
                    val nextCourse = nextWindow.item
                    val timeRange = "${nextWindow.startTimeText} - ${nextWindow.endTimeText}"
                    val statusHead = if (nextWindow.isInProgress) "正在上课" else "下一节课"
                    val makeupSuffix = if (dayAgenda.isMakeupDay) " · 调休补课" else ""
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "$statusHead · 今日共 ${todayCourses.size} 节$makeupSuffix",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        AppCompactTonalButton(text = "打开课表", onClick = onJumpToSchedule)
                    }
                    Text(
                        nextCourse.course.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        listOf(
                            timeRange,
                            nextCourse.course.location.ifBlank { "地点未定" },
                            nextCourse.course.teacher
                        ).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "今日已无剩余课程",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                if (todayCourses.isEmpty()) "今天全天无排课" else "今日 ${todayCourses.size} 节课均已结束",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        AppCompactTonalButton(text = "看课表", onClick = onJumpToSchedule)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int, urgent: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        Text(
            "$count 项",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun TaskItemCard(
    task: TaskEntity,
    nowMs: Long,
    onToggle: () -> Unit,
    onClick: () -> Unit
) {
    val state = TaskSemantics.displayState(task)
    val deadline = TaskDeadlineFormatter.resolve(task, nowMs = nowMs)
    val isHandled = state != TaskDisplayState.PENDING
    val containerColor = when (state) {
        TaskDisplayState.PENDING -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.62f)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(
                        when (state) {
                            TaskDisplayState.PLATFORM_SUBMITTED -> MaterialTheme.colorScheme.tertiaryContainer
                            TaskDisplayState.LOCAL_MARKED, TaskDisplayState.MANUAL_DONE -> MaterialTheme.colorScheme.secondaryContainer
                            TaskDisplayState.PENDING -> MaterialTheme.colorScheme.surface
                        }
                    )
                    .clickable(onClick = onToggle),
                contentAlignment = Alignment.Center
            ) {
                when (state) {
                    TaskDisplayState.PLATFORM_SUBMITTED -> Icon(
                        Icons.Default.Lock,
                        contentDescription = "平台已交",
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    TaskDisplayState.LOCAL_MARKED, TaskDisplayState.MANUAL_DONE -> Icon(
                        Icons.Default.Check,
                        contentDescription = "已标记完成",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    TaskDisplayState.PENDING -> Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (isHandled) TextDecoration.LineThrough else TextDecoration.None,
                    color = if (isHandled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            TaskSemantics.sourceLabel(task.source),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (task.courseName.isNotBlank()) {
                        Text(
                            task.courseName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (state == TaskDisplayState.LOCAL_MARKED) {
                    Text(
                        TaskSemantics.LOCAL_DONE_NOTICE,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                when (state) {
                    TaskDisplayState.PLATFORM_SUBMITTED -> Text(
                        deadline.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                        softWrap = false
                    )
                    TaskDisplayState.LOCAL_MARKED -> Text(
                        "本地已标",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                    TaskDisplayState.MANUAL_DONE -> Text(
                        "已完成",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                    TaskDisplayState.PENDING -> Text(
                        deadline.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        color = when {
                            deadline.isUrgent -> MaterialTheme.colorScheme.error
                            deadline.isOverdue -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.primary
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskDetailSheet(
    task: TaskEntity,
    nowMs: Long,
    onDismiss: () -> Unit,
    onToggle: () -> Unit,
    onIgnoreRemoteCourse: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val state = TaskSemantics.displayState(task)
    val detailDeadline = TaskDeadlineFormatter.formatDetailDeadline(task, nowMs = nowMs)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(task.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "${TaskSemantics.sourceLabel(task.source)} · ${task.courseName} · ${task.type}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!detailDeadline.isNullOrBlank()) {
                Text(
                    "截止时间：$detailDeadline",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (task.detail.isNotBlank()) {
                Text(
                    task.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state == TaskDisplayState.LOCAL_MARKED) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Text(
                        TaskSemantics.LOCAL_DONE_NOTICE,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
            val toggleLabel = when (state) {
                TaskDisplayState.PLATFORM_SUBMITTED -> "平台已交"
                TaskDisplayState.LOCAL_MARKED -> "取消本地标记"
                TaskDisplayState.MANUAL_DONE -> "恢复待办"
                TaskDisplayState.PENDING -> if (task.source == "manual") "标为完成" else "本地标为完成"
            }
            val launchTarget = remember(task.source, task.originUrl) {
                PlatformAppLauncher.resolveForContext(context, task.source, task.originUrl)
            }
            val canOpenPlatform = task.source != "manual" && launchTarget !is PlatformLaunchTarget.Unavailable
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (canOpenPlatform) {
                    AppOutlinedButton(
                        text = TaskSemantics.sourceActionLabel(task.source),
                        onClick = {
                            PlatformAppLauncher.launchTaskPlatform(context, task.source, task.originUrl)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                AppPrimaryButton(
                    text = toggleLabel,
                    onClick = onToggle,
                    enabled = state != TaskDisplayState.PLATFORM_SUBMITTED,
                    modifier = Modifier.weight(1f)
                )
            }
            val webFallbackForApp = (launchTarget as? PlatformLaunchTarget.App)?.fallbackUrl
            if (webFallbackForApp != null || onIgnoreRemoteCourse != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (webFallbackForApp != null) {
                        TextButton(
                            onClick = { PlatformAppLauncher.openWebUrl(context, webFallbackForApp) }
                        ) {
                            Text(
                                "打开网页",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (onIgnoreRemoteCourse != null) {
                        TextButton(onClick = onIgnoreRemoteCourse) {
                            Text(
                                "不再提醒这门课",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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
private fun AddManualTaskSheet(
    courses: List<CourseEntity>,
    onDismiss: () -> Unit,
    onConfirm: (title: String, course: CourseEntity?, dueBucket: String, dueLabel: String, dueExact: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var selectedCourse by remember { mutableStateOf<CourseEntity?>(courses.firstOrNull()) }
    var urgent by remember { mutableStateOf(false) }
    var dueText by remember { mutableStateOf("明天 22:00") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("新建待办", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("待办内容") },
                placeholder = { Text("例如：提交操作系统实验二报告") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = dueText,
                onValueChange = { dueText = it },
                label = { Text("截止说明") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            AppSegmentedChoiceRow(
                options = listOf(false to "本周待办", true to "紧急待办"),
                selected = urgent,
                onSelect = { urgent = it }
            )
            if (courses.isNotEmpty()) {
                Text("关联课程", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedCourse == null,
                        onClick = { selectedCourse = null },
                        label = { Text("不关联", maxLines = 1, softWrap = false) }
                    )
                    courses.take(12).forEach { c ->
                        FilterChip(
                            selected = selectedCourse?.id == c.id,
                            onClick = { selectedCourse = c },
                            label = { Text(c.name.take(10), maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                        if (title.isNotBlank()) {
                            onConfirm(
                                title.trim(),
                                selectedCourse,
                                if (urgent) "urgent" else "week",
                                dueText.ifBlank { if (urgent) "今天截止" else "本周" },
                                dueText.ifBlank { "本周" }
                            )
                        }
                    },
                    enabled = title.isNotBlank(),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
