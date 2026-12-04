package cn.wust.campus.domain

import cn.wust.campus.ui.navigation.MainTab

data class OnboardingHighlight(
    val title: String,
    val description: String
)

data class WelcomePageSpec(
    val index: Int,
    val badge: String,
    val title: String,
    val subtitle: String,
    val highlights: List<OnboardingHighlight>
)

enum class SpotlightTourStep(
    val stepNumber: Int,
    val targetTab: MainTab,
    val title: String,
    val description: String,
    val primaryActionLabel: String
) {
    TODAY_OVERVIEW(
        stepNumber = 1,
        targetTab = MainTab.TODAY,
        title = "离线优先的今日概览",
        description = "导入一次武科大教务后，断网也能随时看下节课教室与待办实时剩余时间。",
        primaryActionLabel = "下一步"
    ),
    SCHEDULE_TOOLS(
        stepNumber = 2,
        targetTab = MainTab.SCHEDULE,
        title = "单课微调与整天调课",
        description = "点任意课程可单周改时间或停课；课表菜单可设整天调休、作息时间与课表背景。",
        primaryActionLabel = "下一步"
    ),
    PROFILE_PRIVACY(
        stepNumber = 3,
        targetTab = MainTab.PROFILE,
        title = "官方直连与多平台待办",
        description = "支持武科大教务与学习通、希冀、雨课堂、智慧树待办同步，凭证仅加密存于本机。",
        primaryActionLabel = "完成"
    )
}

/**
 * 首次使用欢迎页（HorizontalPager）与主页聚光灯指引（skydoves/Balloon）的纯逻辑真源：
 * - 首帧状态未加载完成时不抢跑闪屏；
 * - 本地已有课表、成绩或已关联平台的老用户升级时静默标记完成，绝不打断日常使用；
 * - 任何用户在「应用设置」或「关于与交流」点击「使用与隐私引导」均可完整重看。
 */
object OnboardingPolicy {
    const val CURRENT_ONBOARDING_VERSION: Int = 1

    val welcomePages: List<WelcomePageSpec> = listOf(
        WelcomePageSpec(
            index = 0,
            badge = "高效日常",
            title = "课表与待办，一处看全",
            subtitle = "专为武科大学生打磨的日常课表、学业进度与待办汇总工具。",
            highlights = listOf(
                OnboardingHighlight(
                    title = "武科大教务全量同步",
                    description = "完整解析单双周、跨节排课、成绩绩点、考试安排与主修培养进度。"
                ),
                OnboardingHighlight(
                    title = "四大学习平台待办倒计时",
                    description = "汇总超星学习通、希冀、雨课堂、智慧树待办，精确到分钟动态递减。"
                ),
                OnboardingHighlight(
                    title = "桌面小组件与实况通知",
                    description = "支持 2×1 下节课、4×2 今日议程小组件与 Android 16 顶部上课进度胶囊。"
                )
            )
        ),
        WelcomePageSpec(
            index = 1,
            badge = "本机优先 · 核心优势",
            title = "账号与课表，只留在本机",
            subtitle = "没有自建账号中转服务器，所有教务与平台数据由手机直连官方站点。",
            highlights = listOf(
                OnboardingHighlight(
                    title = "官方网页本人登录",
                    description = "登录在学校与各平台官方网页内由你本人完成，不经过任何第三方中转服务器。"
                ),
                OnboardingHighlight(
                    title = "Android Keystore 硬件级加密",
                    description = "应用内不留存明文密码；会话凭证使用系统 Keystore AES-GCM 加密存于本机。"
                ),
                OnboardingHighlight(
                    title = "断网照常可用，备份严格隔离",
                    description = "导完一次课表即可离线查课与看校车时刻；导出的备份文件绝不含任何账号凭证。"
                )
            )
        ),
        WelcomePageSpec(
            index = 2,
            badge = "透明可控",
            title = "每项联网开关，都由你做主",
            subtitle = "默认离线可用，自动同步、实况通知与匿名统计均可随时独立开关。",
            highlights = listOf(
                OnboardingHighlight(
                    title = "不索取无关系统权限",
                    description = "不读取通讯录、定位、通话记录，也不读取 IMEI 或 Android ID 等设备硬件标识。"
                ),
                OnboardingHighlight(
                    title = "公开源码可审计",
                    description = "客户端与检查更新服务代码完全公开，每一条网络请求都清晰可查。"
                )
            )
        )
    )

    fun shouldAutoCompleteForExistingUser(
        welcomeOnboardingVersion: Int,
        hasLocalCourses: Boolean,
        hasLocalGrades: Boolean,
        hasLinkedPlatform: Boolean
    ): Boolean {
        if (welcomeOnboardingVersion >= CURRENT_ONBOARDING_VERSION) return false
        return hasLocalCourses || hasLocalGrades || hasLinkedPlatform
    }

    fun shouldShowWelcomeOnboarding(
        isStateLoaded: Boolean,
        welcomeOnboardingVersion: Int,
        hasExistingUserData: Boolean,
        isReplayingWelcome: Boolean,
        isWebLoginActive: Boolean
    ): Boolean {
        if (isWebLoginActive) return false
        if (isReplayingWelcome) return true
        if (!isStateLoaded) return false
        if (welcomeOnboardingVersion >= CURRENT_ONBOARDING_VERSION) return false
        if (hasExistingUserData) return false
        return true
    }

    fun nextSpotlightStep(current: SpotlightTourStep): SpotlightTourStep? = when (current) {
        SpotlightTourStep.TODAY_OVERVIEW -> SpotlightTourStep.SCHEDULE_TOOLS
        SpotlightTourStep.SCHEDULE_TOOLS -> SpotlightTourStep.PROFILE_PRIVACY
        SpotlightTourStep.PROFILE_PRIVACY -> null
    }
}
