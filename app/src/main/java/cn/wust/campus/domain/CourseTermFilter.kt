package cn.wust.campus.domain

import cn.wust.campus.data.db.CourseBindingEntity
import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseWeekEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.RemotePlatformCourseEntity
import cn.wust.campus.data.db.ScheduleTweakEntity
import cn.wust.campus.platforms.PlatformSyncContext
import java.security.MessageDigest
import java.util.Locale

enum class CourseLifecycle {
    ACTIVE,
    PAST,
    IGNORED
}

/**
 * 跨学期课程生命周期与筛选引擎（纯 Kotlin，零 Android 依赖）：
 * - 统一各平台学期号格式为标准 YYYY-YYYY-N（如 2026-2027-1）；
 * - 区分「本学期活跃」「往期/已结课」「用户已忽略」三态；
 * - 配合主课表当前学期，避免历史旧作业污染「今日」并减少无效网络请求。
 */
object CourseTermFilter {
    private val STANDARD_TERM_REGEX = Regex("""(20\d{2})\s*[-–—]\s*(20\d{2})\s*[-–—]\s*([12])""")
    private val CN_TERM_REGEX = Regex("""(20\d{2})\s*[-–—]\s*(20\d{2})\s*学年?\s*第?\s*([一二12])\s*学期""")
    private val SEASON_TERM_REGEX = Regex("""(20\d{2})\s*年?\s*([春秋])""")

    /**
     * 将雨课堂数字学期码（如 202601、202502）转为标准学期码（2026-2027-1、2025-2026-2）。
     */
    fun yuketangTermToCode(termInt: Int): String {
        if (termInt < 200001) return ""
        val year = termInt / 100
        val sem = termInt % 100
        return when (sem) {
            1 -> "$year-${year + 1}-1"
            2 -> "$year-${year + 1}-2"
            else -> ""
        }
    }

    /**
     * 从课程标题、班级名或学期字段中提取标准学期码 YYYY-YYYY-N；无法识别时返回空串。
     */
    fun extractTermCodeFromText(raw: String): String {
        if (raw.isBlank()) return ""
        STANDARD_TERM_REGEX.find(raw)?.let { m ->
            return "${m.groupValues[1]}-${m.groupValues[2]}-${m.groupValues[3]}"
        }
        CN_TERM_REGEX.find(raw)?.let { m ->
            val sem = if (m.groupValues[3] == "二" || m.groupValues[3] == "2") "2" else "1"
            return "${m.groupValues[1]}-${m.groupValues[2]}-$sem"
        }
        SEASON_TERM_REGEX.find(raw)?.let { m ->
            val year = m.groupValues[1].toIntOrNull() ?: return ""
            return when (m.groupValues[2]) {
                "秋" -> "$year-${year + 1}-1"
                "春" -> "${year - 1}-$year-2"
                else -> ""
            }
        }
        return ""
    }

    /**
     * 根据开课/创建年月推断标准学期码（8月~次年1月为第一学期 YYYY-(YYYY+1)-1，2~7月为第二学期 (YYYY-1)-YYYY-2）。
     */
    fun inferTermCodeFromDate(year: Int, month: Int): String {
        if (year !in 2000..2100 || month !in 1..12) return ""
        return when {
            month >= 8 -> "$year-${year + 1}-1"
            month == 1 -> "${year - 1}-$year-1"
            else -> "${year - 1}-$year-2"
        }
    }

    /**
     * 比较两个标准学期码的时间先后（例如 2026-2027-1 > 2025-2026-2）。
     */
    fun compareTermCodes(a: String, b: String): Int {
        val pa = parseTermOrdinal(a) ?: return 0
        val pb = parseTermOrdinal(b) ?: return 0
        return pa.compareTo(pb)
    }

