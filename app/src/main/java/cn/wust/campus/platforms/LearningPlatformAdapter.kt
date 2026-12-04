package cn.wust.campus.platforms

import cn.wust.campus.data.db.RemotePlatformCourseEntity
import cn.wust.campus.data.db.TaskEntity

/**
 * 同步上下文：由编排层传入主课表当前学期、用户归档忽略集合与手动关联集合，
 * 便于各平台在拉取作业/考试列表前跳过往期与用户已忽略课程。
 */
data class PlatformSyncContext(
    val activeSemesterCode: String = "",
    val hidePastTermCourses: Boolean = true,
    val ignoredCourseIds: Set<String> = emptySet(),
    val manuallyBoundCourseIds: Set<String> = emptySet()
)

sealed interface PlatformSyncResult {
    data class Success(
        val remoteCourses: List<RemotePlatformCourseEntity>,
        val tasks: List<TaskEntity>
    ) : PlatformSyncResult

    data class SessionExpired(val reason: String) : PlatformSyncResult
    data class Failed(val reason: String) : PlatformSyncResult
}

/**
 * 学业平台纯只读同步适配器接口。
 * 绝对红线：
 * 1. 仅请求课程、作业、实验、考试的“列表页/概览查询接口”；
 * 2. 严禁请求任何会触发“开始考试 / 开始作答 / 计时 / 签到 / 提交 / 播放进度”的接口或链接。
 */
interface LearningPlatformAdapter {
    val platformId: String
    val displayName: String
    val shortName: String get() = PlatformCatalog.shortName(platformId)
    val actionLabel: String get() = PlatformCatalog.actionLabel(platformId)
    val displayOrder: Int get() = PlatformCatalog.orderIndex(platformId)
    val loginUrl: String
    val cookieDomain: String
    val cookieDomains: List<String> get() = listOf(cookieDomain)
    val successUrlHints: List<String>
    val blockedLoginHints: List<String> get() = emptyList()
    val requiredCookieKeys: List<String> get() = emptyList()
    val autoCaptureOnCookieOnly: Boolean get() = false
    val preferDesktopUa: Boolean get() = false

    suspend fun syncReadOnly(
        cookie: String,
        context: PlatformSyncContext = PlatformSyncContext()
    ): PlatformSyncResult
}
