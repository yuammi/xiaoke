package cn.wust.campus.data.prefs

import cn.wust.campus.data.db.PeriodTimeEntity
import kotlinx.serialization.Serializable

enum class AppThemeMode { SYSTEM, LIGHT, DARK }

enum class AppThemePalette(val displayName: String) {
    OLIVE("拾光暖金"),
    OCEAN("晨雾青蓝"),
    FOREST("苍苔森绿"),
    ROSE("晚霞藕粉"),
    DYNAMIC("跟随壁纸"),
    CUSTOM("自定义")
}

@Serializable
enum class AppThemeStyle(val displayName: String) {
    TONAL_SPOT("标准"),
    NEUTRAL("素雅"),
    MONOCHROME("极简"),
    FIDELITY("还原"),
    VIBRANT("鲜明"),
    EXPRESSIVE("灵动")
}

@Serializable
enum class AppThemeContrast(val displayName: String, val value: Double) {
    DEFAULT("标准", 0.0),
    MEDIUM("增强", 0.5),
    HIGH("高对比", 1.0)
}

@Serializable
enum class AppIconPreset(
    val id: String,
    val displayName: String,
    val bgHex: Long,
    val lightHex: Long,
    val darkHex: Long,
    val aliasName: String
) {
    MOSS("moss", "苍苔森绿", 0xFF6DA686, 0xFF86BD9E, 0xFF548C6C, "MainActivityAliasMoss"),
    AMBER("amber", "拾光暖金", 0xFFDFAD5B, 0xFFEAC37E, 0xFFCA933E, "MainActivityAliasAmber"),
    SKY("sky", "沁湖晴蓝", 0xFF6EA5D8, 0xFF88BAE8, 0xFF5289BE, "MainActivityAliasSky"),
    PEACH("peach", "晚霞蜜桃", 0xFFDF8A9B, 0xFFEDA2B1, 0xFFC96F82, "MainActivityAliasPeach"),
    LAVENDER("lavender", "暮色紫藤", 0xFF857EC0, 0xFF9E98D4, 0xFF6B64AA, "MainActivityAliasLavender"),
    TERRACOTTA("terracotta", "焦糖陶红", 0xFFC46B54, 0xFFD7836D, 0xFFAC533D, "MainActivityAliasTerracotta"),
    NAVY("navy", "深海群青", 0xFF243A54, 0xFF355275, 0xFF18283B, "MainActivityAliasNavy"),
    CHARCOAL("charcoal", "静谧炭黑", 0xFF1B1B1D, 0xFF2A2A2E, 0xFF131315, "MainActivityAliasCharcoal")
}

enum class StartTab(val displayName: String) {
    TODAY("今日"),
    SCHEDULE("课表"),
    CAMPUS("校园")
}

enum class CoursePalettePreset(val displayName: String) {
    SHIGUANG("拾光柔彩"),
    MORANDI("莫兰迪"),
    FRESH("清新高亮")
}

enum class FontScaleOption(val displayName: String, val multiplier: Float) {
    SM("小", 0.9f),
    MD("标准", 1.0f),
    LG("大", 1.12f)
}

enum class SyncInterval(val displayName: String, val hours: Long) {
    ONE_HOUR("每 1 小时", 1),
    THREE_HOURS("每 3 小时", 3),
    SIX_HOURS("每 6 小时", 6),
    MANUAL("仅手动", 0)
}

enum class LiveNotifyPriority(val displayName: String) {
    CLASS_FIRST("上课提醒优先"),
    URGENT_TODO_FIRST("紧急待办优先")
}

