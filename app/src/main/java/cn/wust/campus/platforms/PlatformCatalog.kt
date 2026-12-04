package cn.wust.campus.platforms

import cn.wust.campus.data.db.PlatformAccountEntity
import cn.wust.campus.data.db.TaskEntity

/**
 * 平台元数据单一事实来源（Single Source of Truth）：
 * 统一定义教务与各学业平台的展示名、简称、原平台跳转按钮文案及展示顺序，
 * 同时驱动 LearningPlatformAdapter、TaskSemantics、SampleDataSeeder、TodayScreen 筛选栏与 ProfileScreen 排序。
 */
data class PlatformDescriptor(
    val id: String,
    val displayName: String,
    val shortName: String,
    val actionLabel: String,
    val displayOrder: Int,
    val isLearningPlatform: Boolean = true,
    val androidPackageNames: List<String> = emptyList(),
    val fallbackWebUrl: String = ""
)

object PlatformCatalog {
    val WUST = PlatformDescriptor(
        id = "wust",
        displayName = "武科大教务账号",
        shortName = "教务",
        actionLabel = "打开教务",
        displayOrder = -1,
        isLearningPlatform = false,
        androidPackageNames = emptyList(),
        fallbackWebUrl = "https://bkjx.wust.edu.cn/jsxsd/"
    )
    val CHAOXING = PlatformDescriptor(
        id = "chaoxing",
        displayName = "超星学习通",
        shortName = "学习通",
        actionLabel = "去学习通查看",
        displayOrder = 0,
        androidPackageNames = listOf("com.chaoxing.mobile"),
        fallbackWebUrl = "https://i.chaoxing.com/"
    )
    val XIGEE = PlatformDescriptor(
        id = "xigee",
        displayName = "希冀平台",
        shortName = "希冀",
        actionLabel = "去希冀提交",
        displayOrder = 1,
        androidPackageNames = emptyList(),
        fallbackWebUrl = "https://course.educg.net/"
    )
    val YUKETANG = PlatformDescriptor(
        id = "yuketang",
        displayName = "雨课堂",
        shortName = "雨课堂",
        actionLabel = "去雨课堂查看",
        displayOrder = 2,
        androidPackageNames = listOf("com.xuetangx.ykt"),
        fallbackWebUrl = "https://www.yuketang.cn/web"
    )
    val ZHIHUISHU = PlatformDescriptor(
        id = "zhihuishu",
        displayName = "智慧树",
        shortName = "智慧树",
        actionLabel = "去智慧树学习",
        displayOrder = 3,
        androidPackageNames = listOf("com.able.wisdomtree"),
        fallbackWebUrl = "https://www.zhihuishu.com/"
    )

    val learningPlatforms: List<PlatformDescriptor> = listOf(
        CHAOXING,
        XIGEE,
        YUKETANG,
        ZHIHUISHU
    ).sortedBy { it.displayOrder }

    val learningPlatformIds: Set<String> = learningPlatforms.map { it.id }.toSet()

    val allPlatforms: List<PlatformDescriptor> = listOf(WUST) + learningPlatforms

    private val byId: Map<String, PlatformDescriptor> = allPlatforms.associateBy { it.id }

    fun find(id: String): PlatformDescriptor? = byId[id]

    fun shortName(id: String): String = byId[id]?.shortName ?: "手动"

    fun actionLabel(id: String): String = byId[id]?.actionLabel ?: "标记完成"

    fun orderIndex(id: String): Int = byId[id]?.displayOrder ?: Int.MAX_VALUE

    /**
     * 过滤未知平台 ID，同时完整保留用户故意将所有学习平台全部关闭（emptySet）的选择。
     */
    fun sanitizeEnabledLearningPlatforms(ids: Set<String>): Set<String> =
        ids.filter { it in learningPlatformIds }.toSet()

    fun enabledLearningPlatforms(enabledIds: Set<String>): List<PlatformDescriptor> =
        learningPlatforms.filter { it.id in enabledIds }

    fun filterEnabledTasks(tasks: List<TaskEntity>, enabledIds: Set<String>): List<TaskEntity> =
        tasks.filter { it.source == "manual" || it.source in enabledIds }

    fun defaultAccounts(): List<PlatformAccountEntity> = allPlatforms.map { desc ->
        PlatformAccountEntity(
            id = desc.id,
            displayName = desc.displayName,
            shortName = desc.shortName,
            status = "unlinked",
            accountMask = "",
            lastSyncText = "未登录",
            coursesCount = 0
        )
    }
}
