package cn.wust.campus.data.prefs

import java.net.URLEncoder

/**
 * 社区交流、开源仓库与推广分享的单一配置源（SSOT）。
 * 正式公开前只需在此填入官方 QQ 群号 / 加群 key / QQ 频道链接 / 发布页地址，
 * 无需修改任何界面代码即可自动启用对应跳转与分享文案。
 */
data class CommunityLinksConfig(
    /** 自有官方网站地址（例如 "https://xiaoke.example.org"；配置后优先作为分享与下载主入口） */
    val websiteUrl: String = "https://xiaoke.xiaokeopen.com/",
    /** 官方 QQ 群号（例如 "123456789"；留空表示尚未公开） */
    val qqGroupNumber: String = "",
    /** 腾讯 QQ 群一键加群组件 key（在 qun.qq.com 获取；留空时自动降级为群号名片或复制群号） */
    val qqGroupJoinKey: String = "",
    /** 官方 QQ 频道邀请链接（例如 "https://pd.qq.com/s/..."；留空时界面自动隐藏该入口） */
    val qqChannelUrl: String = "",
    /** 公开源码（Open-Core 基础版）仓库地址 */
    val githubRepoUrl: String = "https://github.com/yuammi/xiaoke",
    /** 独立问题反馈页地址（默认留空，自动引导至官方 QQ 群交流反馈） */
    val issuesUrl: String = "https://github.com/yuammi/xiaoke/issues",
    /** 可选高速下载页地址（留空时优先使用 websiteUrl） */
    val releaseDownloadUrl: String = ""
)

object AppCommunityConfig {
    val current: CommunityLinksConfig = CommunityLinksConfig()
}

sealed interface CommunityAction {
    data class OpenUri(
        val primaryUri: String,
        val fallbackCopyText: String,
        val fallbackCopiedMessage: String
    ) : CommunityAction

    data class ComingSoon(val message: String) : CommunityAction
}

object CommunityActionResolver {

    fun websiteSubtitle(config: CommunityLinksConfig = AppCommunityConfig.current): String {
        val url = config.websiteUrl.trim()
        if (url.isBlank()) return "即将开放"
        return url.removePrefix("https://").removePrefix("http://").trimEnd('/')
    }

    fun qqGroupSubtitle(config: CommunityLinksConfig = AppCommunityConfig.current): String = when {
        config.qqGroupNumber.isNotBlank() -> "群号 ${config.qqGroupNumber.trim()}"
        config.qqGroupJoinKey.isNotBlank() -> "点击加入交流群"
        else -> "即将开放"
    }

    fun qqChannelSubtitle(config: CommunityLinksConfig = AppCommunityConfig.current): String =
        if (config.qqChannelUrl.isNotBlank()) "版本动态与交流讨论" else "即将开放"

    fun feedbackSubtitle(config: CommunityLinksConfig = AppCommunityConfig.current): String = when {
        config.issuesUrl.isNotBlank() -> "提交问题反馈与建议"
        config.qqGroupNumber.isNotBlank() || config.qqGroupJoinKey.isNotBlank() -> "在官方 QQ 群反馈问题与建议"
        else -> "加群反馈通道即将开放"
    }

    fun shareSubtitle(config: CommunityLinksConfig = AppCommunityConfig.current): String {
        val hasGroup = config.qqGroupNumber.isNotBlank()
        val hasChannel = config.qqChannelUrl.isNotBlank()
        return when {
            hasGroup && hasChannel -> "发送官网链接、QQ 群与交流频道给身边同学"
            hasGroup -> "发送下载链接与群号给身边同学"
            hasChannel -> "发送官网与交流频道给身边同学"
            else -> "发送官网下载链接给身边同学"
        }
    }

    fun githubSubtitle(config: CommunityLinksConfig = AppCommunityConfig.current): String {
        val url = config.githubRepoUrl.trim()
        if (url.isBlank()) return "即将开放"
        return url.removePrefix("https://").removePrefix("http://").trimEnd('/')
    }

    fun resolveWebsite(config: CommunityLinksConfig = AppCommunityConfig.current): CommunityAction {
        val url = config.websiteUrl.trim()
        if (url.isBlank()) {
            return CommunityAction.ComingSoon("官方网站即将开放")
        }
        return CommunityAction.OpenUri(
            primaryUri = url,
            fallbackCopyText = url,
            fallbackCopiedMessage = "已复制官方网站地址"
        )
    }

