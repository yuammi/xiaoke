package cn.wust.campus.domain

data class LocalStudentProfile(
    val name: String,
    val studentId: String,
    val isSample: Boolean = false
) {
    val hasAnyIdentity: Boolean
        get() = name.isNotBlank() || studentId.isNotBlank()
}

/**
 * 学生姓名与学号展示及一键打码纯逻辑：
 * - 真实姓名与学号仅加密保存在 CredentialVault，绝不写入备份 JSON；
 * - 支持在「我的」页面一键切换打码，或在「应用设置」中完全隐藏。
 */
object StudentIdentityPrivacy {

    fun syntheticSampleProfile(): LocalStudentProfile = LocalStudentProfile(
        name = "张小科",
        studentId = "202600001001",
        isSample = true
    )

    fun maskName(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val chars = trimmed.toList()
        return when (chars.size) {
            1 -> "*"
            2 -> "${chars[0]}*"
            3 -> "${chars[0]}*${chars[2]}"
            else -> "${chars.first()}${"*".repeat(chars.size - 2)}${chars.last()}"
        }
    }

    fun maskStudentId(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.length <= 3 -> "*".repeat(trimmed.length)
            trimmed.length <= 6 -> "${trimmed.take(2)}***${trimmed.takeLast(1)}"
            else -> "${trimmed.take(4)}****${trimmed.takeLast(2)}"
        }
    }

    fun formatDisplayLine(
        profile: LocalStudentProfile?,
        showStudentInfo: Boolean,
        masked: Boolean
    ): String? {
        if (!showStudentInfo || profile == null || !profile.hasAnyIdentity) return null
        val displayName = if (masked) maskName(profile.name) else profile.name.trim()
        val displayId = if (masked) maskStudentId(profile.studentId) else profile.studentId.trim()
        return listOf(displayName, displayId)
            .filter { it.isNotBlank() }
            .takeIf { it.isNotEmpty() }
            ?.joinToString(" · ")
    }
}
