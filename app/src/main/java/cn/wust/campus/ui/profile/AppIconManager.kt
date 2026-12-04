package cn.wust.campus.ui.profile

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import cn.wust.campus.data.prefs.AppIconPreset
import cn.wust.campus.devtools.DevLogLevel
import cn.wust.campus.devtools.DevTools

/**
 * 动态切换桌面启动图标（基于 AndroidManifest 中的 8 个 <activity-alias>）。
 *
 * 注意：AndroidManifest 中的 `.MainActivityAliasXxx` 相对于 `namespace`（`cn.wust.campus`）展开，
 * 而不是相对于 Debug 构建的 `applicationId`（`cn.wust.campus.debug`），
 * 因此 ComponentName 必须传 `(context.packageName, "cn.wust.campus.${preset.aliasName}")`。
 */
object AppIconManager {
    const val ALIAS_PACKAGE_PREFIX = "cn.wust.campus"

    fun aliasClassName(preset: AppIconPreset): String = "$ALIAS_PACKAGE_PREFIX.${preset.aliasName}"

    fun applyLauncherIcon(context: Context, target: AppIconPreset): Boolean {
        return runCatching {
            val pm = context.packageManager
            val pkg = context.packageName

            // 先启用目标 alias，再禁用其他 alias，避免任何时刻桌面入口全部消失。
            val targetComp = ComponentName(pkg, aliasClassName(target))
            val targetState = pm.getComponentEnabledSetting(targetComp)
            val targetAlreadyEnabled = targetState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                (targetState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && target == AppIconPreset.MOSS)
            if (!targetAlreadyEnabled) {
                pm.setComponentEnabledSetting(
                    targetComp,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }

            AppIconPreset.entries.forEach { preset ->
                if (preset == target) return@forEach
                val comp = ComponentName(pkg, aliasClassName(preset))
                val state = pm.getComponentEnabledSetting(comp)
                val alreadyDisabled = state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                    (state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && preset != AppIconPreset.MOSS)
                if (!alreadyDisabled) {
                    pm.setComponentEnabledSetting(
                        comp,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
            DevTools.log(DevLogLevel.INFO, "AppIconManager", "Applied launcher icon preset=${target.id} pkg=$pkg")
            true
        }.onFailure { err ->
            DevTools.log(DevLogLevel.ERROR, "AppIconManager", "Failed to apply launcher icon preset=${target.id}: ${err.message}", err)
        }.getOrDefault(false)
    }
}