enum class OemLiveProfile(
    val brand: String,
    val featureName: String,
    val fallbackNote: String
) {
    HYPEROS("小米", "超级岛", "澎湃 OS 3 / Android 16 已支持标准实时通知上岛；旧版或未开启权限时将改用通知栏常驻提醒。"),
    COLOROS("OPPO", "流体云", "ColorOS 16（Android 16）流体云已原生接入标准实时通知，请在下方「实时通知权限」开启本应用权限；旧版将改用通知栏常驻提醒。"),
    ORIGINOS("vivo", "原子岛", "OriginOS 6 / Android 16 支持标准实时通知；旧版或未开启权限时将改用通知栏常驻提醒。"),
    MAGICOS("荣耀", "灵动胶囊", "MagicOS / Android 16 支持标准实时通知；旧版或未开启权限时将改用通知栏常驻提醒。"),
    HARMONYOS("华为", "实况窗", "系统未开放标准实时通知上岛时，将自动改用通知栏常驻提醒。"),
    ANDROID16("通用", "实时通知", "Android 16 原生支持顶部胶囊与进度样式，请在下方确认「实时通知权限」已开启；Android 15 及以下自动改用通知栏常驻提醒。");

    val label: String get() = "$brand · $featureName"
}

fun detectOemLiveProfile(manufacturer: String?): OemLiveProfile {
    val m = manufacturer?.trim()?.lowercase().orEmpty()
    return when {
        m.contains("oppo") || m.contains("oneplus") || m.contains("realme") -> OemLiveProfile.COLOROS
        m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> OemLiveProfile.HYPEROS
        m.contains("vivo") || m.contains("iqoo") -> OemLiveProfile.ORIGINOS
        m.contains("honor") -> OemLiveProfile.MAGICOS
        m.contains("huawei") -> OemLiveProfile.HARMONYOS
        else -> OemLiveProfile.ANDROID16
    }
}

@Serializable
data class ScheduleStyleConfig(
    val bgPreset: String = "none", // "none" | "warm_mist" | "lake_blue" | "sunset_rose"
    val customBgUri: String? = null,
    val bgBlurDp: Int = 0,          // 0..12
    val bgScrimPercent: Int = 18,   // 0..65
    val blockAlphaPercent: Int = 96, // 55..100
    val cornerRadiusDp: Int = 12,   // 4..18
    val rowHeightDp: Int = 60,      // 48..76
    val fontScale: FontScaleOption = FontScaleOption.MD,
    val hideGridLines: Boolean = false,
    val hideSectionTime: Boolean = false,
    val showLocationAt: Boolean = false,
    val showTeacher: Boolean = false,
    val palettePreset: CoursePalettePreset = CoursePalettePreset.SHIGUANG
)

@Serializable
data class WidgetStyleConfig(
    val alphaPercent: Int = 92,
    val themeMode: String = "follow", // "follow" | "light" | "dark"
    val fontScale: FontScaleOption = FontScaleOption.MD,
    val hideLocation: Boolean = false
)

@Serializable
data class CampusCardConfig(
    val id: String,
    val title: String,
    val size: String = "full", // "half" | "full"
    val visible: Boolean = true
)

@Serializable
enum class LiveIslandIcon(val id: String, val displayName: String) {
    CALENDAR("calendar", "课表"),
    BOOK("book", "书本"),
    CAP("cap", "学士帽"),
    ALARM("alarm", "闹钟"),
    SPARK("spark", "星光"),
    MASCOT("mascot", "小熊")
}

@Serializable
enum class LiveIslandLargeIconMode(val displayName: String) {
    APP_ICON("应用图标"),
    TINTED_BADGE("配色徽章"),
    CUSTOM_IMAGE("相册图片"),
    NONE("不显示")
}

@Serializable
enum class LiveIslandChipMode(val displayName: String) {
    COUNTDOWN("倒计时"),
    COURSE_NAME("课程名"),
    LOCATION("教室"),
    TIME_ONLY("时间")
}