    fun resolveQqGroup(config: CommunityLinksConfig = AppCommunityConfig.current): CommunityAction {
        val key = config.qqGroupJoinKey.trim()
        val groupNo = config.qqGroupNumber.trim()
        if (key.isNotBlank()) {
            val inner = "http://qm.qq.com/cgi-bin/qm/qr?from=app&p=android&jump_from=webapi&k=$key"
            val encoded = URLEncoder.encode(inner, Charsets.UTF_8.name())
            val deepLink = "mqqopensdkapi://bizAgent/qm/qr?url=$encoded"
            val copyVal = groupNo.ifBlank { "https://qm.qq.com/q/$key" }
            val copyMsg = if (groupNo.isNotBlank()) {
                "已复制 QQ 群号 $groupNo，可在 QQ 搜索加入"
            } else {
                "已复制加群链接，可在 QQ 中打开"
            }
            return CommunityAction.OpenUri(deepLink, copyVal, copyMsg)
        }
        if (groupNo.isNotBlank()) {
            val deepLink = "mqqapi://card/show_pslcard?src_type=internal&version=1&card_type=group&uin=$groupNo"
            return CommunityAction.OpenUri(
                primaryUri = deepLink,
                fallbackCopyText = groupNo,
                fallbackCopiedMessage = "已复制 QQ 群号 $groupNo，可在 QQ 搜索加入"
            )
        }
        return CommunityAction.ComingSoon("官方 QQ 群即将开放")
    }

    fun resolveQqChannel(config: CommunityLinksConfig = AppCommunityConfig.current): CommunityAction {
        val url = config.qqChannelUrl.trim()
        if (url.isBlank()) {
            return CommunityAction.ComingSoon("官方 QQ 频道即将开放")
        }
        return CommunityAction.OpenUri(
            primaryUri = url,
            fallbackCopyText = url,
            fallbackCopiedMessage = "已复制 QQ 频道链接"
        )
    }

    fun resolveGithubRepo(config: CommunityLinksConfig = AppCommunityConfig.current): CommunityAction {
        val url = config.githubRepoUrl.trim()
        if (url.isBlank()) {
            return CommunityAction.ComingSoon("公开源码仓库即将开放")
        }
        return CommunityAction.OpenUri(
            primaryUri = url,
            fallbackCopyText = url,
            fallbackCopiedMessage = "已复制公开源码仓库地址"
        )
    }

    fun resolveIssues(config: CommunityLinksConfig = AppCommunityConfig.current): CommunityAction {
        val url = config.issuesUrl.trim()
        if (url.isBlank()) {
            return CommunityAction.ComingSoon("反馈入口即将开放")
        }
        return CommunityAction.OpenUri(
            primaryUri = url,
            fallbackCopyText = url,
            fallbackCopiedMessage = "已复制反馈页地址"
        )
    }

    fun resolveFeedback(config: CommunityLinksConfig = AppCommunityConfig.current): CommunityAction {
        if (config.issuesUrl.isNotBlank()) {
            return resolveIssues(config)
        }
        if (config.qqGroupNumber.isNotBlank() || config.qqGroupJoinKey.isNotBlank()) {
            return resolveQqGroup(config)
        }
        return CommunityAction.ComingSoon("官方 QQ 群即将开放")
    }

    fun buildShareText(
        config: CommunityLinksConfig = AppCommunityConfig.current,
        versionName: String = ""
    ): String {
        val lines = mutableListOf<String>()
        val verSuffix = versionName.trim().takeIf { it.isNotBlank() }?.let { "（v$it）" }.orEmpty()
        lines += "推荐武科大课表与待办工具「小科」$verSuffix：同步武科大教务课表、成绩与考试，统一管理课程提醒与作业待办。"
        val officialSite = config.releaseDownloadUrl.trim().ifBlank { config.websiteUrl.trim() }
        if (officialSite.isNotBlank()) {
            lines += "下载与介绍：$officialSite"
        } else if (config.githubRepoUrl.isNotBlank()) {
            lines += "开源地址：${config.githubRepoUrl.trim()}"
        }
        if (config.qqGroupNumber.isNotBlank()) {
            lines += "官方 QQ 群：${config.qqGroupNumber.trim()}"
        }
        if (config.qqChannelUrl.isNotBlank()) {
            lines += "官方 QQ 频道：${config.qqChannelUrl.trim()}"
        }
        return lines.joinToString("\n")
    }
}
