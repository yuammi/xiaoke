package cn.wust.campus.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import cn.wust.campus.MainActivity
import cn.wust.campus.WustCampusApp
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.domain.DailyAgendaResolver
import cn.wust.campus.domain.ScheduleDateUtils
import cn.wust.campus.domain.TaskDeadlineFormatter
import cn.wust.campus.domain.TermPhase
import java.time.LocalDate
import java.time.LocalTime

class CompactCourseWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val graph = (context.applicationContext as WustCampusApp).graph
        val settings = graph.settingsRepo.getSettings()
        val scheduleDao = graph.db.scheduleDao()
        val table = scheduleDao.getTable(settings.activeTableId)
        val courses = scheduleDao.getCoursesWithWeeks(settings.activeTableId)
        val periods = scheduleDao.getPeriods().ifEmpty {
            WustCampusPresets.periodsFor(table?.campusPreset ?: WustCampusPresets.HUANGJIAHU)
        }
        val holidays = scheduleDao.getHolidays()
        val today = LocalDate.now()
        val now = LocalTime.now()

        val dayAgenda = DailyAgendaResolver.resolveDayAgenda(
            date = today,
            semesterStartDate = table?.semesterStartDate,
            totalWeeks = table?.totalWeeks ?: 20,
            courses = courses,
            holidays = holidays
        )
        val nextWindow = DailyAgendaResolver.pickNextOrCurrentCourse(dayAgenda.courses, periods, now)

        val systemDark = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val isDark = when (settings.widgetStyle.themeMode) {
            "dark" -> true
            "light" -> false
            else -> systemDark
        }
        val fontScale = settings.widgetStyle.fontScale.multiplier
        val alpha = (settings.widgetStyle.alphaPercent.coerceIn(40, 100) / 100f)
        val bgColor = if (isDark) Color(0xFF1D1B16).copy(alpha = alpha) else Color(0xFFFDFBF4).copy(alpha = alpha)
        val fgColor = if (isDark) Color(0xFFE7E2D5) else Color(0xFF1D1C16)
        val mutedColor = if (isDark) Color(0xFFCBC6B4) else Color(0xFF4A4739)

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ColorProvider(bgColor))
                    .cornerRadius(18.dp)
                    .padding(12.dp)
                    .clickable(actionStartActivity<MainActivity>())
            ) {
                if (nextWindow != null) {
                    val course = nextWindow.item.course
                    val timeLabel = if (nextWindow.isInProgress) {
                        "上课中 · ${nextWindow.endTimeText} 下课"
                    } else {
                        nextWindow.startTimeText
                    }
                    Text(
                        text = course.name,
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(fgColor), fontWeight = FontWeight.Bold, fontSize = (14f * fontScale).sp)
                    )
                    Spacer(GlanceModifier.height(4.dp))
                    val sub = if (settings.widgetStyle.hideLocation || course.location.isBlank()) {
                        timeLabel
                    } else {
                        "$timeLabel · ${course.location}"
                    }
                    Text(
                        text = sub,
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(mutedColor), fontSize = (12f * fontScale).sp)
                    )
                } else {
                    val primaryText = when {
                        dayAgenda.isRestDay -> dayAgenda.holidayBadge ?: "今日放假"
                        dayAgenda.termStatus.phase != TermPhase.ACTIVE ->
                            ScheduleDateUtils.formatShortStatus(dayAgenda.termStatus)
                        dayAgenda.courses.isNotEmpty() -> "今日课程已结束"
                        else -> "今日无课"
                    }
                    val secondaryText = when {
                        dayAgenda.courses.isNotEmpty() -> "今日共 ${dayAgenda.courses.size} 节课"
                        else -> table?.name ?: "小科"
                    }
                    Text(
                        text = primaryText,
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(fgColor), fontWeight = FontWeight.Bold, fontSize = (14f * fontScale).sp)
                    )
                    Spacer(GlanceModifier.height(4.dp))
                    Text(
                        text = secondaryText,
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(mutedColor), fontSize = (12f * fontScale).sp)
                    )
                }
            }
        }
    }
}

class AgendaWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val graph = (context.applicationContext as WustCampusApp).graph
        val settings = graph.settingsRepo.getSettings()
        val scheduleDao = graph.db.scheduleDao()
        val table = scheduleDao.getTable(settings.activeTableId)
        val courses = scheduleDao.getCoursesWithWeeks(settings.activeTableId)
        val periods = scheduleDao.getPeriods().ifEmpty {
            WustCampusPresets.periodsFor(table?.campusPreset ?: WustCampusPresets.HUANGJIAHU)
        }
        val holidays = scheduleDao.getHolidays()
        val nowMs = System.currentTimeMillis()
        val tasks = DailyAgendaResolver.sortPendingTasksForWidget(
            cn.wust.campus.platforms.PlatformCatalog.filterEnabledTasks(
                graph.db.todoAndPlatformDao().getAllTasks(),
                settings.enabledLearningPlatforms
            ),
            nowMs = nowMs
        )
        val today = LocalDate.now()
        val now = LocalTime.now()

        val dayAgenda = DailyAgendaResolver.resolveDayAgenda(
            date = today,
            semesterStartDate = table?.semesterStartDate,
            totalWeeks = table?.totalWeeks ?: 20,
            courses = courses,
            holidays = holidays
        )
        val remainingWindows = DailyAgendaResolver.remainingCourseWindows(dayAgenda.courses, periods, now).take(2)

        val systemDark = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val isDark = when (settings.widgetStyle.themeMode) {
            "dark" -> true
            "light" -> false
            else -> systemDark
        }
        val fontScale = settings.widgetStyle.fontScale.multiplier
        val alpha = (settings.widgetStyle.alphaPercent.coerceIn(40, 100) / 100f)
        val bgColor = if (isDark) Color(0xFF1D1B16).copy(alpha = alpha) else Color(0xFFFDFBF4).copy(alpha = alpha)
        val fgColor = if (isDark) Color(0xFFE7E2D5) else Color(0xFF1D1C16)
        val mutedColor = if (isDark) Color(0xFFCBC6B4) else Color(0xFF4A4739)

        provideContent {
            Row(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ColorProvider(bgColor))
                    .cornerRadius(20.dp)
                    .padding(12.dp)
                    .clickable(actionStartActivity<MainActivity>())
            ) {
                Column(modifier = GlanceModifier.defaultWeight().padding(end = 8.dp)) {
                    Text(
                        text = dayAgenda.holidayBadge ?: "今日课程",
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(fgColor), fontWeight = FontWeight.Bold, fontSize = (12f * fontScale).sp)
                    )
                    Spacer(GlanceModifier.height(6.dp))
                    if (remainingWindows.isEmpty()) {
                        val emptyLabel = when {
                            dayAgenda.isRestDay -> "今日放假"
                            dayAgenda.termStatus.phase != TermPhase.ACTIVE ->
                                ScheduleDateUtils.formatShortStatus(dayAgenda.termStatus)
                            dayAgenda.courses.isNotEmpty() -> "今日课程已结束"
                            else -> "今日无课"
                        }
                        Text(
                            text = emptyLabel,
                            maxLines = 1,
                            style = TextStyle(color = ColorProvider(mutedColor), fontSize = (11f * fontScale).sp)
                        )
                    } else {
                        for (win in remainingWindows) {
                            val c = win.item.course
                            val timePrefix = if (win.isInProgress) "上课中" else win.startTimeText
                            Text(
                                text = c.name,
                                maxLines = 1,
                                style = TextStyle(color = ColorProvider(fgColor), fontSize = (11f * fontScale).sp, fontWeight = FontWeight.Medium)
                            )
                            Text(
                                text = if (settings.widgetStyle.hideLocation || c.location.isBlank()) {
                                    timePrefix
                                } else {
                                    "$timePrefix ${c.location}"
                                },
                                maxLines = 1,
                                style = TextStyle(color = ColorProvider(mutedColor), fontSize = (10f * fontScale).sp)
                            )
                            Spacer(GlanceModifier.height(4.dp))
                        }
                    }
                }

                Column(modifier = GlanceModifier.defaultWeight().padding(start = 8.dp)) {
                    Text(
                        text = "待办 ${tasks.size}",
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(fgColor), fontWeight = FontWeight.Bold, fontSize = (12f * fontScale).sp)
                    )
                    Spacer(GlanceModifier.height(6.dp))
                    if (tasks.isEmpty()) {
                        Text(
                            text = "暂无待办",
                            maxLines = 1,
                            style = TextStyle(color = ColorProvider(mutedColor), fontSize = (11f * fontScale).sp)
                        )
                    } else {
                        for (t in tasks.take(2)) {
                            val dueText = TaskDeadlineFormatter.resolve(t, nowMs = nowMs, compact = true).label
                            Text(
                                text = t.title,
                                maxLines = 1,
                                style = TextStyle(color = ColorProvider(fgColor), fontSize = (11f * fontScale).sp, fontWeight = FontWeight.Medium)
                            )
                            Text(
                                text = dueText,
                                maxLines = 1,
                                style = TextStyle(color = ColorProvider(mutedColor), fontSize = (10f * fontScale).sp)
                            )
                            Spacer(GlanceModifier.height(4.dp))
                        }
                    }
                }
            }
        }
    }
}

class CompactCourseWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CompactCourseWidget()
}

class AgendaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AgendaWidget()
}
