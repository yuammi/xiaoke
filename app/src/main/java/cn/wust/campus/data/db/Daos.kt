package cn.wust.campus.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import cn.wust.campus.domain.CourseBindingPreserver
import cn.wust.campus.domain.CourseMatcher
import kotlinx.coroutines.flow.Flow

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM course_tables ORDER BY id DESC")
    fun observeTables(): Flow<List<CourseTableEntity>>

    @Query("SELECT * FROM course_tables")
    suspend fun getAllTables(): List<CourseTableEntity>

    @Query("SELECT * FROM course_tables WHERE id = :id LIMIT 1")
    suspend fun getTable(id: String): CourseTableEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTable(table: CourseTableEntity)

    @Transaction
    @Query("SELECT * FROM courses WHERE tableId = :tableId ORDER BY dayOfWeek, startSection")
    fun observeCoursesWithWeeks(tableId: String): Flow<List<CourseWithWeeks>>

    @Transaction
    @Query("SELECT * FROM courses WHERE tableId = :tableId ORDER BY dayOfWeek, startSection")
    suspend fun getCoursesWithWeeks(tableId: String): List<CourseWithWeeks>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCourse(course: CourseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeeks(weeks: List<CourseWeekEntity>)

    @Query("DELETE FROM course_weeks WHERE courseId = :courseId")
    suspend fun deleteWeeksForCourse(courseId: String)

    @Query("DELETE FROM courses WHERE id = :courseId")
    suspend fun deleteCourse(courseId: String)

    @Query("UPDATE courses SET displayPriority = :priority WHERE id = :courseId")
    suspend fun updateCoursePriority(courseId: String, priority: Int)

    @Query("DELETE FROM courses WHERE tableId = :tableId")
    suspend fun clearCoursesInTable(tableId: String)

    @Transaction
    suspend fun saveCourseWithWeeks(course: CourseEntity, weekNumbers: List<Int>) {
        upsertCourse(course)
        deleteWeeksForCourse(course.id)
        val clean = weekNumbers.distinct().filter { it >= 1 }.sorted()
        if (clean.isNotEmpty()) {
            upsertWeeks(clean.map { CourseWeekEntity(course.id, it) })
        }
    }

    @Transaction
    suspend fun replaceTableCourses(tableId: String, items: List<Pair<CourseEntity, List<Int>>>) {
        clearCoursesInTable(tableId)
        clearTweaksInTable(tableId)
        for ((course, weeks) in items) {
            saveCourseWithWeeks(course, weeks)
        }
    }

    /**
     * 事务性替换课表课程，同时保留并重新映射该课表下已有的课程绑定（尤其是 isManual = true 手动关联）与重课展示优先级，
     * 并返回旧 courseId -> 新 courseId 映射表以便同步修复手动待办的 courseId 引用。
     */
    @Transaction
    suspend fun replaceTableCoursesPreservingBindings(
        tableId: String,
        items: List<Pair<CourseEntity, List<Int>>>,
        savedPriorityOverrides: Map<String, Int> = emptyMap()
    ): Map<String, String> {
        val oldCoursesWithWeeks = getCoursesWithWeeks(tableId)
        val oldCourses = oldCoursesWithWeeks.map { it.course }
        val oldCourseIds = oldCourses.map { it.id }.toSet()
        val oldTableBindings = getAllBindings().filter { it.courseId in oldCourseIds }
        val oldTweaks = getTweaks(tableId)
        val replayed = CourseBindingPreserver.mergeSyncedSchedulePreservingUserState(
            tableId = tableId,
            oldCoursesWithWeeks = oldCoursesWithWeeks,
            oldTweaks = oldTweaks,
            incomingWustItems = items,
            savedPriorityOverrides = savedPriorityOverrides
        )

        clearCoursesInTable(tableId)
        clearTweaksInTable(tableId)
        for ((course, weeks) in replayed.courses) {
            saveCourseWithWeeks(course, weeks)
        }
        for (tw in replayed.tweaks) {
            upsertTweak(tw)
        }

        val newCourses = replayed.courses.map { it.first }
        val remappedBindings = CourseBindingPreserver.remapBindings(
            oldCourses = oldCourses,
            oldBindings = oldTableBindings,
            newCourses = newCourses
        )
        for (binding in remappedBindings) {
            upsertBinding(binding)
        }

        // 构建旧 courseId -> 新 courseId 映射（供外层修复手动待办关联）
        val newById = newCourses.associateBy { it.id }
        val newByExact = newCourses.groupBy { it.name.trim() }
        val newByNorm = newCourses.groupBy { CourseMatcher.normalizeName(it.name) }
        val idMap = mutableMapOf<String, String>()
        for (old in oldCourses) {
            val mapped = newById[old.id]
                ?: newByExact[old.name.trim()]?.firstOrNull()
                ?: newByNorm[CourseMatcher.normalizeName(old.name)]?.firstOrNull()
            if (mapped != null && mapped.id != old.id) {
                idMap[old.id] = mapped.id
            }
        }
        return idMap
    }

    @Query("SELECT * FROM schedule_tweaks WHERE tableId = :tableId ORDER BY createdAtMs DESC")
    fun observeTweaks(tableId: String): Flow<List<ScheduleTweakEntity>>

    @Query("SELECT * FROM schedule_tweaks WHERE tableId = :tableId ORDER BY createdAtMs DESC")
    suspend fun getTweaks(tableId: String): List<ScheduleTweakEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTweak(tweak: ScheduleTweakEntity)

    @Query("DELETE FROM schedule_tweaks WHERE id = :id")
    suspend fun deleteTweak(id: String)

    @Query("DELETE FROM schedule_tweaks WHERE tableId = :tableId")
    suspend fun clearTweaksInTable(tableId: String)

    @Transaction
    suspend fun applyCourseMutationPlan(plan: cn.wust.campus.domain.CourseMutationPlan) {
        for (cid in plan.deleteCourseIds) {
            deleteCourse(cid)
        }
        for ((course, weeks) in plan.upsertCourses) {
            saveCourseWithWeeks(course, weeks)
        }
        for (tid in plan.deleteTweakIds) {
            deleteTweak(tid)
        }
        plan.upsertTweak?.let { upsertTweak(it) }
    }

    @Query("SELECT * FROM period_times ORDER BY number ASC")
    fun observePeriods(): Flow<List<PeriodTimeEntity>>

    @Query("SELECT * FROM period_times ORDER BY number ASC")
    suspend fun getPeriods(): List<PeriodTimeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPeriods(periods: List<PeriodTimeEntity>)

    @Query("DELETE FROM period_times")
    suspend fun clearPeriods()

    @Transaction
    suspend fun replacePeriods(periods: List<PeriodTimeEntity>) {
        clearPeriods()
        upsertPeriods(periods)
    }

    @Query("SELECT * FROM holiday_rules ORDER BY date ASC")
    fun observeHolidays(): Flow<List<HolidayRuleEntity>>

    @Query("SELECT * FROM holiday_rules ORDER BY date ASC")
    suspend fun getHolidays(): List<HolidayRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHoliday(rule: HolidayRuleEntity)

    @Query("DELETE FROM holiday_rules WHERE id = :id")
    suspend fun deleteHoliday(id: String)

    @Query("DELETE FROM holiday_rules WHERE id IN (:ids)")
    suspend fun deleteHolidaysByIds(ids: List<String>)

    @Query("DELETE FROM holiday_rules WHERE date IN (:dates)")
    suspend fun deleteHolidaysByDates(dates: List<String>)

    @Transaction
    suspend fun upsertHolidayBatchReplacingDates(
        rules: List<HolidayRuleEntity>,
        removeIds: List<String> = emptyList()
    ) {
        if (removeIds.isNotEmpty()) {
            deleteHolidaysByIds(removeIds)
        }
        val targetDates = rules.map { it.date }.distinct()
        if (targetDates.isNotEmpty()) {
            deleteHolidaysByDates(targetDates)
        }
        for (rule in rules) {
            upsertHoliday(rule)
        }
    }

    @Query("DELETE FROM holiday_rules")
    suspend fun clearHolidays()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBinding(binding: CourseBindingEntity)

    @Query("DELETE FROM course_bindings WHERE id = :bindingId")
    suspend fun deleteBinding(bindingId: String)

    @Query("DELETE FROM course_bindings WHERE id IN (:ids)")
    suspend fun deleteBindingsByIds(ids: List<String>)

    @Query("DELETE FROM course_bindings WHERE remoteCourseId = :remoteCourseId")
    suspend fun deleteBindingByRemoteCourseId(remoteCourseId: String)

    @Query("SELECT * FROM course_bindings")
    suspend fun getAllBindings(): List<CourseBindingEntity>
}

