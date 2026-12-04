package cn.wust.campus.portal

import java.util.Locale

enum class WustSyncFocus {
    GENERAL,
    EXAMS,
    GRADES,
    MAJOR_PROGRESS
}

/**
 * 按触发场景聚焦的武科大教务同步文案（遵循 UX Writer 策略：问什么答什么，绝不在考试/成绩页答非所问提示「已导入 xx 门课程」）。
 */
object WustSyncFeedback {

    fun webLoginHint(focus: WustSyncFocus): String = when (focus) {
        WustSyncFocus.EXAMS -> "登录后自动同步考试安排"
        WustSyncFocus.GRADES -> "登录后自动同步成绩与绩点"
        WustSyncFocus.MAJOR_PROGRESS -> "登录后自动同步主修进度"
        WustSyncFocus.GENERAL -> "登录后自动导入课表、成绩、主修进度与考试安排"
    }

    fun loginStartedMessage(focus: WustSyncFocus): String = when (focus) {
        WustSyncFocus.EXAMS -> "已登录教务，正在同步考试安排..."
        WustSyncFocus.GRADES -> "已登录教务，正在同步成绩与绩点..."
        WustSyncFocus.MAJOR_PROGRESS -> "已登录教务，正在同步主修进度..."
        WustSyncFocus.GENERAL -> "已登录教务，正在导入课表、成绩与考试安排..."
    }

    fun sessionExpiredReloginMessage(focus: WustSyncFocus): String = when (focus) {
        WustSyncFocus.EXAMS -> "教务连接已过期，请重新登录以同步考试安排"
        WustSyncFocus.GRADES -> "教务连接已过期，请重新登录以同步成绩"
        WustSyncFocus.MAJOR_PROGRESS -> "教务连接已过期，请重新登录以同步主修进度"
        WustSyncFocus.GENERAL -> "教务连接已断开，本地数据已保留"
    }

    fun syncCompletedMessage(
        focus: WustSyncFocus,
        result: WustFullSyncResult,
        courseCount: Int,
        campusDisplayName: String
    ): String = when (focus) {
        WustSyncFocus.EXAMS -> when {
            !result.examsFetched -> "未获取到考试安排，请稍后重试"
            result.exams.isEmpty() -> "已同步，教务暂未发布考试安排"
            else -> "已同步 ${result.exams.size} 场考试安排"
        }

        WustSyncFocus.GRADES -> when {
            !result.gradesFetched -> "未获取到成绩单，请稍后重试"
            result.grades.isEmpty() -> "已同步，教务暂无成绩记录"
            else -> "已同步 ${result.grades.size} 门课程成绩"
        }

        WustSyncFocus.MAJOR_PROGRESS -> {
            val summary = result.academicProgress?.summary
            if (!result.progressFetched || summary == null) {
                "未获取到主修进度，请稍后重试"
            } else {
                "已同步主修进度（已修 ${String.format(Locale.US, "%.1f", summary.completedCredits)} 学分）"
            }
        }

        WustSyncFocus.GENERAL -> "已导入 $courseCount 门课程（$campusDisplayName）"
    }

    /**
     * 当从「成绩与绩点」「考试安排」「主修进度」子页触发教务同步，且本地已有非示例真实课程时，
     * 仅更新对应学业数据而不整表重写课表，避免无意触碰用户的本地调休、自建课与重课展示优先级。
     */
    fun shouldOverwriteSchedule(
        focus: WustSyncFocus,
        existingCourseIds: Collection<String>
    ): Boolean {
        if (focus == WustSyncFocus.GENERAL) return true
        val hasRealCourses = existingCourseIds.any { id ->
            val trimmed = id.trim()
            trimmed.isNotEmpty() && !trimmed.startsWith("sample_")
        }
        return !hasRealCourses
    }
}
