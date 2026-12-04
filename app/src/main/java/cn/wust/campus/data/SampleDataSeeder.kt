package cn.wust.campus.data

import cn.wust.campus.data.db.CourseBindingEntity
import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseTableEntity
import cn.wust.campus.data.db.ExamEntity
import cn.wust.campus.data.db.GradeEntity
import cn.wust.campus.data.db.HolidayRuleEntity
import cn.wust.campus.data.db.LabCourseEntity
import cn.wust.campus.data.db.PlatformAccountEntity
import cn.wust.campus.data.db.RemotePlatformCourseEntity
import cn.wust.campus.data.db.TaskEntity
import cn.wust.campus.data.prefs.WustCampusPresets

/**
 * 纯合成占位示例数据，仅在用户主动点击「载入示例课表」时写入，
 * 绝不含任何真实学生信息或外部采集数据。
 */
object SampleDataSeeder {
    fun defaultPlatforms(): List<PlatformAccountEntity> =
        cn.wust.campus.platforms.PlatformCatalog.defaultAccounts()

    fun defaultTable(): CourseTableEntity = CourseTableEntity(
        id = "default-2026-fall",
        name = "2026-2027-1 主课表",
        semesterCode = "2026-2027-1",
        semesterStartDate = "2026-09-07",
        totalWeeks = 20,
        firstDayOfWeek = 1,
        campusPreset = WustCampusPresets.HUANGJIAHU
    )

    fun syntheticRemark(): String = listOf(
        "工程实践实训（示例） 示例教师 H 17-18周",
        "创新创业基础（示例） 线上慕课 1-16周"
    ).joinToString("\n")

    fun syntheticCourses(tableId: String): List<Pair<CourseEntity, List<Int>>> = listOf(
        CourseEntity("sample_os", tableId, "操作系统", "示例教师 A", "教一 1205", 3, 5, 2, "mint") to (1..16).toList(),
        CourseEntity("sample_net", tableId, "计算机网络", "示例教师 B", "教三 3103", 3, 1, 2, "blue") to (1..16).toList(),
        CourseEntity("sample_math", tableId, "概率论与数理统计", "示例教师 C", "教一 1104", 1, 1, 2, "green") to (1..16).toList(),
        CourseEntity("sample_db", tableId, "数据库原理", "示例教师 D", "教八 8104", 2, 7, 2, "pink") to (1..16).toList(),
        CourseEntity("sample_ethics", tableId, "工程伦理", "示例教师 E", "教一 1102", 4, 5, 2, "green") to (1..8).toList(),
        CourseEntity("sample_ai", tableId, "人工智能基础", "示例教师 F", "教三 3205", 4, 5, 2, "blue") to (9..16).toList(),
        CourseEntity("sample_hist", tableId, "科技史通识", "示例教师 G", "教一 1402", 5, 9, 2, "purple") to (4..14 step 2).toList()
    )

    fun syntheticRemoteCourses(): List<RemotePlatformCourseEntity> = listOf(
        RemotePlatformCourseEntity("rc_xigee_os", "xigee", "操作系统内核实验（示例）", "示例教师 A"),
        RemotePlatformCourseEntity("rc_cx_os", "chaoxing", "操作系统原理（示例）", "示例教师 A"),
        RemotePlatformCourseEntity("rc_cx_net", "chaoxing", "计算机网络（示例）", "示例教师 B"),
        RemotePlatformCourseEntity("rc_ykt_net", "yuketang", "计网理论课（示例）", "示例教师 B"),
        RemotePlatformCourseEntity("rc_cx_db", "chaoxing", "数据库原理（示例）", "示例教师 D")
    )

    fun syntheticBindings(): List<CourseBindingEntity> = listOf(
        CourseBindingEntity("b_os_xigee", "sample_os", "xigee", "rc_xigee_os", "操作系统内核实验（示例）", false),
        CourseBindingEntity("b_os_cx", "sample_os", "chaoxing", "rc_cx_os", "操作系统原理（示例）", false),
        CourseBindingEntity("b_net_cx", "sample_net", "chaoxing", "rc_cx_net", "计算机网络（示例）", false)
    )

