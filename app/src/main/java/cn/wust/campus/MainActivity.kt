package cn.wust.campus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cn.wust.campus.devtools.DevTools
import cn.wust.campus.portal.WustSyncFocus
import cn.wust.campus.ui.campus.CampusCustomizeScreen
import cn.wust.campus.ui.campus.CampusDestination
import cn.wust.campus.ui.campus.CampusScreen
import cn.wust.campus.ui.campus.ExamsScreen
import cn.wust.campus.ui.campus.GradesScreen
import cn.wust.campus.ui.campus.MajorProgressScreen
import cn.wust.campus.ui.campus.SchoolBusScreen
import cn.wust.campus.ui.components.WebLoginDialog
import cn.wust.campus.ui.navigation.MainTab
import cn.wust.campus.ui.navigation.NavRouteCodec
import cn.wust.campus.ui.navigation.SubRoute
import cn.wust.campus.ui.profile.AboutCommunityScreen
import cn.wust.campus.ui.profile.AppSettingsScreen
import cn.wust.campus.ui.profile.LiveNotificationSettingsScreen
import cn.wust.campus.ui.profile.ProfileScreen
import cn.wust.campus.ui.profile.ScheduleSettingsScreen
import cn.wust.campus.ui.profile.WidgetSettingsScreen
import cn.wust.campus.ui.schedule.ScheduleQuickTarget
import cn.wust.campus.ui.schedule.ScheduleScreen
import cn.wust.campus.ui.state.MainViewModel
import cn.wust.campus.ui.theme.WustCampusTheme
import cn.wust.campus.ui.today.TodayScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private val MainTabSaver: Saver<MainTab, String> = Saver(
    save = { NavRouteCodec.encodeTab(it) },
    restore = { NavRouteCodec.decodeTab(it) }
)

private val SubRouteStackSaver: Saver<List<SubRoute>, ArrayList<String>> = Saver(
    save = { NavRouteCodec.encodeStack(it) },
    restore = { NavRouteCodec.decodeStack(it) }
)

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WustCampusRoot(viewModel = viewModel)
        }
    }
}

