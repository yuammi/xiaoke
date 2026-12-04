package cn.wust.campus.portal

import kotlinx.serialization.Serializable

data class ParsedWustCourse(
    val name: String,
    val teacher: String,
    val className: String,
    val location: String,
    val dayOfWeek: Int,
    val startSection: Int,
    val endSection: Int,
    val weeks: List<Int>
) {
    val sectionSpan: Int get() = (endSection - startSection + 1).coerceAtLeast(1)
}

data class ParsedWustSchedule(
    val selectedTerm: String,
    val availableTerms: List<String>,
    val timeModeOptions: List<Pair<String, String>>,
    val courses: List<ParsedWustCourse>,
    val remarkCourses: List<String>
)

data class ParsedTermWeekInfo(
    val currentWeek: Int,
    val totalWeeks: Int
)

data class ParsedStudentProfile(
    val name: String,
    val studentId: String
)

data class ParsedGrade(
    val term: String,
    val courseCode: String,
    val courseName: String,
    val groupName: String,
    val score: String,
    val scoreFlag: String,
    val credit: Double,
    val totalHours: String,
    val gradePoint: Double,
    val retakeTerm: String,
    val assessmentMode: String,
    val examNature: String,
    val courseNature: String,
    val generalCategory: String
)

data class ParsedExam(
    val term: String,
    val courseCode: String,
    val courseName: String,
    val sessionName: String,
    val weekText: String,
    val weekdayText: String,
    val sectionText: String,
    val timeText: String,
    val seatNumber: String,
    val room: String,
    val campus: String
)

data class ParsedLabCourse(
    val code: String,
    val name: String,
    val teacher: String,
    val scheduleText: String,
    val labRoom: String,
    val hours: String,
    val credit: String,
    val category: String
)

@Serializable
enum class PlanCourseStatus {
    COMPLETED,
    IN_PROGRESS,
    FAILED,
    UNEARNED
}

@Serializable
data class ParsedProgressSummary(
    val termCount: Int = 0,
    val completedCourseCount: Int = 0,
    val completedCredits: Double = 0.0,
    val avgTermCredits: Double = 0.0,
    val failedCourseCount: Int = 0,
    val failedCredits: Double = 0.0,
    val unselectedCourseCount: Int = 0,
    val unselectedCredits: Double = 0.0,
    val unearnedRequiredCount: Int = 0,
    val unearnedRequiredCredits: Double = 0.0
)

@Serializable
data class ParsedCreditRequirement(
    val nature: String,
    val attribute: String = "",
    val requiredCredits: Double = 0.0,
    val earnedCredits: Double = 0.0
)

@Serializable
data class ParsedGeneralCategoryCredit(
    val category: String,
    val requiredCredits: Double = 0.0,
    val earnedCredits: Double = 0.0
)

@Serializable
data class ParsedPlanCourse(
    val term: String,
    val courseCode: String,
    val courseName: String,
    val credits: Double = 0.0,
    val courseNature: String = "",
    val courseAttribute: String = "",
    val statusText: String = "",
    val statusKind: PlanCourseStatus = PlanCourseStatus.UNEARNED
)

data class ParsedAcademicProgress(
    val reminderText: String = "",
    val summary: ParsedProgressSummary = ParsedProgressSummary(),
    val creditCategories: List<ParsedCreditRequirement> = emptyList(),
    val generalCategories: List<ParsedGeneralCategoryCredit> = emptyList(),
    val planCourses: List<ParsedPlanCourse> = emptyList()
)

data class ParsedLevelExam(
    val examName: String,
    val writtenScore: String = "",
    val labScore: String = "",
    val totalScore: String = "",
    val writtenLevel: String = "",
    val labLevel: String = "",
    val totalLevel: String = "",
    val examDate: String = ""
)

data class ParsedPortalNotice(
    val id: String,
    val title: String,
    val category: String,
    val dateText: String = "",
    val detail: String = ""
)

data class GpaSummary(
    val totalCredits: Double,
    val weightedAverageScore: Double,
    val weightedGpa: Double
)

/**
 * 按规范化课程名稳定分配课表色卡：同一门课在不同星期/节次复用同一颜色，不同课程顺次轮换。
 */
object WustCourseColorAssigner {
    fun assignColorKey(
        courseName: String,
        paletteKeys: List<String>,
        assignedByName: MutableMap<String, String>
    ): String {
        val fallback = paletteKeys.firstOrNull() ?: "blue"
        val normalized = courseName.trim().lowercase(java.util.Locale.ROOT)
        if (normalized.isBlank() || paletteKeys.isEmpty()) return fallback
        return assignedByName.getOrPut(normalized) {
            paletteKeys[assignedByName.size % paletteKeys.size]
        }
    }
}

/**
 * 教务同步防误清守卫：当同学期本地已有真实课程（非示例课）时，
 * 拒绝被意外返回的 0 课 + 0 备注空页直接覆盖。
 */
object WustSyncSafetyGuard {
    fun shouldBlockEmptyOverwrite(
        existingCourseIds: List<String>,
        existingSemester: String,
        incomingSemester: String,
        incomingCourseCount: Int,
        incomingRemarkCount: Int
    ): Boolean {
        if (incomingCourseCount > 0 || incomingRemarkCount > 0) return false
        val hasRealExisting = existingCourseIds.any { !it.startsWith("sample_") }
        if (!hasRealExisting) return false
        val sameSemester = incomingSemester.isBlank() ||
            existingSemester.isBlank() ||
            incomingSemester.equals(existingSemester, ignoreCase = true)
        return sameSemester
    }
}
