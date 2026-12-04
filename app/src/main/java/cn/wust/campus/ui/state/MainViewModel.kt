package cn.wust.campus.ui.state

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.wust.campus.WustCampusApp
import cn.wust.campus.data.SampleDataSeeder
import cn.wust.campus.data.backup.BackupSerializer
import cn.wust.campus.data.backup.IcsExporter
import cn.wust.campus.data.db.AcademicProgressEntity
import cn.wust.campus.data.db.CourseBindingEntity
import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseTableEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.ExamEntity
import cn.wust.campus.data.db.GradeEntity
import cn.wust.campus.data.db.HolidayRuleEntity
import cn.wust.campus.data.db.LabCourseEntity
import cn.wust.campus.data.db.LevelExamEntity
import cn.wust.campus.data.db.PeriodTimeEntity
import cn.wust.campus.data.db.PlatformAccountEntity
import cn.wust.campus.data.db.PortalNoticeEntity
import cn.wust.campus.data.db.RemotePlatformCourseEntity
import cn.wust.campus.data.db.ScheduleTweakEntity
import cn.wust.campus.data.db.TaskEntity
import cn.wust.campus.data.prefs.AppIconPreset
import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.data.prefs.AppThemeMode
import cn.wust.campus.data.prefs.AppThemePalette
import cn.wust.campus.data.prefs.CampusCardConfig
import cn.wust.campus.data.prefs.LiveNotifyConfig
import cn.wust.campus.data.prefs.ScheduleStyleConfig
import cn.wust.campus.data.prefs.StartTab
import cn.wust.campus.data.prefs.SyncInterval
import cn.wust.campus.data.prefs.WidgetStyleConfig
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.data.prefs.defaultCampusCards
import cn.wust.campus.data.prefs.sanitizeCampusCards
import cn.wust.campus.devtools.DevLogLevel
import cn.wust.campus.devtools.DevTools
import cn.wust.campus.domain.CourseBindingPreserver
import cn.wust.campus.domain.CourseLifecycle
import cn.wust.campus.domain.CourseTermFilter
import cn.wust.campus.domain.DayTweakMode
import cn.wust.campus.domain.ScheduleDateUtils
import cn.wust.campus.domain.ScheduleLayoutEngine
import cn.wust.campus.domain.ScheduleTweakEngine
import cn.wust.campus.domain.TaskSemantics
import cn.wust.campus.domain.TermPhase
import cn.wust.campus.domain.TermStatus
import cn.wust.campus.notify.LiveEventPayload
import cn.wust.campus.platforms.PlatformSyncResult
import cn.wust.campus.portal.WustCourseColorAssigner
import cn.wust.campus.portal.WustPortalClient
import cn.wust.campus.portal.WustPortalParser
import cn.wust.campus.portal.WustSessionExpiredException
import cn.wust.campus.portal.WustSyncFeedback
import cn.wust.campus.portal.WustSyncFocus
import android.os.Build
import cn.wust.campus.BuildConfig
import cn.wust.campus.domain.AppUpdateCheckOutcome
import cn.wust.campus.domain.AppUpdateConfig
import cn.wust.campus.domain.AppUpdateEngine
import cn.wust.campus.domain.AppUpdateReleaseInfo
import cn.wust.campus.domain.OfflineSyncPolicy
import cn.wust.campus.domain.OnboardingPolicy
import cn.wust.campus.domain.SpotlightTourStep
import cn.wust.campus.domain.LocalStudentProfile
import cn.wust.campus.domain.StudentIdentityPrivacy
import cn.wust.campus.platforms.PlatformCatalog
import cn.wust.campus.ui.components.WebLoginTarget
import cn.wust.campus.ui.profile.AppIconManager
import cn.wust.campus.ui.theme.CourseColorPalettes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import java.util.UUID

data class SnackbarPrompt(
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)

sealed interface AppUpdateDialogState {
    data class UpdateAvailable(val release: AppUpdateReleaseInfo) : AppUpdateDialogState
    data class NotConfigured(val releasesPageUrl: String) : AppUpdateDialogState
}

const val SYNC_TARGET_WUST = "wust"
const val SYNC_TARGET_ALL_PLATFORMS = "all_platforms"