    private fun parseTermOrdinal(code: String): Int? {
        val m = STANDARD_TERM_REGEX.find(code) ?: return null
        val startYear = m.groupValues[1].toIntOrNull() ?: return null
        val sem = m.groupValues[3].toIntOrNull() ?: return null
        return startYear * 10 + sem
    }

    /**
     * 计算某平台当前的基准学期：优先使用主课表当前学期，若平台自身存在更新学期则取较大值。
     */
    fun resolveReferenceTerm(
        activeTableSemesterCode: String,
        courses: List<RemotePlatformCourseEntity>
    ): String {
        val tableNorm = extractTermCodeFromText(activeTableSemesterCode)
        val newestCourseTerm = courses
            .map { extractTermCodeFromText(it.termCode.ifBlank { it.remoteName }) }
            .filter { it.isNotBlank() }
            .maxWithOrNull { x, y -> compareTermCodes(x, y) }
            .orEmpty()
        return when {
            tableNorm.isNotBlank() && newestCourseTerm.isNotBlank() ->
                if (compareTermCodes(newestCourseTerm, tableNorm) > 0) newestCourseTerm else tableNorm
            tableNorm.isNotBlank() -> tableNorm
            else -> newestCourseTerm
        }
    }

    /**
     * 判定单门远程课程生命周期状态：
     * 1. 用户显式忽略（isArchived）优先级最高 -> IGNORED；
     * 2. 用户已手动关联到本学期主课表 -> ACTIVE；
     * 3. 平台标记已结课，或学期号明确早于基准学期 -> PAST；
     * 4. 其余 -> ACTIVE。
     */
    fun classifyCourse(
        course: RemotePlatformCourseEntity,
        referenceTerm: String,
        manuallyBoundRemoteIds: Set<String> = emptySet()
    ): CourseLifecycle {
        if (course.isArchived) return CourseLifecycle.IGNORED
        if (course.id in manuallyBoundRemoteIds) return CourseLifecycle.ACTIVE
        if (course.isEnded) return CourseLifecycle.PAST
        val effectiveTerm = extractTermCodeFromText(course.termCode.ifBlank { course.remoteName })
        val refTerm = extractTermCodeFromText(referenceTerm)
        if (effectiveTerm.isNotBlank() && refTerm.isNotBlank() && compareTermCodes(effectiveTerm, refTerm) < 0) {
            return CourseLifecycle.PAST
        }
        return CourseLifecycle.ACTIVE
    }

    /**
     * 判断同步阶段是否应为该课程拉取作业/考试详情。
     */
    fun shouldFetchTasksForCourse(
        course: RemotePlatformCourseEntity,
        referenceTerm: String,
        context: PlatformSyncContext
    ): Boolean {
        if (course.id in context.ignoredCourseIds || course.isArchived) return false
        val lifecycle = classifyCourse(
            course = course,
            referenceTerm = referenceTerm,
            manuallyBoundRemoteIds = context.manuallyBoundCourseIds
        )
        return when (lifecycle) {
            CourseLifecycle.IGNORED -> false
            CourseLifecycle.PAST -> !context.hidePastTermCourses
            CourseLifecycle.ACTIVE -> true
        }
    }
}

/**
 * 稳定的武科大课程自然键生成与教务重同步绑定恢复器（避免重导课表级联清空用户手动平台关联）。
 */
object CourseBindingPreserver {
    fun stableWustCourseId(
        tableId: String,
        name: String,
        dayOfWeek: Int,
        startSection: Int,
        sectionSpan: Int,
        location: String,
        duplicateOrdinal: Int = 0
    ): String {
        val raw = "${tableId.trim()}|${name.trim()}|$dayOfWeek|$startSection|$sectionSpan|${location.trim()}|$duplicateOrdinal"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = digest.take(6).joinToString("") { "%02x".format(it) }
        return "wust_${dayOfWeek}_${startSection}_$hex"
    }

