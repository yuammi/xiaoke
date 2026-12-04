package cn.wust.campus.guard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OpenCoreArchitectureGuardTest {

    private fun resolveRepoRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        return when {
            File(cwd, "LICENSE").exists() && File(cwd, "app/src/main").exists() -> cwd
            cwd.parentFile != null && File(cwd.parentFile, "LICENSE").exists() -> cwd.parentFile
            else -> cwd
        }
    }

    @Test
    fun manifestDatabaseAndNonCommercialLicenseInvariants_hold() {
        val repoRoot = resolveRepoRoot()
        val license = File(repoRoot, "LICENSE")
        assertTrue("LICENSE missing", license.exists())
        assertTrue(
            "LICENSE must enforce PolyForm Noncommercial License 1.0.0",
            license.readText().contains("PolyForm Noncommercial License 1.0.0")
        )

        val stubs = File(repoRoot, "app/src/main/java/cn/wust/campus/platforms/OpenCorePlatformStubs.kt")
        assertTrue("OpenCorePlatformStubs.kt must exist", stubs.exists())
        assertFalse(
            "Commercial ChaoxingAdapter.kt must not exist in Open-Core",
            File(repoRoot, "app/src/main/java/cn/wust/campus/platforms/ChaoxingAdapter.kt").exists()
        )
        assertFalse(
            "Internal docs/subsystems must not exist in Open-Core",
            File(repoRoot, "docs/subsystems").exists()
        )
        assertFalse(
            "Private backend workers/ must not exist in Open-Core",
            File(repoRoot, "workers").exists()
        )

        val manifestText = File(repoRoot, "app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifestText.contains("""android:allowBackup="false""""))
        assertTrue(manifestText.contains("""android:usesCleartextTraffic="false""""))

        val dbText = File(repoRoot, "app/src/main/java/cn/wust/campus/data/db/AppDatabase.kt").readText()
        assertTrue(dbText.contains("exportSchema = true"))
        assertFalse(dbText.contains("fallbackToDestructiveMigration"))
    }
}