@Serializable
enum class LiveIslandAccent(val displayName: String, val colorHex: Long?) {
    FOLLOW_THEME("跟随主题", null),
    MOSS("苍苔森绿", 0xFF4A7C59L),
    AMBER("拾光暖金", 0xFFB38834L),
    SKY("沁湖晴蓝", 0xFF3B78A8L),
    PEACH("晚霞蜜桃", 0xFFC46B7DL),
    LAVENDER("暮色紫藤", 0xFF746AA8L),
    GRAPHITE("静谧石墨", 0xFF5B626AL)
}

@Serializable
enum class LiveIslandProgressStyle(val displayName: String) {
    SOLID("连续进度"),
    SEGMENTED("分段节点")
}

@Serializable
enum class LiveIslandTrackerMode(val displayName: String) {
    CAPSULE_ICON("同胶囊图标"),
    DOT("圆点"),
    NONE("无滑块")
}

@Serializable
enum class LiveRefreshMode(val displayName: String, val summary: String) {
    REALTIME("实时", "亮屏时每 1 分钟更新胶囊和进度，灭屏自动休眠，无课时不运行"),
    BALANCED("均衡", "每 5 分钟更新进度，临近开课或下课 5 分钟内切为每分钟"),
    POWER_SAVER("省电", "仅在课前、开课和下课时更新，最省电")
}

@Serializable
data class LiveNotifyConfig(
    val enabled: Boolean = true,
    val leadMinutes: Int = 30,
    val inClassProgress: Boolean = true,
    val urgentTodoAlert: Boolean = true,
    val priority: LiveNotifyPriority = LiveNotifyPriority.CLASS_FIRST,
    val oemProfile: OemLiveProfile = OemLiveProfile.ANDROID16,
    val fallbackOngoing: Boolean = true,
    val wearableCompat: Boolean = false,
    val capsuleIcon: LiveIslandIcon = LiveIslandIcon.CALENDAR,
    val largeIconMode: LiveIslandLargeIconMode = LiveIslandLargeIconMode.APP_ICON,
    val customLargeIconPath: String? = null,
    val chipMode: LiveIslandChipMode = LiveIslandChipMode.COUNTDOWN,
    val accent: LiveIslandAccent = LiveIslandAccent.FOLLOW_THEME,
    val progressStyle: LiveIslandProgressStyle = LiveIslandProgressStyle.SOLID,
    val trackerMode: LiveIslandTrackerMode = LiveIslandTrackerMode.CAPSULE_ICON,
    val refreshMode: LiveRefreshMode = LiveRefreshMode.REALTIME
)

@Serializable
data class AppSettings(
    val activeTableId: String = "default-2026-fall",
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val themePalette: AppThemePalette = AppThemePalette.OLIVE,
    val customThemeSeedHex: Long = 0xFF5B7C99L,
    val themeChromaPercent: Int = 100,
    val themeStyle: AppThemeStyle = AppThemeStyle.TONAL_SPOT,
    val themeContrast: AppThemeContrast = AppThemeContrast.DEFAULT,
    val amoledPureBlack: Boolean = false,
    val appIcon: AppIconPreset = AppIconPreset.MOSS,
    val startTab: StartTab = StartTab.TODAY,
    val showWeekend: Boolean = false,
    val showNonCurrentWeek: Boolean = false,
    val notify24h: Boolean = true,
    val notify3h: Boolean = true,
    val syncInterval: SyncInterval = SyncInterval.THREE_HOURS,
    val wifiOnlySync: Boolean = false,
    val hidePastTermCourses: Boolean = true,
    val lastSyncText: String = "未同步",
    val lastPlatformSyncEpochMs: Long = 0L,
    val lastBackupTime: String = "",
    val scheduleStyle: ScheduleStyleConfig = ScheduleStyleConfig(),
    val widgetStyle: WidgetStyleConfig = WidgetStyleConfig(),
    val liveNotify: LiveNotifyConfig = LiveNotifyConfig(),
    val campusCards: List<CampusCardConfig> = defaultCampusCards(),
    val autoCheckUpdate: Boolean = true,
    val userExperienceProgram: Boolean = true,
    val ignoredUpdateVersionCode: Int = 0,
    val lastUpdateCheckEpochMs: Long = 0L,
    val welcomeOnboardingVersion: Int = 0,
    val spotlightTourVersion: Int = 0,
    val showStudentInfo: Boolean = true,
    val maskStudentInfo: Boolean = false,
    val enabledLearningPlatforms: Set<String> = defaultEnabledLearningPlatformIds(),
    val dismissedExpiredPlatformIds: Set<String> = emptySet(),
    val coursePriorityOverrides: Map<String, Int> = emptyMap()
)

