package cn.wust.campus.data.backup

import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseTableEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.HolidayRuleEntity
import cn.wust.campus.data.db.PeriodTimeEntity
import cn.wust.campus.data.db.ScheduleTweakEntity
import cn.wust.campus.data.db.TaskEntity
import cn.wust.campus.data.prefs.AppIconPreset
import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.data.prefs.AppThemeContrast
import cn.wust.campus.data.prefs.AppThemePalette
import cn.wust.campus.data.prefs.AppThemeStyle
import cn.wust.campus.data.prefs.CampusCardConfig
import cn.wust.campus.data.prefs.LiveNotifyConfig
import cn.wust.campus.data.prefs.ScheduleStyleConfig
import cn.wust.campus.data.prefs.WidgetStyleConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * 本地备份数据契约。
 * 红线：严禁包含任何教务密码、学业平台 Cookie 或 Token 字段。
 */
@Serializable
data class AppBackupPayload(
    val version: Int = 1,
    val exportedAt: String,
    val table: BackupCourseTable,
    val periods: List<BackupPeriod>,
    val courses: List<BackupCourse>,
    val holidays: List<BackupHoliday>,
    val manualTasks: List<BackupManualTask>,
    val scheduleStyle: ScheduleStyleConfig = ScheduleStyleConfig(),
    val widgetStyle: WidgetStyleConfig = WidgetStyleConfig(),
    val campusCards: List<CampusCardConfig> = emptyList(),
    val showWeekend: Boolean = false,
    val showNonCurrentWeek: Boolean = false,
    val appIcon: AppIconPreset = AppIconPreset.MOSS,
    val themePalette: AppThemePalette = AppThemePalette.OLIVE,
    val customThemeSeedHex: Long = 0xFF5B7C99L,
    val themeChromaPercent: Int = 100,
    val themeStyle: AppThemeStyle = AppThemeStyle.TONAL_SPOT,
    val themeContrast: AppThemeContrast = AppThemeContrast.DEFAULT,
    val amoledPureBlack: Boolean = false,
    val liveNotify: LiveNotifyConfig = LiveNotifyConfig(),
    val scheduleTweaks: List<BackupScheduleTweak> = emptyList(),
    val showStudentInfo: Boolean = true,
    val maskStudentInfo: Boolean = false,
    val enabledLearningPlatforms: Set<String> = cn.wust.campus.data.prefs.defaultEnabledLearningPlatformIds(),
    val startTab: cn.wust.campus.data.prefs.StartTab = cn.wust.campus.data.prefs.StartTab.TODAY,
    val themeMode: cn.wust.campus.data.prefs.AppThemeMode = cn.wust.campus.data.prefs.AppThemeMode.SYSTEM
)

@Serializable
data class BackupScheduleTweak(
    val id: String,
    val kind: String,
    val title: String,
    val originCourseId: String,
    val tweakedCourseId: String? = null,
    val courseName: String,
    val fromWeek: Int,
    val fromDayOfWeek: Int,
    val fromStartSection: Int,
    val fromSectionSpan: Int,
    val fromLocation: String = "",
    val fromTeacher: String = "",
    val toWeek: Int? = null,
    val toDayOfWeek: Int? = null,
    val toStartSection: Int? = null,
    val toSectionSpan: Int? = null,
    val toLocation: String = "",
    val toTeacher: String = "",
    val mode: String = "move",
    val snapshotJson: String = "",
    val createdAtMs: Long = 0L
)

@Serializable
data class BackupCourseTable(
    val id: String,
    val name: String,
    val semesterCode: String = "2026-2027-1",
    val semesterStartDate: String? = null,
    val totalWeeks: Int = 20,
    val firstDayOfWeek: Int = 1,
    val campusPreset: String = "huangjiahu"
)

@Serializable
data class BackupPeriod(
    val number: Int,
    val startTime: String,
    val endTime: String
)

@Serializable
data class BackupCourse(
    val id: String,
    val name: String,
    val teacher: String = "",
    val location: String = "",
    val dayOfWeek: Int,
    val startSection: Int,
    val sectionSpan: Int,
    val weeks: List<Int>,
    val colorKey: String = "mint",
    val remark: String = "",
    val displayPriority: Int = 0
)

