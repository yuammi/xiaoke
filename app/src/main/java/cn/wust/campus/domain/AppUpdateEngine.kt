package cn.wust.campus.domain

import kotlinx.serialization.Serializable
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 更新检查与匿名活跃统计（用户体验改进计划）的单一配置源（SSOT）。
 *
 * 自有域名更新接口部署完成后，
 * 只需在此处填入 `endpointUrl`（例如 `https://api.你的域名/v1/update`）即可启用自动与手动检查更新。
 * 迁移至国内代码托管平台（如 CNB）时，同步替换 `releasesPageUrl` 与 `AppCommunityConfig.kt`。
 */
data class AppUpdateEndpointConfig(
    /** Cloudflare Workers 检查更新接口地址；留空表示暂未部署，手动检查时引导前往发布页 */
    val endpointUrl: String = "https://xiaoke.xiaokeopen.com/api/v1/update",
    /** 发布页地址（用于手动检查兜底与备用查看） */
    val releasesPageUrl: String = "https://github.com/yuammi/xiaoke/releases"
) {
    val isConfigured: Boolean
        get() = endpointUrl.trim().isNotEmpty()
}

object AppUpdateConfig {
    val current: AppUpdateEndpointConfig = AppUpdateEndpointConfig()
}

data class RotatingTelemetryTokens(
    val dailyHash: String,
    val monthlyHash: String
)

@Serializable
data class AppUpdateReleaseInfo(
    val latestVersionCode: Int = 0,
    val latestVersionName: String = "",
    val minSupportedVersionCode: Int = 0,
    val publishedAt: String = "",
    val changelog: String = "",
    val downloadUrl: String = "",
    val mirrorUrl: String = ""
) {
    fun preferredDownloadUrl(): String = downloadUrl.trim().ifBlank { mirrorUrl.trim() }

    fun secondaryMirrorUrl(): String? {
        val primary = preferredDownloadUrl()
        val mirror = mirrorUrl.trim()
        return mirror.takeIf { it.isNotBlank() && it != primary }
    }
}

sealed interface AppUpdateCheckOutcome {
    data class NotConfigured(
        val releasesPageUrl: String
    ) : AppUpdateCheckOutcome

    data class UpdateAvailable(
        val release: AppUpdateReleaseInfo,
        val isIgnored: Boolean,
        val checkedAtEpochMs: Long
    ) : AppUpdateCheckOutcome

    data class UpToDate(
        val currentVersionName: String,
        val checkedAtEpochMs: Long
    ) : AppUpdateCheckOutcome

    data class Failed(
        val reason: String,
        val checkedAtEpochMs: Long
    ) : AppUpdateCheckOutcome
}

object AppUpdateEngine {
    const val AUTO_CHECK_INTERVAL_MS: Long = 24L * 60L * 60L * 1000L

    /**
     * 基于本机随机种子与当前自然日/自然月生成轮换匿名哈希（16 位小写十六进制）：
     * - 同一设备同一天内 `dailyHash` 稳定，可在校园网同出口 IP 下精准去重统计日活；
     * - 跨天自动轮换，跨月 `monthlyHash` 自动轮换，无法关联跨周期长期行为轨迹；
     * - 不依赖任何硬件标识符，绝不上传原始随机种子。
     */
    fun computeRotatingTokens(
        localSeed: String,
        today: LocalDate = LocalDate.now()
    ): RotatingTelemetryTokens {
        val normalizedSeed = localSeed.trim()
        val dayKey = today.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val monthKey = String.format(Locale.US, "%04d-%02d", today.year, today.monthValue)
        val daily = sha256Hex("$normalizedSeed:d:$dayKey").take(16)
        val monthly = sha256Hex("$normalizedSeed:m:$monthKey").take(16)
        return RotatingTelemetryTokens(dailyHash = daily, monthlyHash = monthly)
    }

