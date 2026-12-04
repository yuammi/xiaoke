package cn.wust.campus.guard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 全应用文字防截断与可读性守卫：
 * 持续拦截在 360dp 屏宽或系统大字号下容易产生省略号/裁字的布局反模式：
 * 1. 所有 TabRow 必须统一走 AppCompactTabRow（4dp 紧凑留白 + AutoFitSingleLineText），禁止直接调用原生 Tab(text=...) 浪费 32dp 内边距导致「毕业学... / 通识选... / 培养方...」；
 * 2. 主要按钮、分段条、图标格标签统一走 AutoFitSingleLineText；
 * 3. 考场卡片、过期横幅、我的/关于副标题与长专业下拉框禁止单行硬截断或挤出右侧徽章；
 * 4. 设置页固定少量选项（主题色板、同步频率、OEM 兼容、色彩风格）使用 FlowRow 完整折行展示，禁止 horizontalScroll 右边缘裁切。
 */
class UiReadabilityAndTruncationGuardTest {

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "settings.gradle.kts").exists()) return dir
            dir = dir.parentFile ?: return dir
        }
        return File(System.getProperty("user.dir") ?: ".")
    }

    @Test
    fun allTabRows_useAppCompactTabRowWithoutRawMaterial3TabPadding() {
        val root = resolveRepoRoot()
        val uiDirs = listOf(
            File(root, "app/src/main/java/cn/wust/campus/ui"),
            File(root, "app/src/debug/java/cn/wust/campus/devtools")
        )
        val rawTabRowViolations = mutableListOf<String>()
        uiDirs.filter { it.exists() }.forEach { dir ->
            dir.walkTopDown()
                .filter { it.isFile && it.extension == "kt" && it.name != "UiPrimitives.kt" }
                .forEach { file ->
                    val content = file.readText()
                    if (Regex("""\bTabRow\s*\(""").containsMatchIn(content)) {
                        rawTabRowViolations += file.relativeTo(root).path
                    }
                }
        }
        assertTrue(
            "请使用 AppCompactTabRow 替代原生 TabRow，避免 32dp 默认内边距截断标签:\n${rawTabRowViolations.joinToString("\n")}",
            rawTabRowViolations.isEmpty()
        )

        val campusExtra = File(root, "app/src/main/java/cn/wust/campus/ui/campus/CampusExtraScreens.kt").readText()
        assertTrue(
            "MajorProgressScreen 必须使用 AppCompactTabRow 完整展示「毕业学分 / 通识选修 / 培养方案」标签",
            campusExtra.contains("AppCompactTabRow(")
        )
    }

    @Test
    fun uiPrimitives_buttonsTabsAndSegmentsUseAutoFitSingleLineText() {
        val primitives = File(
            resolveRepoRoot(),
            "app/src/main/java/cn/wust/campus/ui/components/UiPrimitives.kt"
        ).readText()

        assertTrue("UiPrimitives 必须定义 AppCompactTabRow", primitives.contains("fun AppCompactTabRow("))
        val tabFn = primitives.substringAfter("fun AppCompactTabRow(").substringBefore("fun AppWeekdayPillRow(")
        assertTrue(
            "AppCompactTabRow 必须使用 AutoFitSingleLineText 并避开 Tab(text=...) 的 32dp 宽内边距",
            tabFn.contains("AutoFitSingleLineText") && !tabFn.contains("text = {")
        )

        val primaryFn = primitives.substringAfter("fun AppPrimaryButton(").substringBefore("fun AppOutlinedButton(")
        val outlinedFn = primitives.substringAfter("fun AppOutlinedButton(").substringBefore("fun AppCompactTonalButton(")
        val compactFn = primitives.substringAfter("fun AppCompactTonalButton(").substringBefore("fun EqualActionButtonsRow(")
        assertTrue("AppPrimaryButton 应使用 AutoFitSingleLineText", primaryFn.contains("AutoFitSingleLineText"))
        assertTrue("AppOutlinedButton 应使用 AutoFitSingleLineText", outlinedFn.contains("AutoFitSingleLineText"))
        assertTrue("AppCompactTonalButton 应使用 AutoFitSingleLineText", compactFn.contains("AutoFitSingleLineText"))
    }

    @Test
    fun cardsBannersAndDropdowns_preserveFullReadabilityWithoutClipping() {
        val root = resolveRepoRoot()

        val campusSrc = File(root, "app/src/main/java/cn/wust/campus/ui/campus/CampusScreen.kt").readText()
        val examsBlock = campusSrc.substringAfter("fun ExamsScreen(").substringBefore("fun CampusCustomizeScreen(")
        assertTrue(
            "ExamsScreen 考试课名必须设置 weight(1f)，避免长课名挤掉右侧「座号」徽章",
            examsBlock.contains("ex.courseName") && examsBlock.contains("Modifier.weight(1f)")
        )

        val todaySrc = File(root, "app/src/main/java/cn/wust/campus/ui/today/TodayScreen.kt").readText()
        val selectedExpiredBlock = todaySrc.substringAfter("selectedFilterExpiredPlatform != null")
            .substringBefore("if (urgentTasks.isNotEmpty())")
        assertTrue(
            "TodayScreen 已选过期平台提示应允许 maxLines = 2，禁止单行截断",
            selectedExpiredBlock.contains("maxLines = 2") && !selectedExpiredBlock.contains("maxLines = 1")
        )

        val aboutSrc = File(root, "app/src/main/java/cn/wust/campus/ui/profile/AboutCommunityScreen.kt").readText()
        val aboutRow = aboutSrc.substringAfter("private fun CommunityActionRow(")
        assertTrue(
            "AboutCommunityScreen.CommunityActionRow 副标题应允许 maxLines = 2",
            aboutRow.contains("maxLines = 2")
        )

        val profileSrc = File(root, "app/src/main/java/cn/wust/campus/ui/profile/ProfileScreen.kt").readText()
        val platformRow = profileSrc.substringAfter("private fun PlatformRow(")
            .substringBefore("private fun PlatformCoursesSheet(")
        assertTrue(
            "ProfileScreen.PlatformRow 平台名应使用 weight(1f, fill = false) 保护状态徽章且副标题允许 2 行",
            platformRow.contains("weight(1f, fill = false)") && platformRow.contains("maxLines = 2")
        )
        val profileNav = profileSrc.substringAfter("private fun ProfileNavItem(")
        assertTrue(
            "ProfileScreen.ProfileNavItem 副标题应允许 maxLines = 2",
            profileNav.contains("maxLines = 2")
        )

        val classLookupFile = File(root, "app/src/main/java/cn/wust/campus/ui/campus/ClassScheduleLookupScreen.kt")
        if (classLookupFile.exists()) {
            val lookupSrc = classLookupFile.readText()
            val dropdownFn = lookupSrc.substringAfter("private fun CompactDropdownField(")
                .substringBefore("private fun formatCompactWeeks(")
            assertFalse(
                "ClassScheduleLookupScreen 下拉框选项禁止单行截断长专业/班级名",
                dropdownFn.contains("maxLines = 1")
            )
        }
    }

    @Test
    fun settingsFixedChipGroups_useWrappedFlowRowInsteadOfHorizontalScroll() {
        val root = resolveRepoRoot()

        val appSettings = File(root, "app/src/main/java/cn/wust/campus/ui/profile/AppSettingsScreen.kt").readText()
        assertFalse(
            "AppSettingsScreen 固定少量 Chip 组（主题色板、同步频率、显示兼容）应使用 FlowRow 完整展示，禁止 horizontalScroll 右边缘裁切",
            appSettings.contains("horizontalScroll(")
        )
        assertTrue("AppSettingsScreen 应使用 FlowRow 排版设置 Chip", appSettings.contains("FlowRow("))

        val themeSheet = File(root, "app/src/main/java/cn/wust/campus/ui/profile/ThemeCustomizationSheet.kt").readText()
        assertFalse(
            "ThemeCustomizationSheet 6 项色彩风格 Chip 应使用 FlowRow 完整展示，禁止 horizontalScroll 右边缘裁切",
            themeSheet.contains("horizontalScroll(")
        )
        assertTrue("ThemeCustomizationSheet 应使用 FlowRow", themeSheet.contains("FlowRow("))
    }
}
