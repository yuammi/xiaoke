package cn.wust.campus.guard

import cn.wust.campus.data.backup.BackupSerializer
import cn.wust.campus.data.db.CourseTableEntity
import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.data.prefs.LiveIslandAccent
import cn.wust.campus.data.prefs.LiveIslandChipMode
import cn.wust.campus.data.prefs.LiveIslandIcon
import cn.wust.campus.data.prefs.LiveIslandLargeIconMode
import cn.wust.campus.data.prefs.LiveIslandProgressStyle
import cn.wust.campus.data.prefs.LiveIslandTrackerMode
import cn.wust.campus.data.prefs.LiveNotifyConfig
import cn.wust.campus.data.prefs.LiveRefreshMode
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.notify.LiveEventPayload
import cn.wust.campus.notify.LiveIslandStyleResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 灵动岛/实况通知自定义样式（图标、胶囊短文案、进度条配色与分段节点、原生倒计时与刷新模式、备份往返、Android 16 提升红线）守卫测试。
 */
class LiveIslandStyleGuardTest {

    private fun resolveSrcMain(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        return if (File(cwd, "src/main").exists()) File(cwd, "src/main") else File(cwd, "app/src/main")
    }

    @Test
    fun formatChipText_respectsAllModesAndSixCharLimit() {
        val classPayload = LiveEventPayload(
            id = "c1",
            tag = "课前提醒",
            title = "操作系统原理与实践",
            subtitle = "教一 1205 · 14:00 上课",
            badge = "25 分钟后",
            progressPercent = 35,
            isUrgentTodo = false,
            location = "教一 1205"
        )
        val todoPayload = LiveEventPayload(
            id = "t1",
            tag = "学习通紧急待办",
            title = "第 6 章测验",
            subtitle = "计算机网络 · 今晚 23:59",
            badge = "剩 5 小时",
            progressPercent = 80,
            isUrgentTodo = true
        )

        val countdown = LiveIslandStyleResolver.formatChipText(LiveIslandChipMode.COUNTDOWN, classPayload)
        val courseName = LiveIslandStyleResolver.formatChipText(LiveIslandChipMode.COURSE_NAME, classPayload)
        val location = LiveIslandStyleResolver.formatChipText(LiveIslandChipMode.LOCATION, classPayload)
        val timeOnly = LiveIslandStyleResolver.formatChipText(LiveIslandChipMode.TIME_ONLY, classPayload)
        val todoLocFallback = LiveIslandStyleResolver.formatChipText(LiveIslandChipMode.LOCATION, todoPayload)

        assertEquals("25分后", countdown)
        assertEquals("操作系统原理", courseName)
        assertEquals("教一1205", location)
        assertEquals("14:00", timeOnly)
        assertEquals("剩5小时", todoLocFallback)

        listOf(countdown, courseName, location, timeOnly, todoLocFallback).forEach { text ->
            assertTrue("Chip text must not be blank", text.isNotBlank())
            assertTrue("Chip text '$text' exceeds 6 chars", text.length <= 6)
        }
    }

    @Test
    fun accentAndSegments_sumTo100AndRespectThemeAndUrgentTodo() {
        val themePrimary = 0xFF5B7C99L
        val followClass = LiveIslandStyleResolver.resolveAccentArgb(
            config = LiveNotifyConfig(accent = LiveIslandAccent.FOLLOW_THEME),
            isUrgentTodo = false,
            themePrimaryArgb = themePrimary
        )
        assertEquals(themePrimary, followClass)

        val followTodo = LiveIslandStyleResolver.resolveAccentArgb(
            config = LiveNotifyConfig(accent = LiveIslandAccent.FOLLOW_THEME),
            isUrgentTodo = true,
            themePrimaryArgb = themePrimary
        )
        assertEquals(0xFFD9653BL, followTodo)

        val explicit = LiveIslandStyleResolver.resolveAccentArgb(
            config = LiveNotifyConfig(accent = LiveIslandAccent.LAVENDER),
            isUrgentTodo = false,
            themePrimaryArgb = themePrimary
        )
        assertEquals(LiveIslandAccent.LAVENDER.colorHex, explicit)

        val (solidSegs, solidPts) = LiveIslandStyleResolver.buildSegmentSpecs(LiveIslandProgressStyle.SOLID, explicit)
        assertEquals(1, solidSegs.size)
        assertEquals(100, solidSegs.sumOf { it.first })
        assertTrue(solidPts.isEmpty())

        val (multiSegs, multiPts) = LiveIslandStyleResolver.buildSegmentSpecs(LiveIslandProgressStyle.SEGMENTED, explicit)
        assertEquals(3, multiSegs.size)
        assertEquals(100, multiSegs.sumOf { it.first })
        assertEquals(2, multiPts.size)
        assertTrue(multiPts.all { it.first in 1..99 })
    }

