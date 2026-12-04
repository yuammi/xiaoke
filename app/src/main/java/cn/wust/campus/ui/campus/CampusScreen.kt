package cn.wust.campus.ui.campus

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.wust.campus.data.db.GradeEntity
import cn.wust.campus.data.prefs.CampusCardConfig
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.data.prefs.sanitizeCampusCards
import cn.wust.campus.ui.components.AppCompactTonalButton
import cn.wust.campus.ui.components.AppPrimaryButton
import cn.wust.campus.ui.components.UiTokens
import cn.wust.campus.ui.state.MainUiState
import java.util.Locale

enum class CampusDestination {
    GRADES,
    MAJOR_PROGRESS,
    EXAMS,
    SCHOOL_BUS,
    CUSTOMIZE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampusScreen(
    uiState: MainUiState,
    listState: LazyListState = rememberLazyListState(),
    onNavigate: (CampusDestination) -> Unit,
    onOpenWustLogin: () -> Unit,
    onSyncWust: () -> Unit
) {
    val visibleCards = remember(uiState.settings.campusCards) {
        sanitizeCampusCards(uiState.settings.campusCards).filter { it.visible }
    }
    val wustConnected = uiState.platforms.firstOrNull { it.id == "wust" }?.status == "connected"
    val gpaSummary = remember(uiState.grades) { computeGpaSummary(uiState.grades) }

    Scaffold(
        contentWindowInsets = UiTokens.ZeroInsets,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("校园", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${WustCampusPresets.displayName(uiState.activeTable.campusPreset)} · ${uiState.activeTable.semesterCode}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onNavigate(CampusDestination.CUSTOMIZE) }) {
                        Icon(Icons.Default.Tune, contentDescription = "自定义校园卡片")
                    }
                }
            )
        }
    ) { padding ->
        val rows = remember(visibleCards) { packCampusRows(visibleCards) }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (rows.isEmpty()) {
                item {
                    Card(
                        shape = UiTokens.CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("已隐藏所有校园卡片", style = MaterialTheme.typography.titleMedium)
                            AppCompactTonalButton(
                                text = "前往自定义恢复",
                                onClick = { onNavigate(CampusDestination.CUSTOMIZE) }
                            )
                        }
                    }
                }
            }

            items(rows) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    row.forEach { card ->
                        CampusHubCard(
                            card = card,
                            uiState = uiState,
                            gpaSummary = gpaSummary,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            onClick = {
                                when (card.id) {
                                    "grades" -> onNavigate(CampusDestination.GRADES)
                                    "major_progress" -> onNavigate(CampusDestination.MAJOR_PROGRESS)
                                    "exams" -> onNavigate(CampusDestination.EXAMS)
                                    "school_bus" -> onNavigate(CampusDestination.SCHOOL_BUS)
                                    else -> if (wustConnected) onSyncWust() else onOpenWustLogin()
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CampusHubCard(
    card: CampusCardConfig,
    uiState: MainUiState,
    gpaSummary: GpaSummary,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val subtitle = when (card.id) {
        "grades" -> if (uiState.grades.isEmpty()) {
            "登录武科大教务后同步成绩与绩点"
        } else {
            "加权绩点 ${String.format(Locale.US, "%.2f", gpaSummary.weightedGpa)} · 共 ${uiState.grades.size} 门 · ${String.format(Locale.US, "%.1f", gpaSummary.totalCredits)} 学分"
        }
        "major_progress" -> {
            val p = uiState.academicProgress
            if (p == null) {
                "毕业学分、通识分类与培养方案"
            } else {
                "已修 ${String.format(Locale.US, "%.1f", p.completedCredits)} 学分 · ${p.completedCourseCount} 门" +
                    if (p.failedCourseCount > 0) " · 不及格 ${p.failedCourseCount} 门" else ""
            }
        }
        "exams" -> if (uiState.exams.isEmpty()) {
            "暂无考试安排"
        } else {
            val first = uiState.exams.first()
            "${uiState.exams.size} 场 · ${first.courseName} ${first.timeText.ifBlank { first.weekText }}"
        }
        "school_bus" -> "三校区通勤班次"
        else -> "查看学业信息"
    }

    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = UiTokens.CardShape,
        colors = CardDefaults.cardColors(
            containerColor = if (card.id == "grades") {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                card.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GradesScreen(
    uiState: MainUiState,
    onBack: () -> Unit,
    onOpenWustLogin: () -> Unit,
    onSyncWust: () -> Unit
) {
    val wustConnected = uiState.platforms.firstOrNull { it.id == "wust" }?.status == "connected"
    val terms = remember(uiState.grades) {
        listOf("全部学期") + uiState.grades.map { it.term }.filter { it.isNotBlank() }.distinct().sortedDescending()
    }
    var selectedTerm by remember { mutableStateOf("全部学期") }
    var expandedId by remember { mutableStateOf<String?>(null) }

    val filtered = remember(uiState.grades, selectedTerm) {
        if (selectedTerm == "全部学期") uiState.grades else uiState.grades.filter { it.term == selectedTerm }
    }
    val summary = remember(filtered) { computeGpaSummary(filtered) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("成绩与绩点") },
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
                            Icon(Icons.Default.Refresh, contentDescription = "同步成绩")
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (uiState.grades.isEmpty()) {
            EmptyCampusPrompt(
                padding = padding,
                title = "还没有同步成绩",
                detail = if (wustConnected) "教务系统里还没有成绩记录。" else "登录武科大教务后可同步成绩单并计算平均绩点。",
                actionLabel = when {
                    uiState.isWustSyncing -> "同步中..."
                    wustConnected -> "同步成绩"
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            MetricColumn("平均绩点", String.format(Locale.US, "%.2f", summary.weightedGpa))
                            MetricColumn("总学分", String.format(Locale.US, "%.1f", summary.totalCredits))
                            MetricColumn("课程数", "${filtered.size}")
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
                        terms.forEach { term ->
                            FilterChip(
                                selected = selectedTerm == term,
                                onClick = { selectedTerm = term },
                                label = { Text(term) }
                            )
                        }
                    }
                }
                items(filtered, key = { it.id }) { g ->
                    val expanded = expandedId == g.id
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedId = if (expanded) null else g.id },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(g.courseName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${g.term} · ${g.credit} 学分 · ${g.courseNature.ifBlank { "课程" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        g.score,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        "绩点 ${String.format(Locale.US, "%.1f", g.gradePoint)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (expanded) {
                                HorizontalDivider()
                                Text(
                                    listOf(
                                        "课程号：${g.courseCode}",
                                        g.totalHours.takeIf { it.isNotBlank() }?.let { "学时：$it" },
                                        g.assessmentMode.takeIf { it.isNotBlank() }?.let { "考核：$it" },
                                        g.examNature.takeIf { it.isNotBlank() }?.let { "性质：$it" },
                                        g.scoreFlag.takeIf { it.isNotBlank() }?.let { "标识：$it" },
                                        g.retakeTerm.takeIf { it.isNotBlank() }?.let { "补重修：$it" },
                                        g.generalCategory.takeIf { it.isNotBlank() }?.let { "通识：$it" }
                                    ).filterNotNull().joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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
fun ExamsScreen(
    uiState: MainUiState,
    onBack: () -> Unit,
    onOpenWustLogin: () -> Unit,
    onSyncWust: () -> Unit
) {
    val wustConnected = uiState.platforms.firstOrNull { it.id == "wust" }?.status == "connected"
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("考试安排") },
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
                            Icon(Icons.Default.Refresh, contentDescription = "同步考试安排")
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (uiState.exams.isEmpty()) {
            EmptyCampusPrompt(
                padding = padding,
                title = "暂无考试安排",
                detail = if (wustConnected) "教务系统发布考场与座号后，同步即可查看。" else "登录武科大教务后可同步考场、时间与座号。",
                actionLabel = when {
                    uiState.isWustSyncing -> "同步中..."
                    wustConnected -> "同步考试安排"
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(uiState.exams, key = { it.id }) { ex ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    ex.courseName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (ex.seatNumber.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            "座号 ${ex.seatNumber}",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                listOf(ex.timeText, ex.weekText, ex.weekdayText, ex.sectionText)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                listOf(ex.campus, ex.room, ex.sessionName)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampusCustomizeScreen(
    cards: List<CampusCardConfig>,
    onBack: () -> Unit,
    onUpdateCards: (List<CampusCardConfig>) -> Unit,
    onReset: () -> Unit
) {
    val safeCards = remember(cards) { sanitizeCampusCards(cards) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("自定义校园卡片") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(onClick = onReset) { Text("恢复默认") }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(safeCards.size, key = { safeCards[it].id }) { idx ->
                val card = safeCards[idx]
                Card(
                    shape = UiTokens.SmallCardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                card.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = card.visible,
                                onCheckedChange = { checked ->
                                    val next = safeCards.toMutableList()
                                    next[idx] = card.copy(visible = checked)
                                    onUpdateCards(next)
                                }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AppCompactTonalButton(
                                text = if (card.size == "half") "半宽 · 改全宽" else "全宽 · 改半宽",
                                onClick = {
                                    val next = safeCards.toMutableList()
                                    next[idx] = card.copy(size = if (card.size == "half") "full" else "half")
                                    onUpdateCards(next)
                                }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = {
                                        if (idx > 0) {
                                            val next = safeCards.toMutableList()
                                            next[idx] = next[idx - 1].also { next[idx - 1] = next[idx] }
                                            onUpdateCards(next)
                                        }
                                    },
                                    enabled = idx > 0,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "上移")
                                }
                                IconButton(
                                    onClick = {
                                        if (idx < safeCards.lastIndex) {
                                            val next = safeCards.toMutableList()
                                            next[idx] = next[idx + 1].also { next[idx + 1] = next[idx] }
                                            onUpdateCards(next)
                                        }
                                    },
                                    enabled = idx < safeCards.lastIndex,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "下移")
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
private fun EmptyCampusPrompt(
    padding: PaddingValues,
    title: String,
    detail: String,
    actionLabel: String,
    enabled: Boolean = true,
    onAction: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(6.dp))
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(16.dp))
        AppPrimaryButton(text = actionLabel, enabled = enabled, onClick = onAction)
    }
}

@Composable
private fun MetricColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

private data class GpaSummary(
    val weightedGpa: Double,
    val totalCredits: Double
)

private fun computeGpaSummary(grades: List<GradeEntity>): GpaSummary {
    val totalCredits = grades.sumOf { it.credit.coerceAtLeast(0.0) }
    val weightedPoints = grades.sumOf { it.credit.coerceAtLeast(0.0) * it.gradePoint.coerceAtLeast(0.0) }
    val gpa = if (totalCredits > 0.0) weightedPoints / totalCredits else 0.0
    return GpaSummary(weightedGpa = gpa, totalCredits = totalCredits)
}

private fun packCampusRows(cards: List<CampusCardConfig>): List<List<CampusCardConfig>> {
    val rows = mutableListOf<List<CampusCardConfig>>()
    var pendingHalf: CampusCardConfig? = null
    for (c in cards) {
        if (c.size == "half") {
            if (pendingHalf == null) {
                pendingHalf = c
            } else {
                rows += listOf(pendingHalf, c)
                pendingHalf = null
            }
        } else {
            pendingHalf?.let {
                rows += listOf(it)
                pendingHalf = null
            }
            rows += listOf(c)
        }
    }
    pendingHalf?.let { rows += listOf(it) }
    return rows
}
