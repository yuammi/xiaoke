package cn.wust.campus.ui.profile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.wust.campus.BuildConfig
import cn.wust.campus.ui.state.AppUpdateDialogState

@Composable
fun AppUpdateDialog(
    state: AppUpdateDialogState,
    onDismiss: () -> Unit,
    onIgnoreVersion: (Int) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current

    fun openExternalUrl(url: String, fallbackMessage: String) {
        val opened = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
        if (!opened) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("xiaoke_update_url", url))
            onShowMessage(fallbackMessage)
        }
    }

    when (state) {
        is AppUpdateDialogState.UpdateAvailable -> {
            val release = state.release
            val primaryUrl = release.preferredDownloadUrl()
            val mirrorUrl = release.secondaryMirrorUrl()
            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Text(
                        text = "发现新版本 v${release.latestVersionName}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val meta = buildString {
                            if (release.publishedAt.isNotBlank()) {
                                append("发布于 ")
                                append(release.publishedAt)
                                append(" · ")
                            }
                            append("当前 v${BuildConfig.VERSION_NAME}")
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = release.changelog.ifBlank { "包含体验优化与问题修复。" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(14.dp)
                            )
                        }

                        if (mirrorUrl != null) {
                            OutlinedButton(
                                onClick = {
                                    openExternalUrl(mirrorUrl, "已复制备用下载链接")
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("前往备用下载页", maxLines = 1, softWrap = false)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { onIgnoreVersion(release.latestVersionCode) }) {
                                Text(
                                    text = "暂不提醒此版本",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (primaryUrl.isNotBlank()) {
                                openExternalUrl(primaryUrl, "已复制更新下载链接")
                            }
                            onDismiss()
                        }
                    ) {
                        Text("下载更新", maxLines = 1, softWrap = false)
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("稍后再说", maxLines = 1, softWrap = false)
                    }
                }
            )
        }

        is AppUpdateDialogState.NotConfigured -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Text(
                        text = "当前版本 v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Text(
                        text = "在线检查更新服务尚未配置，你可以直接前往发布页查看最新安装包与更新说明。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            openExternalUrl(state.releasesPageUrl, "已复制发布页地址")
                            onDismiss()
                        }
                    ) {
                        Text("前往发布页", maxLines = 1, softWrap = false)
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("关闭", maxLines = 1, softWrap = false)
                    }
                }
            )
        }
    }
}

@Composable
fun PrivacyProgramDialog(
    enabled: Boolean,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "用户体验改进计划",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (enabled) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (enabled) {
                            "当前状态：已开启，可随时在设置中关闭"
                        } else {
                            "当前状态：已关闭，不发送匿名统计标识"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (enabled) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }

                PrivacyInfoBlock(
                    title = "为什么需要",
                    body = "用于了解小科的活跃人数、版本升级进度与系统版本分布，帮助开发者优先适配主流系统。"
                )
                PrivacyInfoBlock(
                    title = "开启后会发送",
                    body = "仅包含应用版本号、Android 系统版本，以及按天和按月自动轮换的匿名去重哈希。哈希由本机随机种子单向计算，跨天和跨月自动更新，无法追踪长期行为。"
                )
                PrivacyInfoBlock(
                    title = "绝不会收集",
                    body = "不会上传任何学号、密码、Cookie、课表、成绩、待办内容，也不会读取设备型号、序列号、IMEI 或 Android ID 等硬件标识。"
                )
                PrivacyInfoBlock(
                    title = "随时可关闭",
                    body = "关闭后立即清除本机随机种子，后续检查更新仅携带版本号，不影响任何正常功能。"
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("知道了", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
private fun PrivacyInfoBlock(
    title: String,
    body: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
