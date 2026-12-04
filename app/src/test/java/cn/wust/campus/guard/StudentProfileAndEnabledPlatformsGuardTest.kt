package cn.wust.campus.guard

import cn.wust.campus.data.SampleDataSeeder
import cn.wust.campus.data.backup.BackupSerializer
import cn.wust.campus.data.db.TaskEntity
import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.domain.LocalStudentProfile
import cn.wust.campus.domain.StudentIdentityPrivacy
import cn.wust.campus.domain.TaskSemantics
import cn.wust.campus.platforms.PlatformCatalog
import cn.wust.campus.portal.WustPortalParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StudentProfileAndEnabledPlatformsGuardTest {

    @Test
    fun parseStudentProfile_extractsNameAndIdFromMainNewAndScheduleFallback() {
        val mainNewHtml = """
            <html><body>
              <div><div class="f14 blue middletopdwxxtit">学生姓名：</div><div class="middletopdwxxcont">张小科</div></div>
              <div><div class="f14 blue middletopdwxxtit">学生编号：</div><div class="middletopdwxxcont">202600001001</div></div>
              <div><div class="f14 blue middletopdwxxtit">所属院系：</div><div class="middletopdwxxcont">计算机科学与技术学院</div></div>
            </body></html>
        """.trimIndent()

        val parsed = WustPortalParser.parseStudentProfile(mainNewHtml = mainNewHtml, scheduleHtml = null)
        assertEquals("张小科", parsed?.name)
        assertEquals("202600001001", parsed?.studentId)

        val scheduleOnlyHtml = """
            <html><body>
              <table id="kbtable"><tr><td>示例</td></tr></table>
              <script>function printKb_fr(){ var xs0101id="202600009988"; }</script>
            </body></html>
        """.trimIndent()
        val fallback = WustPortalParser.parseStudentProfile(mainNewHtml = null, scheduleHtml = scheduleOnlyHtml)
        assertEquals("", fallback?.name)
        assertEquals("202600009988", fallback?.studentId)

        val expiredHtml = """<html><body><form id="casLoginForm"></form></body></html>"""
        assertNull(WustPortalParser.parseStudentProfile(mainNewHtml = expiredHtml, scheduleHtml = expiredHtml))
    }

    @Test
    fun studentIdentityMaskingAndVisibility_respectSwitchesAndNeverLeakToBackupJson() {
        assertEquals("张*", StudentIdentityPrivacy.maskName("张伟"))
        assertEquals("张*科", StudentIdentityPrivacy.maskName("张小科"))
        assertEquals("欧**科", StudentIdentityPrivacy.maskName("欧阳小科"))
        assertEquals("2026****01", StudentIdentityPrivacy.maskStudentId("202600001001"))

        val profile = LocalStudentProfile(name = "张小科", studentId = "202600001001")
        assertEquals(
            "张小科 · 202600001001",
            StudentIdentityPrivacy.formatDisplayLine(profile, showStudentInfo = true, masked = false)
        )
        assertEquals(
            "张*科 · 2026****01",
            StudentIdentityPrivacy.formatDisplayLine(profile, showStudentInfo = true, masked = true)
        )
        assertNull(
            StudentIdentityPrivacy.formatDisplayLine(profile, showStudentInfo = false, masked = false)
        )

        // Backup JSON must round-trip non-PII UI preferences (including empty enabledLearningPlatforms)
        // while NEVER serializing studentName / studentId PII.
        val customSettings = AppSettings(
            showStudentInfo = false,
            maskStudentInfo = true,
            enabledLearningPlatforms = emptySet()
        )
        val rawBackup = BackupSerializer.exportJson(
            table = SampleDataSeeder.defaultTable(),
            periods = WustCampusPresets.periodsFor(WustCampusPresets.HUANGJIAHU),
            courses = emptyList(),
            holidays = emptyList(),
            tasks = emptyList(),
            settings = customSettings
        )
        assertFalse("Backup JSON must never contain studentName field", rawBackup.contains("studentName"))
        assertFalse("Backup JSON must never contain studentId field", rawBackup.contains("studentId"))

        val decoded = BackupSerializer.parseJson(rawBackup)
        assertFalse(decoded.showStudentInfo)
        assertTrue(decoded.maskStudentInfo)
        assertTrue(
            "Disabling all 4 learning platforms must round-trip as emptySet without resetting to defaults",
            decoded.enabledLearningPlatforms.isEmpty()
        )
    }

    @Test
    fun enabledLearningPlatforms_filtersTasksPlatformsAndSyncCleanly() {
        assertEquals(
            setOf("chaoxing", "xigee", "yuketang", "zhihuishu"),
            AppSettings().enabledLearningPlatforms
        )
        assertTrue(
            "Empty enabled set must be preserved as intentional user choice",
            PlatformCatalog.sanitizeEnabledLearningPlatforms(emptySet()).isEmpty()
        )
        assertEquals(
            setOf("chaoxing", "yuketang"),
            PlatformCatalog.sanitizeEnabledLearningPlatforms(setOf("chaoxing", "yuketang", "retired_platform"))
        )

        val sampleTasks = listOf(
            TaskEntity(
                id = "t_manual",
                source = "manual",
                type = "作业",
                title = "复习线代",
                courseId = null,
                courseName = "线性代数",
                dueBucket = "week",
                dueLabel = "本周",
                dueExact = "",
                detail = "",
                platformStatus = TaskSemantics.STATUS_MANUAL,
                localDone = false
            ),
            TaskEntity(
                id = "t_cx",
                source = "chaoxing",
                type = "作业",
                title = "学习通作业",
                courseId = null,
                courseName = "数据结构",
                dueBucket = "week",
                dueLabel = "明天",
                dueExact = "",
                detail = "",
                platformStatus = TaskSemantics.STATUS_UNSUBMITTED,
                localDone = false
            ),
            TaskEntity(
                id = "t_xg",
                source = "xigee",
                type = "实验",
                title = "希冀实验",
                courseId = null,
                courseName = "C语言",
                dueBucket = "week",
                dueLabel = "周五",
                dueExact = "",
                detail = "",
                platformStatus = TaskSemantics.STATUS_UNSUBMITTED,
                localDone = false
            )
        )

        val filtered = PlatformCatalog.filterEnabledTasks(sampleTasks, setOf("chaoxing"))
        assertEquals(listOf("t_manual", "t_cx"), filtered.map { it.id })

        val onlyManual = PlatformCatalog.filterEnabledTasks(sampleTasks, emptySet())
        assertEquals(listOf("t_manual"), onlyManual.map { it.id })

        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        val srcRoot = if (File(cwd, "src/main").exists()) File(cwd, "src/main") else File(cwd, "app/src/main")
        val vaultSrc = File(srcRoot, "java/cn/wust/campus/data/prefs/CredentialVault.kt").readText()
        val syncSrc = File(srcRoot, "java/cn/wust/campus/platforms/PlatformSyncManager.kt").readText()
        val settingsUiSrc = File(srcRoot, "java/cn/wust/campus/ui/profile/AppSettingsScreen.kt").readText()
        val profileUiSrc = File(srcRoot, "java/cn/wust/campus/ui/profile/ProfileScreen.kt").readText()

        assertTrue("Student profile PII must be encrypted in CredentialVault", vaultSrc.contains("saveStudentProfile"))
        assertTrue("PlatformSyncManager must respect enabledLearningPlatforms", syncSrc.contains("enabledLearningPlatforms"))
        assertTrue("AppSettingsScreen must expose enabledLearningPlatforms switches", settingsUiSrc.contains("启用的学习平台"))
        assertTrue("AppSettingsScreen must expose showStudentInfo switch", settingsUiSrc.contains("显示姓名与学号"))
        assertTrue("ProfileScreen must render student identity and mask toggle", profileUiSrc.contains("StudentIdentityPrivacy"))
    }
}
