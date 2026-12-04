package cn.wust.campus.ui.navigation

import cn.wust.campus.data.prefs.StartTab

enum class MainTab(val label: String) {
    TODAY("今日"),
    SCHEDULE("课表"),
    CAMPUS("校园"),
    PROFILE("我的")
}

sealed interface SubRoute {
    data object Grades : SubRoute
    data object MajorProgress : SubRoute
    data object Exams : SubRoute
    data object SchoolBus : SubRoute
    data object CampusCustomize : SubRoute
    data class ScheduleSettings(val initialTab: Int = 0) : SubRoute
    data object WidgetSettings : SubRoute
    data object AppSettings : SubRoute
    data object LiveNotifySettings : SubRoute
    data object AboutCommunity : SubRoute
    data object DeveloperMode : SubRoute
}

data class StartTabResolution(
    val initialized: Boolean,
    val activeTab: MainTab
)

/**
 * 纯 Kotlin 导航状态编解码器：
 * 用于 rememberSaveable 持久化底栏 Tab 与二级页面栈，确保旋转屏幕、切换深浅色主题或系统回收进程重建后
 * 准确恢复用户当前所在页面，不回退到首页。
 */
object NavRouteCodec {
    private const val PREFIX_SCHEDULE_SETTINGS = "schedule_settings:"

    fun mapStartTab(startTab: StartTab): MainTab = when (startTab) {
        StartTab.TODAY -> MainTab.TODAY
        StartTab.SCHEDULE -> MainTab.SCHEDULE
        StartTab.CAMPUS -> MainTab.CAMPUS
    }

    /**
     * 启动默认页面解析：
     * 必须在 uiState.isStateLoaded == true（DataStore 已完成读取）后才允许锁定 startTabInitialized = true，
     * 防止首帧占位态（默认 StartTab.TODAY）抢先锁死启动页导致用户设置的「课表 / 校园」失效。
     */
    fun resolveStartTab(
        isStateLoaded: Boolean,
        startTabInitialized: Boolean,
        configuredStartTab: StartTab,
        currentActiveTab: MainTab
    ): StartTabResolution = when {
        startTabInitialized -> StartTabResolution(initialized = true, activeTab = currentActiveTab)
        !isStateLoaded -> StartTabResolution(initialized = false, activeTab = currentActiveTab)
        else -> StartTabResolution(initialized = true, activeTab = mapStartTab(configuredStartTab))
    }

    fun encodeTab(tab: MainTab): String = tab.name

    fun decodeTab(raw: String?): MainTab =
        MainTab.entries.firstOrNull { it.name == raw } ?: MainTab.TODAY

    fun encodeRoute(route: SubRoute): String = when (route) {
        SubRoute.Grades -> "grades"
        SubRoute.MajorProgress -> "major_progress"
        SubRoute.Exams -> "exams"
        SubRoute.SchoolBus -> "school_bus"
        SubRoute.CampusCustomize -> "campus_customize"
        is SubRoute.ScheduleSettings -> "$PREFIX_SCHEDULE_SETTINGS${route.initialTab.coerceIn(0, 3)}"
        SubRoute.WidgetSettings -> "widget_settings"
        SubRoute.AppSettings -> "app_settings"
        SubRoute.LiveNotifySettings -> "live_notify_settings"
        SubRoute.AboutCommunity -> "about_community"
        SubRoute.DeveloperMode -> "developer_mode"
    }

    fun decodeRoute(raw: String): SubRoute? = when {
        raw == "grades" -> SubRoute.Grades
        raw == "major_progress" -> SubRoute.MajorProgress
        raw == "exams" -> SubRoute.Exams
        raw == "school_bus" -> SubRoute.SchoolBus
        raw == "campus_customize" -> SubRoute.CampusCustomize
        raw.startsWith(PREFIX_SCHEDULE_SETTINGS) -> {
            val tab = raw.removePrefix(PREFIX_SCHEDULE_SETTINGS).toIntOrNull()?.coerceIn(0, 3) ?: 0
            SubRoute.ScheduleSettings(tab)
        }
        raw == "widget_settings" -> SubRoute.WidgetSettings
        raw == "app_settings" -> SubRoute.AppSettings
        raw == "live_notify_settings" -> SubRoute.LiveNotifySettings
        raw == "about_community" -> SubRoute.AboutCommunity
        raw == "developer_mode" -> SubRoute.DeveloperMode
        else -> null
    }

    fun encodeStack(stack: List<SubRoute>): ArrayList<String> =
        ArrayList(stack.map(::encodeRoute))

    fun decodeStack(raw: List<String>?): List<SubRoute> =
        raw.orEmpty().mapNotNull(::decodeRoute)
}
