package cn.wust.campus.ui.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.wust.campus.data.db.PlatformAccountEntity
import cn.wust.campus.data.db.RemotePlatformCourseEntity
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.domain.CourseLifecycle
import cn.wust.campus.domain.CourseTermFilter
import cn.wust.campus.domain.StudentIdentityPrivacy
import cn.wust.campus.ui.components.AppCompactTonalButton
import cn.wust.campus.ui.components.AppPrimaryButton
import cn.wust.campus.ui.components.EqualActionButtonsRow
import cn.wust.campus.ui.components.UiTokens
import cn.wust.campus.ui.state.MainUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    uiState: MainUiState,
    listState: LazyListState = rememberLazyListState(),
    onOpenWustLogin: () -> Unit,
    onSyncWust: () -> Unit,
    onLogoutWust: () -> Unit,
    onOpenPlatformLogin: (String) -> Unit,
    onSyncPlatform: (String) -> Unit,
    onSyncAllPlatforms: () -> Unit,
    onSetRemoteCourseArchived: (remoteCourseId: String, archived: Boolean) -> Unit,
    onSetHidePastTermCourses: (Boolean) -> Unit,
    onOpenScheduleSettings: () -> Unit,
    onOpenWidgetSettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenAboutCommunity: () -> Unit,
    onLoadSampleData: () -> Unit,
    onToggleMaskStudentInfo: () -> Unit = {},
    activeSpotlightStep: cn.wust.campus.domain.SpotlightTourStep? = null,
    onNextSpotlight: () -> Unit = {},
    onSkipSpotlight: () -> Unit = {}
) {
    val wust = uiState.platforms.firstOrNull { it.id == cn.wust.campus.platforms.PlatformCatalog.WUST.id }
    val learningPlatforms = remember(uiState.platforms) {
        uiState.platforms
            .filter { it.id != cn.wust.campus.platforms.PlatformCatalog.WUST.id }
            .sortedBy { cn.wust.campus.platforms.PlatformCatalog.orderIndex(it.id) }
    }
    var managingPlatformId by remember { mutableStateOf<String?>(null) }

    val manualBoundRemoteIds = remember(uiState.courses) {
        uiState.courses.flatMap { it.bindings }
            .filter { it.isManual }
            .map { it.remoteCourseId }
            .toSet()
    }
    val remoteCoursesByPlatform = remember(uiState.remoteCourses) {
        uiState.remoteCourses.groupBy { it.source }
    }

    Scaffold(
        contentWindowInsets = UiTokens.ZeroInsets,
        topBar = {
            TopAppBar(
                title = { Text("我的", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold) }
            )
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "wust_account") {
                cn.wust.campus.ui.onboarding.OnboardingSpotlightAnchor(
                    step = cn.wust.campus.domain.SpotlightTourStep.PROFILE_PRIVACY,
                    activeStep = activeSpotlightStep,
                    onNext = onNextSpotlight,
                    onSkip = onSkipSpotlight,
                    cutoutCornerRadius = 22.dp,
                    alignBottom = true,
                    modifier = Modifier.fillMaxWidth()
                ) {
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
                        val hasLocalWustData = uiState.courses.isNotEmpty() || uiState.grades.isNotEmpty()
                        val wustPillStatus = when {
                            wust?.status == "connected" -> "connected"
                            hasLocalWustData -> "offline_ready"
                            else -> "unlinked_wust"
                        }
                        val wustSubtitle = when {
                            wust?.status == "connected" ->
                                "${WustCampusPresets.displayName(uiState.activeTable.campusPreset)} · ${wust.lastSyncText}"
                            hasLocalWustData -> {
                                val syncHint = wust?.lastSyncText?.takeIf {
                                    it.isNotBlank() && it != "未登录" && it != "需要重新登录"
                                }
                                if (syncHint != null) {
                                    "${WustCampusPresets.displayName(uiState.activeTable.campusPreset)} · $syncHint · 本地可用"
                                } else {
                                    "${WustCampusPresets.displayName(uiState.activeTable.campusPreset)} · 本地数据可用"
                                }
                            }
                            else -> "${WustCampusPresets.displayName(uiState.activeTable.campusPreset)} · 未导入"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "武科大教务账号",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    wustSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            StatusPill(status = wustPillStatus)
                        }

                        if (uiState.settings.showStudentInfo) {
                            val identityLine = StudentIdentityPrivacy.formatDisplayLine(
                                profile = uiState.studentProfile,
                                showStudentInfo = uiState.settings.showStudentInfo,
                                masked = uiState.settings.maskStudentInfo
                            )
                            if (identityLine != null) {
                                val masked = uiState.settings.maskStudentInfo
                                val displayWithTag = if (uiState.studentProfile?.isSample == true) {
                                    "$identityLine（示例）"
                                } else {
                                    identityLine
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.08f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(onClick = onToggleMaskStudentInfo)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = displayWithTag,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 8.dp)
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (masked) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                                contentDescription = if (masked) "显示姓名与学号" else "打码姓名与学号",
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = if (masked) "显示" else "打码",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f)
                                            )
                                        }
                                    }
                                }
                            } else if (hasLocalWustData) {
                                Text(
                                    text = "同步一次教务后自动显示姓名与学号",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                                )
                            }
                        }

                        when {
                            wust?.status == "connected" -> {
                                EqualActionButtonsRow(
                                    primaryText = if (uiState.isWustSyncing) "同步中..." else "同步教务",
                                    onPrimaryClick = onSyncWust,
                                    primaryEnabled = !uiState.isWustSyncing,
                                    secondaryText = "断开连接",
                                    onSecondaryClick = onLogoutWust,
                                    secondaryEnabled = !uiState.isWustSyncing
                                )
                            }
                            !hasLocalWustData -> {
                                EqualActionButtonsRow(
                                    primaryText = if (uiState.isWustSyncing) "导入中..." else "导入教务",
                                    onPrimaryClick = onOpenWustLogin,
                                    primaryEnabled = !uiState.isWustSyncing,
                                    secondaryText = "先看看效果",
                                    onSecondaryClick = onLoadSampleData,
                                    secondaryEnabled = !uiState.isWustSyncing
                                )
                            }
                            else -> {
                                AppPrimaryButton(
                                    text = if (uiState.isWustSyncing) "更新中..." else "更新教务",
                                    onClick = onOpenWustLogin,
                                    enabled = !uiState.isWustSyncing,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
                }
            }

            if (learningPlatforms.isNotEmpty()) {
                item(key = "platforms") {
                    Card(
                        shape = UiTokens.CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        "学习平台",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        cn.wust.campus.domain.OfflineSyncPolicy.PROFILE_PLATFORM_SUBTITLE,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                AppCompactTonalButton(
                                    text = if (uiState.isSyncingAllPlatforms) "同步中..." else "全部同步",
                                    onClick = onSyncAllPlatforms,
                                    enabled = !uiState.isAnyLearningPlatformSyncing
                                )
                            }

                            learningPlatforms.forEach { p ->
                                val platformCourses = remoteCoursesByPlatform[p.id].orEmpty()
                                val hiddenCount = (platformCourses.size - p.coursesCount).coerceAtLeast(0)
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                PlatformRow(
                                    account = p,
                                    totalCourseCount = platformCourses.size,
                                    hiddenCourseCount = hiddenCount,
                                    isSyncing = uiState.isPlatformSyncing(p.id, p.status),
                                    onOpenCourses = if (platformCourses.isNotEmpty()) {
                                        { managingPlatformId = p.id }
                                    } else {
                                        null
                                    },
                                    onLogin = { onOpenPlatformLogin(p.id) },
                                    onSync = { onSyncPlatform(p.id) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "settings_entries") {
                Card(
                    shape = UiTokens.CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ProfileNavItem(
                            title = "课表设置",
                            subtitle = "学期周次、作息时间、课表外观、调休与日历导出",
                            onClick = onOpenScheduleSettings
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        ProfileNavItem(
                            title = "桌面小组件",
                            subtitle = "2×1 简洁下节课、4×2 今日议程与独立外观",
                            onClick = onOpenWidgetSettings
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        ProfileNavItem(
                            title = "应用设置",
                            subtitle = "主题、图标、学习平台、实况通知与隐私",
                            onClick = onOpenAppSettings
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        ProfileNavItem(
                            title = "关于与交流",
                            subtitle = "官方 QQ 群、检查更新、开源地址与分享",
                            badgeText = uiState.availableUpdate?.let { "v${it.latestVersionName}" },
                            onClick = onOpenAboutCommunity
                        )
                    }
                }
            }
        }
    }

    managingPlatformId?.let { pid ->
        val account = learningPlatforms.firstOrNull { it.id == pid }
        val platformCourses = remoteCoursesByPlatform[pid].orEmpty()
        if (account != null) {
            PlatformCoursesSheet(
                account = account,
                courses = platformCourses,
                activeSemesterCode = uiState.activeTable.semesterCode,
                hidePastTermCourses = uiState.settings.hidePastTermCourses,
                manualBoundRemoteIds = manualBoundRemoteIds,
                onToggleHidePast = onSetHidePastTermCourses,
                onSetCourseArchived = onSetRemoteCourseArchived,
                onDismiss = { managingPlatformId = null }
            )
        }
    }
}

@Composable
private fun PlatformRow(
    account: PlatformAccountEntity,
    totalCourseCount: Int,
    hiddenCourseCount: Int,
    isSyncing: Boolean,
    onOpenCourses: (() -> Unit)?,
    onLogin: () -> Unit,
    onSync: () -> Unit
) {
    val rowModifier = if (onOpenCourses != null) {
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenCourses)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    }
    Row(
        modifier = rowModifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    account.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                StatusPill(status = account.status)
            }
            val subtitle = when {
                totalCourseCount > 0 && hiddenCourseCount > 0 ->
                    "${account.coursesCount} 门本学期 · $hiddenCourseCount 门已归档 · ${account.lastSyncText}"
                account.coursesCount > 0 ->
                    "${account.coursesCount} 门课程 · ${account.lastSyncText}"
                totalCourseCount > 0 ->
                    "$totalCourseCount 门已归档 · ${account.lastSyncText}"
                else -> account.lastSyncText
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        when {
            isSyncing -> {
                AppCompactTonalButton(
                    text = "同步中...",
                    onClick = {},
                    enabled = false
                )
            }
            account.status == "connected" -> {
                AppCompactTonalButton(
                    text = "同步",
                    onClick = onSync
                )
            }
            else -> {
                AppCompactTonalButton(
                    text = if (account.status == "expired") "重登" else "登录",
                    onClick = onLogin
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlatformCoursesSheet(
    account: PlatformAccountEntity,
    courses: List<RemotePlatformCourseEntity>,
    activeSemesterCode: String,
    hidePastTermCourses: Boolean,
    manualBoundRemoteIds: Set<String>,
    onToggleHidePast: (Boolean) -> Unit,
    onSetCourseArchived: (remoteCourseId: String, archived: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var showArchivedSection by remember { mutableStateOf(false) }

    val refTerm = remember(activeSemesterCode, courses) {
        CourseTermFilter.resolveReferenceTerm(activeSemesterCode, courses)
    }
    val classified = remember(courses, refTerm, manualBoundRemoteIds) {
        courses.map { c ->
            c to CourseTermFilter.classifyCourse(c, refTerm, manualBoundRemoteIds)
        }
    }
    val activeList = remember(classified, hidePastTermCourses) {
        classified.filter { (_, lc) ->
            lc == CourseLifecycle.ACTIVE || (!hidePastTermCourses && lc == CourseLifecycle.PAST)
        }.map { it.first }
    }
    val archivedList = remember(classified, hidePastTermCourses) {
        classified.filter { (_, lc) ->
            lc == CourseLifecycle.IGNORED || (hidePastTermCourses && lc == CourseLifecycle.PAST)
        }.sortedWith(
            compareBy<Pair<RemotePlatformCourseEntity, CourseLifecycle>>(
                { if (it.second == CourseLifecycle.IGNORED) 0 else 1 },
                { it.first.isEnded }
            ).thenComparator { a, b ->
                CourseTermFilter.compareTermCodes(b.first.termCode, a.first.termCode)
            }
        )
    }

    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "${account.displayName}课程",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("自动隐藏往期与已结课课程", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            if (refTerm.isNotBlank()) "当前基准学期：$refTerm" else "减少旧学期历史作业干扰",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = hidePastTermCourses, onCheckedChange = onToggleHidePast)
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "hdr_active") {
                    Text(
                        if (hidePastTermCourses) "本学期（${activeList.size}）" else "显示中（${activeList.size}）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (activeList.isEmpty()) {
                    item(key = "empty_active") {
                        Text(
                            "暂无活跃课程",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    }
                } else {
                    items(activeList, key = { "active_${it.id}" }) { course ->
                        PlatformCourseManageRow(
                            course = course,
                            badgeLabel = null,
                            actionLabel = "忽略",
                            onAction = { onSetCourseArchived(course.id, true) }
                        )
                    }
                }

                if (archivedList.isNotEmpty()) {
                    item(key = "hdr_archived") {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showArchivedSection = !showArchivedSection }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "往期与已忽略（${archivedList.size}）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Icon(
                                imageVector = if (showArchivedSection) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (showArchivedSection) {
                        items(archivedList, key = { "arch_${it.first.id}" }) { (course, lifecycle) ->
                            val badge = when {
                                lifecycle == CourseLifecycle.IGNORED -> "已忽略"
                                course.isEnded -> "已结课"
                                else -> "往期"
                            }
                            PlatformCourseManageRow(
                                course = course,
                                badgeLabel = badge,
                                actionLabel = if (course.isArchived) "恢复" else null,
                                onAction = if (course.isArchived) {
                                    { onSetCourseArchived(course.id, false) }
                                } else {
                                    null
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlatformCourseManageRow(
    course: RemotePlatformCourseEntity,
    badgeLabel: String?,
    actionLabel: String?,
    onAction: (() -> Unit)?
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        course.remoteName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (badgeLabel != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                val meta = listOf(course.teacher, course.termCode)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (actionLabel != null && onAction != null) {
                AppCompactTonalButton(text = actionLabel, onClick = onAction)
            }
        }
    }
}

@Composable
private fun StatusPill(status: String) {
    val (label, bg, fg) = when (status) {
        "connected" -> Triple("已连接", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
        "offline_ready" -> Triple("离线可用", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant)
        "unlinked_wust" -> Triple("未导入", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant)
        "expired" -> Triple("需更新", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        else -> Triple("未登录", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Surface(shape = RoundedCornerShape(8.dp), color = bg) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun ProfileNavItem(
    title: String,
    subtitle: String,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!badgeText.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