    fun syntheticTasks(): List<TaskEntity> = listOf(
        TaskEntity(
            id = "sample_t1",
            source = "xigee",
            type = "实验",
            title = "实验三：多级反馈队列进程调度（示例）",
            courseId = "sample_os",
            courseName = "操作系统",
            remoteCourseId = "rc_xigee_os",
            dueBucket = "urgent",
            dueLabel = "剩 5 小时",
            dueExact = "今天 18:30 截止",
            detail = "提交源码包与测试截图。",
            platformStatus = "unsubmitted",
            localDone = false
        ),
        TaskEntity(
            id = "sample_t2",
            source = "chaoxing",
            type = "测验",
            title = "第 6 章 传输层课后测验（示例）",
            courseId = "sample_net",
            courseName = "计算机网络",
            remoteCourseId = "rc_cx_net",
            dueBucket = "urgent",
            dueLabel = "剩 10 小时",
            dueExact = "今晚 23:59 截止",
            detail = "限时 40 分钟。",
            platformStatus = "unsubmitted",
            localDone = false
        ),
        TaskEntity(
            id = "sample_t3",
            source = "manual",
            type = "作业",
            title = "提交纸质版实验预习报告（示例）",
            courseId = "sample_db",
            courseName = "数据库原理",
            dueBucket = "week",
            dueLabel = "明天 18:00",
            dueExact = "明天 18:00 截止",
            detail = "",
            platformStatus = "manual",
            localDone = false
        ),
        TaskEntity(
            id = "sample_t4",
            source = "chaoxing",
            type = "作业",
            title = "第 4 章 习题整理（示例）",
            courseId = "sample_math",
            courseName = "概率论与数理统计",
            dueBucket = "done",
            dueLabel = "平台已交",
            dueExact = "已提交",
            detail = "学习通已显示提交，等待教师批阅。",
            platformStatus = "submitted",
            localDone = false
        )
    )

    fun syntheticHolidays(): List<HolidayRuleEntity> = listOf(
        HolidayRuleEntity("sample_h1", "2026-10-01", "rest", "国庆放假", null)
    )

    fun syntheticGrades(): List<GradeEntity> = listOf(
        GradeEntity("sg_1", "2025-2026-2", "CS101", "数据结构（示例）", "", "92", "", 4.0, "64", 4.0, "", "考试", "正常考试", "必修"),
        GradeEntity("sg_2", "2025-2026-2", "CS102", "离散数学（示例）", "", "88", "", 3.5, "56", 3.7, "", "考试", "正常考试", "必修")
    )

    fun syntheticExams(): List<ExamEntity> = listOf(
        ExamEntity("se_1", "2026-2027-1", "CS201", "操作系统（示例）", "期末", "第 18 周", "周三", "1-2 节", "2027-01-06 08:30~10:30", "12", "教一 1205", "黄家湖校区")
    )

    fun syntheticLabs(): List<LabCourseEntity> = listOf(
        LabCourseEntity("sl_1", "2026-2027-1", "LAB01", "操作系统综合实验（示例）", "示例教师 A", "第 10-14 周 周五 5-6 节", "教三 3103", "16", "1.0", "booked")
    )

    fun syntheticRemoteCourseIds(): List<String> = syntheticRemoteCourses().map { it.id }
    fun syntheticBindingIds(): List<String> = syntheticBindings().map { it.id }
    fun syntheticTaskIds(): List<String> = syntheticTasks().map { it.id }
    fun syntheticHolidayIds(): List<String> = syntheticHolidays().map { it.id }
    fun syntheticGradeIds(): List<String> = syntheticGrades().map { it.id }
    fun syntheticExamIds(): List<String> = syntheticExams().map { it.id }
    fun syntheticLabIds(): List<String> = syntheticLabs().map { it.id }
}