@Serializable
data class BackupHoliday(
    val id: String,
    val date: String,
    val type: String,
    val name: String,
    val sourceDayOfWeek: Int? = null
)

@Serializable
data class BackupManualTask(
    val id: String,
    val title: String,
    val type: String = "作业",
    val courseId: String? = null,
    val courseName: String = "",
    val dueEpochMs: Long? = null,
    val dueBucket: String = "week",
    val dueLabel: String = "",
    val dueExact: String = "",
    val detail: String = "",
    val localDone: Boolean = false
)

object BackupSerializer {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun exportJson(
        table: CourseTableEntity,
        periods: List<PeriodTimeEntity>,
        courses: List<CourseWithWeeks>,
        holidays: List<HolidayRuleEntity>,
        tasks: List<TaskEntity>,
        settings: AppSettings,
        scheduleTweaks: List<ScheduleTweakEntity> = emptyList()
    ): String {
        val payload = AppBackupPayload(
            exportedAt = LocalDate.now().toString(),
            table = BackupCourseTable(
                id = table.id,
                name = table.name,
                semesterCode = table.semesterCode,
                semesterStartDate = table.semesterStartDate,
                totalWeeks = table.totalWeeks,
                firstDayOfWeek = table.firstDayOfWeek,
                campusPreset = table.campusPreset
            ),
            periods = periods.map { BackupPeriod(it.number, it.startTime, it.endTime) },
            courses = courses.map { cw ->
                BackupCourse(
                    id = cw.course.id,
                    name = cw.course.name,
                    teacher = cw.course.teacher,
                    location = cw.course.location,
                    dayOfWeek = cw.course.dayOfWeek,
                    startSection = cw.course.startSection,
                    sectionSpan = cw.course.sectionSpan,
                    weeks = cw.weekNumbers,
                    colorKey = cw.course.colorKey,
                    remark = cw.course.remark,
                    displayPriority = cw.course.displayPriority
                )
            },
            holidays = holidays.map { BackupHoliday(it.id, it.date, it.type, it.name, it.sourceDayOfWeek) },
            manualTasks = tasks.filter { it.source == "manual" }.map {
                BackupManualTask(
                    id = it.id,
                    title = it.title,
                    type = it.type,
                    courseId = it.courseId,
                    courseName = it.courseName,
                    dueEpochMs = it.dueEpochMs,
                    dueBucket = it.dueBucket,
                    dueLabel = it.dueLabel,
                    dueExact = it.dueExact,
                    detail = it.detail,
                    localDone = it.localDone
                )
            },
            scheduleStyle = settings.scheduleStyle.copy(customBgUri = null),
            widgetStyle = settings.widgetStyle,
            campusCards = settings.campusCards,
            showWeekend = settings.showWeekend,
            showNonCurrentWeek = settings.showNonCurrentWeek,
            appIcon = settings.appIcon,
            themePalette = settings.themePalette,
            customThemeSeedHex = settings.customThemeSeedHex,
            themeChromaPercent = settings.themeChromaPercent,
            themeStyle = settings.themeStyle,
            themeContrast = settings.themeContrast,
            amoledPureBlack = settings.amoledPureBlack,
            liveNotify = settings.liveNotify.copy(customLargeIconPath = null),
            scheduleTweaks = scheduleTweaks.map { tw ->
                BackupScheduleTweak(
                    id = tw.id,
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
            },
            showStudentInfo = settings.showStudentInfo,
            maskStudentInfo = settings.maskStudentInfo,
            enabledLearningPlatforms = settings.enabledLearningPlatforms,
            startTab = settings.startTab,
            themeMode = settings.themeMode
        )
        return json.encodeToString(payload)
    }

    fun parseJson(raw: String): AppBackupPayload = json.decodeFromString(raw)

    fun toCoursePairs(tableId: String, items: List<BackupCourse>): List<Pair<CourseEntity, List<Int>>> =
        items.map { bc ->
            CourseEntity(
                id = bc.id,
                tableId = tableId,
                name = bc.name,
                teacher = bc.teacher,
                location = bc.location,
                dayOfWeek = bc.dayOfWeek.coerceIn(1, 7),
                startSection = bc.startSection.coerceIn(1, 12),
                sectionSpan = bc.sectionSpan.coerceIn(1, 4),
                colorKey = bc.colorKey,
                remark = bc.remark,
                displayPriority = bc.displayPriority.coerceAtLeast(0)
            ) to bc.weeks.distinct().filter { it >= 1 }.sorted()
        }
}

object IcsExporter {
    private val icsDateFmt = DateTimeFormatter.ofPattern("yyyyMMdd")

