package cn.wust.campus.guard

import cn.wust.campus.data.db.PlatformAccountEntity
import cn.wust.campus.data.prefs.VaultReadResult
import cn.wust.campus.data.prefs.VaultSessionReconciler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CredentialVaultHealthGuardTest {

    @Test
    fun reconciler_marksConnectedAccountsExpiredOnCorruptedOrMissingVaultEntry() {
        val connected = PlatformAccountEntity(
            id = "chaoxing",
            displayName = "超星学习通",
            shortName = "学习通",
            status = "connected",
            lastSyncText = "刚刚",
            coursesCount = 10
        )

        assertNull(
            "Valid cookie should not modify connected account",
            VaultSessionReconciler.reconcileAccount(connected, VaultReadResult.Valid("fid=123"))
        )

        val afterCorrupt = VaultSessionReconciler.reconcileAccount(
            connected,
            VaultReadResult.Corrupted("AEADBadTagException")
        )
        assertNotNull(afterCorrupt)
        assertEquals("expired", afterCorrupt!!.status)
        assertEquals(VaultSessionReconciler.EXPIRED_SYNC_TEXT, afterCorrupt.lastSyncText)
        assertEquals(10, afterCorrupt.coursesCount)

        val afterMissing = VaultSessionReconciler.reconcileAccount(connected, VaultReadResult.Missing)
        assertNotNull(afterMissing)
        assertEquals("expired", afterMissing!!.status)

        val unlinked = connected.copy(status = "unlinked", lastSyncText = "未登录", coursesCount = 0)
        assertNull(
            "Unlinked account must stay unlinked even when vault has no entry",
            VaultSessionReconciler.reconcileAccount(unlinked, VaultReadResult.Missing)
        )
        assertNull(
            "Already expired account does not need duplicate update",
            VaultSessionReconciler.reconcileAccount(connected.copy(status = "expired"), VaultReadResult.Corrupted("Err"))
        )
    }

    @Test
    fun credentialVault_clearsCorruptedCiphertextAndReconcilesOnBootstrap() {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        val srcRoot = if (File(cwd, "src/main").exists()) File(cwd, "src/main") else File(cwd, "app/src/main")

        val vaultSrc = File(srcRoot, "java/cn/wust/campus/data/prefs/CredentialVault.kt").readText()
        val appSrc = File(srcRoot, "java/cn/wust/campus/WustCampusApp.kt").readText()
        val syncSrc = File(srcRoot, "java/cn/wust/campus/platforms/PlatformSyncManager.kt").readText()

        assertTrue("CredentialVault must implement readCookieResult", vaultSrc.contains("fun readCookieResult"))
        assertTrue(
            "CredentialVault must clear corrupted ciphertext when decryption fails",
            vaultSrc.contains("VaultReadResult.Corrupted") && vaultSrc.contains("clearCookie(platformId)")
        )
        assertTrue(
            "WustCampusApp bootstrap must reconcile corrupted/missing sessions",
            appSrc.contains("VaultSessionReconciler")
        )
        assertTrue(
            "PlatformSyncManager must inspect readCookieResult to reconcile expired sessions",
            syncSrc.contains("readCookieResult")
        )
    }
}
