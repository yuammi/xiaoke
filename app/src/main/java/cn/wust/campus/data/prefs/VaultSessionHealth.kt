package cn.wust.campus.data.prefs

import cn.wust.campus.data.db.PlatformAccountEntity

sealed interface VaultReadResult {
    data class Valid(val cookie: String) : VaultReadResult
    data object Missing : VaultReadResult
    data class Corrupted(val reason: String) : VaultReadResult
}

/**
 * 纯 Kotlin 凭证健康度对账器：
 * 当 Android Keystore 密钥失效（如系统大版本升级、生物识别重置或密文损坏）导致本地密文无法解密时，
 * 避免界面仍停留「已连接」假象，自动将对应平台修正为「expired（已过期）」引导用户重新登录。
 */
object VaultSessionReconciler {
    const val EXPIRED_SYNC_TEXT = "需要重新登录"

    /**
     * 若账号状态与凭证库健康状态不一致，返回需要回写的新实体；一致则返回 null。
     */
    fun reconcileAccount(
        account: PlatformAccountEntity,
        readResult: VaultReadResult
    ): PlatformAccountEntity? = when (readResult) {
        is VaultReadResult.Valid -> null
        is VaultReadResult.Corrupted -> {
            if (account.status == "connected") {
                account.copy(status = "expired", lastSyncText = EXPIRED_SYNC_TEXT)
            } else {
                null
            }
        }
        is VaultReadResult.Missing -> {
            if (account.status == "connected") {
                account.copy(status = "expired", lastSyncText = EXPIRED_SYNC_TEXT)
            } else {
                null
            }
        }
    }
}
