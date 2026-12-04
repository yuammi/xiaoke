package cn.wust.campus.platforms

import okhttp3.OkHttpClient

/**
 * 小科 Open-Core 公开源码基础版的学业平台占位实现（遵循 PolyForm Noncommercial 1.0.0 非商业协议）。
 *
 * 为规避商业教学平台协议风险并防止接口被第三方自动化脚本滥用，
 * 超星学习通、希冀、雨课堂、智慧树四款商业平台的网络解析模块不在公开源码仓库中提供。
 * 如需使用完整待办汇总能力，请前往小科官方网站下载官方签名的免费安装包。
 */
abstract class OpenCoreStubPlatformAdapter(
    override val platformId: String,
    override val displayName: String,
    override val loginUrl: String,
    override val cookieDomain: String
) : LearningPlatformAdapter {
    override val successUrlHints: List<String> = listOf(cookieDomain)

    override suspend fun syncReadOnly(
        cookie: String,
        context: PlatformSyncContext
    ): PlatformSyncResult = PlatformSyncResult.Failed(
        "公开源码基础版不含商业学习平台同步模块，请前往小科官网获取完整安装包"
    )
}

class ChaoxingAdapter(
    @Suppress("UNUSED_PARAMETER") httpClient: OkHttpClient
) : OpenCoreStubPlatformAdapter(
    platformId = PlatformCatalog.CHAOXING.id,
    displayName = PlatformCatalog.CHAOXING.displayName,
    loginUrl = PlatformCatalog.CHAOXING.fallbackWebUrl,
    cookieDomain = "chaoxing.com"
)

class XigeeAdapter(
    @Suppress("UNUSED_PARAMETER") httpClient: OkHttpClient
) : OpenCoreStubPlatformAdapter(
    platformId = PlatformCatalog.XIGEE.id,
    displayName = PlatformCatalog.XIGEE.displayName,
    loginUrl = PlatformCatalog.XIGEE.fallbackWebUrl,
    cookieDomain = "educg.net"
)

class YuketangAdapter(
    @Suppress("UNUSED_PARAMETER") httpClient: OkHttpClient
) : OpenCoreStubPlatformAdapter(
    platformId = PlatformCatalog.YUKETANG.id,
    displayName = PlatformCatalog.YUKETANG.displayName,
    loginUrl = PlatformCatalog.YUKETANG.fallbackWebUrl,
    cookieDomain = "yuketang.cn"
)

class ZhihuishuAdapter(
    @Suppress("UNUSED_PARAMETER") httpClient: OkHttpClient
) : OpenCoreStubPlatformAdapter(
    platformId = PlatformCatalog.ZHIHUISHU.id,
    displayName = PlatformCatalog.ZHIHUISHU.displayName,
    loginUrl = PlatformCatalog.ZHIHUISHU.fallbackWebUrl,
    cookieDomain = "zhihuishu.com"
)
