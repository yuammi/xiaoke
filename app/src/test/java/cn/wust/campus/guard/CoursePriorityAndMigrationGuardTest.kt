package cn.wust.campus.guard

import cn.wust.campus.data.backup.BackupSerializer
import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseTableEntity
import cn.wust.campus.data.db.CourseWeekEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.domain.CourseBindingPreserver
import cn.wust.campus.domain.DailyAgendaResolver
import cn.wust.campus.domain.ScheduleBlockInput
import cn.wust.campus.domain.ScheduleLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

/**
 * 重叠课程展示优先级、教务重导保留优先级、备份往返及 Room v2 -> v3 非破坏性迁移守卫测试。
 */
class CoursePriorityAndMigrationGuardTest {

    private fun resolveRepoRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        return when {
            File(cwd, "settings.gradle.kts").exists() && File(cwd, "app/src/main").exists() -> cwd
            cwd.parentFile != null && File(cwd.parentFile, "settings.gradle.kts").exists() -> cwd.parentFile
            else -> cwd
        }
    }

    private fun courseWithWeeks(
        id: String,
        name: String,
        dayOfWeek: Int = 1,
        startSection: Int = 5,
        span: Int = 2,
        weeks: List<Int> = (1..16).toList(),
        displayPriority: Int = 0
    ): CourseWithWeeks = CourseWithWeeks(
        course = CourseEntity(
            id = id,
            tableId = "t1",
            name = name,
            dayOfWeek = dayOfWeek,
            startSection = startSection,
            sectionSpan = span,
            displayPriority = displayPriority
        ),
        weeks = weeks.map { CourseWeekEntity(id, it) },
        bindings = emptyList()
    )

    @Test
    fun stackDayBlocks_respectsUserDisplayPriorityWithinCurrentWeek_whileKeepingCurrentWeekAboveNonCurrent() {
        val alphaDefault = courseWithWeeks("c_a", "人工智能导论", startSection = 5, span = 2, displayPriority = 0)
        val betaPrioritized = courseWithWeeks("c_b", "计算机系统实验", startSection = 6, span = 2, displayPriority = 2)
        val nonCurrentHigh = courseWithWeeks("c_off", "工程伦理", startSection = 5, span = 2, displayPriority = 99)

        val stacks = ScheduleLayoutEngine.stackDayBlocks(
            listOf(
                ScheduleBlockInput(alphaDefault, inCurrentWeek = true),
                ScheduleBlockInput(betaPrioritized, inCurrentWeek = true),
                ScheduleBlockInput(nonCurrentHigh, inCurrentWeek = false)
            )
        )
        assertEquals(1, stacks.size)
        val stack = stacks.single()
        assertEquals("c_b", stack.primary.courseWithWeeks.course.id)
        assertEquals(listOf("c_b", "c_a", "c_off"), stack.items.map { it.courseWithWeeks.course.id })

        val nextPrio = ScheduleLayoutEngine.nextTopPriority(
            siblings = listOf(alphaDefault.course, betaPrioritized.course),
            targetId = "c_a"
        )
        assertEquals(3, nextPrio)
    }

    @Test
    fun dailyAgendaResolver_breaksSameSlotTieByDisplayPriority() {
        val c1 = courseWithWeeks("c1", "A 课程", dayOfWeek = 1, startSection = 1, displayPriority = 0)
        val c2 = courseWithWeeks("c2", "Z 课程", dayOfWeek = 1, startSection = 1, displayPriority = 5)
        val periods = WustCampusPresets.periodsFor(WustCampusPresets.HUANGJIAHU)

        val agenda = DailyAgendaResolver.resolveDayAgenda(
            date = LocalDate.of(2026, 9, 7), // Week 1 Monday
            semesterStartDate = "2026-09-07",
            totalWeeks = 20,
            courses = listOf(c1, c2),
            holidays = emptyList()
        )
        assertEquals(listOf("c2", "c1"), agenda.courses.map { it.course.id })

        val next = DailyAgendaResolver.pickNextOrCurrentCourse(agenda.courses, periods, LocalTime.of(8, 0))
        assertEquals("c2", next?.item?.course?.id)
    }

    @Test
    fun preserveCoursePriorities_retainsUserPriorityAcrossScheduleReimport() {
        val oldCourses = listOf(
            CourseEntity("wust_1_5_aaa", "t1", "操作系统", dayOfWeek = 1, startSection = 5, sectionSpan = 2, displayPriority = 3),
            CourseEntity("old_custom_id", "t1", "数据结构（实验）", dayOfWeek = 2, startSection = 3, sectionSpan = 2, displayPriority = 1)
        )
        val newItems = listOf(
            CourseEntity("wust_1_5_aaa", "t1", "操作系统", dayOfWeek = 1, startSection = 5, sectionSpan = 2, displayPriority = 0) to (1..16).toList(),
            CourseEntity("wust_2_3_bbb", "t1", "数据结构(实验)", dayOfWeek = 2, startSection = 3, sectionSpan = 2, displayPriority = 0) to (1..16).toList(),
            CourseEntity("wust_3_1_ccc", "t1", "大学物理", dayOfWeek = 3, startSection = 1, sectionSpan = 2, displayPriority = 0) to (1..16).toList()
        )

        val merged = CourseBindingPreserver.preserveCoursePriorities(oldCourses, newItems)
        assertEquals(3, merged[0].first.displayPriority)
        assertEquals(1, merged[1].first.displayPriority)
        assertEquals(0, merged[2].first.displayPriority)
    }

    @Test
    fun backupRoundTrip_preservesCourseDisplayPriority() {
        val table = CourseTableEntity("t1", "测试课表", semesterStartDate = "2026-09-07")
        val courses = listOf(
            courseWithWeeks("c1", "操作系统", displayPriority = 4),
            courseWithWeeks("c2", "软件工程", displayPriority = 0)
        )
        val json = BackupSerializer.exportJson(
            table = table,
            periods = WustCampusPresets.periodsFor(WustCampusPresets.HUANGJIAHU),
            courses = courses,
            holidays = emptyList(),
            tasks = emptyList(),
            settings = AppSettings()
        )
        val parsed = BackupSerializer.parseJson(json)
        val restored = BackupSerializer.toCoursePairs("t1", parsed.courses)
        assertEquals(4, restored.first { it.first.id == "c1" }.first.displayPriority)
        assertEquals(0, restored.first { it.first.id == "c2" }.first.displayPriority)
    }

    @Test
    fun databaseDeclaresExplicitMigration2To3_andTracksExportedSchemaV3() {
        val repoRoot = resolveRepoRoot()
        val dbText = File(repoRoot, "app/src/main/java/cn/wust/campus/data/db/AppDatabase.kt").readText()
        val versionNum = Regex("""version\s*=\s*(\d+)""").find(dbText)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("AppDatabase version must be >= 3 (found $versionNum)", versionNum >= 3)
        assertTrue("AppDatabase must define MIGRATION_2_3", dbText.contains("MIGRATION_2_3"))
        assertTrue("MIGRATION_2_3 must ALTER TABLE courses ADD COLUMN displayPriority", dbText.contains("ALTER TABLE courses ADD COLUMN displayPriority"))
        assertTrue(
            "AppDatabase.build must register MIGRATION_1_2 and MIGRATION_2_3",
            Regex("""addMigrations\([^)]*MIGRATION_1_2[^)]*MIGRATION_2_3[^)]*\)""").containsMatchIn(dbText)
        )

        val schemaV3 = File(repoRoot, "app/schemas/cn.wust.campus.data.db.AppDatabase/3.json")
        assertTrue("Room v3 exported schema JSON must be tracked at ${schemaV3.path}", schemaV3.exists() && schemaV3.length() > 100)
        assertTrue("Room v3 schema JSON must include displayPriority column", schemaV3.readText().contains("displayPriority"))
    }

    @Test
    fun reimportSchedule_preservesPriorityOnMakeupAndSingleTweakedCourses_andKeepsManualCourses() {
        val wustTueId = CourseBindingPreserver.stableWustCourseId("t1", "操作系统", 2, 5, 2, "教一201")
        val wustSunId = CourseBindingPreserver.stableWustCourseId("t1", "形势与政策", 7, 5, 2, "线上")
        val initialCourses = listOf(
            courseWithWeeks(wustTueId, "操作系统", dayOfWeek = 2, startSection = 5, span = 2, weeks = (1..16).toList()),
            courseWithWeeks(wustSunId, "形势与政策", dayOfWeek = 7, startSection = 5, span = 2, weeks = (1..16).toList()),
            courseWithWeeks("c_manual88", "考研高数辅导", dayOfWeek = 3, startSection = 7, span = 2, weeks = (1..16).toList(), displayPriority = 4)
        )

        val dayPlan = cn.wust.campus.domain.ScheduleTweakEngine.planDayTweak(
            mode = cn.wust.campus.domain.DayTweakMode.MERGE,
            tableId = "t1",
            courses = initialCourses,
            fromWeek = 6,
            fromDayOfWeek = 2,
            toWeek = 3,
            toDayOfWeek = 7,
            fromDateLabel = "10月6日",
            toDateLabel = "9月20日",
            newCourseIdProvider = { "c_day_makeup01" },
            newTweakId = "tw_day_01",
            nowMs = 1000L
        )!!

        // 模拟应用整天补课后，用户将调入周日的补课课程「操作系统(c_day_makeup01)」设为优先 (displayPriority = 2)
        val afterDayTweak = initialCourses.associateBy { it.course.id }.toMutableMap().apply {
            dayPlan.upsertCourses.forEach { (entity, wks) ->
                val prio = if (entity.id == "c_day_makeup01") 2 else entity.displayPriority
                put(
                    entity.id,
                    CourseWithWeeks(
                        course = entity.copy(displayPriority = prio),
                        weeks = wks.map { CourseWeekEntity(entity.id, it) },
                        bindings = emptyList()
                    )
                )
            }
        }.values.toList()

        // 教务再次同步（且教务给「操作系统」补填了新教室导致原始课程 ID 变化）
        val newWustTueId = CourseBindingPreserver.stableWustCourseId("t1", "操作系统", 2, 5, 2, "@恒大楼一区201")
        val incomingSynced = listOf(
            CourseEntity(newWustTueId, "t1", "操作系统", dayOfWeek = 2, startSection = 5, sectionSpan = 2, location = "@恒大楼一区201") to (1..16).toList(),
            CourseEntity(wustSunId, "t1", "形势与政策", dayOfWeek = 7, startSection = 5, sectionSpan = 2, location = "线上") to (1..16).toList()
        )

        val merged = CourseBindingPreserver.mergeSyncedSchedulePreservingUserState(
            tableId = "t1",
            oldCoursesWithWeeks = afterDayTweak,
            oldTweaks = listOf(dayPlan.upsertTweak!!),
            incomingWustItems = incomingSynced,
            savedPriorityOverrides = emptyMap()
        )

        val makeupAfterResync = merged.courses.firstOrNull { it.first.id == "c_day_makeup01" }
        assertEquals("调课补课生成的重叠课程在重新同步教务后必须保留 displayPriority", 2, makeupAfterResync?.first?.displayPriority)

        val manualAfterResync = merged.courses.firstOrNull { it.first.id == "c_manual88" }
        assertEquals("用户手动自建课程在同步教务后不得丢失且须保留优先级", 4, manualAfterResync?.first?.displayPriority)
    }

    @Test
    fun preserveCoursePrioritiesWithWeeks_matchesSameNameSegmentsOneToOneWithoutCreatingTie() {
        val oldSeg1 = courseWithWeeks("wust_2_3_old1", "大学物理", dayOfWeek = 2, startSection = 3, span = 2, weeks = (1..8).toList(), displayPriority = 0)
        val oldSeg2 = courseWithWeeks("wust_2_3_old2", "大学物理", dayOfWeek = 2, startSection = 3, span = 2, weeks = (9..16).toList(), displayPriority = 3)

        // 教务调整教室后两个分段的课程 ID 均发生变化
        val newItems = listOf(
            CourseEntity("wust_2_3_new1", "t1", "大学物理", dayOfWeek = 2, startSection = 3, sectionSpan = 2, location = "教一301") to (1..8).toList(),
            CourseEntity("wust_2_3_new2", "t1", "大学物理", dayOfWeek = 2, startSection = 3, sectionSpan = 2, location = "教一402") to (9..16).toList()
        )

        val merged = CourseBindingPreserver.preserveCoursePrioritiesWithWeeks(
            tableId = "t1",
            oldCoursesWithWeeks = listOf(oldSeg1, oldSeg2),
            newItems = newItems,
            savedPriorityOverrides = emptyMap()
        )

        assertEquals("未设优先的 1-8 周同名分段课必须保持 0（严禁平局广播）", 0, merged[0].first.displayPriority)
        assertEquals("已设优先的 9-16 周同名分段课必须精准继承优先级 3", 3, merged[1].first.displayPriority)
    }

    @Test
    fun priorityFingerprintOverrides_restoresPriorityEvenWhenOldCourseRowWasReset() {
        val target = CourseEntity("wust_4_1_xyz", "t1", "编译原理", dayOfWeek = 4, startSection = 1, sectionSpan = 2, location = "教三205")
        val weeks = (1..12).toList()
        val fp = CourseBindingPreserver.priorityFingerprint("t1", target, weeks)

        val restored = CourseBindingPreserver.preserveCoursePrioritiesWithWeeks(
            tableId = "t1",
            oldCoursesWithWeeks = emptyList(),
            newItems = listOf(target.copy(id = "wust_4_1_changed_room", location = "@教三305") to weeks),
            savedPriorityOverrides = mapOf(fp to 5)
        )
        assertEquals(5, restored.single().first.displayPriority)
    }

    @Test
    fun wustSyncFocus_skipsScheduleOverwriteOnSubpageSyncWhenRealCoursesAlreadyExist() {
        val realIds = listOf("wust_1_1_abc", "wust_2_3_def")
        assertEquals(false, cn.wust.campus.portal.WustSyncFeedback.shouldOverwriteSchedule(cn.wust.campus.portal.WustSyncFocus.GRADES, realIds))
        assertEquals(false, cn.wust.campus.portal.WustSyncFeedback.shouldOverwriteSchedule(cn.wust.campus.portal.WustSyncFocus.EXAMS, realIds))
        assertEquals(false, cn.wust.campus.portal.WustSyncFeedback.shouldOverwriteSchedule(cn.wust.campus.portal.WustSyncFocus.MAJOR_PROGRESS, realIds))
        assertEquals(true, cn.wust.campus.portal.WustSyncFeedback.shouldOverwriteSchedule(cn.wust.campus.portal.WustSyncFocus.GENERAL, realIds))
        assertEquals(true, cn.wust.campus.portal.WustSyncFeedback.shouldOverwriteSchedule(cn.wust.campus.portal.WustSyncFocus.EXAMS, listOf("sample_os")))
        assertEquals(true, cn.wust.campus.portal.WustSyncFeedback.shouldOverwriteSchedule(cn.wust.campus.portal.WustSyncFocus.GRADES, emptyList()))
    }
}