    fun isSafeHttpsUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        return runCatching {
            val uri = URI(trimmed)
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun isSafeEndpointUrl(url: String, allowLoopbackHttp: Boolean = false): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        if (isSafeHttpsUrl(trimmed)) return true
        if (!allowLoopbackHttp) return false
        return runCatching {
            val uri = URI(trimmed)
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            uri.scheme.equals("http", ignoreCase = true) &&
                (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]")
        }.getOrDefault(false)
    }

    /**
     * 构造检查更新请求 URL。
     * - 生产环境强制要求 HTTPS，拒绝任何明文 HTTP 地址；
     * - 当 `telemetryEnabled = false` 时，仅发送版本号与构建渠道，绝不附带 `api`、`dt`、`mt`。
     */
    fun buildCheckUrl(
        endpointUrl: String,
        versionCode: Int,
        versionName: String,
        channel: String,
        apiLevel: Int,
        telemetryEnabled: Boolean,
        localSeed: String?,
        today: LocalDate = LocalDate.now(),
        allowLoopbackHttp: Boolean = false
    ): String? {
        val base = endpointUrl.trim()
        if (!isSafeEndpointUrl(base, allowLoopbackHttp = allowLoopbackHttp)) return null

        val params = mutableListOf(
            "vc=${urlEncode(versionCode.toString())}",
            "vn=${urlEncode(versionName.trim())}",
            "ch=${urlEncode(channel.trim())}"
        )

        if (telemetryEnabled && !localSeed.isNullOrBlank()) {
            val tokens = computeRotatingTokens(localSeed = localSeed, today = today)
            params += "api=${urlEncode(apiLevel.toString())}"
            params += "dt=${tokens.dailyHash}"
            params += "mt=${tokens.monthlyHash}"
        }

        val sep = if (base.contains("?")) "&" else "?"
        return base + sep + params.joinToString("&")
    }

    fun evaluateUpdate(
        release: AppUpdateReleaseInfo,
        currentVersionCode: Int,
        currentVersionName: String,
        ignoredVersionCode: Int,
        checkedAtEpochMs: Long = System.currentTimeMillis()
    ): AppUpdateCheckOutcome {
        if (release.latestVersionCode <= 0 || release.latestVersionName.isBlank()) {
            return AppUpdateCheckOutcome.Failed("更新信息格式异常", checkedAtEpochMs)
        }
        if (release.latestVersionCode <= currentVersionCode) {
            return AppUpdateCheckOutcome.UpToDate(
                currentVersionName = currentVersionName,
                checkedAtEpochMs = checkedAtEpochMs
            )
        }
        val safeDownload = release.downloadUrl.trim().takeIf(::isSafeHttpsUrl).orEmpty()
        val safeMirror = release.mirrorUrl.trim().takeIf(::isSafeHttpsUrl).orEmpty()
        if (safeDownload.isEmpty() && safeMirror.isEmpty()) {
            return AppUpdateCheckOutcome.Failed("未提供安全的 HTTPS 下载链接", checkedAtEpochMs)
        }
        val sanitized = release.copy(
            latestVersionName = release.latestVersionName.trim(),
            publishedAt = release.publishedAt.trim(),
            changelog = release.changelog.trim(),
            downloadUrl = safeDownload,
            mirrorUrl = safeMirror
        )
        return AppUpdateCheckOutcome.UpdateAvailable(
            release = sanitized,
            isIgnored = ignoredVersionCode >= sanitized.latestVersionCode,
            checkedAtEpochMs = checkedAtEpochMs
        )
    }

    fun shouldAutoCheck(
        autoCheckEnabled: Boolean,
        config: AppUpdateEndpointConfig,
        lastCheckEpochMs: Long,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!autoCheckEnabled) return false
        if (!isSafeEndpointUrl(config.endpointUrl, allowLoopbackHttp = false)) return false
        if (lastCheckEpochMs <= 0L) return true
        return (nowEpochMs - lastCheckEpochMs) >= AUTO_CHECK_INTERVAL_MS
    }

    private fun urlEncode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(HEX_CHARS[(b.toInt() shr 4) and 0x0F])
            sb.append(HEX_CHARS[b.toInt() and 0x0F])
        }
        return sb.toString()
    }

    private const val HEX_CHARS = "0123456789abcdef"
}
