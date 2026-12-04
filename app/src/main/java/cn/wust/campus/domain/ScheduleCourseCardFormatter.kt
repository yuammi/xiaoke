package cn.wust.campus.domain

/**
 * 课表卡片排版的纯逻辑工具（无 Android 依赖，供主课表与外观实时预览共用）。
 */
object ScheduleCourseCardFormatter {

    /**
     * 规范化教室展示文本：
     * - 默认（showLocationAt = false）直接展示教室名，不带 @ 前缀，并剥离数据源自带的 @ / ＠；
     * - 显式开启 showLocationAt = true 时仅添加一个 @，避免出现 @@。
     */
    fun formatLocation(rawLocation: String, showLocationAt: Boolean): String {
        val cleaned = rawLocation.trim().trimStart('@', '＠').trim()
        if (cleaned.isEmpty()) return ""
        return if (showLocationAt) "@$cleaned" else cleaned
    }

    /**
     * 估算中英文混排教室文本的视觉等宽字符数（汉字=1.0，ASCII/数字=0.56，空格=0.32）。
     */
    fun locationVisualUnits(text: String): Float {
        var units = 0f
        for (ch in text) {
            units += when {
                ch.isWhitespace() -> 0.32f
                ch.code < 0x80 -> 0.56f
                else -> 1.0f
            }
        }
        return units
    }

    /**
     * 根据教室视觉长度与卡片跨度自适应字号，让短教室（如「主楼306」「教一1205」）单行呈现，
     * 长教室（如「黄家湖教一楼1205」）自动缩字并自然换行，完整展示不折叠。
     */
    fun locationFontSizeSp(
        locationText: String,
        fontScaleMultiplier: Float,
        sectionSpan: Int = 2
    ): Float {
        val units = locationVisualUnits(locationText)
        val base = when {
            units <= 4.6f -> 9.5f
            units <= 7.5f -> 9.0f
            else -> 8.5f
        }
        val compactAdjust = if (sectionSpan <= 1) -0.5f else 0f
        return (base + compactAdjust) * fontScaleMultiplier
    }

    /**
     * 单节超矮卡片（仅 1 节且含教室）优先保完整课名与完整教室，不硬塞教师行避免字形裁切。
     */
    fun shouldShowTeacher(
        sectionSpan: Int,
        showTeacher: Boolean,
        hasTeacher: Boolean,
        hasLocation: Boolean
    ): Boolean = showTeacher && hasTeacher && (sectionSpan >= 2 || !hasLocation)

    /**
     * 左侧节次栏宽度：隐藏节次时间后自动收窄，为每日课程列腾出更多横向空间。
     */
    fun sectionRailWidthDp(hideSectionTime: Boolean): Int = if (hideSectionTime) 26 else 36

    /**
     * 课程标题最大行数上限；配合 Column 内 weight(1f) 始终优先保障教室区完整渲染。
     */
    fun courseTitleMaxLines(sectionSpan: Int, hasLocation: Boolean, showTeacher: Boolean): Int = when {
        sectionSpan >= 3 -> if (hasLocation) 5 else 6
        sectionSpan == 2 -> if (showTeacher) 3 else 4
        else -> if (hasLocation) 2 else 3
    }
}