data class MainUiState(
    val settings: AppSettings = AppSettings(),
    val tables: List<CourseTableEntity> = emptyList(),
    val activeTable: CourseTableEntity = SampleDataSeeder.defaultTable(),
    val courses: List<CourseWithWeeks> = emptyList(),
    val periods: List<PeriodTimeEntity> = WustCampusPresets.periodsFor(WustCampusPresets.HUANGJIAHU),
    val holidays: List<HolidayRuleEntity> = emptyList(),
    val tweaks: List<ScheduleTweakEntity> = emptyList(),
    val grades: List<GradeEntity> = emptyList(),
    val exams: List<ExamEntity> = emptyList(),
    val labCourses: List<LabCourseEntity> = emptyList(),
    val academicProgress: AcademicProgressEntity? = null,
    val levelExams: List<LevelExamEntity> = emptyList(),
    val portalNotices: List<PortalNoticeEntity> = emptyList(),
    val tasks: List<TaskEntity> = emptyList(),
    val remoteCourses: List<RemotePlatformCourseEntity> = emptyList(),
    val platforms: List<PlatformAccountEntity> = SampleDataSeeder.defaultPlatforms(),
    val termStatus: TermStatus = TermStatus(TermPhase.VACATION, null, 0),
    val selectedWeek: Int = 1,
    val syncingIds: Set<String> = emptySet(),
    val activeWebLogin: WebLoginTarget? = null,
    val isCheckingUpdate: Boolean = false,
    val availableUpdate: AppUpdateReleaseInfo? = null,
    val updateDialogState: AppUpdateDialogState? = null,
    val isStateLoaded: Boolean = false,
    val isReplayingWelcome: Boolean = false,
    val activeSpotlightStep: SpotlightTourStep? = null,
    val studentProfile: LocalStudentProfile? = null
) {
    val isWustSyncing: Boolean
        get() = SYNC_TARGET_WUST in syncingIds

    val isSyncingAllPlatforms: Boolean
        get() = SYNC_TARGET_ALL_PLATFORMS in syncingIds

    val isAnyLearningPlatformSyncing: Boolean
        get() = syncingIds.any { it != SYNC_TARGET_WUST }

    val isSyncing: Boolean
        get() = syncingIds.isNotEmpty()

    fun isPlatformSyncing(platformId: String, accountStatus: String = "connected"): Boolean =
        if (platformId == SYNC_TARGET_WUST) isWustSyncing
        else platformId in syncingIds || (isSyncingAllPlatforms && accountStatus == "connected")
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val graph = (application as WustCampusApp).graph
    private val scheduleDao = graph.db.scheduleDao()
    private val academicDao = graph.db.academicDao()
    private val todoDao = graph.db.todoAndPlatformDao()
    private val progressJson = Json { encodeDefaults = true }

    private data class UpdateUiBundle(
        val isChecking: Boolean = false,
        val availableUpdate: AppUpdateReleaseInfo? = null,
        val dialogState: AppUpdateDialogState? = null
    )

    private data class OnboardingUiBundle(
        val isReplayingWelcome: Boolean = false,
        val activeSpotlightStep: SpotlightTourStep? = null
    )

    private val _selectedWeek = MutableStateFlow(1)
    private val _syncingIds = MutableStateFlow<Set<String>>(emptySet())
    private val _activeWebLogin = MutableStateFlow<WebLoginTarget?>(null)
    private val _updateState = MutableStateFlow(UpdateUiBundle())
    private val _onboardingState = MutableStateFlow(OnboardingUiBundle())
    private val _studentProfile = MutableStateFlow<LocalStudentProfile?>(graph.vault.getStudentProfile())
    private val _snackbar = MutableSharedFlow<SnackbarPrompt>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val snackbar = _snackbar.asSharedFlow()

    private var weekInitialized = false
    private var autoUpdateCheckedInProcess = false
    private var onboardingReconciledInProcess = false
    private var lastResumeReconcileMs = 0L
    private var lastSilentPlatformRefreshAttemptMs = 0L

    private val activeCoursesAndTweaksFlow = graph.settingsRepo.settingsFlow
        .flatMapLatest { s ->
            combine(
                scheduleDao.observeCoursesWithWeeks(s.activeTableId),
                scheduleDao.observeTweaks(s.activeTableId)
            ) { courses, tweaks -> courses to tweaks }
        }

    private val coreDataFlow = combine(
        graph.settingsRepo.settingsFlow,
        scheduleDao.observeTables(),
        activeCoursesAndTweaksFlow,
        scheduleDao.observePeriods(),
        scheduleDao.observeHolidays()
    ) { settings, tables, (courses, tweaks), periods, holidays ->
        CoreBundle(settings, tables, courses, periods, holidays, tweaks)
    }

    private val extraAcademicFlow = combine(
        academicDao.observeAcademicProgress(),
        academicDao.observeLevelExams(),
        academicDao.observePortalNotices()
    ) { progress, levelExams, notices ->
        ExtraAcademicBundle(progress, levelExams, notices)
    }

    private val academicBundleFlow = combine(
        academicDao.observeGrades(),
        academicDao.observeExams(),
        academicDao.observeLabCourses(),
        combine(todoDao.observeTasks(), todoDao.observeRemoteCourses()) { t, r -> t to r },
        extraAcademicFlow
    ) { grades, exams, labs, (tasks, remoteCourses), extra ->
        AcademicBundle(
            grades = grades,
            exams = exams,
            labs = labs,
            tasks = tasks,
            remoteCourses = remoteCourses,
            academicProgress = extra.academicProgress,
            levelExams = extra.levelExams,
            portalNotices = extra.portalNotices
        )
    }

    private val transientUiFlow = combine(
        _syncingIds,
        _activeWebLogin,
        _updateState,
        _onboardingState,
        _studentProfile
    ) { syncingIds, webLogin, updateUi, onboardingUi, studentProfile ->
        TransientUiBundle(syncingIds, webLogin, updateUi, onboardingUi, studentProfile)
    }

    val uiState: StateFlow<MainUiState> = combine(
        coreDataFlow,
        academicBundleFlow,
        todoDao.observePlatforms(),
        _selectedWeek,
        transientUiFlow
    ) { core, acad, platforms, selectedWeek, transient ->
        val activeTable = core.tables.firstOrNull { it.id == core.settings.activeTableId }
            ?: core.tables.firstOrNull()
            ?: SampleDataSeeder.defaultTable()
        val term = ScheduleDateUtils.computeTermStatus(
            semesterStartDate = activeTable.semesterStartDate,
            totalWeeks = activeTable.totalWeeks
        )
        if (!weekInitialized && term.currentWeek != null) {
            weekInitialized = true
            _selectedWeek.value = term.currentWeek
        }
        val enabledIds = core.settings.enabledLearningPlatforms
        val visibleCourses = core.courses.map { cw ->
            if (cw.bindings.isEmpty()) cw
            else cw.copy(bindings = cw.bindings.filter { it.source in enabledIds })
        }
        val visiblePlatforms = platforms.ifEmpty { SampleDataSeeder.defaultPlatforms() }
            .filter { it.id == PlatformCatalog.WUST.id || it.id in enabledIds }

        MainUiState(
            settings = core.settings,
            tables = core.tables,
            activeTable = activeTable,
            courses = visibleCourses,
            periods = core.periods.ifEmpty { WustCampusPresets.periodsFor(activeTable.campusPreset) },
            holidays = core.holidays,
            tweaks = core.tweaks,
            grades = acad.grades,
            exams = acad.exams,
            labCourses = acad.labs,
            academicProgress = acad.academicProgress,
            levelExams = acad.levelExams,
            portalNotices = acad.portalNotices,
            tasks = PlatformCatalog.filterEnabledTasks(acad.tasks, enabledIds),
            remoteCourses = acad.remoteCourses.filter { it.source in enabledIds },
            platforms = visiblePlatforms,
            termStatus = term,
            selectedWeek = selectedWeek.coerceIn(1, activeTable.totalWeeks.coerceAtLeast(1)),
            syncingIds = transient.syncingIds,
            activeWebLogin = transient.webLogin,
            isCheckingUpdate = transient.updateUi.isChecking,
            availableUpdate = transient.updateUi.availableUpdate,
            updateDialogState = transient.updateUi.dialogState,
            isStateLoaded = true,
            isReplayingWelcome = transient.onboardingUi.isReplayingWelcome,
            activeSpotlightStep = transient.onboardingUi.activeSpotlightStep,
            studentProfile = transient.studentProfile
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        MainUiState(settings = graph.settingsRepo.readBootMirrorOrDefault())
    )

    init {
        viewModelScope.launch {
            combine(
                todoDao.observePlatforms(),
                graph.settingsRepo.settingsFlow
            ) { platforms, settings ->
                val current = settings.dismissedExpiredPlatformIds
                val pruned = OfflineSyncPolicy.pruneDismissedExpiredIds(
                    dismissedIds = current,
                    platforms = platforms,
                    enabledLearningPlatforms = settings.enabledLearningPlatforms
                )
                current to pruned
            }.collect { (current, pruned) ->
                if (pruned != current) {
                    val latestPlatforms = todoDao.getAllPlatforms()
                    graph.settingsRepo.update { s ->
                        s.copy(
                            dismissedExpiredPlatformIds = OfflineSyncPolicy.pruneDismissedExpiredIds(
                                dismissedIds = s.dismissedExpiredPlatformIds,
                                platforms = latestPlatforms,
                                enabledLearningPlatforms = s.enabledLearningPlatforms
                            )
                        )
                    }
                }
            }
        }
    }

    private data class TransientUiBundle(
        val syncingIds: Set<String>,
        val webLogin: WebLoginTarget?,
        val updateUi: UpdateUiBundle,
        val onboardingUi: OnboardingUiBundle,
        val studentProfile: LocalStudentProfile?
    )

    private data class CoreBundle(
        val settings: AppSettings,
        val tables: List<CourseTableEntity>,
        val courses: List<CourseWithWeeks>,
        val periods: List<PeriodTimeEntity>,
        val holidays: List<HolidayRuleEntity>,
        val tweaks: List<ScheduleTweakEntity>
    )

    private data class ExtraAcademicBundle(
        val academicProgress: AcademicProgressEntity?,
        val levelExams: List<LevelExamEntity>,
        val portalNotices: List<PortalNoticeEntity>
    )

    private data class AcademicBundle(
        val grades: List<GradeEntity>,
        val exams: List<ExamEntity>,
        val labs: List<LabCourseEntity>,
        val tasks: List<TaskEntity>,
        val remoteCourses: List<RemotePlatformCourseEntity>,
        val academicProgress: AcademicProgressEntity?,
        val levelExams: List<LevelExamEntity>,
        val portalNotices: List<PortalNoticeEntity>
    )

    private fun toast(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        _snackbar.tryEmit(SnackbarPrompt(message, actionLabel, onAction))
    }

    private fun onAgendaDataChanged() {
        viewModelScope.launch {
            cn.wust.campus.widget.WidgetRefresher.refreshAll(getApplication())
            cn.wust.campus.notify.ReminderScheduler.rescheduleAll(getApplication())
        }
    }

    fun selectWeek(week: Int) {
        val max = uiState.value.activeTable.totalWeeks.coerceAtLeast(1)
        _selectedWeek.value = week.coerceIn(1, max)
    }

    // ================= 武科大教务与学业平台网页登录 =================
    private var pendingWustSyncFocus: WustSyncFocus = WustSyncFocus.GENERAL

    fun openWustWebLogin() = openWustWebLogin(WustSyncFocus.GENERAL)

    fun openWustWebLogin(focus: WustSyncFocus) {
        pendingWustSyncFocus = focus
        _activeWebLogin.value = WebLoginTarget(
            platformId = "wust",
            title = "登录武科大教务",
            startUrl = WustPortalClient.CAS_LOGIN_URL,
            cookieDomain = WustPortalClient.BASE_URL,
            cookieDomains = listOf(
                "${WustPortalClient.BASE_URL}/jsxsd/xskb/xskb_list.do",
                "${WustPortalClient.BASE_URL}/jsxsd/",
                WustPortalClient.BASE_URL
            ),
            successUrlHints = listOf(
                "bkjx.wust.edu.cn/jsxsd/framework/xsmain",
                "bkjx.wust.edu.cn/jsxsd/xskb/"
            ),
            blockedLoginHints = listOf("auth.wust.edu.cn"),
            requiredCookieKeys = listOf("bzb_jsxsd", "bzb_njw", "JSESSIONID", "SERVERID"),
            preferDesktopUa = false,
            prefetchUrls = mapOf(
                "mainNew" to "/jsxsd/framework/xsMain_new.jsp?t1=1",
                "schedule" to "/jsxsd/xskb/xskb_list.do"
            ),
            extraCookieBuckets = mapOf(
                WustPortalClient.SSO_COOKIE_KEY to listOf(
                    "${WustPortalClient.CAS_BASE_URL}/authserver",
                    "${WustPortalClient.CAS_BASE_URL}/authserver/login",
                    WustPortalClient.CAS_BASE_URL
                )
            ),
            hintText = WustSyncFeedback.webLoginHint(focus)
        )
    }

    fun openPlatformWebLogin(platformId: String) {
        val adapter = graph.platformAdapters[platformId] ?: return
        _activeWebLogin.value = WebLoginTarget(
            platformId = adapter.platformId,
            title = "登录${adapter.displayName}",
            startUrl = adapter.loginUrl,
            cookieDomain = adapter.cookieDomain,
            cookieDomains = adapter.cookieDomains,
            successUrlHints = adapter.successUrlHints,
            blockedLoginHints = adapter.blockedLoginHints,
            requiredCookieKeys = adapter.requiredCookieKeys,
            autoCaptureOnCookieOnly = adapter.autoCaptureOnCookieOnly,
            preferDesktopUa = adapter.preferDesktopUa,
            hintText = OfflineSyncPolicy.WEB_LOGIN_PLATFORM_HINT
        )
    }

    fun dismissWebLogin() {
        pendingWustSyncFocus = WustSyncFocus.GENERAL
        _activeWebLogin.value = null
    }

    fun onWebLoginCookieCaptured(
        platformId: String,
        cookie: String,
        prefetchedHtml: Map<String, String> = emptyMap(),
        extraCookies: Map<String, String> = emptyMap()
    ) {
        _activeWebLogin.value = null
        graph.vault.saveCookie(platformId, cookie)
        extraCookies.forEach { (bucketKey, bucketCookie) ->
            if (bucketCookie.isNotBlank()) {
                graph.vault.saveCookie(bucketKey, bucketCookie)
            }
        }
        if (platformId == "wust") {
            val focus = pendingWustSyncFocus
            pendingWustSyncFocus = WustSyncFocus.GENERAL
            toast(WustSyncFeedback.loginStartedMessage(focus))
            syncWustPortal(
                campusKey = uiState.value.activeTable.campusPreset,
                prefetchedMainNewHtml = prefetchedHtml["mainNew"],
                prefetchedScheduleHtml = prefetchedHtml["schedule"],
                allowReloginOnExpired = false,
                focus = focus
            )
        } else {
            toast("已登录，正在同步平台数据...")
            syncSinglePlatform(platformId, allowReloginOnExpired = false)
        }
    }

    fun logoutWustPortal() {
        viewModelScope.launch {
            graph.vault.clearCookie("wust")
            graph.vault.clearCookie(WustPortalClient.SSO_COOKIE_KEY)
            val cur = todoDao.getPlatform("wust")
            if (cur != null) {
                val hasLocal = uiState.value.courses.isNotEmpty() || uiState.value.grades.isNotEmpty()
                todoDao.upsertPlatform(
                    cur.copy(
                        status = "unlinked",
                        accountMask = "",
                        lastSyncText = if (hasLocal) cur.lastSyncText.ifBlank { "本地已保存" } else "未登录"
                    )
                )
            }
            toast("已断开教务连接，本地课表与成绩已保留")
        }
    }

    fun syncWustPortal(
        campusKey: String = uiState.value.activeTable.campusPreset,
        prefetchedMainNewHtml: String? = null,
        prefetchedScheduleHtml: String? = null,
        allowReloginOnExpired: Boolean = true,
        focus: WustSyncFocus = WustSyncFocus.GENERAL
    ) {
        viewModelScope.launch {
            if (SYNC_TARGET_WUST in _syncingIds.value) return@launch
            val cookie = graph.vault.getCookie("wust")
            val ssoCookie = graph.vault.getCookie(WustPortalClient.SSO_COOKIE_KEY)
            if (cookie.isNullOrBlank() && ssoCookie.isNullOrBlank()) {
                openWustWebLogin(focus)
                return@launch
            }
            _syncingIds.update { it + SYNC_TARGET_WUST }
            try {
                val res = graph.wustPortalClient.fetchAll(
                    cookie = cookie.orEmpty(),
                    prefetchedMainNewHtml = prefetchedMainNewHtml,
                    prefetchedScheduleHtml = prefetchedScheduleHtml,
                    ssoCookie = ssoCookie,
                    includeRetiredExtras = false,
                    onCookieRenewed = { renewed -> graph.vault.saveCookie("wust", renewed) }
                )
                val table = uiState.value.activeTable
                val existingCourseIds = scheduleDao.getCoursesWithWeeks(table.id).map { it.course.id }
                val overwriteSchedule = WustSyncFeedback.shouldOverwriteSchedule(
                    focus = focus,
                    existingCourseIds = existingCourseIds
                )
                val updatedTable: CourseTableEntity
                val syncedCourseCount: Int

                if (overwriteSchedule) {
                    if (cn.wust.campus.portal.WustSyncSafetyGuard.shouldBlockEmptyOverwrite(
                            existingCourseIds = existingCourseIds,
                            existingSemester = table.semesterCode,
                            incomingSemester = res.schedule.selectedTerm,
                            incomingCourseCount = res.schedule.courses.size,
                            incomingRemarkCount = res.schedule.remarkCourses.size
                        )
                    ) {
                        throw WustSessionExpiredException("教务页面未返回课程，本地课表已保留")
                    }

                    val totalWeeks = maxOf(
                        res.termWeekInfo?.totalWeeks ?: table.totalWeeks,
                        res.schedule.courses.flatMap { it.weeks }.maxOrNull() ?: 20
                    )
                    val inferredStart = res.termWeekInfo?.let {
                        ScheduleDateUtils.inferStartDateFromWeek(it.currentWeek).toString()
                    } ?: table.semesterStartDate

                    updatedTable = table.copy(
                        semesterCode = res.schedule.selectedTerm.ifBlank { table.semesterCode },
                        semesterStartDate = inferredStart,
                        totalWeeks = totalWeeks,
                        campusPreset = campusKey,
                        remark = res.schedule.remarkCourses.joinToString("\n")
                    )
                    scheduleDao.upsertTable(updatedTable)
                    scheduleDao.replacePeriods(WustCampusPresets.periodsFor(campusKey))

                    clearSyntheticSampleData()

                    val paletteKeys = CourseColorPalettes.keys
                    val slotSeenCounts = mutableMapOf<String, Int>()
                    val assignedColorsByName = LinkedHashMap<String, String>()
                    val coursePairs = res.schedule.courses.map { pc ->
                        val slotKey = "${pc.name.trim()}|${pc.dayOfWeek}|${pc.startSection}|${pc.sectionSpan}|${pc.location.trim()}"
                        val dupOrdinal = slotSeenCounts.getOrDefault(slotKey, 0)
                        slotSeenCounts[slotKey] = dupOrdinal + 1
                        val cid = CourseBindingPreserver.stableWustCourseId(
                            tableId = updatedTable.id,
                            name = pc.name,
                            dayOfWeek = pc.dayOfWeek,
                            startSection = pc.startSection,
                            sectionSpan = pc.sectionSpan,
                            location = pc.location,
                            duplicateOrdinal = dupOrdinal
                        )
                        CourseEntity(
                            id = cid,
                            tableId = updatedTable.id,
                            name = pc.name,
                            teacher = pc.teacher,
                            location = pc.location,
                            dayOfWeek = pc.dayOfWeek,
                            startSection = pc.startSection,
                            sectionSpan = pc.sectionSpan,
                            colorKey = WustCourseColorAssigner.assignColorKey(pc.name, paletteKeys, assignedColorsByName),
                            className = pc.className
                        ) to pc.weeks
                    }
                    val savedOverrides = graph.settingsRepo.getSettings().coursePriorityOverrides
                    val remappedCourseIds = scheduleDao.replaceTableCoursesPreservingBindings(
                        tableId = updatedTable.id,
                        items = coursePairs,
                        savedPriorityOverrides = savedOverrides
                    )
                    for ((oldId, newId) in remappedCourseIds) {
                        todoDao.remapTaskCourseId(oldId, newId)
                    }
                    syncedCourseCount = coursePairs.size
                } else {
                    clearSyntheticSampleData()
                    updatedTable = table
                    syncedCourseCount = existingCourseIds.count { !it.startsWith("sample_") }
                }

                if (res.gradesFetched) {
                    academicDao.replaceGrades(res.grades.mapIndexed { idx, g ->
                        GradeEntity(
                            id = "g_${g.term}_${g.courseCode}_$idx",
                            term = g.term,
                            courseCode = g.courseCode,
                            courseName = g.courseName,
                            groupName = g.groupName,
                            score = g.score,
                            scoreFlag = g.scoreFlag,
                            credit = g.credit,
                            totalHours = g.totalHours,
                            gradePoint = g.gradePoint,
                            retakeTerm = g.retakeTerm,
                            assessmentMode = g.assessmentMode,
                            examNature = g.examNature,
                            courseNature = g.courseNature,
                            generalCategory = g.generalCategory
                        )
                    })
                }
                if (res.examsFetched) {
                    academicDao.replaceExams(res.exams.mapIndexed { idx, ex ->
                        ExamEntity(
                            id = "ex_${ex.term}_${ex.courseCode}_$idx",
                            term = ex.term,
                            courseCode = ex.courseCode,
                            courseName = ex.courseName,
                            sessionName = ex.sessionName,
                            weekText = ex.weekText,
                            weekdayText = ex.weekdayText,
                            sectionText = ex.sectionText,
                            timeText = ex.timeText,
                            seatNumber = ex.seatNumber,
                            room = ex.room,
                            campus = ex.campus
                        )
                    })
                }
                if (res.labsFetched) {
                    academicDao.replaceLabCourses(res.labCourses.mapIndexed { idx, lab ->
                        LabCourseEntity(
                            id = "lab_${lab.code}_$idx",
                            term = updatedTable.semesterCode,
                            code = lab.code,
                            name = lab.name,
                            teacher = lab.teacher,
                            scheduleText = lab.scheduleText,
                            labRoom = lab.labRoom,
                            hours = lab.hours,
                            credit = lab.credit,
                            category = lab.category
                        )
                    })
                }
                if (res.progressFetched && res.academicProgress != null) {
                    val ap = res.academicProgress
                    academicDao.upsertAcademicProgress(
                        AcademicProgressEntity(
                            id = "main",
                            reminderText = ap.reminderText,
                            termCount = ap.summary.termCount,
                            completedCourseCount = ap.summary.completedCourseCount,
                            completedCredits = ap.summary.completedCredits,
                            avgTermCredits = ap.summary.avgTermCredits,
                            failedCourseCount = ap.summary.failedCourseCount,
                            failedCredits = ap.summary.failedCredits,
                            unselectedCourseCount = ap.summary.unselectedCourseCount,
                            unselectedCredits = ap.summary.unselectedCredits,
                            unearnedRequiredCount = ap.summary.unearnedRequiredCount,
                            unearnedRequiredCredits = ap.summary.unearnedRequiredCredits,
                            creditCategoriesJson = progressJson.encodeToString(ap.creditCategories),
                            generalCategoriesJson = progressJson.encodeToString(ap.generalCategories),
                            planCoursesJson = progressJson.encodeToString(ap.planCourses),
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                }
                if (res.levelExamsFetched) {
                    academicDao.replaceLevelExams(res.levelExams.mapIndexed { idx, le ->
                        LevelExamEntity(
                            id = "le_${le.examDate}_${le.examName.hashCode()}_$idx",
                            examName = le.examName,
                            writtenScore = le.writtenScore,
                            labScore = le.labScore,
                            totalScore = le.totalScore,
                            writtenLevel = le.writtenLevel,
                            labLevel = le.labLevel,
                            totalLevel = le.totalLevel,
                            examDate = le.examDate
                        )
                    })
                }
                if (res.noticesFetched) {
                    academicDao.replacePortalNotices(res.portalNotices.map { n ->
                        PortalNoticeEntity(
                            id = n.id,
                            title = n.title,
                            category = n.category,
                            dateText = n.dateText,
                            detail = n.detail
                        )
                    })
                }

                res.studentProfile?.let { sp ->
                    val mergedName = sp.name.ifBlank { _studentProfile.value?.takeIf { !it.isSample }?.name.orEmpty() }
                    val mergedId = sp.studentId.ifBlank { _studentProfile.value?.takeIf { !it.isSample }?.studentId.orEmpty() }
                    if (mergedName.isNotBlank() || mergedId.isNotBlank()) {
                        graph.vault.saveStudentProfile(mergedName, mergedId)
                        _studentProfile.value = LocalStudentProfile(name = mergedName, studentId = mergedId)
                    }
                }

                val nowTime = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                todoDao.upsertPlatform(
                    PlatformAccountEntity(
                        id = "wust",
                        displayName = "武科大教务账号",
                        shortName = "教务",
                        status = "connected",
                        accountMask = "网页已登录",
                        lastSyncText = "$nowTime 已同步",
                        coursesCount = syncedCourseCount
                    )
                )
                graph.platformSyncManager.refreshPlatformActiveCounts()
                if (overwriteSchedule) {
                    res.termWeekInfo?.let { _selectedWeek.value = it.currentWeek }
                }
                onAgendaDataChanged()
                toast(
                    WustSyncFeedback.syncCompletedMessage(
                        focus = focus,
                        result = res,
                        courseCount = syncedCourseCount,
                        campusDisplayName = WustCampusPresets.displayName(campusKey)
                    )
                )
            } catch (e: WustSessionExpiredException) {
                todoDao.getPlatform("wust")?.let {
                    todoDao.upsertPlatform(it.copy(status = "expired"))
                }
                if (allowReloginOnExpired) {
                    toast(WustSyncFeedback.sessionExpiredReloginMessage(focus))
                    openWustWebLogin(focus)
                } else {
                    toast("教务未完成登录，本地数据已保留")
                }
            } catch (e: Throwable) {
                DevTools.log(DevLogLevel.ERROR, "MainViewModel", "WUST sync error: ${e.message}", e)
                toast("连不上教务，本地数据已保留")
            } finally {
                _syncingIds.update { it - SYNC_TARGET_WUST }
            }
        }
    }

    /**
     * 首次同步真实教务或学业平台时，精准清除「先看看效果」写入的固定示例 ID，
     * 保留用户手动新建的待办、课程、调休及已同步的真实平台数据。
     */
    private suspend fun clearSyntheticSampleData() {
        if (_studentProfile.value?.isSample == true) {
            _studentProfile.value = graph.vault.getStudentProfile()
        }
        todoDao.deleteTasksByIds(SampleDataSeeder.syntheticTaskIds())
        todoDao.deleteRemoteCoursesByIds(SampleDataSeeder.syntheticRemoteCourseIds())
        scheduleDao.deleteBindingsByIds(SampleDataSeeder.syntheticBindingIds())
        scheduleDao.deleteHolidaysByIds(SampleDataSeeder.syntheticHolidayIds())
        academicDao.deleteGradesByIds(SampleDataSeeder.syntheticGradeIds())
        academicDao.deleteExamsByIds(SampleDataSeeder.syntheticExamIds())
        academicDao.deleteLabCoursesByIds(SampleDataSeeder.syntheticLabIds())
    }

    fun dismissExpiredPlatformBanner(platformId: String) {
        updateAppearanceSettings { s ->
            s.copy(dismissedExpiredPlatformIds = s.dismissedExpiredPlatformIds + platformId)
        }
    }

    fun syncAllPlatforms() {
        viewModelScope.launch {
            if (_syncingIds.value.any { it != SYNC_TARGET_WUST }) return@launch
            _syncingIds.update { it + SYNC_TARGET_ALL_PLATFORMS }
            try {
                val summary = graph.platformSyncManager.syncAllConnected()
                if (summary.syncedPlatforms.isNotEmpty()) {
                    clearSyntheticSampleData()
                    graph.platformSyncManager.refreshPlatformActiveCounts()
                    onAgendaDataChanged()
                }
                val enabledIds = uiState.value.settings.enabledLearningPlatforms
                val alreadyExpiredEnabledNames = todoDao.getAllPlatforms()
                    .filter { it.id != PlatformCatalog.WUST.id && it.id in enabledIds && it.status == "expired" }
                    .map { it.displayName }
                toast(
                    OfflineSyncPolicy.buildSyncAllPlatformsFeedback(
                        syncedCount = summary.syncedPlatforms.size,
                        newlyExpiredNames = summary.expiredPlatforms,
                        alreadyExpiredEnabledNames = alreadyExpiredEnabledNames,
                        failedCount = summary.failedPlatforms.size
                    )
                )
            } finally {
                _syncingIds.update { it - SYNC_TARGET_ALL_PLATFORMS }
            }
        }
    }

    fun syncSinglePlatform(platformId: String, allowReloginOnExpired: Boolean = true) {
        viewModelScope.launch {
            if (platformId in _syncingIds.value || SYNC_TARGET_ALL_PLATFORMS in _syncingIds.value) return@launch
            _syncingIds.update { it + platformId }
            try {
                when (val res = graph.platformSyncManager.syncPlatformById(platformId)) {
                    is PlatformSyncResult.Success -> {
                        clearSyntheticSampleData()
                        graph.platformSyncManager.refreshPlatformActiveCounts()
                        val activeCount = todoDao.getPlatform(platformId)?.coursesCount ?: res.remoteCourses.size
                        onAgendaDataChanged()
                        toast("已同步 $activeCount 门本学期课程，${res.tasks.size} 项待办")
                    }
                    is PlatformSyncResult.SessionExpired -> {
                        if (allowReloginOnExpired) {
                            toast(res.reason)
                            openPlatformWebLogin(platformId)
                        } else {
                            toast("${res.reason}，可稍后重试或重新登录")
                        }
                    }
                    is PlatformSyncResult.Failed -> toast(res.reason)
                }
            } finally {
                _syncingIds.update { it - platformId }
            }
        }
    }

    fun setRemoteCourseArchived(remoteCourseId: String, archived: Boolean) {
        viewModelScope.launch {
            val target = uiState.value.remoteCourses.firstOrNull { it.id == remoteCourseId }
                ?: todoDao.getRemoteCourses().firstOrNull { it.id == remoteCourseId }
                ?: return@launch
            todoDao.setRemoteCourseArchived(remoteCourseId, archived)
            if (archived) {
                todoDao.getAllTasks()
                    .filter { it.remoteCourseId == remoteCourseId && it.source != "manual" }
                    .forEach { graph.liveNotificationManager.cancelDeadlineNotification(it.id) }
                todoDao.deleteTasksByRemoteCourseId(remoteCourseId)
            }
            graph.platformSyncManager.refreshPlatformActiveCounts(listOf(target.source))
            onAgendaDataChanged()
            if (archived) {
                toast("已忽略「${target.remoteName}」", actionLabel = "撤销") {
                    setRemoteCourseArchived(remoteCourseId, false)
                }
            } else {
                toast("已恢复「${target.remoteName}」，下次同步拉取待办")
            }
        }
    }

    fun setHidePastTermCourses(enabled: Boolean) {
        viewModelScope.launch {
            graph.settingsRepo.update { it.copy(hidePastTermCourses = enabled) }
            if (enabled) {
                val activeSemester = uiState.value.activeTable.semesterCode
                val manualBoundIds = scheduleDao.getAllBindings().filter { it.isManual }.map { it.remoteCourseId }.toSet()
                val grouped = todoDao.getRemoteCourses().groupBy { it.source }
                for ((_, list) in grouped) {
                    val refTerm = CourseTermFilter.resolveReferenceTerm(activeSemester, list)
                    for (course in list) {
                        if (CourseTermFilter.classifyCourse(course, refTerm, manualBoundIds) == CourseLifecycle.PAST) {
                            todoDao.getAllTasks()
                                .filter { it.remoteCourseId == course.id && it.source != "manual" }
                                .forEach { graph.liveNotificationManager.cancelDeadlineNotification(it.id) }
                            todoDao.deleteTasksByRemoteCourseId(course.id)
                        }
                    }
                }
            }
            graph.platformSyncManager.refreshPlatformActiveCounts()
            onAgendaDataChanged()
            toast(if (enabled) "已隐藏往期与已结课课程" else "已显示全部学期课程，点同步即可拉取")
        }
    }

    // ================= 课程增删改、单课/整天调课与平台关联 =================
    fun saveCourse(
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
    ) {
        viewModelScope.launch {
            val tableId = uiState.value.activeTable.id
            if (existing != null && singleWeekOnly && targetWeek in existing.weekNumbers) {
                tweakSingleCourse(
                    original = existing,
                    existingTweak = null,
                    fromWeek = targetWeek,
                    targetWeek = targetWeek,
                    targetDayOfWeek = dayOfWeek,
                    targetStartSection = startSection,
                    targetSectionSpan = sectionSpan,
                    targetLocation = location,
                    targetTeacher = teacher
                )
            } else {
                val course = CourseEntity(
                    id = existing?.course?.id ?: "c_${UUID.randomUUID().toString().take(8)}",
                    tableId = tableId,
                    name = name.trim(),
                    teacher = teacher.trim(),
                    location = location.trim(),
                    dayOfWeek = dayOfWeek.coerceIn(1, 7),
                    startSection = startSection.coerceIn(1, 12),
                    sectionSpan = sectionSpan.coerceIn(1, 4),
                    colorKey = colorKey,
                    className = existing?.course?.className.orEmpty(),
                    remark = existing?.course?.remark.orEmpty(),
                    displayPriority = existing?.course?.displayPriority ?: 0
                )
                scheduleDao.saveCourseWithWeeks(course, weeks.ifEmpty { listOf(targetWeek) })
                onAgendaDataChanged()
                toast(if (existing != null) "已更新「${course.name}」" else "已添加「${course.name}」")
            }
        }
    }

    fun tweakSingleCourse(
        original: CourseWithWeeks,
        existingTweak: ScheduleTweakEntity?,
        fromWeek: Int,
        targetWeek: Int,
        targetDayOfWeek: Int,
        targetStartSection: Int,
        targetSectionSpan: Int,
        targetLocation: String,
        targetTeacher: String
    ) {
        viewModelScope.launch {
            val tableId = uiState.value.activeTable.id
            val allCourses = scheduleDao.getCoursesWithWeeks(tableId)
            val plan = ScheduleTweakEngine.planSingleCourseMove(
                original = original,
                existingTweak = existingTweak,
                fromWeek = fromWeek,
                targetWeek = targetWeek,
                targetDayOfWeek = targetDayOfWeek,
                targetStartSection = targetStartSection,
                targetSectionSpan = targetSectionSpan,
                targetLocation = targetLocation,
                targetTeacher = targetTeacher,
                newCourseId = "c_tweak_${UUID.randomUUID().toString().take(8)}",
                newTweakId = "tw_${UUID.randomUUID().toString().take(8)}",
                nowMs = System.currentTimeMillis(),
                allCourses = allCourses
            )
            scheduleDao.applyCourseMutationPlan(plan)
            if (targetDayOfWeek in 6..7 && !uiState.value.settings.showWeekend) {
                graph.settingsRepo.update { it.copy(showWeekend = true) }
            }
            onAgendaDataChanged()
            val savedTweak = plan.upsertTweak
            val jumpWeek = plan.jumpToWeek
            when {
                jumpWeek != null && jumpWeek != uiState.value.selectedWeek -> {
                    toast(plan.summaryMessage, actionLabel = "看第${jumpWeek}周") {
                        selectWeek(jumpWeek)
                    }
                }
                savedTweak != null && existingTweak == null -> {
                    toast(plan.summaryMessage, actionLabel = "还原") {
                        revertTweak(savedTweak)
                    }
                }
                else -> toast(plan.summaryMessage)
            }
        }
    }

    fun cancelSingleCourseWeek(
        original: CourseWithWeeks,
        existingTweak: ScheduleTweakEntity?,
        targetWeek: Int
    ) {
        viewModelScope.launch {
            val plan = ScheduleTweakEngine.planSingleCourseCancel(
                original = original,
                existingTweak = existingTweak,
                targetWeek = targetWeek,
                newTweakId = "tw_${UUID.randomUUID().toString().take(8)}",
                nowMs = System.currentTimeMillis()
            )
            scheduleDao.applyCourseMutationPlan(plan)
            onAgendaDataChanged()
            val savedTweak = plan.upsertTweak
            if (savedTweak != null) {
                toast(plan.summaryMessage, actionLabel = "恢复") {
                    revertTweak(savedTweak)
                }
            } else {
                toast(plan.summaryMessage)
            }
        }
    }

    fun applyDayTweak(
        mode: DayTweakMode,
        fromWeek: Int,
        fromDayOfWeek: Int,
        toWeek: Int,
        toDayOfWeek: Int,
        fromDateLabel: String,
        toDateLabel: String
    ) {
        viewModelScope.launch {
            val tableId = uiState.value.activeTable.id
            val courses = scheduleDao.getCoursesWithWeeks(tableId)
            val plan = ScheduleTweakEngine.planDayTweak(
                mode = mode,
                tableId = tableId,
                courses = courses,
                fromWeek = fromWeek,
                fromDayOfWeek = fromDayOfWeek,
                toWeek = toWeek,
                toDayOfWeek = toDayOfWeek,
                fromDateLabel = fromDateLabel,
                toDateLabel = toDateLabel,
                newCourseIdProvider = { "c_day_${UUID.randomUUID().toString().take(8)}" },
                newTweakId = "tw_day_${UUID.randomUUID().toString().take(8)}",
                nowMs = System.currentTimeMillis()
            )
            if (plan == null) {
                toast("所选日期没有可调动的课程")
                return@launch
            }
            scheduleDao.applyCourseMutationPlan(plan)
            val touchesWeekend = toDayOfWeek in 6..7 ||
                (mode == DayTweakMode.EXCHANGE && fromDayOfWeek in 6..7)
            if (touchesWeekend && !uiState.value.settings.showWeekend) {
                graph.settingsRepo.update { it.copy(showWeekend = true) }
            }
            onAgendaDataChanged()
            val savedTweak = plan.upsertTweak
            if (savedTweak != null) {
                toast(plan.summaryMessage, actionLabel = "还原") {
                    revertTweak(savedTweak)
                }
            } else {
                toast(plan.summaryMessage)
            }
        }
    }

    fun revertTweak(tweak: ScheduleTweakEntity, silent: Boolean = false) {
        viewModelScope.launch {
            val courses = scheduleDao.getCoursesWithWeeks(tweak.tableId)
            val plan = ScheduleTweakEngine.planRevertTweak(tweak, courses)
            scheduleDao.applyCourseMutationPlan(plan)
            onAgendaDataChanged()
            if (!silent) {
                toast(plan.summaryMessage)
            }
        }
    }

    fun revertAllTweaks() {
        viewModelScope.launch {
            val tableId = uiState.value.activeTable.id
            val allTweaks = scheduleDao.getTweaks(tableId).sortedByDescending { it.createdAtMs }
            if (allTweaks.isEmpty()) return@launch
            for (tw in allTweaks) {
                val liveCourses = scheduleDao.getCoursesWithWeeks(tableId)
                val plan = ScheduleTweakEngine.planRevertTweak(tw, liveCourses)
                scheduleDao.applyCourseMutationPlan(plan)
            }
            onAgendaDataChanged()
            toast("已还原全部 ${allTweaks.size} 项调课记录")
        }
    }

    fun prioritizeCourseInStack(targetCourseId: String, stackCourseIds: List<String>) {
        viewModelScope.launch {
            val targetCw = uiState.value.courses.firstOrNull { it.course.id == targetCourseId }
            val siblings = uiState.value.courses
                .map { it.course }
                .filter { it.id in stackCourseIds }
            val nextPriority = ScheduleLayoutEngine.nextTopPriority(siblings, targetCourseId)
            scheduleDao.updateCoursePriority(targetCourseId, nextPriority)
            if (targetCw != null) {
                val fp = CourseBindingPreserver.priorityFingerprint(
                    tableId = targetCw.course.tableId,
                    course = targetCw.course,
                    weeks = targetCw.weekNumbers
                )
                val slotPrefix = CourseBindingPreserver.prioritySlotNamePrefix(
                    tableId = targetCw.course.tableId,
                    course = targetCw.course
                )
                graph.settingsRepo.update { s ->
                    val cleaned = s.coursePriorityOverrides.filterKeys { k ->
                        k == fp || !(k.startsWith(slotPrefix) && CourseBindingPreserver.fingerprintOverlapsWeeks(k, targetCw.weekNumbers))
                    }
                    s.copy(coursePriorityOverrides = cleaned + (fp to nextPriority))
                }
            }
            onAgendaDataChanged()
        }
    }

    fun resetCourseDisplayPriority(courseId: String) {
        viewModelScope.launch {
            val targetCw = uiState.value.courses.firstOrNull { it.course.id == courseId }
            scheduleDao.updateCoursePriority(courseId, 0)
            if (targetCw != null) {
                val fp = CourseBindingPreserver.priorityFingerprint(
                    tableId = targetCw.course.tableId,
                    course = targetCw.course,
                    weeks = targetCw.weekNumbers
                )
                val slotPrefix = CourseBindingPreserver.prioritySlotNamePrefix(
                    tableId = targetCw.course.tableId,
                    course = targetCw.course
                )
                graph.settingsRepo.update { s ->
                    val cleaned = s.coursePriorityOverrides.filterKeys { k ->
                        k != fp && !(k.startsWith(slotPrefix) && CourseBindingPreserver.fingerprintOverlapsWeeks(k, targetCw.weekNumbers))
                    }
                    s.copy(coursePriorityOverrides = cleaned)
                }
            }
            onAgendaDataChanged()
        }
    }

    fun deleteCourse(item: CourseWithWeeks) {
        viewModelScope.launch {
            val linkedTweaks = uiState.value.tweaks.filter { it.tweakedCourseId == item.course.id }
            scheduleDao.deleteCourse(item.course.id)
            linkedTweaks.forEach { scheduleDao.deleteTweak(it.id) }
            onAgendaDataChanged()
            toast("已删除「${item.course.name}」", actionLabel = "撤销") {
                viewModelScope.launch {
                    scheduleDao.saveCourseWithWeeks(item.course, item.weekNumbers)
                    linkedTweaks.forEach { scheduleDao.upsertTweak(it) }
                    onAgendaDataChanged()
                }
            }
        }
    }

    fun bindRemoteCourse(localCourseId: String, remote: RemotePlatformCourseEntity) {
        viewModelScope.launch {
            scheduleDao.deleteBindingByRemoteCourseId(remote.id)
            scheduleDao.upsertBinding(
                CourseBindingEntity(
                    id = "manual_${localCourseId}_${remote.id}",
                    courseId = localCourseId,
                    source = remote.source,
                    remoteCourseId = remote.id,
                    remoteCourseName = remote.remoteName,
                    isManual = true
                )
            )
            toast("已关联「${remote.remoteName}」")
        }
    }

    fun unbindRemoteCourse(binding: CourseBindingEntity) {
        viewModelScope.launch {
            scheduleDao.deleteBinding(binding.id)
            toast("已取消关联「${binding.remoteCourseName}」")
        }
    }

    // ================= 待办操作（三态隔离） =================
    fun toggleTask(task: TaskEntity) {
        viewModelScope.launch {
            val outcome = TaskSemantics.toggle(task)
            if (outcome.changed) {
                todoDao.updateTask(outcome.updatedTask)
                if (TaskSemantics.isHandled(outcome.updatedTask)) {
                    graph.liveNotificationManager.cancelDeadlineNotification(task.id)
                }
                onAgendaDataChanged()
                if (outcome.canUndo) {
                    toast(outcome.message, actionLabel = "撤销") {
                        viewModelScope.launch {
                            todoDao.updateTask(task)
                            onAgendaDataChanged()
                        }
                    }
                } else {
                    toast(outcome.message)
                }
            } else {
                toast(outcome.message)
            }
        }
    }

    fun addManualTask(title: String, course: CourseEntity?, dueBucket: String, dueLabel: String, dueExact: String) {
        viewModelScope.launch {
            val nowMs = System.currentTimeMillis()
            val parsedDueMs = cn.wust.campus.domain.TaskDeadlineFormatter.parseManualDueEpochMs(
                raw = dueExact.ifBlank { dueLabel },
                nowMs = nowMs
            )
            val entity = TaskEntity(
                id = "manual_${UUID.randomUUID().toString().take(8)}",
                source = "manual",
                type = "作业",
                title = title.trim(),
                courseId = course?.id,
                courseName = course?.name ?: "未关联课程",
                dueEpochMs = parsedDueMs,
                dueBucket = dueBucket,
                dueLabel = dueLabel,
                dueExact = dueExact,
                detail = "",
                platformStatus = TaskSemantics.STATUS_MANUAL,
                localDone = false
            )
            todoDao.upsertTask(entity)
            onAgendaDataChanged()
            toast("已添加到待办")
        }
    }

    // ================= 学期、作息、调休、外观与设置 =================
    fun setSemesterStartDate(date: LocalDate?) {
        viewModelScope.launch {
            val table = uiState.value.activeTable
            val aligned = date?.let { ScheduleDateUtils.alignToMonday(it).toString() }
            scheduleDao.upsertTable(table.copy(semesterStartDate = aligned))
            if (aligned != null) {
                val status = ScheduleDateUtils.computeTermStatus(aligned, table.totalWeeks)
                status.currentWeek?.let { _selectedWeek.value = it }
            }
            onAgendaDataChanged()
        }
    }

    fun setCurrentWeek(weekNumber: Int?) {
        if (weekNumber == null) {
            setSemesterStartDate(null)
        } else {
            val inferred = ScheduleDateUtils.inferStartDateFromWeek(weekNumber)
            setSemesterStartDate(inferred)
            _selectedWeek.value = weekNumber
        }
    }

    fun setTotalWeeks(weeks: Int) {
        viewModelScope.launch {
            val table = uiState.value.activeTable
            scheduleDao.upsertTable(table.copy(totalWeeks = weeks.coerceIn(12, 25)))
            onAgendaDataChanged()
        }
    }

    fun setFirstDayOfWeek(firstDay: Int) {
        viewModelScope.launch {
            val table = uiState.value.activeTable
            scheduleDao.upsertTable(table.copy(firstDayOfWeek = firstDay))
            if (firstDay == 7) {
                graph.settingsRepo.update { it.copy(showWeekend = true) }
            }
        }
    }

    fun applyCampusPreset(campusKey: String) {
        viewModelScope.launch {
            val table = uiState.value.activeTable
            scheduleDao.upsertTable(table.copy(campusPreset = campusKey))
            scheduleDao.replacePeriods(WustCampusPresets.periodsFor(campusKey))
            onAgendaDataChanged()
        }
    }

    fun updatePeriodTime(number: Int, startTime: String, endTime: String) {
        viewModelScope.launch {
            scheduleDao.upsertPeriods(listOf(PeriodTimeEntity(number, startTime, endTime)))
            onAgendaDataChanged()
        }
    }

    fun addHolidayRule(date: String, type: String, name: String, sourceDay: Int?) {
        saveHolidayRule(id = null, date = date, type = type, name = name, sourceDay = sourceDay)
    }

    fun saveHolidayRule(id: String?, date: String, type: String, name: String, sourceDay: Int?) {
        val parsed = runCatching { LocalDate.parse(date.trim()) }.getOrNull() ?: return
        saveHolidayRange(
            startDate = parsed,
            endDate = parsed,
            type = type,
            name = name,
            sourceDay = sourceDay,
            replaceIds = listOfNotNull(id)
        )
    }

    fun saveHolidayRange(
        startDate: LocalDate,
        endDate: LocalDate,
        type: String,
        name: String,
        sourceDay: Int?,
        replaceIds: List<String> = emptyList()
    ) {
        viewModelScope.launch {
            val cleanName = name.trim().ifBlank { if (type == "rest") "放假停课" else "调休补课" }
            val batch = if (type == "rest") {
                cn.wust.campus.domain.HolidayRangeGrouper.expandRestRange(startDate, endDate, cleanName)
            } else {
                listOf(
                    HolidayRuleEntity(
                        id = replaceIds.firstOrNull() ?: "h_mk_${startDate}",
                        date = startDate.toString(),
                        type = "makeup",
                        name = cleanName,
                        sourceDayOfWeek = sourceDay
                    )
                )
            }
            scheduleDao.upsertHolidayBatchReplacingDates(batch, replaceIds)
            onAgendaDataChanged()
            if (batch.size > 1) {
                toast("已保存「$cleanName」（共 ${batch.size} 天放假停课）")
            } else {
                toast("已保存「$cleanName」")
            }
        }
    }

    fun deleteHolidayRule(id: String) {
        viewModelScope.launch {
            scheduleDao.deleteHoliday(id)
            onAgendaDataChanged()
        }
    }

    fun deleteHolidayGroup(group: cn.wust.campus.domain.HolidayRuleGroup) {
        viewModelScope.launch {
            val existing = scheduleDao.getHolidays().filter { it.id in group.ruleIds }
            scheduleDao.deleteHolidaysByIds(group.ruleIds)
            onAgendaDataChanged()
            if (existing.isNotEmpty()) {
                toast("已删除「${group.name}」", actionLabel = "撤销") {
                    viewModelScope.launch {
                        scheduleDao.upsertHolidayBatchReplacingDates(existing)
                        onAgendaDataChanged()
                    }
                }
            }
        }
    }

    fun applyParsedHolidayNotice(parsed: cn.wust.campus.domain.ParsedHolidayNoticeResult) {
        viewModelScope.launch {
            val restBatch = parsed.restRanges.flatMap { r ->
                cn.wust.campus.domain.HolidayRangeGrouper.expandRestRange(r.startDate, r.endDate, r.name)
            }
            if (restBatch.isNotEmpty()) {
                scheduleDao.upsertHolidayBatchReplacingDates(restBatch)
            }

            val tableId = uiState.value.activeTable.id
            var appliedMakeupCount = 0
            var touchedWeekend = false
            val baseNow = System.currentTimeMillis()
            for ((idx, m) in parsed.makeups.withIndex()) {
                if (!m.isActionable || m.fromWeek == null || m.fromDayOfWeek == null || m.toWeek == null || m.toDayOfWeek == null) {
                    continue
                }
                val liveCourses = scheduleDao.getCoursesWithWeeks(tableId)
                val plan = ScheduleTweakEngine.planDayTweak(
                    mode = DayTweakMode.MERGE,
                    tableId = tableId,
                    courses = liveCourses,
                    fromWeek = m.fromWeek,
                    fromDayOfWeek = m.fromDayOfWeek,
                    toWeek = m.toWeek,
                    toDayOfWeek = m.toDayOfWeek,
                    fromDateLabel = m.fromLabel,
                    toDateLabel = m.toLabel,
                    newCourseIdProvider = { "c_day_${UUID.randomUUID().toString().take(8)}" },
                    newTweakId = "tw_day_${UUID.randomUUID().toString().take(8)}",
                    nowMs = baseNow + idx
                )
                if (plan != null) {
                    scheduleDao.applyCourseMutationPlan(plan)
                    appliedMakeupCount++
                    if (m.toDayOfWeek in 6..7) {
                        touchedWeekend = true
                    }
                }
            }

            if (touchedWeekend && !uiState.value.settings.showWeekend) {
                graph.settingsRepo.update { it.copy(showWeekend = true) }
            }
            onAgendaDataChanged()

            val parts = buildList {
                if (restBatch.isNotEmpty()) add("${restBatch.size} 天放假停课")
                if (appliedMakeupCount > 0) add("$appliedMakeupCount 组补课安排")
            }
            toast(
                if (parts.isNotEmpty()) "已应用 ${parts.joinToString("、")}"
                else "通知所涉补课日期原无排课，无需调动"
            )
        }
    }

    fun createOrSwitchTable(tableId: String) {
        viewModelScope.launch {
            graph.settingsRepo.update { it.copy(activeTableId = tableId) }
            onAgendaDataChanged()
        }
    }

    fun createNewTable(name: String) {
        viewModelScope.launch {
            val id = "tbl_${UUID.randomUUID().toString().take(8)}"
            scheduleDao.upsertTable(
                CourseTableEntity(
                    id = id,
                    name = name.trim(),
                    semesterStartDate = uiState.value.activeTable.semesterStartDate,
                    totalWeeks = uiState.value.activeTable.totalWeeks,
                    campusPreset = uiState.value.activeTable.campusPreset
                )
            )
            graph.settingsRepo.update { it.copy(activeTableId = id) }
            onAgendaDataChanged()
            toast("已创建并切换至「${name.trim()}」")
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            graph.settingsRepo.update(transform)
            val latest = graph.settingsRepo.getSettings()
            cn.wust.campus.platforms.PlatformSyncWorker.schedule(
                getApplication(),
                latest.syncInterval,
                latest.wifiOnlySync,
                hasEnabledPlatforms = latest.enabledLearningPlatforms.isNotEmpty()
            )
            cn.wust.campus.notify.ReminderScheduler.rescheduleAll(getApplication())
            cn.wust.campus.widget.WidgetRefresher.refreshAll(getApplication())
        }
    }

    fun toggleMaskStudentInfo() {
        updateAppearanceSettings { it.copy(maskStudentInfo = !it.maskStudentInfo) }
    }

    fun setShowStudentInfo(show: Boolean) {
        updateAppearanceSettings { it.copy(showStudentInfo = show) }
    }

    fun setLearningPlatformEnabled(platformId: String, enabled: Boolean) {
        updateSettings { s ->
            val next = if (enabled) s.enabledLearningPlatforms + platformId else s.enabledLearningPlatforms - platformId
            s.copy(enabledLearningPlatforms = PlatformCatalog.sanitizeEnabledLearningPlatforms(next))
        }
    }

    fun updateScheduleStyle(transform: (ScheduleStyleConfig) -> ScheduleStyleConfig) {
        updateAppearanceSettings { it.copy(scheduleStyle = transform(it.scheduleStyle)) }
    }

    fun updateWidgetStyle(transform: (WidgetStyleConfig) -> WidgetStyleConfig) {
        viewModelScope.launch {
            graph.settingsRepo.update { it.copy(widgetStyle = transform(it.widgetStyle)) }
            cn.wust.campus.widget.WidgetRefresher.refreshAll(getApplication())
        }
    }

    private fun hasAnyActiveLiveCard(): Boolean {
        val app = getApplication<Application>()
        return cn.wust.campus.notify.LiveNotificationStateStore.hasActiveRealNotification(app) ||
            cn.wust.campus.notify.LiveNotificationStateStore.getActivePreviewSession(app) != null
    }

    private fun queryCurrentNetworkStatus(): Pair<Boolean, Boolean> {
        return runCatching {
            val cm = getApplication<Application>().getSystemService(android.net.ConnectivityManager::class.java)
                ?: return false to false
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false to false
            val available = caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val unmetered = caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            available to unmetered
        }.getOrElse { false to false }
    }

    fun onAppResumed() {
        val now = System.currentTimeMillis()
        if (now - lastResumeReconcileMs < 8_000L) return
        lastResumeReconcileMs = now
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                cn.wust.campus.notify.ReminderScheduler.rescheduleAll(
                    context = getApplication(),
                    syncActiveLive = true,
                    cancelIfIdle = false
                )
            }
            runCatching {
                maybeAutoRefreshPlatformsOnResume(now)
            }
        }
    }

    private suspend fun maybeAutoRefreshPlatformsOnResume(nowMs: Long) {
        if (nowMs - lastSilentPlatformRefreshAttemptMs < 10L * 60L * 1000L) return
        val settings = graph.settingsRepo.getSettings()
        val platforms = todoDao.getAllPlatforms()
        val (isNetworkAvailable, isUnmetered) = queryCurrentNetworkStatus()
        val alreadySyncingLearning = _syncingIds.value.any { it != SYNC_TARGET_WUST }
        val shouldRefresh = OfflineSyncPolicy.shouldAutoRefreshOnResume(
            syncInterval = settings.syncInterval,
            wifiOnlySync = settings.wifiOnlySync,
            isNetworkAvailable = isNetworkAvailable,
            isUnmeteredNetwork = isUnmetered,
            enabledLearningPlatforms = settings.enabledLearningPlatforms,
            platforms = platforms,
            lastSyncEpochMs = settings.lastPlatformSyncEpochMs,
            nowMs = nowMs,
            isAlreadySyncingLearningPlatform = alreadySyncingLearning
        )
        if (!shouldRefresh) return
        var acquired = false
        _syncingIds.update { current ->
            if (current.any { it != SYNC_TARGET_WUST }) {
                acquired = false
                current
            } else {
                acquired = true
                current + SYNC_TARGET_ALL_PLATFORMS
            }
        }
        if (!acquired) return
        lastSilentPlatformRefreshAttemptMs = nowMs
        try {
            val summary = graph.platformSyncManager.syncAllConnected()
            if (summary.syncedPlatforms.isNotEmpty()) {
                clearSyntheticSampleData()
                graph.platformSyncManager.refreshPlatformActiveCounts()
                onAgendaDataChanged()
            }
        } finally {
            _syncingIds.update { it - SYNC_TARGET_ALL_PLATFORMS }
        }
    }

    fun updateLiveNotify(transform: (LiveNotifyConfig) -> LiveNotifyConfig) {
        val before = uiState.value.settings.liveNotify
        val after = transform(before)
        if (!before.enabled && after.enabled) {
            cn.wust.campus.notify.LiveNotificationStateStore.clearDismissed(getApplication())
        }
        val schedulingChanged = before.enabled != after.enabled ||
            before.leadMinutes != after.leadMinutes ||
            before.inClassProgress != after.inClassProgress ||
            before.urgentTodoAlert != after.urgentTodoAlert ||
            before.refreshMode != after.refreshMode ||
            before.priority != after.priority ||
            before.fallbackOngoing != after.fallbackOngoing ||
            before.wearableCompat != after.wearableCompat
        if (schedulingChanged) {
            updateSettings { it.copy(liveNotify = transform(it.liveNotify)) }
        } else {
            viewModelScope.launch {
                graph.settingsRepo.update { it.copy(liveNotify = transform(it.liveNotify)) }
                if (hasAnyActiveLiveCard()) {
                    cn.wust.campus.notify.ReminderScheduler.rescheduleAll(
                        context = getApplication(),
                        syncActiveLive = true,
                        cancelIfIdle = false,
                        forceRepost = true
                    )
                }
            }
        }
    }

    fun setCustomLiveIslandImage(uri: android.net.Uri) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val savedPath = cn.wust.campus.notify.LiveIslandIconRenderer.saveCustomIslandImage(getApplication(), uri)
            if (savedPath != null) {
                graph.settingsRepo.update {
                    it.copy(
                        liveNotify = it.liveNotify.copy(
                            largeIconMode = cn.wust.campus.data.prefs.LiveIslandLargeIconMode.CUSTOM_IMAGE,
                            customLargeIconPath = savedPath
                        )
                    )
                }
                if (hasAnyActiveLiveCard()) {
                    cn.wust.campus.notify.ReminderScheduler.rescheduleAll(
                        context = getApplication(),
                        syncActiveLive = true,
                        cancelIfIdle = false,
                        forceRepost = true
                    )
                }
                toast("已更新实况卡片图片")
            } else {
                toast("无法读取该图片，请重新选择")
            }
        }
    }

    fun clearCustomLiveIslandImage() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            cn.wust.campus.notify.LiveIslandIconRenderer.clearCustomIslandImage(getApplication())
            graph.settingsRepo.update {
                it.copy(
                    liveNotify = it.liveNotify.copy(
                        customLargeIconPath = null,
                        largeIconMode = cn.wust.campus.data.prefs.LiveIslandLargeIconMode.APP_ICON
                    )
                )
            }
            if (hasAnyActiveLiveCard()) {
                cn.wust.campus.notify.ReminderScheduler.rescheduleAll(
                    context = getApplication(),
                    syncActiveLive = true,
                    cancelIfIdle = false,
                    forceRepost = true
                )
            }
        }
    }

    fun updateCampusCards(cards: List<CampusCardConfig>) {
        updateSettings { it.copy(campusCards = sanitizeCampusCards(cards)) }
    }

    fun resetCampusCards() {
        updateSettings { it.copy(campusCards = defaultCampusCards()) }
    }

    private fun updateAppearanceSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            graph.settingsRepo.update(transform)
        }
    }

    fun setThemeMode(mode: AppThemeMode) = updateAppearanceSettings { it.copy(themeMode = mode) }
    fun setThemePalette(palette: AppThemePalette) = updateAppearanceSettings { it.copy(themePalette = palette) }
    fun setCustomThemeSeed(argb: Long) = updateAppearanceSettings {
        it.copy(
            themePalette = AppThemePalette.CUSTOM,
            customThemeSeedHex = (argb and 0x00FFFFFFL) or 0xFF000000L
        )
    }

    fun setThemeChromaPercent(percent: Int) = updateAppearanceSettings {
        it.copy(
            themeChromaPercent = percent.coerceIn(
                cn.wust.campus.ui.theme.ThemeColorEngine.MIN_CHROMA_PERCENT,
                cn.wust.campus.ui.theme.ThemeColorEngine.MAX_CHROMA_PERCENT
            )
        )
    }

    fun setThemeStyle(style: cn.wust.campus.data.prefs.AppThemeStyle) = updateAppearanceSettings {
        it.copy(themeStyle = style)
    }

    fun setThemeContrast(contrast: cn.wust.campus.data.prefs.AppThemeContrast) = updateAppearanceSettings {
        it.copy(themeContrast = contrast)
    }

    fun setAmoledPureBlack(enabled: Boolean) = updateAppearanceSettings {
        it.copy(amoledPureBlack = enabled)
    }

    fun resetThemeCustomization() = updateAppearanceSettings {
        it.copy(
            themePalette = AppThemePalette.OLIVE,
            customThemeSeedHex = cn.wust.campus.ui.theme.ThemeColorEngine.DEFAULT_SEED_ARGB,
            themeChromaPercent = cn.wust.campus.ui.theme.ThemeColorEngine.MAX_CHROMA_PERCENT,
            themeStyle = cn.wust.campus.data.prefs.AppThemeStyle.TONAL_SPOT,
            themeContrast = cn.wust.campus.data.prefs.AppThemeContrast.DEFAULT,
            amoledPureBlack = false
        )
    }

    fun setStartTab(tab: StartTab) = updateAppearanceSettings { it.copy(startTab = tab) }
    fun setSyncInterval(interval: SyncInterval) = updateSettings { it.copy(syncInterval = interval) }

    fun setAppIcon(preset: AppIconPreset) {
        viewModelScope.launch {
            val changed = uiState.value.settings.appIcon != preset
            // 先持久化偏好，再切换桌面 alias，避免部分系统刷新图标时回收进程导致状态丢失。
            graph.settingsRepo.update { it.copy(appIcon = preset) }
            val ok = AppIconManager.applyLauncherIcon(getApplication(), preset)
            if (changed) {
                if (ok) {
                    toast("桌面图标已换为「${preset.displayName}」")
                } else {
                    toast("图标切换失败，请稍后重试")
                }
            }
        }
    }

    // ================= 备份恢复与 ICS 导出 =================
    fun buildBackupJson(): String {
        val s = uiState.value
        val json = BackupSerializer.exportJson(
            table = s.activeTable,
            periods = s.periods,
            courses = s.courses,
            holidays = s.holidays,
            tasks = s.tasks,
            settings = s.settings,
            scheduleTweaks = s.tweaks
        )
        val hhmm = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        updateSettings { it.copy(lastBackupTime = "$hhmm · ${s.courses.size} 门课") }
        return json
    }

    fun restoreFromBackupJson(rawJson: String) {
        viewModelScope.launch {
            runCatching {
                val payload = BackupSerializer.parseJson(rawJson)
                val previousIcon = uiState.value.settings.appIcon
                val tbl = CourseTableEntity(
                    id = payload.table.id,
                    name = payload.table.name,
                    semesterCode = payload.table.semesterCode,
                    semesterStartDate = payload.table.semesterStartDate,
                    totalWeeks = payload.table.totalWeeks,
                    firstDayOfWeek = payload.table.firstDayOfWeek,
                    campusPreset = payload.table.campusPreset
                )
                scheduleDao.upsertTable(tbl)
                if (payload.periods.isNotEmpty()) {
                    scheduleDao.replacePeriods(payload.periods.map { PeriodTimeEntity(it.number, it.startTime, it.endTime) })
                }
                scheduleDao.replaceTableCourses(tbl.id, BackupSerializer.toCoursePairs(tbl.id, payload.courses))
                payload.scheduleTweaks.forEach { tw ->
                    scheduleDao.upsertTweak(
                        ScheduleTweakEntity(
                            id = tw.id,
                            tableId = tbl.id,
                            kind = tw.kind,
                            title = tw.title,
                            originCourseId = tw.originCourseId,
                            tweakedCourseId = tw.tweakedCourseId,
                            courseName = tw.courseName,
                            fromWeek = tw.fromWeek,
                            fromDayOfWeek = tw.fromDayOfWeek,
                            fromStartSection = tw.fromStartSection,
                            fromSectionSpan = tw.fromSectionSpan,
                            fromLocation = tw.fromLocation,
                            fromTeacher = tw.fromTeacher,
                            toWeek = tw.toWeek,
                            toDayOfWeek = tw.toDayOfWeek,
                            toStartSection = tw.toStartSection,
                            toSectionSpan = tw.toSectionSpan,
                            toLocation = tw.toLocation,
                            toTeacher = tw.toTeacher,
                            mode = tw.mode,
                            snapshotJson = tw.snapshotJson,
                            createdAtMs = tw.createdAtMs
                        )
                    )
                }
                scheduleDao.clearHolidays()
                payload.holidays.forEach {
                    scheduleDao.upsertHoliday(HolidayRuleEntity(it.id, it.date, it.type, it.name, it.sourceDayOfWeek))
                }
                todoDao.deleteTasksBySource("manual")
                todoDao.upsertTasks(payload.manualTasks.map {
                    TaskEntity(
                        id = it.id,
                        source = "manual",
                        type = it.type,
                        title = it.title,
                        courseId = it.courseId,
                        courseName = it.courseName,
                        dueEpochMs = it.dueEpochMs ?: cn.wust.campus.domain.TaskDeadlineFormatter.parseManualDueEpochMs(
                            it.dueExact.ifBlank { it.dueLabel }
                        ),
                        dueBucket = it.dueBucket,
                        dueLabel = it.dueLabel,
                        dueExact = it.dueExact,
                        detail = it.detail,
                        platformStatus = TaskSemantics.STATUS_MANUAL,
                        localDone = it.localDone
                    )
                })
                graph.settingsRepo.update {
                    it.copy(
                        activeTableId = tbl.id,
                        scheduleStyle = payload.scheduleStyle,
                        widgetStyle = payload.widgetStyle,
                        campusCards = sanitizeCampusCards(payload.campusCards),
                        showWeekend = payload.showWeekend,
                        showNonCurrentWeek = payload.showNonCurrentWeek,
                        appIcon = payload.appIcon,
                        startTab = payload.startTab,
                        themeMode = payload.themeMode,
                        themePalette = payload.themePalette,
                        customThemeSeedHex = payload.customThemeSeedHex,
                        themeChromaPercent = payload.themeChromaPercent.coerceIn(
                            cn.wust.campus.ui.theme.ThemeColorEngine.MIN_CHROMA_PERCENT,
                            cn.wust.campus.ui.theme.ThemeColorEngine.MAX_CHROMA_PERCENT
                        ),
                        themeStyle = payload.themeStyle,
                        themeContrast = payload.themeContrast,
                        amoledPureBlack = payload.amoledPureBlack,
                        showStudentInfo = payload.showStudentInfo,
                        maskStudentInfo = payload.maskStudentInfo,
                        enabledLearningPlatforms = PlatformCatalog.sanitizeEnabledLearningPlatforms(
                            payload.enabledLearningPlatforms
                        ),
                        liveNotify = payload.liveNotify.copy(
                            customLargeIconPath = it.liveNotify.customLargeIconPath
                        )
                    )
                }
                if (payload.appIcon != previousIcon) {
                    AppIconManager.applyLauncherIcon(getApplication(), payload.appIcon)
                }
                val latest = graph.settingsRepo.getSettings()
                cn.wust.campus.platforms.PlatformSyncWorker.schedule(
                    getApplication(),
                    latest.syncInterval,
                    latest.wifiOnlySync,
                    hasEnabledPlatforms = latest.enabledLearningPlatforms.isNotEmpty()
                )
                onAgendaDataChanged()
                toast("已恢复课表与设置")
            }.onFailure {
                toast("备份文件无法读取，请重新选择 .json 文件")
            }
        }
    }

    fun buildIcsText(): String {
        val s = uiState.value
        return IcsExporter.buildIcs(s.activeTable, s.periods, s.courses, s.holidays)
    }

    // ================= 实况通知触发 =================
    fun triggerTestLiveNotification(forceFallback: Boolean = false) {
        val app = getApplication<Application>()
        val s = uiState.value
        val nowMs = System.currentTimeMillis()
        val firstCourse = s.courses.firstOrNull()?.course
        val urgentTask = s.tasks.firstOrNull {
            !TaskSemantics.isHandled(it) && cn.wust.campus.domain.TaskDeadlineFormatter.isUrgent(it, nowMs = nowMs)
        }
        val classLocation = firstCourse?.location?.ifBlank { "教一 1205" } ?: "教一 1205"
        val previewSession = cn.wust.campus.domain.LiveWindowEngine.createPreviewSession(
            nowMs = nowMs,
            zoneId = java.time.ZoneId.systemDefault(),
            title = firstCourse?.name ?: "操作系统",
            location = classLocation,
            leadMinutes = 25,
            durationMinutes = 45,
            includeInClass = s.settings.liveNotify.inClassProgress,
            forceFallback = forceFallback
        )
        cn.wust.campus.notify.LiveNotificationStateStore.clearDismissed(app)
        val classEvent = cn.wust.campus.domain.LiveWindowEngine.buildPreviewPayload(nowMs, previewSession)
        val todoEvent = urgentTask?.let { t ->
            cn.wust.campus.domain.ReminderPlanner.buildUrgentTaskLivePayload(nowMs, t)
        }

        val (primary, alt) = graph.liveNotificationManager.selectPrimaryAndAlt(
            classEvent = classEvent,
            urgentTodoEvent = todoEvent,
            priority = s.settings.liveNotify.priority
        )
        if (primary != null) {
            if (primary.id == cn.wust.campus.notify.LiveNotificationManager.PREVIEW_CLASS_ID && alt == null) {
                cn.wust.campus.notify.LiveNotificationStateStore.savePreviewSession(app, previewSession)
            }
            val res = graph.liveNotificationManager.showLiveNotification(
                config = s.settings.liveNotify,
                primary = primary,
                alternate = alt,
                forceFallback = forceFallback,
                appIcon = s.settings.appIcon,
                themePrimaryArgb = cn.wust.campus.notify.LiveIslandIconRenderer.resolveThemePrimaryArgb(s.settings),
                forceRepost = true
            )
            if (res.posted) {
                if (primary.id == cn.wust.campus.notify.LiveNotificationManager.PREVIEW_CLASS_ID && alt == null) {
                    cn.wust.campus.notify.LiveNotificationStateStore.savePreviewSession(app, previewSession)
                }
                cn.wust.campus.notify.LiveWindowForegroundService.syncActiveWindow(
                    context = app,
                    refreshMode = s.settings.liveNotify.refreshMode,
                    nextBoundaryMs = primary.targetTimeMillis ?: previewSession.windowEndMs
                )
                viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    cn.wust.campus.notify.ReminderScheduler.rescheduleAll(
                        context = app,
                        syncActiveLive = false,
                        cancelIfIdle = false
                    )
                }
            }
            toast(
                when {
                    !res.posted -> "请先开启通知权限"
                    forceFallback -> "已发送通知栏提醒"
                    res.usedAndroid16LiveUpdate && !res.promotedPermissionGranted ->
                        "已发送通知，请开启「实时通知权限」以显示顶部胶囊"
                    res.usedAndroid16LiveUpdate && res.hasPromotableCharacteristics == false ->
                        "已发送通知，当前系统未将其提升为胶囊"
                    else -> "已发送实况通知，亮屏下按分钟自动刷新"
                }
            )
        }
    }

    // ================= 预览示例数据 =================
    fun loadSyntheticSampleData() {
        viewModelScope.launch {
            if (_studentProfile.value == null) {
                _studentProfile.value = StudentIdentityPrivacy.syntheticSampleProfile()
            }
            val table = uiState.value.activeTable
            if (table.remark.isBlank()) {
                scheduleDao.upsertTable(table.copy(remark = SampleDataSeeder.syntheticRemark()))
            }
            scheduleDao.replaceTableCourses(table.id, SampleDataSeeder.syntheticCourses(table.id))
            SampleDataSeeder.syntheticHolidays().forEach { scheduleDao.upsertHoliday(it) }
            todoDao.upsertRemoteCourses(SampleDataSeeder.syntheticRemoteCourses())
            SampleDataSeeder.syntheticBindings().forEach { scheduleDao.upsertBinding(it) }
            todoDao.upsertTasks(SampleDataSeeder.syntheticTasks())
            academicDao.replaceGrades(SampleDataSeeder.syntheticGrades())
            academicDao.replaceExams(SampleDataSeeder.syntheticExams())
            academicDao.replaceLabCourses(SampleDataSeeder.syntheticLabs())
            onAgendaDataChanged()
            toast("已载入示例课表与待办")
        }
    }

    fun simulateExpiredYuketang() {
        viewModelScope.launch {
            val ykt = todoDao.getPlatform("yuketang") ?: return@launch
            val nextStatus = if (ykt.status == "expired") "connected" else "expired"
            todoDao.upsertPlatform(ykt.copy(status = nextStatus, lastSyncText = if (nextStatus == "connected") "刚刚" else "昨天 21:10"))
            toast(if (nextStatus == "expired") "已模拟雨课堂登录过期" else "已恢复雨课堂状态")
        }
    }

    fun testWustHtmlParser(html: String): String {
        if (html.isBlank()) return "请先粘贴 xskb_list.do HTML 内容"
        val parsed = WustPortalParser.parseSchedule(html)
        return buildString {
            appendLine("学期：${parsed.selectedTerm.ifBlank { "未知" }}")
            appendLine("解析课程数：${parsed.courses.size}")
            appendLine("备注课程数：${parsed.remarkCourses.size}")
            parsed.courses.take(12).forEach { c ->
                appendLine("- ${c.name} | 周${c.dayOfWeek} ${c.startSection}-${c.endSection}节 | ${ScheduleDateUtils.formatWeeksSummary(c.weeks)} | ${c.location}")
            }
        }
    }

    fun checkLivePermissions() = graph.liveNotificationManager.checkPermissions()

    fun buildPromotedSettingsIntent() = graph.liveNotificationManager.buildPromotedSettingsIntent()

    fun cancelLiveNotifications() {
        cn.wust.campus.notify.LiveNotificationStateStore.clearPreferred(getApplication())
        graph.liveNotificationManager.cancelAll()
        cn.wust.campus.notify.ReminderScheduler.cancelLiveRefresh(getApplication())
    }

    fun clearSyncCache() {
        viewModelScope.launch {
            getApplication<Application>().cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            toast("已清理本地缓存")
        }
    }

    // ================= 检查更新与用户体验改进计划 =================
    fun setAutoCheckUpdate(enabled: Boolean) {
        updateAppearanceSettings { it.copy(autoCheckUpdate = enabled) }
    }

    fun setUserExperienceProgram(enabled: Boolean) {
        viewModelScope.launch {
            graph.settingsRepo.update { it.copy(userExperienceProgram = enabled) }
            if (!enabled) {
                graph.settingsRepo.resetLocalTelemetrySeed()
            }
        }
    }

    fun maybeAutoCheckUpdate() {
        if (autoUpdateCheckedInProcess) return
        autoUpdateCheckedInProcess = true
        viewModelScope.launch {
            val settings = graph.settingsRepo.getSettings()
            val config = AppUpdateConfig.current
            val now = System.currentTimeMillis()
            if (!AppUpdateEngine.shouldAutoCheck(settings.autoCheckUpdate, config, settings.lastUpdateCheckEpochMs, now)) {
                return@launch
            }
            val seed = if (settings.userExperienceProgram) {
                graph.settingsRepo.getOrCreateLocalTelemetrySeed()
            } else {
                null
            }
            val outcome = graph.appUpdateClient.checkForUpdate(
                config = config,
                currentVersionCode = BuildConfig.VERSION_CODE,
                currentVersionName = BuildConfig.VERSION_NAME,
                channel = if (BuildConfig.DEBUG) "debug" else "release",
                apiLevel = Build.VERSION.SDK_INT,
                telemetryEnabled = settings.userExperienceProgram,
                localSeed = seed,
                ignoredVersionCode = settings.ignoredUpdateVersionCode
            )
            when (outcome) {
                is AppUpdateCheckOutcome.UpdateAvailable -> {
                    graph.settingsRepo.update { it.copy(lastUpdateCheckEpochMs = outcome.checkedAtEpochMs) }
                    _updateState.value = _updateState.value.copy(
                        availableUpdate = if (!outcome.isIgnored) outcome.release else null
                    )
                }
                is AppUpdateCheckOutcome.UpToDate -> {
                    graph.settingsRepo.update { it.copy(lastUpdateCheckEpochMs = outcome.checkedAtEpochMs) }
                    _updateState.value = _updateState.value.copy(availableUpdate = null)
                }
                is AppUpdateCheckOutcome.NotConfigured,
                is AppUpdateCheckOutcome.Failed -> Unit
            }
        }
    }

    fun checkForUpdateManually() {
        if (_updateState.value.isChecking) return
        viewModelScope.launch {
            _updateState.value = _updateState.value.copy(isChecking = true)
            try {
                val settings = graph.settingsRepo.getSettings()
                val config = AppUpdateConfig.current
                val seed = if (settings.userExperienceProgram) {
                    graph.settingsRepo.getOrCreateLocalTelemetrySeed()
                } else {
                    null
                }
                val outcome = graph.appUpdateClient.checkForUpdate(
                    config = config,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    channel = if (BuildConfig.DEBUG) "debug" else "release",
                    apiLevel = Build.VERSION.SDK_INT,
                    telemetryEnabled = settings.userExperienceProgram,
                    localSeed = seed,
                    ignoredVersionCode = settings.ignoredUpdateVersionCode
                )
                when (outcome) {
                    is AppUpdateCheckOutcome.NotConfigured -> {
                        _updateState.value = _updateState.value.copy(
                            dialogState = AppUpdateDialogState.NotConfigured(outcome.releasesPageUrl)
                        )
                    }
                    is AppUpdateCheckOutcome.UpdateAvailable -> {
                        graph.settingsRepo.update { it.copy(lastUpdateCheckEpochMs = outcome.checkedAtEpochMs) }
                        _updateState.value = _updateState.value.copy(
                            availableUpdate = outcome.release,
                            dialogState = AppUpdateDialogState.UpdateAvailable(outcome.release)
                        )
                    }
                    is AppUpdateCheckOutcome.UpToDate -> {
                        graph.settingsRepo.update { it.copy(lastUpdateCheckEpochMs = outcome.checkedAtEpochMs) }
                        _updateState.value = _updateState.value.copy(availableUpdate = null)
                        toast("已是最新版本（v${outcome.currentVersionName}）")
                    }
                    is AppUpdateCheckOutcome.Failed -> {
                        toast(outcome.reason)
                    }
                }
            } finally {
                _updateState.value = _updateState.value.copy(isChecking = false)
            }
        }
    }

    fun dismissUpdateDialog() {
        _updateState.value = _updateState.value.copy(dialogState = null)
    }

    fun ignoreUpdateVersion(versionCode: Int) {
        updateAppearanceSettings {
            it.copy(ignoredUpdateVersionCode = maxOf(it.ignoredUpdateVersionCode, versionCode))
        }
        _updateState.value = _updateState.value.copy(
            availableUpdate = null,
            dialogState = null
        )
        toast("已暂不提醒此版本")
    }

    // ================= 首次使用欢迎页与聚光灯指引 =================
    fun reconcileExistingUserOnboarding() {
        if (onboardingReconciledInProcess) return
        val snap = uiState.value
        if (!snap.isStateLoaded) return
        onboardingReconciledInProcess = true

        val hasLinkedPlatform = snap.platforms.any { it.status == "connected" || it.status == "expired" }
        if (
            OnboardingPolicy.shouldAutoCompleteForExistingUser(
                welcomeOnboardingVersion = snap.settings.welcomeOnboardingVersion,
                hasLocalCourses = snap.courses.isNotEmpty(),
                hasLocalGrades = snap.grades.isNotEmpty(),
                hasLinkedPlatform = hasLinkedPlatform
            )
        ) {
            updateAppearanceSettings {
                it.copy(
                    welcomeOnboardingVersion = maxOf(it.welcomeOnboardingVersion, OnboardingPolicy.CURRENT_ONBOARDING_VERSION),
                    spotlightTourVersion = maxOf(it.spotlightTourVersion, OnboardingPolicy.CURRENT_ONBOARDING_VERSION)
                )
            }
        }
    }

    fun startOnboardingReplay() {
        _onboardingState.value = OnboardingUiBundle(
            isReplayingWelcome = true,
            activeSpotlightStep = null
        )
    }

    fun dismissOnboardingReplayOnly() {
        updateAppearanceSettings {
            it.copy(welcomeOnboardingVersion = maxOf(it.welcomeOnboardingVersion, OnboardingPolicy.CURRENT_ONBOARDING_VERSION))
        }
        _onboardingState.value = OnboardingUiBundle(
            isReplayingWelcome = false,
            activeSpotlightStep = null
        )
    }

    fun completeWelcomeAndStartTour(loadSampleFirst: Boolean = false) {
        updateAppearanceSettings {
            it.copy(welcomeOnboardingVersion = maxOf(it.welcomeOnboardingVersion, OnboardingPolicy.CURRENT_ONBOARDING_VERSION))
        }
        if (loadSampleFirst) {
            loadSyntheticSampleData()
        }
        _onboardingState.value = OnboardingUiBundle(
            isReplayingWelcome = false,
            activeSpotlightStep = SpotlightTourStep.TODAY_OVERVIEW
        )
    }

    fun completeWelcomeAndImportWust() {
        updateAppearanceSettings {
            it.copy(
                welcomeOnboardingVersion = maxOf(it.welcomeOnboardingVersion, OnboardingPolicy.CURRENT_ONBOARDING_VERSION),
                spotlightTourVersion = maxOf(it.spotlightTourVersion, OnboardingPolicy.CURRENT_ONBOARDING_VERSION)
            )
        }
        _onboardingState.value = OnboardingUiBundle(
            isReplayingWelcome = false,
            activeSpotlightStep = null
        )
        openWustWebLogin()
    }

    fun advanceSpotlightTour() {
        val current = _onboardingState.value.activeSpotlightStep ?: return
        val next = OnboardingPolicy.nextSpotlightStep(current)
        if (next == null) {
            updateAppearanceSettings {
                it.copy(spotlightTourVersion = maxOf(it.spotlightTourVersion, OnboardingPolicy.CURRENT_ONBOARDING_VERSION))
            }
            _onboardingState.value = _onboardingState.value.copy(activeSpotlightStep = null)
        } else {
            _onboardingState.value = _onboardingState.value.copy(activeSpotlightStep = next)
        }
    }

    fun skipSpotlightTour() {
        updateAppearanceSettings {
            it.copy(spotlightTourVersion = maxOf(it.spotlightTourVersion, OnboardingPolicy.CURRENT_ONBOARDING_VERSION))
        }
        _onboardingState.value = _onboardingState.value.copy(activeSpotlightStep = null)
    }

    fun showMessage(message: String) {
        toast(message)
    }
}
