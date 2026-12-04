package cn.wust.campus.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "course_tables")
data class CourseTableEntity(
    @PrimaryKey val id: String,
    val name: String,
    val semesterCode: String = "2026-2027-1",
    val semesterStartDate: String? = null, // YYYY-MM-DD (Monday of Week 1)
    val totalWeeks: Int = 20,
    val firstDayOfWeek: Int = 1, // 1 = Monday, 7 = Sunday
    val campusPreset: String = "huangjiahu",
    val remark: String = ""
)

@Entity(
    tableName = "courses",
    foreignKeys = [
        ForeignKey(
            entity = CourseTableEntity::class,
            parentColumns = ["id"],
            childColumns = ["tableId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("tableId")]
)
data class CourseEntity(
    @PrimaryKey val id: String,
    val tableId: String,
    val name: String,
    val teacher: String = "",
    val location: String = "",
    val dayOfWeek: Int, // 1..7 (Mon..Sun)
    val startSection: Int, // 1..12
    val sectionSpan: Int, // 1..4
    val colorKey: String = "mint",
    val className: String = "",
    val remark: String = "",
    val displayPriority: Int = 0
)

@Entity(
    tableName = "course_weeks",
    primaryKeys = ["courseId", "weekNumber"],
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("courseId")]
)
data class CourseWeekEntity(
    val courseId: String,
    val weekNumber: Int
)

data class CourseWithWeeks(
    @Embedded val course: CourseEntity,
    @Relation(parentColumn = "id", entityColumn = "courseId")
    val weeks: List<CourseWeekEntity>,
    @Relation(parentColumn = "id", entityColumn = "courseId")
    val bindings: List<CourseBindingEntity>
) {
    val weekNumbers: List<Int>
        get() = weeks.map { it.weekNumber }.distinct().sorted()
}

@Entity(tableName = "period_times")
data class PeriodTimeEntity(
    @PrimaryKey val number: Int, // 1..12
    val startTime: String,       // HH:mm
    val endTime: String          // HH:mm
)

@Entity(tableName = "holiday_rules")
data class HolidayRuleEntity(
    @PrimaryKey val id: String,
    val date: String, // YYYY-MM-DD
    val type: String, // "rest" | "makeup"
    val name: String,
    val sourceDayOfWeek: Int? = null // 1..7 when type == "makeup"
)

@Entity(
    tableName = "schedule_tweaks",
    foreignKeys = [
        ForeignKey(
            entity = CourseTableEntity::class,
            parentColumns = ["id"],
            childColumns = ["tableId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("tableId"), Index("tweakedCourseId")]
)
data class ScheduleTweakEntity(
    @PrimaryKey val id: String,
    val tableId: String,
    val kind: String, // "single_move" | "single_cancel" | "day_move"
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
    val mode: String = "move", // "move" | "cancel" | "merge" | "overwrite" | "exchange"
    val snapshotJson: String = "",
    val createdAtMs: Long = 0L
)

@Entity(tableName = "grades")
data class GradeEntity(
    @PrimaryKey val id: String,
    val term: String,
    val courseCode: String,
    val courseName: String,
    val groupName: String = "",
    val score: String,
    val scoreFlag: String = "",
    val credit: Double,
    val totalHours: String = "",
    val gradePoint: Double,
    val retakeTerm: String = "",
    val assessmentMode: String = "",
    val examNature: String = "",
    val courseNature: String = "",
    val generalCategory: String = ""
)

@Entity(tableName = "exams")
data class ExamEntity(
    @PrimaryKey val id: String,
    val term: String,
    val courseCode: String,
    val courseName: String,
    val sessionName: String = "",
    val weekText: String = "",
    val weekdayText: String = "",
    val sectionText: String = "",
    val timeText: String = "",
    val seatNumber: String = "",
    val room: String = "",
    val campus: String = ""
)

@Entity(tableName = "lab_courses")
data class LabCourseEntity(
    @PrimaryKey val id: String,
    val term: String,
    val code: String,
    val name: String,
    val teacher: String = "",
    val scheduleText: String = "",
    val labRoom: String = "",
    val hours: String = "",
    val credit: String = "",
    val category: String = "booked" // "booked" | "open"
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey val id: String,
    val source: String, // "chaoxing" | "xigee" | "yuketang" | "zhihuishu" | "manual"
    val type: String,   // "作业" | "实验" | "测验"
    val title: String,
    val courseId: String? = null,
    val courseName: String = "",
    val remoteCourseId: String? = null,
    val dueEpochMs: Long? = null,
    val dueBucket: String = "week", // "urgent" | "week" | "done"
    val dueLabel: String = "",
    val dueExact: String = "",
    val detail: String = "",
    val originUrl: String = "",
    val platformStatus: String = "unsubmitted", // "unsubmitted" | "submitted" | "manual"
    val localDone: Boolean = false
)

@Entity(
    tableName = "course_bindings",
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("courseId"), Index(value = ["remoteCourseId"], unique = true)]
)
data class CourseBindingEntity(
    @PrimaryKey val id: String,
    val courseId: String,
    val source: String,
    val remoteCourseId: String,
    val remoteCourseName: String,
    val isManual: Boolean = false
)

@Entity(tableName = "remote_platform_courses")
data class RemotePlatformCourseEntity(
    @PrimaryKey val id: String,
    val source: String,
    val remoteName: String,
    val teacher: String = "",
    val courseUrl: String = "",
    val termCode: String = "",
    val isEnded: Boolean = false,
    val isArchived: Boolean = false
)

@Entity(tableName = "platform_accounts")
data class PlatformAccountEntity(
    @PrimaryKey val id: String, // "wust" | "chaoxing" | "xigee" | "yuketang" | "zhihuishu"
    val displayName: String,
    val shortName: String,
    val status: String = "unlinked", // "unlinked" | "connected" | "expired"
    val accountMask: String = "",
    val lastSyncText: String = "未登录",
    val coursesCount: Int = 0
)

@Entity(tableName = "academic_progress")
data class AcademicProgressEntity(
    @PrimaryKey val id: String = "main",
    val reminderText: String = "",
    val termCount: Int = 0,
    val completedCourseCount: Int = 0,
    val completedCredits: Double = 0.0,
    val avgTermCredits: Double = 0.0,
    val failedCourseCount: Int = 0,
    val failedCredits: Double = 0.0,
    val unselectedCourseCount: Int = 0,
    val unselectedCredits: Double = 0.0,
    val unearnedRequiredCount: Int = 0,
    val unearnedRequiredCredits: Double = 0.0,
    val creditCategoriesJson: String = "[]",
    val generalCategoriesJson: String = "[]",
    val planCoursesJson: String = "[]",
    val updatedAtMs: Long = 0L
)

@Entity(tableName = "level_exams")
data class LevelExamEntity(
    @PrimaryKey val id: String,
    val examName: String,
    val writtenScore: String = "",
    val labScore: String = "",
    val totalScore: String = "",
    val writtenLevel: String = "",
    val labLevel: String = "",
    val totalLevel: String = "",
    val examDate: String = ""
)

@Entity(tableName = "portal_notices")
data class PortalNoticeEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String = "",
    val dateText: String = "",
    val detail: String = ""
)
