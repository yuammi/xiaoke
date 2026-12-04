package cn.wust.campus.data.prefs

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import cn.wust.campus.devtools.DevLogLevel
import cn.wust.campus.devtools.DevTools
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 本机凭据加密库：基于 Android Keystore AES-256-GCM 加密保存会话 Cookie。
 * 严禁加入任何备份或云同步白名单。
 */
class CredentialVault(context: Context) {
    private val prefs = context.getSharedPreferences("wust_secure_vault", Context.MODE_PRIVATE)

    fun saveCookie(platformId: String, cookie: String) {
        if (cookie.isBlank()) {
            clearCookie(platformId)
            return
        }
        val encrypted = encrypt(cookie)
        prefs.edit().putString("cookie_$platformId", encrypted).apply()
        DevTools.log(DevLogLevel.INFO, "CredentialVault", "Saved local encrypted session for $platformId")
    }

    fun readCookieResult(platformId: String): VaultReadResult {
        val stored = prefs.getString("cookie_$platformId", null)
        if (stored.isNullOrBlank()) return VaultReadResult.Missing
        return runCatching { decrypt(stored) }.fold(
            onSuccess = { plain ->
                if (plain.isBlank()) {
                    clearCookie(platformId)
                    VaultReadResult.Missing
                } else {
                    VaultReadResult.Valid(plain)
                }
            },
            onFailure = { err ->
                clearCookie(platformId)
                DevTools.log(
                    DevLogLevel.WARN,
                    "CredentialVault",
                    "Cleared corrupted encrypted session for $platformId (${err.javaClass.simpleName})"
                )
                VaultReadResult.Corrupted(err.javaClass.simpleName)
            }
        )
    }

    fun getCookie(platformId: String): String? =
        (readCookieResult(platformId) as? VaultReadResult.Valid)?.cookie

    fun clearCookie(platformId: String) {
        prefs.edit().remove("cookie_$platformId").apply()
        DevTools.log(DevLogLevel.INFO, "CredentialVault", "Cleared local session for $platformId")
    }

    fun saveStudentProfile(name: String, studentId: String) {
        val cleanName = name.trim()
        val cleanId = studentId.trim()
        if (cleanName.isEmpty() && cleanId.isEmpty()) {
            clearStudentProfile()
            return
        }
        val payload = "$cleanName\n$cleanId"
        prefs.edit().putString(STUDENT_PROFILE_KEY, encrypt(payload)).apply()
    }

    fun getStudentProfile(): cn.wust.campus.domain.LocalStudentProfile? {
        val stored = prefs.getString(STUDENT_PROFILE_KEY, null) ?: return null
        return runCatching {
            val plain = decrypt(stored)
            val lines = plain.split('\n', limit = 2)
            val name = lines.getOrNull(0)?.trim().orEmpty()
            val id = lines.getOrNull(1)?.trim().orEmpty()
            if (name.isEmpty() && id.isEmpty()) null
            else cn.wust.campus.domain.LocalStudentProfile(name = name, studentId = id)
        }.getOrElse {
            clearStudentProfile()
            null
        }
    }

    fun clearStudentProfile() {
        prefs.edit().remove(STUDENT_PROFILE_KEY).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
        DevTools.log(DevLogLevel.INFO, "CredentialVault", "Cleared all local sessions")
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + cipherBytes.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > GCM_IV_LENGTH) { "Truncated ciphertext" }
        val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
        val cipherBytes = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "wust_campus_vault_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH = 12
        private const val STUDENT_PROFILE_KEY = "profile_wust_student"
    }
}
