package cn.wust.campus.platforms

import cn.wust.campus.data.db.AppDatabase
import cn.wust.campus.data.prefs.CredentialVault
import cn.wust.campus.data.prefs.SettingsRepository
import cn.wust.campus.devtools.DevLogLevel
import cn.wust.campus.devtools.DevTools
import cn.wust.campus.domain.CourseLifecycle
import cn.wust.campus.domain.CourseMatcher
import cn.wust.campus.domain.CourseTermFilter
import cn.wust.campus.domain.TaskSemantics
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PlatformSyncSummary(
    val syncedPlatforms: List<String>,
    val expiredPlatforms: List<String>,
    val failedPlatforms: List<String>
)

/**
 * 多学业平台并发只读同步编排器：
 * - 多平台通过 coroutineScope + async 并发拉取，大幅缩短总耗时；
 * - 单平台过期或失败仅局部标红，不影响其他平台和本地课表；
 * - 跨学期治理：自动按本学期与已结课/用户忽略状态筛选课程与待办；
 * - 保留用户本地已标完成（localDone）、单课忽略（isArchived）与手动课程关联（isManual = true）。
 */
class PlatformSyncManager(
    private val db: AppDatabase,
    private val vault: CredentialVault,
    private val settingsRepo: SettingsRepository,
    val adapters: Map<String, LearningPlatformAdapter>
) {
    suspend fun syncAllConnected(): PlatformSyncSummary {
        val startedMs = System.currentTimeMillis()
        val enabledIds = settingsRepo.getSettings().enabledLearningPlatforms
        if (enabledIds.isEmpty()) {
            return PlatformSyncSummary(emptyList(), emptyList(), emptyList())
        }
        val dao = db.todoAndPlatformDao()
        val corruptedExpired = mutableListOf<String>()
        val targets = adapters.filterKeys { it in enabledIds }.mapNotNull { (id, adapter) ->
            when (val read = vault.readCookieResult(id)) {
                is cn.wust.campus.data.prefs.VaultReadResult.Valid -> adapter to read.cookie
                is cn.wust.campus.data.prefs.VaultReadResult.Corrupted,
                is cn.wust.campus.data.prefs.VaultReadResult.Missing -> {
                    val account = dao.getPlatform(id)
                    val reconciled = account?.let {
                        cn.wust.campus.data.prefs.VaultSessionReconciler.reconcileAccount(it, read)
                    }
                    if (reconciled != null) {
                        dao.upsertPlatform(reconciled)
                        corruptedExpired.add(adapter.displayName)
                    }
                    null
                }
            }
        }

        val outcomes = coroutineScope {
            targets.map { (adapter, cookie) ->
                async { adapter.displayName to syncSingle(adapter, cookie) }
            }.awaitAll()
        }

        val synced = mutableListOf<String>()
        val expired = mutableListOf<String>().apply { addAll(corruptedExpired) }
        val failed = mutableListOf<String>()
        for ((name, outcome) in outcomes) {
            when (outcome) {
                is SingleOutcome.Ok -> synced.add(name)
                is SingleOutcome.Expired -> expired.add(name)
                is SingleOutcome.Error -> failed.add(name)
            }
        }

        val elapsedMs = System.currentTimeMillis() - startedMs
        DevTools.log(
            DevLogLevel.INFO,
            "PlatformSync",
            "Concurrent sync finished in ${elapsedMs}ms: synced=${synced.size}, expired=${expired.size}, failed=${failed.size}"
        )

        if (synced.isNotEmpty()) {
            recordSuccessfulPlatformSync()
        }
        return PlatformSyncSummary(synced, expired, failed)
    }

    suspend fun syncPlatformById(platformId: String): PlatformSyncResult {
        val adapter = adapters[platformId]
            ?: return PlatformSyncResult.Failed("不支持的平台：$platformId")
        val cookie = when (val read = vault.readCookieResult(platformId)) {
            is cn.wust.campus.data.prefs.VaultReadResult.Valid -> read.cookie
            is cn.wust.campus.data.prefs.VaultReadResult.Corrupted -> {
                val dao = db.todoAndPlatformDao()
                dao.getPlatform(platformId)?.let { account ->
                    cn.wust.campus.data.prefs.VaultSessionReconciler.reconcileAccount(account, read)
                        ?.let { dao.upsertPlatform(it) }
                }
                return PlatformSyncResult.SessionExpired("${adapter.displayName}本地凭证已失效，请重新登录")
            }
            is cn.wust.campus.data.prefs.VaultReadResult.Missing -> {
                val dao = db.todoAndPlatformDao()
                dao.getPlatform(platformId)?.let { account ->
                    cn.wust.campus.data.prefs.VaultSessionReconciler.reconcileAccount(account, read)
                        ?.let { dao.upsertPlatform(it) }
                }
                return PlatformSyncResult.SessionExpired("尚未登录${adapter.displayName}")
            }
        }
        return when (val out = syncSingle(adapter, cookie)) {
            is SingleOutcome.Ok -> {
                recordSuccessfulPlatformSync()
                out.result
            }
            is SingleOutcome.Expired -> PlatformSyncResult.SessionExpired(out.reason)
            is SingleOutcome.Error -> PlatformSyncResult.Failed(out.reason)
        }
    }

    private suspend fun recordSuccessfulPlatformSync() {
        val nowMs = System.currentTimeMillis()
        val hhmm = SimpleDateFormat("HH:mm", Locale.US).format(Date(nowMs))
        settingsRepo.update {
            it.copy(
                lastSyncText = "$hhmm 已同步",
                lastPlatformSyncEpochMs = nowMs
            )
        }
    }

    /**
     * 当用户忽略/恢复单门课程或切换「隐藏往期与已结课」开关时，立即重新计算对应平台的活跃课程数量。
     */
    suspend fun refreshPlatformActiveCounts(platformIds: Collection<String> = adapters.keys) {
        val dao = db.todoAndPlatformDao()
        val scheduleDao = db.scheduleDao()
        val settings = settingsRepo.getSettings()
        val activeTable = scheduleDao.getTable(settings.activeTableId)
        val activeSemester = activeTable?.semesterCode.orEmpty()
        val manualBoundIds = scheduleDao.getAllBindings().filter { it.isManual }.map { it.remoteCourseId }.toSet()

        for (pid in platformIds) {
            val account = dao.getPlatform(pid) ?: continue
            val courses = dao.getRemoteCoursesBySource(pid)
            val refTerm = CourseTermFilter.resolveReferenceTerm(activeSemester, courses)
            val activeCount = courses.count { c ->
                when (CourseTermFilter.classifyCourse(c, refTerm, manualBoundIds)) {
                    CourseLifecycle.ACTIVE -> true
                    CourseLifecycle.PAST -> !settings.hidePastTermCourses
                    CourseLifecycle.IGNORED -> false
                }
            }
            if (account.coursesCount != activeCount) {
                dao.upsertPlatform(account.copy(coursesCount = activeCount))
            }
        }
    }

    private sealed interface SingleOutcome {
        data class Ok(val result: PlatformSyncResult.Success) : SingleOutcome
        data class Expired(val reason: String) : SingleOutcome
        data class Error(val reason: String) : SingleOutcome
    }

    private suspend fun syncSingle(adapter: LearningPlatformAdapter, cookie: String): SingleOutcome {
        val dao = db.todoAndPlatformDao()
        val scheduleDao = db.scheduleDao()
        val account = dao.getPlatform(adapter.platformId)

        val settings = settingsRepo.getSettings()
        val activeTable = scheduleDao.getTable(settings.activeTableId)
        val activeSemester = activeTable?.semesterCode.orEmpty()
        val existingCourses = dao.getRemoteCoursesBySource(adapter.platformId)
        val archivedIds = existingCourses.filter { it.isArchived }.map { it.id }.toSet()
        val existingBindingsSnapshot = scheduleDao.getAllBindings()
        val manuallyBoundIds = existingBindingsSnapshot.filter { it.isManual }.map { it.remoteCourseId }.toSet()

        val syncContext = PlatformSyncContext(
            activeSemesterCode = activeSemester,
            hidePastTermCourses = settings.hidePastTermCourses,
            ignoredCourseIds = archivedIds,
            manuallyBoundCourseIds = manuallyBoundIds
        )

        return when (val res = adapter.syncReadOnly(cookie, syncContext)) {
            is PlatformSyncResult.Success -> {
                // 保留用户此前设置的单课忽略标记（isArchived）
                val preservedRemoteCourses = res.remoteCourses.map { incoming ->
                    if (incoming.id in archivedIds) incoming.copy(isArchived = true) else incoming
                }
                dao.deleteRemoteCoursesBySource(adapter.platformId)
                if (preservedRemoteCourses.isNotEmpty()) {
                    dao.upsertRemoteCourses(preservedRemoteCourses)
                }

                val referenceTerm = CourseTermFilter.resolveReferenceTerm(activeSemester, preservedRemoteCourses)
                val visibleCourseIds = preservedRemoteCourses.filter { c ->
                    CourseTermFilter.shouldFetchTasksForCourse(c, referenceTerm, syncContext)
                }.map { it.id }.toSet()

                // 仅对活跃可见课程执行自动匹配，并清理该平台下指向往期/已忽略课程的旧自动关联（绝不触碰 isManual = true 手动关联）
                val localCourses = scheduleDao.getCoursesWithWeeks(settings.activeTableId).map { it.course }
                val existingPlatformAutoBindings = scheduleDao.getAllBindings()
                    .filter { it.source == adapter.platformId && !it.isManual && it.remoteCourseId !in visibleCourseIds }
                for (stale in existingPlatformAutoBindings) {
                    scheduleDao.deleteBinding(stale.id)
                }
                val latestBindings = scheduleDao.getAllBindings()
                val activeRemoteCourses = preservedRemoteCourses.filter { it.id in visibleCourseIds }
                val newBindings = CourseMatcher.matchUnboundRemoteCourses(
                    localCourses = localCourses,
                    remoteCourses = activeRemoteCourses,
                    existingBindings = latestBindings
                )
                for (b in newBindings) {
                    scheduleDao.upsertBinding(b)
                }

                val bindingByRemote = (latestBindings + newBindings).associateBy { it.remoteCourseId }
                val localCourseById = localCourses.associateBy { it.id }

                // 过滤掉已忽略及（开启隐藏时）往期课程产生的任务
                val remoteById = preservedRemoteCourses.associateBy { it.id }
                val filteredTasks = res.tasks.filter { incoming ->
                    val rId = incoming.remoteCourseId ?: return@filter true
                    val remote = remoteById[rId] ?: return@filter (rId !in archivedIds)
                    CourseTermFilter.shouldFetchTasksForCourse(remote, referenceTerm, syncContext)
                }

                val existingMap = dao.getAllTasks().associateBy { it.id }
                val mergedTasks = filteredTasks.map { incoming ->
                    val bound = incoming.remoteCourseId?.let { bindingByRemote[it] }
                    val localCourse = bound?.courseId?.let { localCourseById[it] }
                    val enriched = incoming.copy(
                        courseId = localCourse?.id ?: incoming.courseId,
                        courseName = localCourse?.name ?: incoming.courseName
                    )
                    TaskSemantics.mergeSyncedTask(existingMap[enriched.id], enriched)
                }
                dao.deleteTasksBySource(adapter.platformId)
                if (mergedTasks.isNotEmpty()) {
                    dao.upsertTasks(mergedTasks)
                }

                if (account != null) {
                    dao.upsertPlatform(
                        account.copy(
                            status = "connected",
                            lastSyncText = "刚刚",
                            coursesCount = visibleCourseIds.size
                        )
                    )
                }
                SingleOutcome.Ok(PlatformSyncResult.Success(preservedRemoteCourses, mergedTasks))
            }

            is PlatformSyncResult.SessionExpired -> {
                if (account != null) {
                    dao.upsertPlatform(account.copy(status = "expired"))
                }
                DevTools.log(DevLogLevel.WARN, "PlatformSync", "${adapter.platformId} expired: ${res.reason}")
                SingleOutcome.Expired(res.reason)
            }

            is PlatformSyncResult.Failed -> {
                DevTools.log(DevLogLevel.WARN, "PlatformSync", "${adapter.platformId} failed: ${res.reason}")
                SingleOutcome.Error(res.reason)
            }
        }
    }
}