    /**
     * 将重导前的课程绑定关系重新映射到新导入的课程列表：
     * 1. 先按相同 courseId 精确匹配；
     * 2. 再按标准化课程名匹配到新课程；
     * 3. 保留原有 isManual 标记，防止手动绑定因教务重同步丢失。
     */
    fun remapBindings(
        oldCourses: List<CourseEntity>,
        oldBindings: List<CourseBindingEntity>,
        newCourses: List<CourseEntity>
    ): List<CourseBindingEntity> {
        if (oldBindings.isEmpty() || newCourses.isEmpty()) return emptyList()
        val oldCourseById = oldCourses.associateBy { it.id }
        val newById = newCourses.associateBy { it.id }
        val newByExactName = newCourses.groupBy { it.name.trim() }
        val newByNormName = newCourses.groupBy { CourseMatcher.normalizeName(it.name) }

        val remapped = mutableListOf<CourseBindingEntity>()
        val seenRemoteIds = mutableSetOf<String>()
        // 手动绑定优先恢复
        val sorted = oldBindings.sortedByDescending { it.isManual }
        for (binding in sorted) {
            val targetCourse = newById[binding.courseId]
                ?: oldCourseById[binding.courseId]?.let { oldC ->
                    newByExactName[oldC.name.trim()]?.firstOrNull()
                        ?: newByNormName[CourseMatcher.normalizeName(oldC.name)]?.firstOrNull()
                }
                ?: continue
            if (!seenRemoteIds.add(binding.remoteCourseId)) continue
            remapped.add(
                binding.copy(
                    id = if (binding.isManual) "manual_${targetCourse.id}_${binding.remoteCourseId}" else "auto_${targetCourse.id}_${binding.remoteCourseId}",
                    courseId = targetCourse.id
                )
            )
        }
        return remapped
    }

    private fun canonicalCourseNameKey(name: String): String =
        CourseMatcher.normalizeName(name).ifBlank { name.trim().lowercase(Locale.ROOT) }

    fun prioritySlotNamePrefix(
        tableId: String,
        course: CourseEntity
    ): String {
        val normName = canonicalCourseNameKey(course.name)
        return "${tableId.trim()}|d${course.dayOfWeek}|s${course.startSection}+${course.sectionSpan}|$normName|w"
    }

    fun priorityFingerprint(
        tableId: String,
        course: CourseEntity,
        weeks: Collection<Int>
    ): String {
        val canonicalWeeks = weeks.distinct().filter { it >= 1 }.sorted().joinToString(",")
        return prioritySlotNamePrefix(tableId, course) + canonicalWeeks
    }

