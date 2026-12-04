package cn.wust.campus.ui.profile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.wust.campus.BuildConfig
import cn.wust.campus.R
import cn.wust.campus.data.prefs.AppCommunityConfig
import cn.wust.campus.data.prefs.AppIconPreset
import cn.wust.campus.data.prefs.CommunityAction
import cn.wust.campus.data.prefs.CommunityActionResolver
import cn.wust.campus.data.prefs.CommunityLinksConfig
import cn.wust.campus.domain.AppUpdateReleaseInfo
import cn.wust.campus.ui.components.UiTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutCommunityScreen(
    appIcon: AppIconPreset,
    config: CommunityLinksConfig = AppCommunityConfig.current,
    isCheckingUpdate: Boolean = false,
    availableUpdate: AppUpdateReleaseInfo? = null,
    onCheckUpdate: () -> Unit = {},
    onReplayOnboarding: () -> Unit = {},
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current

    fun copyText(label: String, text: String, toastMessage: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        onShowMessage(toastMessage)
    }

    fun dispatchAction(action: CommunityAction) {
        when (action) {
            is CommunityAction.ComingSoon -> onShowMessage(action.message)
            is CommunityAction.OpenUri -> {
                val opened = runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(action.primaryUri)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }.isSuccess
                if (!opened) {
                    copyText("xiaoke_link", action.fallbackCopyText, action.fallbackCopiedMessage)
                }
            }
        }
    }

    fun shareApp() {
        val shareText = CommunityActionResolver.buildShareText(config, BuildConfig.VERSION_NAME)
        val launched = runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.app_name))
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            context.startActivity(Intent.createChooser(sendIntent, "分享给同学"))
        }.isSuccess
        if (!launched) {
            copyText("xiaoke_share", shareText, "已复制推荐文案")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("关于与交流") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "app_header") {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIconThumb(
                            preset = appIcon,
                            size = 54.dp,
                            cornerRadius = 14.dp
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "武科大课表与待办工具 · v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            item(key = "community_card") {
                Card(
                    shape = UiTokens.CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "交流与官网",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
                        )
                        CommunityActionRow(
                            icon = Icons.Default.Language,
                            title = "官方网站",
                            subtitle = CommunityActionResolver.websiteSubtitle(config),
                            onClick = { dispatchAction(CommunityActionResolver.resolveWebsite(config)) },
                            trailingAction = if (config.websiteUrl.isNotBlank()) {
                                {
                                    IconButton(
                                        onClick = {
                                            copyText(
                                                label = "xiaoke_website",
                                                text = config.websiteUrl.trim(),
                                                toastMessage = "已复制官方网站地址"
                                            )
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = "复制官方网站地址",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            } else {
                                null
                            }
                        )
                        if (config.qqGroupNumber.isNotBlank() || config.qqGroupJoinKey.isNotBlank()) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            CommunityActionRow(
                                icon = Icons.Default.Groups,
                                title = "加入官方 QQ 群",
                                subtitle = CommunityActionResolver.qqGroupSubtitle(config),
                                onClick = { dispatchAction(CommunityActionResolver.resolveQqGroup(config)) }
                            )
                        }
                        if (config.qqChannelUrl.isNotBlank()) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            CommunityActionRow(
                                icon = Icons.Default.Forum,
                                title = "加入官方 QQ 频道",
                                subtitle = CommunityActionResolver.qqChannelSubtitle(config),
                                onClick = { dispatchAction(CommunityActionResolver.resolveQqChannel(config)) }
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        CommunityActionRow(
                            icon = Icons.Default.Feedback,
                            title = "问题与建议",
                            subtitle = CommunityActionResolver.feedbackSubtitle(config),
                            onClick = { dispatchAction(CommunityActionResolver.resolveFeedback(config)) }
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        CommunityActionRow(
                            icon = Icons.Default.Share,
                            title = "分享给同学",
                            subtitle = CommunityActionResolver.shareSubtitle(config),
                            onClick = ::shareApp
                        )
                    }
                }
            }

            item(key = "open_source_card") {
                Card(
                    shape = UiTokens.CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "版本与安全",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
                        )
                        CommunityActionRow(
                            icon = Icons.Default.SystemUpdate,
                            title = "检查更新",
                            subtitle = when {
                                isCheckingUpdate -> "正在检查新版本..."
                                availableUpdate != null -> "发现新版本 v${availableUpdate.latestVersionName}"
                                else -> "当前版本 v${BuildConfig.VERSION_NAME}"
                            },
                            onClick = onCheckUpdate,
                            trailingAction = when {
                                isCheckingUpdate -> {
                                    {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                availableUpdate != null -> {
                                    {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = "新版本",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                else -> null
                            }
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        CommunityActionRow(
                            icon = Icons.Default.Security,
                            title = "使用与隐私引导",
                            subtitle = "查看本机加密承诺与主页功能指引",
                            onClick = onReplayOnboarding
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        CommunityActionRow(
                            icon = Icons.Default.Code,
                            title = "公开源码（基础版）",
                            subtitle = "不含学习平台同步模块 · 非商业协议",
                            onClick = { dispatchAction(CommunityActionResolver.resolveGithubRepo(config)) },
                            trailingAction = if (config.githubRepoUrl.isNotBlank()) {
                                {
                                    IconButton(
                                        onClick = {
                                            copyText(
                                                label = "github_repo",
                                                text = config.githubRepoUrl.trim(),
                                                toastMessage = "已复制公开源码仓库地址"
                                            )
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = "复制公开源码仓库地址",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            } else {
                                null
                            }
                        )
                    }
                }
            }

            item(key = "disclaimer_card") {
                Card(
                    shape = UiTokens.CardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "免责与许可说明",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "小科为第三方非官方工具，与学校教务处及各第三方服务无隶属关系；课表、成绩与考试安排请以教务官网公布为准。",
                            style = MaterialTheme.typography.bodySmall,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "小科 App 本体免费、无开屏广告。公开的基础版代码遵循 PolyForm Noncommercial 1.0.0 许可协议，未经著作权人书面许可，禁止任何第三方用于收费、植入广告、商业引流等盈利目的。",
                            style = MaterialTheme.typography.bodySmall,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommunityActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (trailingAction != null) {
            trailingAction()
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
