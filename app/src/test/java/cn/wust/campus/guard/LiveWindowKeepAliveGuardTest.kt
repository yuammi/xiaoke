package cn.wust.campus.guard

import cn.wust.campus.data.prefs.LiveIslandChipMode
import cn.wust.campus.data.prefs.LiveNotifyConfig
import cn.wust.campus.data.prefs.LiveRefreshMode
import cn.wust.campus.domain.LiveNotificationAction
import cn.wust.campus.domain.LiveWindowEngine
import cn.wust.campus.notify.LiveEventPayload
import cn.wust.campus.notify.LiveIslandStyleResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 窗口级轻前台服务（无课 0 驻留、复用同一通知 ID、亮屏整点每分钟刷新、灭屏休眠、内容签名去重）与
 * OPPO ColorOS 流体云 / Android 16 实时通知保活省电守卫测试。
 */
class LiveWindowKeepAliveGuardTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun ms(y: Int, m: Int, d: Int, h: Int, min: Int, sec: Int = 0, millis: Int = 0): Long =
        LocalDateTime.of(y, m, d, h, min, sec, millis * 1_000_000)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    @Test
    fun previewSession_countsDownMinuteByMinute_switchesToInClass_andExpiresCleanly() {
        // 用户在 14:05:22 点击「发送实况通知」测试按钮
        val clickAt = ms(2026, 9, 7, 14, 5, 22)
        val session = LiveWindowEngine.createPreviewSession(
            nowMs = clickAt,
            zoneId = zone,
            title = "操作系统",
            location = "教一 1205",
            leadMinutes = 25,
            durationMinutes = 45,
            includeInClass = true,
            forceFallback = false
        )

        // 对齐到 14:30:00 开课，保证下一分钟整点（14:06:00）立即跳变为 24分后
        assertEquals("14:30", session.startTimeText)
        assertEquals("15:15", session.endTimeText)
        assertTrue(session.isActiveAt(clickAt))

        val p0 = LiveWindowEngine.buildPreviewPayload(clickAt, session)
        assertEquals("25分后", LiveIslandStyleResolver.formatChipText(LiveIslandChipMode.COUNTDOWN, p0))

        // 38 秒后手机时钟跳到 14:06:00.250 -> 胶囊立即刷新为「24分后」
        val tick1 = ms(2026, 9, 7, 14, 6, 0, 250)
        val p1 = LiveWindowEngine.buildPreviewPayload(tick1, session)
        assertEquals("24分后", LiveIslandStyleResolver.formatChipText(LiveIslandChipMode.COUNTDOWN, p1))
        assertTrue("Progress should advance or stay monotonic", p1.progressPercent >= p0.progressPercent)

        // 14:07:00.250 -> 「23分后」
        val tick2 = ms(2026, 9, 7, 14, 7, 0, 250)
        val p2 = LiveWindowEngine.buildPreviewPayload(tick2, session)
        assertEquals("23分后", LiveIslandStyleResolver.formatChipText(LiveIslandChipMode.COUNTDOWN, p2))

        // 到达 14:30:00.250 -> 自动切换为「上课进度 · 剩45分」
        val inClassTick = ms(2026, 9, 7, 14, 30, 0, 250)
        val pInClass = LiveWindowEngine.buildPreviewPayload(inClassTick, session)
        assertEquals("上课进度", pInClass.tag)
        assertEquals("剩45分", LiveIslandStyleResolver.formatChipText(LiveIslandChipMode.COUNTDOWN, pInClass))

        // 到达 15:15:01 -> 预览窗口结束，自动消岛并停止服务
        val afterEnd = ms(2026, 9, 7, 15, 15, 1)
        assertFalse(session.isActiveAt(afterEnd))
    }

    @Test
    fun contentSignatureDedupe_blocksRedundantNotify_andAllowsRealChangesOrForceRepost() {
        val config = LiveNotifyConfig()
        val payload25 = LiveEventPayload(
            id = "class_c1",
            tag = "课前提醒",
            title = "计算机网络",
            subtitle = "教三 3103 · 10:20 上课",
            badge = "25 分钟后",
            progressPercent = 18,
            isUrgentTodo = false,
            location = "教三 3103"
        )
        val sigA = LiveWindowEngine.buildSignature(
            config = config,
            primary = payload25,
            alternate = null,
            accentArgb = 0xFF4A7C59L,
            useFallback = false
        )
        val sigDuplicate = LiveWindowEngine.buildSignature(
            config = config,
            primary = payload25.copy(),
            alternate = null,
            accentArgb = 0xFF4A7C59L,
            useFallback = false
        )

        assertTrue("First post must be allowed", LiveWindowEngine.shouldPostNotification(null, sigA, forceRepost = false))
        assertFalse("Identical signature within same minute must be deduplicated", LiveWindowEngine.shouldPostNotification(sigA, sigDuplicate, forceRepost = false))
        assertTrue("Explicit manual test/style preview must bypass dedupe when forceRepost=true", LiveWindowEngine.shouldPostNotification(sigA, sigDuplicate, forceRepost = true))

        val sigNextMin = LiveWindowEngine.buildSignature(
            config = config,
            primary = payload25.copy(badge = "24 分钟后", progressPercent = 20),
            alternate = null,
            accentArgb = 0xFF4A7C59L,
            useFallback = false
        )
        assertTrue("Minute countdown change must trigger notification update", LiveWindowEngine.shouldPostNotification(sigA, sigNextMin, forceRepost = false))
    }

    @Test
    fun screenAwareTicker_runsOnlyInActiveWindow_sleepsWhenScreenOff_andAlignsToMinuteWhenOn() {
        val now = ms(2026, 9, 7, 8, 5, 20)
        val dummyPayload = LiveEventPayload("c1", "课前提醒", "高数", "教一 · 08:20 上课", "15 分钟后", 50, false, targetTimeMillis = ms(2026, 9, 7, 8, 20, 0))

        // 1. 无活跃事件 / 已收起 / 已关闭 -> 绝不运行前台服务（0 驻留）
        assertFalse(LiveWindowEngine.shouldRunForegroundWindow(LiveNotificationAction.Cancel, hasActivePreview = false))
        assertFalse(LiveWindowEngine.shouldRunForegroundWindow(LiveNotificationAction.KeepDismissed, hasActivePreview = false))
        assertFalse(LiveWindowEngine.shouldRunForegroundWindow(LiveNotificationAction.KeepPreview, hasActivePreview = false))

        // 2. 处于课前/课中/紧急待办窗口，或处于有效测试预览期内 -> 启动窗口级轻前台服务保活流体云
        assertTrue(LiveWindowEngine.shouldRunForegroundWindow(LiveNotificationAction.Show(dummyPayload, null), hasActivePreview = false))
        assertTrue(LiveWindowEngine.shouldRunForegroundWindow(LiveNotificationAction.KeepPreview, hasActivePreview = true))

        // 3. 灭屏状态（手机放口袋/桌上息屏）：返回 null，0 次 Handler 刷新唤醒！
        assertNull(
            LiveWindowEngine.computeNextInteractiveTickDelayMs(
                nowMs = now,
                isScreenInteractive = false,
                refreshMode = LiveRefreshMode.REALTIME,
                nextBoundaryMs = ms(2026, 9, 7, 8, 20, 0)
            )
        )

        // 4. 亮屏 + REALTIME：精准对齐到下一分钟整点 +250ms（08:05:20 -> 08:06:00.250，延迟 40_250ms）
        val realtimeDelay = LiveWindowEngine.computeNextInteractiveTickDelayMs(
            nowMs = now,
            isScreenInteractive = true,
            refreshMode = LiveRefreshMode.REALTIME,
            nextBoundaryMs = ms(2026, 9, 7, 8, 20, 0)
        )
        assertNotNull(realtimeDelay)
        assertEquals(40_250L, realtimeDelay!!)

        // 5. 亮屏 + BALANCED（距边界 > 5 分钟）：对齐到下一个 5 分钟整点 +250ms（08:05:20 -> 08:10:00.250）
        val balancedDelay = LiveWindowEngine.computeNextInteractiveTickDelayMs(
            nowMs = now,
            isScreenInteractive = true,
            refreshMode = LiveRefreshMode.BALANCED,
            nextBoundaryMs = ms(2026, 9, 7, 8, 20, 0)
        )
        assertEquals(280_250L, balancedDelay)

        // 6. 亮屏 + POWER_SAVER：中间不唤醒，仅在阶段边界（如 08:20 开课切换）触发一次
        val saverDelay = LiveWindowEngine.computeNextInteractiveTickDelayMs(
            nowMs = now,
            isScreenInteractive = true,
            refreshMode = LiveRefreshMode.POWER_SAVER,
            nextBoundaryMs = ms(2026, 9, 7, 8, 20, 0)
        )
        assertEquals(ms(2026, 9, 7, 8, 20, 0) + 250L - now, saverDelay)

        // 7. 提前 300ms 抖动唤醒归一化：08:05:59.700 应归入 08:06:00 之后，防止倒计时少减 1 分钟
        val earlyTick = ms(2026, 9, 7, 8, 5, 59, 700)
        assertTrue(LiveWindowEngine.normalizeTickNowMs(earlyTick) >= ms(2026, 9, 7, 8, 6, 0))
    }

    @Test
    fun manifestAndServiceWiring_enforceWindowScopedSpecialUseFgs_andColorOsFluidCloudInvariants() {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        val srcMain = if (File(cwd, "src/main").exists()) File(cwd, "src/main") else File(cwd, "app/src/main")

        val manifest = File(srcMain, "AndroidManifest.xml").readText()
        assertTrue("Manifest must declare FOREGROUND_SERVICE", manifest.contains("android.permission.FOREGROUND_SERVICE"))
        assertTrue("Manifest must declare FOREGROUND_SERVICE_SPECIAL_USE", manifest.contains("android.permission.FOREGROUND_SERVICE_SPECIAL_USE"))
        assertTrue("Manifest must register LiveWindowForegroundService", manifest.contains(".notify.LiveWindowForegroundService"))
        assertTrue("Service must use specialUse foregroundServiceType", manifest.contains("""android:foregroundServiceType="specialUse""""))
        assertTrue("Service must include PROPERTY_SPECIAL_USE_FGS_SUBTYPE", manifest.contains("android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"))
        assertFalse("Must NEVER use intrusive AccessibilityService for keep-alive", manifest.contains("AccessibilityService"))

        val mgrSrc = File(srcMain, "java/cn/wust/campus/notify/LiveNotificationManager.kt").readText()
        assertTrue(
            "Android 16 / ColorOS Fluid Cloud builder must also set standard builder.setProgress(100, progressValue, false)",
            mgrSrc.contains(".setProgress(100, progressValue, false)")
        )
        assertTrue(
            "LiveNotificationManager must set FOREGROUND_SERVICE_IMMEDIATE to avoid 10s promotion delay",
            mgrSrc.contains("FOREGROUND_SERVICE_IMMEDIATE")
        )
        assertTrue(
            "LiveNotificationManager.cancelAll must stop LiveWindowForegroundService before canceling notification",
            mgrSrc.contains("LiveWindowForegroundService.stop")
        )

        val fgsFile = File(srcMain, "java/cn/wust/campus/notify/LiveWindowForegroundService.kt")
        assertTrue("LiveWindowForegroundService.kt must exist", fgsFile.exists())
        val fgsSrc = fgsFile.readText()
        assertTrue("FGS must reuse LiveNotificationManager.NOTIFICATION_ID (single notification, no extra keep-alive card)", fgsSrc.contains("LiveNotificationManager.NOTIFICATION_ID"))
        assertTrue("FGS must listen for Intent.ACTION_TIME_TICK", fgsSrc.contains("ACTION_TIME_TICK"))
        assertTrue("FGS must listen for Intent.ACTION_SCREEN_ON and ACTION_SCREEN_OFF", fgsSrc.contains("ACTION_SCREEN_ON") && fgsSrc.contains("ACTION_SCREEN_OFF"))
        assertTrue("FGS must self-stop when window ends", fgsSrc.contains("stopSelf()"))

        val mainActSrc = File(srcMain, "java/cn/wust/campus/MainActivity.kt").readText()
        assertTrue("MainActivity must self-heal live window on ON_RESUME", mainActSrc.contains("onAppResumed"))
    }
}