    @Test
    fun backupRoundTrip_preservesLiveIslandStyle_andStripsLocalCustomImagePath() {
        val table = CourseTableEntity("t1", "测试课表", semesterStartDate = "2026-09-07")
        val settings = AppSettings(
            liveNotify = LiveNotifyConfig(
                capsuleIcon = LiveIslandIcon.MASCOT,
                largeIconMode = LiveIslandLargeIconMode.CUSTOM_IMAGE,
                customLargeIconPath = "/data/user/0/app.xiaoke.schedule/files/live_island_avatar.png",
                chipMode = LiveIslandChipMode.LOCATION,
                accent = LiveIslandAccent.SKY,
                progressStyle = LiveIslandProgressStyle.SEGMENTED,
                trackerMode = LiveIslandTrackerMode.DOT,
                refreshMode = LiveRefreshMode.BALANCED
            )
        )
        val json = BackupSerializer.exportJson(
            table = table,
            periods = WustCampusPresets.periodsFor(WustCampusPresets.HUANGJIAHU),
            courses = emptyList(),
            holidays = emptyList(),
            tasks = emptyList(),
            settings = settings
        )
        val parsed = BackupSerializer.parseJson(json)
        assertEquals(LiveIslandIcon.MASCOT, parsed.liveNotify.capsuleIcon)
        assertEquals(LiveIslandLargeIconMode.CUSTOM_IMAGE, parsed.liveNotify.largeIconMode)
        assertNull("Local file path must not be exported into portable backup JSON", parsed.liveNotify.customLargeIconPath)
        assertEquals(LiveIslandChipMode.LOCATION, parsed.liveNotify.chipMode)
        assertEquals(LiveIslandAccent.SKY, parsed.liveNotify.accent)
        assertEquals(LiveIslandProgressStyle.SEGMENTED, parsed.liveNotify.progressStyle)
        assertEquals(LiveIslandTrackerMode.DOT, parsed.liveNotify.trackerMode)
        assertEquals(LiveRefreshMode.BALANCED, parsed.liveNotify.refreshMode)
    }

    @Test
    fun liveNotificationAssetsExist_andAndroid16PromotableInvariantsHold() {
        val srcMain = resolveSrcMain()
        val drawableDir = File(srcMain, "res/drawable")
        val requiredDrawables = listOf(
            "ic_notification.xml",
            "ic_live_book.xml",
            "ic_live_cap.xml",
            "ic_live_alarm.xml",
            "ic_live_spark.xml",
            "ic_live_bear.xml"
        )
        for (name in requiredDrawables) {
            assertTrue("Missing live island vector drawable: $name", File(drawableDir, name).exists())
        }

        val mgrText = File(srcMain, "java/cn/wust/campus/notify/LiveNotificationManager.kt").readText()
        assertFalse("LiveNotificationManager must NEVER call setColorized(true)", mgrText.contains("setColorized(true)"))
        assertFalse("LiveNotificationManager must NEVER use RemoteViews", mgrText.contains("RemoteViews"))
        assertTrue("LiveNotificationManager must wire setProgressTrackerIcon", mgrText.contains("setProgressTrackerIcon"))
        assertTrue("LiveNotificationManager must wire setLargeIcon", mgrText.contains("setLargeIcon"))
        assertFalse("LiveNotificationManager must NOT enable second-level Chronometer ticking", mgrText.contains("setUsesChronometer(true)"))
        assertFalse("LiveNotificationManager must NOT enable second-level Chronometer countdown", mgrText.contains("setChronometerCountDown(true)"))
        assertTrue("LiveNotificationManager must hide raw system chronometer/timestamp via setShowWhen(false)", mgrText.contains("setShowWhen(false)"))

        val schedText = File(srcMain, "java/cn/wust/campus/notify/ReminderScheduler.kt").readText()
        val recvText = File(srcMain, "java/cn/wust/campus/notify/ReminderReceivers.kt").readText()
        assertTrue("ReminderScheduler must schedule ACTION_LIVE_REFRESH", schedText.contains("ACTION_LIVE_REFRESH"))
        assertTrue("ReminderReceivers must handle ACTION_LIVE_REFRESH", recvText.contains("ACTION_LIVE_REFRESH"))
    }

    @Test
    fun formatExpandedContentText_prependsMinuteLevelBadgeWithoutDuplicating() {
        val preClass = LiveEventPayload(
            id = "class_1",
            tag = "课前提醒",
            title = "概率论与数理统计",
            subtitle = "教一 1104 · 08:20 上课",
            badge = "25 分钟后",
            progressPercent = 18,
            isUrgentTodo = false
        )
        assertEquals(
            "25 分钟后 · 教一 1104 · 08:20 上课",
            LiveIslandStyleResolver.formatExpandedContentText(preClass)
        )

        val alreadyIncluded = preClass.copy(subtitle = "25 分钟后 · 教一 1104")
        assertEquals(
            "25 分钟后 · 教一 1104",
            LiveIslandStyleResolver.formatExpandedContentText(alreadyIncluded)
        )
    }

    @Test
    fun liveIslandControlsAndSegmentedRow_preventEllipsisAndSwatchClipping() {
        val srcMain = resolveSrcMain()
        val primitivesSrc = File(srcMain, "java/cn/wust/campus/ui/components/UiPrimitives.kt").readText()
        val segmentedFn = primitivesSrc.substringAfter("fun <T> AppSegmentedChoiceRow(")
            .substringBefore("fun AppWeekdayPillRow(")
        assertFalse(
            "AppSegmentedChoiceRow 不应使用自带 24dp 内边距挤压 4 项中文标签的 SingleChoiceSegmentedButtonRow",
            segmentedFn.contains("SingleChoiceSegmentedButtonRow")
        )
        assertTrue(
            "AppSegmentedChoiceRow 应使用自适应单行字号组件 AutoFitSingleLineText 防止大字号/窄屏省略号截断",
            segmentedFn.contains("AutoFitSingleLineText")
        )

        val liveSectionSrc = File(srcMain, "java/cn/wust/campus/ui/profile/LiveIslandStyleSection.kt").readText()
        assertTrue(
            "进度条配色应按多行网格（LiveIslandAccent.entries.chunked）完整展示全部色板，避免横向滚动在右边缘半字裁切",
            liveSectionSrc.contains("LiveIslandAccent.entries.chunked(")
        )
        assertFalse(
            "LiveIslandStyleSection 不应继续对进度条色板使用 horizontalScroll 导致右边缘截断",
            liveSectionSrc.contains("horizontalScroll")
        )
    }
}