fun defaultEnabledLearningPlatformIds(): Set<String> =
    cn.wust.campus.platforms.PlatformCatalog.learningPlatformIds

object WustCampusPresets {
    const val HUANGJIAHU = "huangjiahu"
    const val QINGSHAN = "qingshan"

    fun displayName(key: String): String = when (key) {
        HUANGJIAHU -> "黄家湖校区"
        QINGSHAN -> "青山校区"
        else -> "自定义"
    }

    /**
     * 武汉科技大学官方 12 小节（6 大节）作息预设。
     * 不臆造洪山校区钟点；允许用户按节微调。
     */
    fun periodsFor(campusKey: String): List<PeriodTimeEntity> = when (campusKey) {
        QINGSHAN -> listOf(
            PeriodTimeEntity(1, "08:00", "08:45"),
            PeriodTimeEntity(2, "08:55", "09:40"),
            PeriodTimeEntity(3, "10:10", "10:55"),
            PeriodTimeEntity(4, "11:05", "11:50"),
            PeriodTimeEntity(5, "14:00", "14:45"),
            PeriodTimeEntity(6, "14:55", "15:40"),
            PeriodTimeEntity(7, "16:00", "16:45"),
            PeriodTimeEntity(8, "16:55", "17:40"),
            PeriodTimeEntity(9, "18:40", "19:25"),
            PeriodTimeEntity(10, "19:35", "20:20"),
            PeriodTimeEntity(11, "20:40", "21:25"),
            PeriodTimeEntity(12, "21:35", "22:20")
        )
        else -> listOf(
            PeriodTimeEntity(1, "08:20", "09:05"),
            PeriodTimeEntity(2, "09:15", "10:00"),
            PeriodTimeEntity(3, "10:20", "11:05"),
            PeriodTimeEntity(4, "11:15", "12:00"),
            PeriodTimeEntity(5, "14:00", "14:45"),
            PeriodTimeEntity(6, "14:55", "15:40"),
            PeriodTimeEntity(7, "16:00", "16:45"),
            PeriodTimeEntity(8, "16:55", "17:40"),
            PeriodTimeEntity(9, "18:40", "19:25"),
            PeriodTimeEntity(10, "19:35", "20:20"),
            PeriodTimeEntity(11, "20:40", "21:25"),
            PeriodTimeEntity(12, "21:35", "22:20")
        )
    }
}

val REMOVED_CAMPUS_CARD_IDS: Set<String> = setOf(
    "rooms",
    "calendar",
    "labs",
    "level_exams",
    "portal_notice"
)

fun defaultCampusCards(): List<CampusCardConfig> = listOf(
    CampusCardConfig("grades", "成绩与绩点", "full", true),
    CampusCardConfig("major_progress", "主修进度", "full", true),
    CampusCardConfig("exams", "考试安排", "half", true),
    CampusCardConfig("school_bus", "校车时刻", "half", true)
)

fun sanitizeCampusCards(cards: List<CampusCardConfig>): List<CampusCardConfig> {
    val filtered = cards.filterNot { it.id in REMOVED_CAMPUS_CARD_IDS }
    if (filtered.isEmpty()) return defaultCampusCards()
    val existingIds = filtered.map { it.id }.toSet()
    val additions = defaultCampusCards().filter { it.id !in existingIds }
    return filtered + additions
}