@Composable
private fun WustCampusRoot(viewModel: MainViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val rootScope = rememberCoroutineScope()

    // 将主页面与二级列表页面的 LazyListState 提升到根容器，
    // 这样进入子页面再返回（或切换底栏 Tab）时，不会因离开组合树而丢掉滚动位置。
    val todayListState = rememberLazyListState()
    val campusListState = rememberLazyListState()
    val profileListState = rememberLazyListState()
    val appSettingsListState = rememberLazyListState()

    var startTabInitialized by rememberSaveable { mutableStateOf(false) }
    var activeTab by rememberSaveable(stateSaver = MainTabSaver) {
        mutableStateOf(NavRouteCodec.mapStartTab(uiState.settings.startTab))
    }
    var subRouteStack by rememberSaveable(stateSaver = SubRouteStackSaver) { mutableStateOf<List<SubRoute>>(emptyList()) }
    var livePermState by remember { mutableStateOf(viewModel.checkLivePermissions()) }

    LaunchedEffect(uiState.isStateLoaded, uiState.settings.startTab) {
        val resolution = NavRouteCodec.resolveStartTab(
            isStateLoaded = uiState.isStateLoaded,
            startTabInitialized = startTabInitialized,
            configuredStartTab = uiState.settings.startTab,
            currentActiveTab = activeTab
        )
        if (resolution.initialized && !startTabInitialized) {
            activeTab = resolution.activeTab
            startTabInitialized = true
        }
    }

    // 离开应用设置栈时将应用设置页滚回顶部，但在「应用设置 -> 实况通知/开发者模式 -> 返回」期间保持原位。
    LaunchedEffect(subRouteStack) {
        if (SubRoute.AppSettings !in subRouteStack) {
            appSettingsListState.scrollToItem(0, 0)
        }
    }

    // 启动时静默检查更新（24 小时节流，未配置域名或网络异常时静默跳过）
    LaunchedEffect(Unit) {
        viewModel.maybeAutoCheckUpdate()
    }

    // 状态就绪后对老用户静默完成引导标记，避免升级弹窗拦路
    LaunchedEffect(uiState.isStateLoaded) {
        if (uiState.isStateLoaded) {
            viewModel.reconcileExistingUserOnboarding()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onAppResumed()
    }

    // 聚光灯指引切换步骤时，自动回到顶层并切换至目标 Tab 且滚动归顶，保证锚点始终在屏内
    LaunchedEffect(uiState.activeSpotlightStep) {
        val step = uiState.activeSpotlightStep ?: return@LaunchedEffect
        if (subRouteStack.isNotEmpty()) {
            subRouteStack = emptyList()
        }
        activeTab = step.targetTab
        when (step.targetTab) {
            MainTab.TODAY -> todayListState.scrollToItem(0, 0)
            MainTab.PROFILE -> profileListState.scrollToItem(0, 0)
            else -> Unit
        }
    }

    // 使用 collectLatest + 立即替换旧提示 + 1.8s 自动收起，避免连续操作时提示条排队延迟弹出。
    LaunchedEffect(Unit) {
        viewModel.snackbar.collectLatest { prompt ->
            snackbarHostState.currentSnackbarData?.dismiss()
            val autoDismissJob = if (prompt.actionLabel == null) {
                launch {
                    delay(1800L)
                    snackbarHostState.currentSnackbarData?.dismiss()
                }
            } else {
                null
            }
            val result = try {
                snackbarHostState.showSnackbar(
                    message = prompt.message,
                    actionLabel = prompt.actionLabel,
                    duration = if (prompt.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Indefinite
                )
            } finally {
                autoDismissJob?.cancel()
            }
            if (result == SnackbarResult.ActionPerformed) {
                prompt.onAction?.invoke()
            }
        }
    }

    val exportIcsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/calendar")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val ics = viewModel.buildIcsText()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(ics.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                viewModel.showMessage("已导出课表日历 (.ics)")
            }.onFailure {
                viewModel.showMessage("日历导出失败：${it.message}")
            }
        }
    }

    fun pushSubRoute(route: SubRoute) {
        subRouteStack = subRouteStack + route
    }

    fun popSubRoute() {
        if (subRouteStack.isNotEmpty()) {
            subRouteStack = subRouteStack.dropLast(1)
        }
    }

    val hasExistingUserData = remember(uiState.courses, uiState.grades, uiState.platforms) {
        uiState.courses.isNotEmpty() ||
            uiState.grades.isNotEmpty() ||
            uiState.platforms.any { it.status == "connected" || it.status == "expired" }
    }
    val showWelcomeOnboarding = cn.wust.campus.domain.OnboardingPolicy.shouldShowWelcomeOnboarding(
        isStateLoaded = uiState.isStateLoaded,
        welcomeOnboardingVersion = uiState.settings.welcomeOnboardingVersion,
        hasExistingUserData = hasExistingUserData,
        isReplayingWelcome = uiState.isReplayingWelcome,
        isWebLoginActive = uiState.activeWebLogin != null
    )
    val effectiveSpotlightStep = if (showWelcomeOnboarding || uiState.activeWebLogin != null) {
        null
    } else {
        uiState.activeSpotlightStep
    }

    val currentSubRoute = subRouteStack.lastOrNull()
    BackHandler(enabled = currentSubRoute != null && !showWelcomeOnboarding) {
        popSubRoute()
    }

    WustCampusTheme(
        themeMode = uiState.settings.themeMode,
        palette = uiState.settings.themePalette,
        customSeedHex = uiState.settings.customThemeSeedHex,
        chromaPercent = uiState.settings.themeChromaPercent,
        themeStyle = uiState.settings.themeStyle,
        themeContrast = uiState.settings.themeContrast,
        amoledPureBlack = uiState.settings.amoledPureBlack
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if ((uiState.isStateLoaded || startTabInitialized) &&
                        currentSubRoute == null &&
                        uiState.activeWebLogin == null &&
                        !showWelcomeOnboarding
                    ) {
                        NavigationBar {
                            NavigationBarItem(
                                selected = activeTab == MainTab.TODAY,
                                onClick = {
                                    if (activeTab == MainTab.TODAY) {
                                        rootScope.launch { todayListState.animateScrollToItem(0) }
                                    } else {
                                        activeTab = MainTab.TODAY
                                    }
                                },
                                icon = { Icon(Icons.Default.Today, contentDescription = null) },
                                label = { Text(MainTab.TODAY.label) }
                            )
                            NavigationBarItem(
                                selected = activeTab == MainTab.SCHEDULE,
                                onClick = { activeTab = MainTab.SCHEDULE },
                                icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                                label = { Text(MainTab.SCHEDULE.label) }
                            )
                            NavigationBarItem(
                                selected = activeTab == MainTab.CAMPUS,
                                onClick = {
                                    if (activeTab == MainTab.CAMPUS) {
                                        rootScope.launch { campusListState.animateScrollToItem(0) }
                                    } else {
                                        activeTab = MainTab.CAMPUS
                                    }
                                },
                                icon = { Icon(Icons.Default.School, contentDescription = null) },
                                label = { Text(MainTab.CAMPUS.label) }
                            )
                            NavigationBarItem(
                                selected = activeTab == MainTab.PROFILE,
                                onClick = {
                                    if (activeTab == MainTab.PROFILE) {
                                        rootScope.launch { profileListState.animateScrollToItem(0) }
                                    } else {
                                        activeTab = MainTab.PROFILE
                                    }
                                },
                                icon = { Icon(Icons.Default.Person, contentDescription = null) },
                                label = { Text(MainTab.PROFILE.label) }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                val showBottomBar = (uiState.isStateLoaded || startTabInitialized) &&
                    currentSubRoute == null &&
                    uiState.activeWebLogin == null &&
                    !showWelcomeOnboarding
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = if (showBottomBar) innerPadding.calculateBottomPadding() else 0.dp)
                ) {
                    if (!uiState.isStateLoaded && !startTabInitialized) {
                        androidx.compose.material3.Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = androidx.compose.material3.MaterialTheme.colorScheme.background
                        ) {}
                    } else when (val sub = currentSubRoute) {
                        null -> when (activeTab) {
                            MainTab.TODAY -> TodayScreen(
                                uiState = uiState,
                                listState = todayListState,
                                onRefresh = viewModel::syncAllPlatforms,
                                onOpenWustLogin = viewModel::openWustWebLogin,
                                onLoadSampleData = viewModel::loadSyntheticSampleData,
                                onOpenPlatformLogin = viewModel::openPlatformWebLogin,
                                onDismissExpiredPlatform = viewModel::dismissExpiredPlatformBanner,
                                onToggleTask = viewModel::toggleTask,
                                onIgnoreRemoteCourse = { remoteId -> viewModel.setRemoteCourseArchived(remoteId, true) },
                                onAddManualTask = viewModel::addManualTask,
                                onJumpToSchedule = { activeTab = MainTab.SCHEDULE },
                                activeSpotlightStep = effectiveSpotlightStep,
                                onNextSpotlight = viewModel::advanceSpotlightTour,
                                onSkipSpotlight = viewModel::skipSpotlightTour
                            )

                            MainTab.SCHEDULE -> ScheduleScreen(
                                uiState = uiState,
                                onSelectWeek = viewModel::selectWeek,
                                onToggleShowWeekend = {
                                    viewModel.updateSettings { it.copy(showWeekend = !it.showWeekend) }
                                },
                                onOpenQuickTarget = { target ->
                                    when (target) {
                                        ScheduleQuickTarget.SETTINGS -> pushSubRoute(SubRoute.ScheduleSettings(0))
                                        ScheduleQuickTarget.PERIODS -> pushSubRoute(SubRoute.ScheduleSettings(1))
                                        ScheduleQuickTarget.APPEARANCE -> pushSubRoute(SubRoute.ScheduleSettings(2))
                                        ScheduleQuickTarget.HOLIDAYS -> pushSubRoute(SubRoute.ScheduleSettings(3))
                                        ScheduleQuickTarget.WIDGETS -> pushSubRoute(SubRoute.WidgetSettings)
                                    }
                                },
                                onOpenWustImport = viewModel::openWustWebLogin,
                                onExportIcs = { exportIcsLauncher.launch("xiaoke-schedule.ics") },
                                onSaveCourse = viewModel::saveCourse,
                                onTweakSingleCourse = viewModel::tweakSingleCourse,
                                onCancelSingleCourseWeek = viewModel::cancelSingleCourseWeek,
                                onRevertTweak = { tw -> viewModel.revertTweak(tw) },
                                onDeleteCourse = viewModel::deleteCourse,
                                onPrioritizeCourse = viewModel::prioritizeCourseInStack,
                                onResetCoursePriority = viewModel::resetCourseDisplayPriority,
                                onBindRemoteCourse = viewModel::bindRemoteCourse,
                                onUnbindRemoteCourse = viewModel::unbindRemoteCourse,
                                activeSpotlightStep = effectiveSpotlightStep,
                                onNextSpotlight = viewModel::advanceSpotlightTour,
                                onSkipSpotlight = viewModel::skipSpotlightTour
                            )

                            MainTab.CAMPUS -> CampusScreen(
                                uiState = uiState,
                                listState = campusListState,
                                onNavigate = { dest ->
                                    when (dest) {
                                        CampusDestination.GRADES -> pushSubRoute(SubRoute.Grades)
                                        CampusDestination.MAJOR_PROGRESS -> pushSubRoute(SubRoute.MajorProgress)
                                        CampusDestination.EXAMS -> pushSubRoute(SubRoute.Exams)
                                        CampusDestination.SCHOOL_BUS -> pushSubRoute(SubRoute.SchoolBus)
                                        CampusDestination.CUSTOMIZE -> pushSubRoute(SubRoute.CampusCustomize)
                                    }
                                },
                                onOpenWustLogin = viewModel::openWustWebLogin,
                                onSyncWust = { viewModel.syncWustPortal() }
                            )

                            MainTab.PROFILE -> ProfileScreen(
                                uiState = uiState,
                                listState = profileListState,
                                onOpenWustLogin = viewModel::openWustWebLogin,
                                onSyncWust = { viewModel.syncWustPortal() },
                                onLogoutWust = viewModel::logoutWustPortal,
                                onOpenPlatformLogin = viewModel::openPlatformWebLogin,
                                onSyncPlatform = viewModel::syncSinglePlatform,
                                onSyncAllPlatforms = viewModel::syncAllPlatforms,
                                onSetRemoteCourseArchived = viewModel::setRemoteCourseArchived,
                                onSetHidePastTermCourses = viewModel::setHidePastTermCourses,
                                onOpenScheduleSettings = { pushSubRoute(SubRoute.ScheduleSettings(0)) },
                                onOpenWidgetSettings = { pushSubRoute(SubRoute.WidgetSettings) },
                                onOpenAppSettings = { pushSubRoute(SubRoute.AppSettings) },
                                onOpenAboutCommunity = { pushSubRoute(SubRoute.AboutCommunity) },
                                onLoadSampleData = viewModel::loadSyntheticSampleData,
                                onToggleMaskStudentInfo = viewModel::toggleMaskStudentInfo,
                                activeSpotlightStep = effectiveSpotlightStep,
                                onNextSpotlight = viewModel::advanceSpotlightTour,
                                onSkipSpotlight = viewModel::skipSpotlightTour
                            )
                        }

                        SubRoute.Grades -> GradesScreen(
                            uiState = uiState,
                            onBack = ::popSubRoute,
                            onOpenWustLogin = { viewModel.openWustWebLogin(WustSyncFocus.GRADES) },
                            onSyncWust = { viewModel.syncWustPortal(focus = WustSyncFocus.GRADES) }
                        )

                        SubRoute.MajorProgress -> MajorProgressScreen(
                            uiState = uiState,
                            onBack = ::popSubRoute,
                            onOpenWustLogin = { viewModel.openWustWebLogin(WustSyncFocus.MAJOR_PROGRESS) },
                            onSyncWust = { viewModel.syncWustPortal(focus = WustSyncFocus.MAJOR_PROGRESS) }
                        )

                        SubRoute.Exams -> ExamsScreen(
                            uiState = uiState,
                            onBack = ::popSubRoute,
                            onOpenWustLogin = { viewModel.openWustWebLogin(WustSyncFocus.EXAMS) },
                            onSyncWust = { viewModel.syncWustPortal(focus = WustSyncFocus.EXAMS) }
                        )

                        SubRoute.SchoolBus -> SchoolBusScreen(
                            defaultCampusPreset = uiState.activeTable.campusPreset,
                            onBack = ::popSubRoute
                        )

                        SubRoute.CampusCustomize -> CampusCustomizeScreen(
                            cards = uiState.settings.campusCards,
                            onBack = ::popSubRoute,
                            onUpdateCards = viewModel::updateCampusCards,
                            onReset = viewModel::resetCampusCards
                        )

                        is SubRoute.ScheduleSettings -> ScheduleSettingsScreen(
                            uiState = uiState,
                            initialTab = sub.initialTab,
                            onBack = ::popSubRoute,
                            onSwitchTable = viewModel::createOrSwitchTable,
                            onCreateTable = viewModel::createNewTable,
                            onSetSemesterStart = viewModel::setSemesterStartDate,
                            onSetCurrentWeek = viewModel::setCurrentWeek,
                            onSetTotalWeeks = viewModel::setTotalWeeks,
                            onSetFirstDayOfWeek = viewModel::setFirstDayOfWeek,
                            onToggleShowWeekend = { v -> viewModel.updateSettings { it.copy(showWeekend = v) } },
                            onToggleShowNonCurrentWeek = { v -> viewModel.updateSettings { it.copy(showNonCurrentWeek = v) } },
                            onApplyCampusPreset = viewModel::applyCampusPreset,
                            onUpdatePeriod = viewModel::updatePeriodTime,
                            onUpdateStyle = viewModel::updateScheduleStyle,
                            onSaveHolidayRange = viewModel::saveHolidayRange,
                            onDeleteHolidayGroup = viewModel::deleteHolidayGroup,
                            onApplyParsedHolidayNotice = viewModel::applyParsedHolidayNotice,
                            onTweakSingleCourse = viewModel::tweakSingleCourse,
                            onCancelSingleCourseWeek = viewModel::cancelSingleCourseWeek,
                            onApplyDayTweak = viewModel::applyDayTweak,
                            onRevertTweak = viewModel::revertTweak,
                            onRevertAllTweaks = viewModel::revertAllTweaks,
                            onExportIcs = { exportIcsLauncher.launch("xiaoke-schedule.ics") }
                        )

                        SubRoute.WidgetSettings -> WidgetSettingsScreen(
                            style = uiState.settings.widgetStyle,
                            onBack = ::popSubRoute,
                            onUpdateStyle = viewModel::updateWidgetStyle
                        )

                        SubRoute.AppSettings -> AppSettingsScreen(
                            uiState = uiState,
                            listState = appSettingsListState,
                            onBack = ::popSubRoute,
                            onOpenLiveNotify = {
                                livePermState = viewModel.checkLivePermissions()
                                pushSubRoute(SubRoute.LiveNotifySettings)
                            },
                            onOpenAboutCommunity = { pushSubRoute(SubRoute.AboutCommunity) },
                            onOpenDeveloperMode = {
                                if (DevTools.isEnabled) pushSubRoute(SubRoute.DeveloperMode)
                            },
                            onSetThemeMode = viewModel::setThemeMode,
                            onSetThemePalette = viewModel::setThemePalette,
                            onSetCustomThemeSeed = viewModel::setCustomThemeSeed,
                            onSetThemeChromaPercent = viewModel::setThemeChromaPercent,
                            onSetThemeStyle = viewModel::setThemeStyle,
                            onSetThemeContrast = viewModel::setThemeContrast,
                            onSetAmoledPureBlack = viewModel::setAmoledPureBlack,
                            onResetThemeCustomization = viewModel::resetThemeCustomization,
                            onSetAppIcon = viewModel::setAppIcon,
                            onSetStartTab = viewModel::setStartTab,
                            onSetSyncInterval = viewModel::setSyncInterval,
                            onUpdateSettings = viewModel::updateSettings,
                            onCheckUpdate = viewModel::checkForUpdateManually,
                            onSetAutoCheckUpdate = viewModel::setAutoCheckUpdate,
                            onSetUserExperienceProgram = viewModel::setUserExperienceProgram,
                            onSetShowStudentInfo = viewModel::setShowStudentInfo,
                            onSetLearningPlatformEnabled = viewModel::setLearningPlatformEnabled,
                            onReplayOnboarding = viewModel::startOnboardingReplay,
                            onBuildBackupJson = viewModel::buildBackupJson,
                            onRestoreBackupJson = viewModel::restoreFromBackupJson,
                            onClearCache = viewModel::clearSyncCache,
                            onShowMessage = viewModel::showMessage
                        )

                        SubRoute.LiveNotifySettings -> LiveNotificationSettingsScreen(
                            config = uiState.settings.liveNotify,
                            appIcon = uiState.settings.appIcon,
                            themePrimaryArgb = cn.wust.campus.notify.LiveIslandIconRenderer.resolveThemePrimaryArgb(uiState.settings),
                            permissionState = livePermState,
                            onBack = ::popSubRoute,
                            onRefreshPermissions = { livePermState = viewModel.checkLivePermissions() },
                            onOpenPromotedSettings = {
                                runCatching { context.startActivity(viewModel.buildPromotedSettingsIntent()) }
                            },
                            onUpdateConfig = viewModel::updateLiveNotify,
                            onPickCustomImage = viewModel::setCustomLiveIslandImage,
                            onClearCustomImage = viewModel::clearCustomLiveIslandImage,
                            onTestLive = { viewModel.triggerTestLiveNotification(forceFallback = false) },
                            onTestFallback = { viewModel.triggerTestLiveNotification(forceFallback = true) },
                            onCancelAll = viewModel::cancelLiveNotifications
                        )

                        SubRoute.AboutCommunity -> AboutCommunityScreen(
                            appIcon = uiState.settings.appIcon,
                            isCheckingUpdate = uiState.isCheckingUpdate,
                            availableUpdate = uiState.availableUpdate,
                            onCheckUpdate = viewModel::checkForUpdateManually,
                            onReplayOnboarding = viewModel::startOnboardingReplay,
                            onBack = ::popSubRoute,
                            onShowMessage = viewModel::showMessage
                        )

                        SubRoute.DeveloperMode -> {
                            if (DevTools.isEnabled) {
                                DevTools.DeveloperModeScreen(
                                    onBack = ::popSubRoute,
                                    onTriggerLiveNotification = { fallback ->
                                        viewModel.triggerTestLiveNotification(forceFallback = fallback)
                                    },
                                    onTestWustParser = viewModel::testWustHtmlParser,
                                    onSimulateExpiredPlatform = viewModel::simulateExpiredYuketang
                                )
                            } else {
                                popSubRoute()
                            }
                        }
                    }
                }
            }

            if (showWelcomeOnboarding) {
                cn.wust.campus.ui.onboarding.WelcomeOnboardingOverlay(
                    appIcon = uiState.settings.appIcon,
                    hasExistingData = hasExistingUserData,
                    isReplay = uiState.isReplayingWelcome,
                    userExperienceProgram = uiState.settings.userExperienceProgram,
                    onSetUserExperienceProgram = viewModel::setUserExperienceProgram,
                    onFinishAndImportWust = viewModel::completeWelcomeAndImportWust,
                    onFinishAndLoadSample = { viewModel.completeWelcomeAndStartTour(loadSampleFirst = true) },
                    onFinishAndStartTour = { viewModel.completeWelcomeAndStartTour(loadSampleFirst = false) },
                    onDismissReplayOnly = viewModel::dismissOnboardingReplayOnly
                )
            }

            uiState.activeWebLogin?.let { target ->
                WebLoginDialog(
                    target = target,
                    onDismiss = viewModel::dismissWebLogin,
                    onCookieCaptured = { cookie, prefetchedHtml, extraCookies ->
                        viewModel.onWebLoginCookieCaptured(target.platformId, cookie, prefetchedHtml, extraCookies)
                    }
                )
            }

            uiState.updateDialogState?.let { dialogState ->
                cn.wust.campus.ui.profile.AppUpdateDialog(
                    state = dialogState,
                    onDismiss = viewModel::dismissUpdateDialog,
                    onIgnoreVersion = viewModel::ignoreUpdateVersion,
                    onShowMessage = viewModel::showMessage
                )
            }
        }
    }
}
