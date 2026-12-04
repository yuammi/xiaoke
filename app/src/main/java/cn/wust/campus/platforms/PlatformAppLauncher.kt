package cn.wust.campus.platforms

import android.content.Context
import android.content.Intent
import android.net.Uri

sealed class PlatformLaunchTarget {
    data class App(
        val packageName: String,
        val fallbackUrl: String?
    ) : PlatformLaunchTarget()

    data class Web(val url: String) : PlatformLaunchTarget()

    data object Unavailable : PlatformLaunchTarget()
}

enum class PlatformLaunchOutcome {
    LAUNCHED_APP,
    LAUNCHED_WEB,
    FAILED
}

/**
 * 纯 Kotlin 跳转目标解析器（零 Android 依赖）：
 * 1. 若任务所属平台存在官方 Android 客户端且已安装，优先拉起对应 App；
 * 2. 若未安装客户端或平台仅提供网页版（如希冀），自动回退到任务原链接或平台首页；
 * 3. 手动待办且无有效 http(s) 链接时返回 Unavailable。
 */
object PlatformLaunchResolver {
    fun resolveWebUrl(source: String, originUrl: String): String? {
        val explicit = originUrl.trim().takeIf { it.startsWith("http://") || it.startsWith("https://") }
        if (explicit != null) return explicit
        val fallback = PlatformCatalog.find(source)?.fallbackWebUrl?.trim().orEmpty()
        return fallback.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }

    fun resolve(
        source: String,
        originUrl: String,
        isPackageInstalled: (String) -> Boolean
    ): PlatformLaunchTarget {
        val desc = PlatformCatalog.find(source)
        val safeWebUrl = resolveWebUrl(source, originUrl)
        val installedPkg = desc?.androidPackageNames.orEmpty().firstOrNull { pkg ->
            pkg.isNotBlank() && isPackageInstalled(pkg)
        }
        if (installedPkg != null) {
            return PlatformLaunchTarget.App(
                packageName = installedPkg,
                fallbackUrl = safeWebUrl
            )
        }
        if (safeWebUrl != null) {
            return PlatformLaunchTarget.Web(safeWebUrl)
        }
        return PlatformLaunchTarget.Unavailable
    }
}

object PlatformAppLauncher {
    fun resolveForContext(
        context: Context,
        source: String,
        originUrl: String
    ): PlatformLaunchTarget {
        val pm = context.packageManager
        return PlatformLaunchResolver.resolve(source, originUrl) { pkg ->
            runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        }
    }

    fun launchTaskPlatform(
        context: Context,
        source: String,
        originUrl: String
    ): PlatformLaunchOutcome {
        return when (val target = resolveForContext(context, source, originUrl)) {
            is PlatformLaunchTarget.App -> {
                val appIntent = runCatching {
                    context.packageManager.getLaunchIntentForPackage(target.packageName)
                }.getOrNull()
                if (appIntent != null) {
                    appIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val launched = runCatching { context.startActivity(appIntent) }.isSuccess
                    if (launched) return PlatformLaunchOutcome.LAUNCHED_APP
                }
                if (openWebUrl(context, target.fallbackUrl)) {
                    PlatformLaunchOutcome.LAUNCHED_WEB
                } else {
                    PlatformLaunchOutcome.FAILED
                }
            }

            is PlatformLaunchTarget.Web -> {
                if (openWebUrl(context, target.url)) {
                    PlatformLaunchOutcome.LAUNCHED_WEB
                } else {
                    PlatformLaunchOutcome.FAILED
                }
            }

            PlatformLaunchTarget.Unavailable -> PlatformLaunchOutcome.FAILED
        }
    }

    fun openWebUrl(context: Context, url: String?): Boolean {
        val safe = url?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safe)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
    }
}