@Dao
interface AcademicDao {
    @Query("SELECT * FROM grades ORDER BY term DESC, courseName ASC")
    fun observeGrades(): Flow<List<GradeEntity>>

    @Query("SELECT * FROM grades")
    suspend fun getGrades(): List<GradeEntity>

    @Query("DELETE FROM grades")
    suspend fun clearGrades()

    @Query("DELETE FROM grades WHERE id IN (:ids)")
    suspend fun deleteGradesByIds(ids: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGrades(items: List<GradeEntity>)

    @Transaction
    suspend fun replaceGrades(items: List<GradeEntity>) {
        clearGrades()
        insertGrades(items)
    }

    @Query("SELECT * FROM exams ORDER BY term DESC, timeText ASC")
    fun observeExams(): Flow<List<ExamEntity>>

    @Query("DELETE FROM exams")
    suspend fun clearExams()

    @Query("DELETE FROM exams WHERE id IN (:ids)")
    suspend fun deleteExamsByIds(ids: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExams(items: List<ExamEntity>)

    @Transaction
    suspend fun replaceExams(items: List<ExamEntity>) {
        clearExams()
        insertExams(items)
    }

    @Query("SELECT * FROM lab_courses ORDER BY name ASC")
    fun observeLabCourses(): Flow<List<LabCourseEntity>>

    @Query("DELETE FROM lab_courses")
    suspend fun clearLabCourses()

    @Query("DELETE FROM lab_courses WHERE id IN (:ids)")
    suspend fun deleteLabCoursesByIds(ids: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLabCourses(items: List<LabCourseEntity>)

    @Transaction
    suspend fun replaceLabCourses(items: List<LabCourseEntity>) {
        clearLabCourses()
        insertLabCourses(items)
    }

    @Query("SELECT * FROM academic_progress WHERE id = 'main' LIMIT 1")
    fun observeAcademicProgress(): Flow<AcademicProgressEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAcademicProgress(progress: AcademicProgressEntity)

    @Query("SELECT * FROM level_exams ORDER BY examDate DESC, examName ASC")
    fun observeLevelExams(): Flow<List<LevelExamEntity>>

    @Query("DELETE FROM level_exams")
    suspend fun clearLevelExams()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLevelExams(items: List<LevelExamEntity>)

    @Transaction
    suspend fun replaceLevelExams(items: List<LevelExamEntity>) {
        clearLevelExams()
        insertLevelExams(items)
    }

    @Query("SELECT * FROM portal_notices ORDER BY dateText DESC, id ASC")
    fun observePortalNotices(): Flow<List<PortalNoticeEntity>>

    @Query("DELETE FROM portal_notices")
    suspend fun clearPortalNotices()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPortalNotices(items: List<PortalNoticeEntity>)

    @Transaction
    suspend fun replacePortalNotices(items: List<PortalNoticeEntity>) {
        clearPortalNotices()
        insertPortalNotices(items)
    }
}

@Dao
interface TodoAndPlatformDao {
    @Query("SELECT * FROM tasks ORDER BY CASE dueBucket WHEN 'urgent' THEN 0 WHEN 'week' THEN 1 ELSE 2 END, dueEpochMs ASC")
    fun observeTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks")
    suspend fun getAllTasks(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getTask(id: String): TaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTasks(tasks: List<TaskEntity>)

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteTask(id: String)

    @Query("DELETE FROM tasks WHERE id IN (:ids)")
    suspend fun deleteTasksByIds(ids: List<String>)

    @Query("DELETE FROM tasks WHERE source = :source")
    suspend fun deleteTasksBySource(source: String)

    @Query("DELETE FROM tasks WHERE remoteCourseId = :remoteCourseId AND source != 'manual'")
    suspend fun deleteTasksByRemoteCourseId(remoteCourseId: String)

    @Query("UPDATE tasks SET courseId = :newCourseId WHERE courseId = :oldCourseId")
    suspend fun remapTaskCourseId(oldCourseId: String, newCourseId: String)

    @Query("SELECT * FROM remote_platform_courses ORDER BY source, remoteName")
    fun observeRemoteCourses(): Flow<List<RemotePlatformCourseEntity>>

    @Query("SELECT * FROM remote_platform_courses")
    suspend fun getRemoteCourses(): List<RemotePlatformCourseEntity>

    @Query("SELECT * FROM remote_platform_courses WHERE source = :source")
    suspend fun getRemoteCoursesBySource(source: String): List<RemotePlatformCourseEntity>

    @Query("UPDATE remote_platform_courses SET isArchived = :archived WHERE id = :remoteCourseId")
    suspend fun setRemoteCourseArchived(remoteCourseId: String, archived: Boolean)

    @Query("DELETE FROM remote_platform_courses WHERE source = :source")
    suspend fun deleteRemoteCoursesBySource(source: String)

    @Query("DELETE FROM remote_platform_courses WHERE id IN (:ids)")
    suspend fun deleteRemoteCoursesByIds(ids: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRemoteCourses(items: List<RemotePlatformCourseEntity>)

    @Query("SELECT * FROM platform_accounts")
    fun observePlatforms(): Flow<List<PlatformAccountEntity>>

    @Query("SELECT * FROM platform_accounts")
    suspend fun getAllPlatforms(): List<PlatformAccountEntity>

    @Query("SELECT * FROM platform_accounts WHERE id = :id LIMIT 1")
    suspend fun getPlatform(id: String): PlatformAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlatform(account: PlatformAccountEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlatformsIfMissing(accounts: List<PlatformAccountEntity>)
}
