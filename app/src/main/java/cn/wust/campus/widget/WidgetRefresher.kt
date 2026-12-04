package cn.wust.campus.widget

import android.content.Context
import androidx.glance.appwidget.updateAll

/**
 * 桌面小组件统一刷新入口。
 * 在课表导入/编辑/删除、调休变更、待办增改、后台同步完成后调用，确保桌面小组件与 App 内状态同步。
 */
object WidgetRefresher {
    suspend fun refreshAll(context: Context) {
        val appContext = context.applicationContext
        runCatching { CompactCourseWidget().updateAll(appContext) }
        runCatching { AgendaWidget().updateAll(appContext) }
    }
}
