package cn.wust.campus.guard

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NoRealUserDataGuardTest {

    @Test
    fun mainSources_containNoRealSessionCookiesOrBannedUiJargon() {
        val projectDir = File(System.getProperty("user.dir") ?: ".")
        val srcRoot = if (File(projectDir, "src/main").exists()) {
            File(projectDir, "src/main")
        } else {
            File(projectDir, "app/src/main")
        }
        assertTrue("Expected src/main directory to exist at ${srcRoot.absolutePath}", srcRoot.exists())

        val realCookieRegex = Regex("""JSESSIONID=[0-9A-Fa-f]{24,}""")
        val realTicketRegex = Regex("""ST-\d{5,}-[A-Za-z0-9]{10,}""")
        val uiBannedTerms = listOf(
            "紧迫 DDL", "数据契约", "占位提示", "Mock 数据", "Material You", "课前提醒 · 提前",
            "不替签", "不刷课", "不触碰", "自动播放", "代提交", "（只读）", "只读同步",
            "不保存密码", "合成示例", "降级策略", "可读性保护", "可读性遮罩"
        )

        val violations = mutableListOf<String>()
        srcRoot.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .forEach { file ->
                val text = file.readText()
                if (realCookieRegex.containsMatchIn(text)) {
                    violations += "${file.name}: appears to contain a real JSESSIONID"
                }
                if (realTicketRegex.containsMatchIn(text)) {
                    violations += "${file.name}: appears to contain a real CAS ST ticket"
                }
                if (file.path.contains("/ui/")) {
                    for (term in uiBannedTerms) {
                        if (text.contains(term)) {
                            violations += "${file.name}: contains banned UX term '$term'"
                        }
                    }
                }
            }

        assertTrue("Guard violations found:\n${violations.joinToString("\n")}", violations.isEmpty())
    }
}