    fun fingerprintOverlapsWeeks(fingerprint: String, targetWeeks: Collection<Int>): Boolean {
        val weeksPart = fingerprint.substringAfterLast("|w", missingDelimiterValue = "")
        val fpWeeks = weeksPart.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it >= 1 }
            .toSet()
        val cleanTarget = targetWeeks.filter { it >= 1 }.toSet()
        if (fpWeeks.isEmpty() || cleanTarget.isEmpty()) return true
        return fpWeeks.any { it in cleanTarget }
    }

    fun isManualCustomCourse(
        course: CourseEntity,
        tweakDerivedIds: Set<String>
    ): Boolean {
        val id = course.id.trim()
        if (id.isEmpty()) return false
        if (id.startsWith("wust_")) return false
        if (id.startsWith("sample_")) return false
        if (id.startsWith("c_tweak_") || id.startsWith("c_tw_") || id.startsWith("c_day_")) return false
        if (id in tweakDerivedIds) return false
        return true
    }

    /**
     * 教务重导课表时保留用户为冲突课程设置的展示优先级（displayPriority），不因重新导入而静默清零。
     */
    fun preserveCoursePriorities(
        oldCourses: List<CourseEntity>,
        newItems: List<Pair<CourseEntity, List<Int>>>
    ): List<Pair<CourseEntity, List<Int>>> {
        if (oldCourses.isEmpty() || newItems.isEmpty()) return newItems
        val tableId = oldCourses.firstOrNull()?.tableId
            ?: newItems.firstOrNull()?.first?.tableId
            .orEmpty()
        return preserveCoursePrioritiesWithWeeks(
            tableId = tableId,
            oldCoursesWithWeeks = oldCourses.map { CourseWithWeeks(it, emptyList(), emptyList()) },
            newItems = newItems,
            savedPriorityOverrides = emptyMap()
        )
    }

    /**
     * 带周次集合与本地偏好指纹兜底的 1 对 1 优先级继承：
     * - 先按精确 courseId 认领；
     * - 再按「同星期 + 节次重叠 + 同课程名 + 周次交集得分」做一对一贪心认领（严禁把同一分数同时赋给两段同名课造成平局）；
     * - 最后由 AppSettings.coursePriorityOverrides 指纹兜底恢复。
     */
    fun preserveCoursePrioritiesWithWeeks(
        tableId: String,
        oldCoursesWithWeeks: List<CourseWithWeeks>,
        newItems: List<Pair<CourseEntity, List<Int>>>,
        savedPriorityOverrides: Map<String, Int> = emptyMap()
    ): List<Pair<CourseEntity, List<Int>>> {
        if (newItems.isEmpty()) return newItems
        val prioritizedOld = oldCoursesWithWeeks.filter { it.course.displayPriority > 0 }
        val cleanOverrides = savedPriorityOverrides.filterValues { it > 0 }
        if (prioritizedOld.isEmpty() && cleanOverrides.isEmpty()) return newItems

        val assignedPriorities = IntArray(newItems.size) { idx ->
            newItems[idx].first.displayPriority.coerceAtLeast(0)
        }
        val claimedOldIndices = HashSet<Int>()

        // 1. 精确 ID 一对一认领
        val oldIndexById = HashMap<String, Int>()
        prioritizedOld.forEachIndexed { oldIdx, oldCw ->
            oldIndexById.putIfAbsent(oldCw.course.id, oldIdx)
        }
        newItems.forEachIndexed { newIdx, (newCourse, _) ->
            if (assignedPriorities[newIdx] > 0) return@forEachIndexed
            val matchedOldIdx = oldIndexById[newCourse.id]
            if (matchedOldIdx != null && claimedOldIndices.add(matchedOldIdx)) {
                assignedPriorities[newIdx] = prioritizedOld[matchedOldIdx].course.displayPriority
            }
        }

        // 2. 同星期 + 节次重叠 + 课名一致 + 周次交集得分的一对一贪心认领
        data class CandidateMatch(
            val oldIdx: Int,
            val newIdx: Int,
            val score: Int,
            val priority: Int
        )

        val candidates = mutableListOf<CandidateMatch>()
        prioritizedOld.forEachIndexed { oldIdx, oldCw ->
            if (oldIdx in claimedOldIndices) return@forEachIndexed
            val oldC = oldCw.course
            val oldStart = oldC.startSection
            val oldEnd = oldStart + oldC.sectionSpan
            val oldNormName = canonicalCourseNameKey(oldC.name)
            val oldWeeks = oldCw.weekNumbers.filter { it >= 1 }.toSet()

            newItems.forEachIndexed { newIdx, (newC, rawNewWeeks) ->
                if (assignedPriorities[newIdx] > 0) return@forEachIndexed
                if (oldC.dayOfWeek != newC.dayOfWeek) return@forEachIndexed
                val newStart = newC.startSection
                val newEnd = newStart + newC.sectionSpan
                if (oldStart >= newEnd || oldEnd <= newStart) return@forEachIndexed

                val sameName = oldC.name.trim() == newC.name.trim() ||
                    (oldNormName.isNotBlank() && oldNormName == canonicalCourseNameKey(newC.name))
                if (!sameName) return@forEachIndexed

                val newWeeks = rawNewWeeks.filter { it >= 1 }.toSet()
                val overlap = if (oldWeeks.isNotEmpty() && newWeeks.isNotEmpty()) {
                    oldWeeks.count { it in newWeeks }
                } else {
                    0
                }
                if (oldWeeks.isNotEmpty() && newWeeks.isNotEmpty() && overlap == 0) {
                    return@forEachIndexed
                }

                val symDiff = if (oldWeeks.isNotEmpty() && newWeeks.isNotEmpty()) {
                    (oldWeeks.size - overlap) + (newWeeks.size - overlap)
                } else {
                    0
                }
                val score = overlap * 1000 -
                    symDiff * 10 +
                    (if (oldC.startSection == newC.startSection && oldC.sectionSpan == newC.sectionSpan) 200 else 0) +
                    (if (oldC.teacher.trim().isNotBlank() && oldC.teacher.trim() == newC.teacher.trim()) 50 else 0) +
                    (if (oldC.location.trim().isNotBlank() && oldC.location.trim() == newC.location.trim()) 25 else 0)

                candidates += CandidateMatch(
                    oldIdx = oldIdx,
                    newIdx = newIdx,
                    score = score,
                    priority = oldC.displayPriority
                )
            }
        }

        candidates.sortWith(
            compareByDescending<CandidateMatch> { it.score }
                .thenByDescending { it.priority }
        )
        for (cand in candidates) {
            if (assignedPriorities[cand.newIdx] > 0) continue
            if (!claimedOldIndices.add(cand.oldIdx)) continue
            assignedPriorities[cand.newIdx] = cand.priority
        }

        // 3. 本地偏好指纹兜底（覆盖课程表曾被重置或跨导入场景）
        if (cleanOverrides.isNotEmpty()) {
            val claimedKeys = HashSet<String>()
            newItems.forEachIndexed { newIdx, (newC, rawWeeks) ->
                if (assignedPriorities[newIdx] > 0) return@forEachIndexed
                val exactKey = priorityFingerprint(tableId, newC, rawWeeks)
                val exactPrio = cleanOverrides[exactKey]
                if (exactPrio != null && exactPrio > 0 && claimedKeys.add(exactKey)) {
                    assignedPriorities[newIdx] = exactPrio
                }
            }

            data class ParsedFp(
                val key: String,
                val day: Int,
                val start: Int,
                val span: Int,
                val normName: String,
                val weeks: Set<Int>,
                val priority: Int
            )

            val tablePrefix = "${tableId.trim()}|"
            val remainingFps = cleanOverrides.entries.mapNotNull { (k, prio) ->
                if (k in claimedKeys || !k.startsWith(tablePrefix)) return@mapNotNull null
                val parts = k.split("|")
                if (parts.size < 5) return@mapNotNull null
                val day = parts[1].removePrefix("d").toIntOrNull() ?: return@mapNotNull null
                val secParts = parts[2].removePrefix("s").split("+")
                val start = secParts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
                val span = secParts.getOrNull(1)?.toIntOrNull() ?: 1
                val normName = parts[3]
                val wks = parts[4].removePrefix("w")
                    .split(",")
                    .mapNotNull { it.trim().toIntOrNull() }
                    .filter { it >= 1 }
                    .toSet()
                ParsedFp(k, day, start, span, normName, wks, prio)
            }

            if (remainingFps.isNotEmpty()) {
                data class FpCandidate(val key: String, val newIdx: Int, val score: Int, val priority: Int)
                val fpCandidates = mutableListOf<FpCandidate>()
                for (fp in remainingFps) {
                    val fpEnd = fp.start + fp.span
                    newItems.forEachIndexed { newIdx, (newC, rawWeeks) ->
                        if (assignedPriorities[newIdx] > 0) return@forEachIndexed
                        if (fp.day != newC.dayOfWeek) return@forEachIndexed
                        val newStart = newC.startSection
                        val newEnd = newStart + newC.sectionSpan
                        if (fp.start >= newEnd || fpEnd <= newStart) return@forEachIndexed
                        if (fp.normName != canonicalCourseNameKey(newC.name)) return@forEachIndexed
                        val newWeeks = rawWeeks.filter { it >= 1 }.toSet()
                        val overlap = if (fp.weeks.isNotEmpty() && newWeeks.isNotEmpty()) {
                            fp.weeks.count { it in newWeeks }
                        } else {
                            0
                        }
                        if (fp.weeks.isNotEmpty() && newWeeks.isNotEmpty() && overlap == 0) {
                            return@forEachIndexed
                        }
                        val score = overlap * 1000 + (if (fp.start == newStart && fp.span == newC.sectionSpan) 200 else 0)
                        fpCandidates += FpCandidate(fp.key, newIdx, score, fp.priority)
                    }
                }
                fpCandidates.sortWith(compareByDescending<FpCandidate> { it.score }.thenByDescending { it.priority })
                for (cand in fpCandidates) {
                    if (assignedPriorities[cand.newIdx] > 0) continue
                    if (!claimedKeys.add(cand.key)) continue
                    assignedPriorities[cand.newIdx] = cand.priority
                }
            }
        }

        return newItems.mapIndexed { idx, (course, weeks) ->
            val targetPrio = assignedPriorities[idx]
            if (targetPrio != course.displayPriority) {
                course.copy(displayPriority = targetPrio) to weeks
            } else {
                course to weeks
            }
        }
    }

    /**
     * 教务课表同步合并主管道：
     * 1. 逆序回滚内存中旧调课，提取用户手动自建课程并还原原地调动课程的原始位置；
     * 2. 第一阶段在基准课程（教务新课 + 手动自建课）上恢复重课展示优先级；
     * 3. 按时间顺序无损重放全部单课/整天调课与停课；
     * 4. 第二阶段在重放后的最终课程列表上再次恢复调课派生重课（`c_tweak_*` / `c_day_*`）的展示优先级。
     */
    fun mergeSyncedSchedulePreservingUserState(
        tableId: String,
        oldCoursesWithWeeks: List<CourseWithWeeks>,
        oldTweaks: List<ScheduleTweakEntity>,
        incomingWustItems: List<Pair<CourseEntity, List<Int>>>,
        savedPriorityOverrides: Map<String, Int> = emptyMap()
    ): ScheduleTweakEngine.ReplayedTweaksResult {
        val tweakSplitIds = ScheduleTweakEngine.collectSplitCreatedCourseIds(oldTweaks)
        val untweakedOldCourses = ScheduleTweakEngine.revertTweaksInMemory(oldCoursesWithWeeks, oldTweaks)
        val manualItems = untweakedOldCourses
            .filter { isManualCustomCourse(it.course, tweakSplitIds) }
            .map { it.course to it.weekNumbers }
            .filter { it.second.isNotEmpty() }

        val baseItems = incomingWustItems + manualItems
        val preTweakPrioritized = preserveCoursePrioritiesWithWeeks(
            tableId = tableId,
            oldCoursesWithWeeks = untweakedOldCourses,
            newItems = baseItems,
            savedPriorityOverrides = savedPriorityOverrides
        )
        val replayed = ScheduleTweakEngine.replayTweaksOnSyncedCourses(
            tableId = tableId,
            syncedItems = preTweakPrioritized,
            oldTweaks = oldTweaks
        )
        val postTweakPrioritized = preserveCoursePrioritiesWithWeeks(
            tableId = tableId,
            oldCoursesWithWeeks = oldCoursesWithWeeks,
            newItems = replayed.courses,
            savedPriorityOverrides = savedPriorityOverrides
        )
        return ScheduleTweakEngine.ReplayedTweaksResult(
            courses = postTweakPrioritized,
            tweaks = replayed.tweaks
        )
    }
}
