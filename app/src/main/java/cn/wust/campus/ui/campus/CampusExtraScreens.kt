package cn.wust.campus.ui.campus

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.wust.campus.data.db.AcademicProgressEntity
import cn.wust.campus.domain.BusTripStatus
import cn.wust.campus.domain.WustBusRoute
import cn.wust.campus.domain.WustCampusBusSchedule
import cn.wust.campus.portal.ParsedCreditRequirement
import cn.wust.campus.portal.ParsedGeneralCategoryCredit
import cn.wust.campus.portal.ParsedPlanCourse
import cn.wust.campus.portal.PlanCourseStatus
import cn.wust.campus.ui.components.AppCompactTabRow
import cn.wust.campus.ui.components.AppCompactTonalButton
import cn.wust.campus.ui.components.UiTokens
import cn.wust.campus.ui.state.MainUiState
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

private val progressJson = Json { ignoreUnknownKeys = true }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MajorProgressScreen(
    uiState: MainUiState,
    onBack: () -> Unit,
    onOpenWustLogin: () -> Unit,
    onSyncWust: () -> Unit
) {
    val progress = uiState.academicProgress
    val wustConnected = uiState.platforms.firstOrNull { it.id == "wust" }?.status == "connected"
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedTerm by remember { mutableStateOf("全部学期") }
    var selectedStatus by remember { mutableStateOf<PlanCourseStatus?>(null) }

    val creditCategories = remember(progress?.creditCategoriesJson) {
        runCatching {
            progress?.creditCategoriesJson?.let { progressJson.decodeFromString<List<ParsedCreditRequirement>>(it) }.orEmpty()
        }.getOrDefault(emptyList())
    }
    val generalCategories = remember(progress?.generalCategoriesJson) {
        runCatching {
            progress?.generalCategoriesJson?.let { progressJson.decodeFromString<List<ParsedGeneralCategoryCredit>>(it) }.orEmpty()
        }.getOrDefault(emptyList())
    }
    val planCourses = remember(progress?.planCoursesJson) {
        runCatching {
            progress?.planCoursesJson?.let { progressJson.decodeFromString<List<ParsedPlanCourse>>(it) }.orEmpty()
        }.getOrDefault(emptyList())
    }

    val terms = remember(planCourses) {
        listOf("全部学期") + planCourses.map { it.term }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val filteredPlan = remember(planCourses, selectedTerm, selectedStatus) {
        planCourses.filter { c ->
            (selectedTerm == "全部学期" || c.term == selectedTerm) &&
                (selectedStatus == null || c.statusKind == selectedStatus)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("主修进度") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (uiState.isWustSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 14.dp)
                                .size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        IconButton(onClick = if (wustConnected) onSyncWust else onOpenWustLogin) {
                            Icon(Icons.Default.Refresh, contentDescription = "同步主修进度")
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (progress == null) {
            CampusEmptyCard(
                padding = padding,
                title = "还没有主修进度记录",
                detail = if (wustConnected) "同步后可离线查看培养方案学分与课程修读状态。" else "登录武科大教务后可同步培养方案学分与课程修读状态。",
                actionLabel = when {
                    uiState.isWustSyncing -> "同步中..."
                    wustConnected -> "同步主修进度"
                    else -> "登录武科大教务"
                },
                enabled = !uiState.isWustSyncing,
                onAction = if (wustConnected) onSyncWust else onOpenWustLogin
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    MajorProgressOverviewCard(progress = progress, planCourseCount = planCourses.size)
                }

                if (progress.reminderText.isNotBlank()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = progress.reminderText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                item {
                    AppCompactTabRow(
                        selectedTabIndex = selectedTab,
                        tabs = listOf(
                            "毕业学分 (${creditCategories.size})",
                            "通识选修 (${generalCategories.size})",
                            "培养方案 (${planCourses.size})"
                        ),
                        onSelect = { selectedTab = it }
                    )
                }

                when (selectedTab) {
                    0 -> {
                        if (creditCategories.isEmpty()) {
                            item { SimpleEmptyNotice("教务页面未返回毕业学分类别数据") }
                        } else {
                            items(creditCategories) { item ->
                                CreditProgressItemCard(
                                    title = if (item.attribute.isNotBlank()) "${item.nature} · ${item.attribute}" else item.nature,
                                    earned = item.earnedCredits,
                                    required = item.requiredCredits
                                )
                            }
                        }
                    }
                    1 -> {
                        if (generalCategories.isEmpty()) {
                            item { SimpleEmptyNotice("当前年级暂未返回通识选修分类要求") }
                        } else {
                            items(generalCategories) { item ->
                                CreditProgressItemCard(
                                    title = item.category,
                                    earned = item.earnedCredits,
                                    required = item.requiredCredits
                                )
                            }
                        }
                    }
                    else -> {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (terms.size > 1) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        terms.forEach { term ->
                                            FilterChip(
                                                selected = selectedTerm == term,
                                                onClick = { selectedTerm = term },
                                                label = { Text(term, maxLines = 1, softWrap = false) }
                                            )
                                        }
                                    }
                                }
                                val statusChoices = listOf(
                                    null to "全部",
                                    PlanCourseStatus.COMPLETED to "已修",
                                    PlanCourseStatus.IN_PROGRESS to "修读中",
                                    PlanCourseStatus.UNEARNED to "未获学分",
                                    PlanCourseStatus.FAILED to "不及格"
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    statusChoices.forEach { (st, label) ->
                                        FilterChip(
                                            selected = selectedStatus == st,
                                            onClick = { selectedStatus = st },
                                            label = { Text(label, maxLines = 1, softWrap = false) }
                                        )
                                    }
                                }
                            }
                        }
                        if (filteredPlan.isEmpty()) {
                            item { SimpleEmptyNotice("该筛选条件下暂无课程") }
                        } else {
                            items(filteredPlan) { c ->
                                PlanCourseCard(c)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MajorProgressOverviewCard(progress: AcademicProgressEntity, planCourseCount: Int) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        "已修学分",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                    )
                    Text(
                        String.format(Locale.US, "%.1f", progress.completedCredits),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Text(
                    "方案共 $planCourseCount 门 · 已修 ${progress.completedCourseCount} 门",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ProgressMetricCell(
                    label = "不及格",
                    value = "${progress.failedCourseCount} 门",
                    highlightError = progress.failedCourseCount > 0
                )
                ProgressMetricCell(
                    label = "必修未获",
                    value = "${progress.unearnedRequiredCount} 门",
                    highlightError = progress.unearnedRequiredCount > 0
                )
                ProgressMetricCell(
                    label = "未选学分",
                    value = String.format(Locale.US, "%.1f 分", progress.unselectedCredits),
                    highlightError = false
                )
            }
        }
    }
}

@Composable
private fun ProgressMetricCell(label: String, value: String, highlightError: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (highlightError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onPrimaryContainer
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
        )
    }
}

@Composable
private fun CreditProgressItemCard(title: String, earned: Double, required: Double) {
    val ratio = if (required > 0.0) (earned / required).toFloat().coerceIn(0f, 1f) else 0f
    val remaining = (required - earned).coerceAtLeast(0.0)
    val badgeText = when {
        required <= 0.0 -> "已获 ${formatCredit(earned)} 分"
        remaining <= 0.001 -> "已达标"
        else -> "还差 ${formatCredit(remaining)} 分"
    }
    val badgeColor = when {
        required <= 0.0 -> MaterialTheme.colorScheme.surfaceContainerHighest
        remaining <= 0.001 -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val badgeContentColor = when {
        required <= 0.0 -> MaterialTheme.colorScheme.onSurfaceVariant
        remaining <= 0.001 -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onTertiaryContainer
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(shape = RoundedCornerShape(50), color = badgeColor) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeContentColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            if (required > 0.0) {
                LinearProgressIndicator(
                    progress = { ratio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                )
            }
            Text(
                text = if (required > 0.0) {
                    "已获 ${formatCredit(earned)} / 要求 ${formatCredit(required)} 学分"
                } else {
                    "当前无最低学分下限 · 已获 ${formatCredit(earned)} 学分"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PlanCourseCard(course: ParsedPlanCourse) {
    val (chipBg, chipFg) = when (course.statusKind) {
        PlanCourseStatus.COMPLETED -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        PlanCourseStatus.IN_PROGRESS -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        PlanCourseStatus.FAILED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        PlanCourseStatus.UNEARNED -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(course.courseName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    listOf(
                        course.term,
                        "${formatCredit(course.credits)} 学分",
                        course.courseNature,
                        course.courseAttribute
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(shape = RoundedCornerShape(50), color = chipBg) {
                Text(
                    text = course.statusText.ifBlank { "未修" },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = chipFg,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

/**
 * 武科大三校区校车离线时刻表（纯浏览，不触发任何通知或闹钟）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchoolBusScreen(
    defaultCampusPreset: String,
    onBack: () -> Unit
) {
    val initialRoute = remember(defaultCampusPreset) {
        if (defaultCampusPreset == "qingshan") {
            WustBusRoute.QINGSHAN_TO_HUANGJIAHU
        } else {
            WustBusRoute.HUANGJIAHU_TO_QINGSHAN
        }
    }
    var selectedRoute by remember { mutableStateOf(initialRoute) }
    val todayWeekday = remember { WustCampusBusSchedule.isWeekday(LocalDate.now()) }
    var forceWeekdayPreview by remember { mutableStateOf(false) }
    var expandedTime by remember { mutableStateOf<String?>(null) }

    val effectiveWeekday = todayWeekday || forceWeekdayPreview
    val trips = remember(selectedRoute, effectiveWeekday) {
        WustCampusBusSchedule.evaluate(
            route = selectedRoute,
            nowTime = LocalTime.now(),
            isWeekday = effectiveWeekday
        )
    }
    val nextTrip = trips.firstOrNull { it.status == BusTripStatus.NEXT }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("校车时刻") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { selectedRoute = WustCampusBusSchedule.reversedRoute(selectedRoute) }) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = "翻转方向")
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
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            selectedRoute.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        val statusLine = when {
                            !effectiveWeekday -> "周末通勤班车通常停运，可切换浏览工作日班次"
                            nextTrip != null -> {
                                val mins = nextTrip.minutesUntilDeparture ?: 0
                                val waitText = if (mins >= 60) "约 ${mins / 60} 小时 ${mins % 60} 分后" else "约 $mins 分钟后"
                                "下一班 ${nextTrip.trip.departureTime}（${nextTrip.trip.routeName} · $waitText）"
                            }
                            else -> "今日该方向班次已全部发车"
                        }
                        Text(
                            statusLine,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.88f)
                        )
                        if (!todayWeekday) {
                            Spacer(Modifier.height(4.dp))
                            AppCompactTonalButton(
                                text = if (forceWeekdayPreview) "返回今日状态" else "浏览工作日班次",
                                onClick = { forceWeekdayPreview = !forceWeekdayPreview }
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WustBusRoute.entries.forEach { route ->
                        FilterChip(
                            selected = selectedRoute == route,
                            onClick = {
                                selectedRoute = route
                                expandedTime = null
                            },
                            label = { Text(route.title, maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }

            items(trips, key = { "${selectedRoute.name}_${it.trip.departureTime}_${it.trip.routeName}" }) { item ->
                val expanded = expandedTime == "${item.trip.departureTime}_${item.trip.routeName}"
                val isNext = item.status == BusTripStatus.NEXT
                val isDeparted = item.status == BusTripStatus.DEPARTED
                val badgeText = when (item.status) {
                    BusTripStatus.DEPARTED -> "已发车"
                    BusTripStatus.NEXT -> "下一班"
                    BusTripStatus.UPCOMING -> "待发车"
                    BusTripStatus.WEEKEND_SUSPENDED -> "工作日运行"
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val key = "${item.trip.departureTime}_${item.trip.routeName}"
                            expandedTime = if (expanded) null else key
                        },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isNext) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        }
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    item.trip.departureTime,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = when {
                                        isNext -> MaterialTheme.colorScheme.onPrimaryContainer
                                        isDeparted -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                        else -> MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Column {
                                    Text(
                                        item.trip.routeName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (isNext) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (item.trip.note.isNotBlank()) {
                                        Text(
                                            item.trip.note,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (isNext) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest
                            ) {
                                Text(
                                    badgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isNext) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Text(
                            text = item.trip.stops,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isNext) {
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = if (expanded) 10 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            item {
                Text(
                    WustCampusBusSchedule.SOURCE_NOTE,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun SimpleEmptyNotice(text: String) {
    Card(
        shape = UiTokens.CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        )
    }
}

@Composable
private fun CampusEmptyCard(
    padding: PaddingValues,
    title: String,
    detail: String,
    actionLabel: String,
    enabled: Boolean,
    onAction: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(
            shape = UiTokens.CardShape,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                AppCompactTonalButton(text = actionLabel, enabled = enabled, onClick = onAction)
            }
        }
    }
}

private fun formatCredit(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)