    fun buildIcs(
        table: CourseTableEntity,
        periods: List<PeriodTimeEntity>,
        courses: List<CourseWithWeeks>,
        holidays: List<HolidayRuleEntity> = emptyList()
    ): String {
        val baseMonday = runCatching {
            table.semesterStartDate?.let { LocalDate.parse(it).with(DayOfWeek.MONDAY) }
        }.getOrNull() ?: LocalDate.now().with(DayOfWeek.MONDAY)
        val periodMap = periods.associateBy { it.number }
        val holidayByDate = holidays.associateBy { it.date }

        val sb = StringBuilder()
        sb.appendLine("BEGIN:VCALENDAR")
        sb.appendLine("VERSION:2.0")
        sb.appendLine("PRODID:-//WustCampus//Android//ZH")
        sb.appendLine("CALSCALE:GREGORIAN")
        sb.appendLine("X-WR-CALNAME:${escapeIcs(table.name)}")

        fun appendEvent(c: CourseEntity, date: LocalDate, week: Int) {
            val startHm = periodMap[c.startSection]?.startTime ?: "08:20"
            val endHm = periodMap[c.startSection + c.sectionSpan - 1]?.endTime ?: "10:00"
            val startCompact = startHm.replace(":", "") + "00"
            val endCompact = endHm.replace(":", "") + "00"
            val dStr = date.format(icsDateFmt)
            sb.appendLine("BEGIN:VEVENT")
            sb.appendLine("UID:${c.id}-${dStr}@wust.campus")
            sb.appendLine("DTSTART;TZID=Asia/Shanghai:${dStr}T$startCompact")
            sb.appendLine("DTEND;TZID=Asia/Shanghai:${dStr}T$endCompact")
            sb.appendLine("SUMMARY:${escapeIcs(c.name)}")
            if (c.location.isNotBlank()) sb.appendLine("LOCATION:${escapeIcs(c.location)}")
            val desc = listOfNotNull(
                c.teacher.takeIf { it.isNotBlank() }?.let { "教师：$it" },
                "第 $week 周 · 第 ${c.startSection}-${c.startSection + c.sectionSpan - 1} 节"
            ).joinToString("\\n")
            sb.appendLine("DESCRIPTION:${escapeIcs(desc)}")
            sb.appendLine("END:VEVENT")
        }

        for (cw in courses) {
            val c = cw.course
            for (week in cw.weekNumbers) {
                val date = baseMonday.plusWeeks((week - 1).toLong()).plusDays((c.dayOfWeek - 1).toLong())
                val rule = holidayByDate[date.toString()]
                // 放假停课日或已按其他星期覆盖的补课日不重复导出原星期课程
                if (rule?.type == "rest" || rule?.type == "makeup") continue
                appendEvent(c, date, week)
            }
        }

        // 兼容旧版「按星期补课」规则导出
        val totalWeeks = table.totalWeeks.coerceAtLeast(1)
        for (rule in holidays) {
            if (rule.type != "makeup") continue
            val srcDow = rule.sourceDayOfWeek?.takeIf { it in 1..7 } ?: continue
            val date = runCatching { LocalDate.parse(rule.date) }.getOrNull() ?: continue
            val diffDays = java.time.temporal.ChronoUnit.DAYS.between(baseMonday, date)
            if (diffDays < 0L) continue
            val week = (diffDays / 7L).toInt() + 1
            if (week !in 1..totalWeeks) continue
            courses.filter { it.course.dayOfWeek == srcDow && week in it.weekNumbers }
                .forEach { cw -> appendEvent(cw.course, date, week) }
        }

        sb.appendLine("END:VCALENDAR")
        return sb.toString()
    }

    private fun escapeIcs(s: String): String =
        s.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace("\n", "\\n")
}
