package cn.wust.campus.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cn.wust.campus.domain.SpotlightTourStep
import com.skydoves.balloon.ArrowPositionRules
import com.skydoves.balloon.BalloonAnimation
import com.skydoves.balloon.BalloonSizeSpec
import com.skydoves.balloon.compose.Balloon
import com.skydoves.balloon.compose.BalloonWindow
import com.skydoves.balloon.compose.rememberBalloonBuilder
import com.skydoves.balloon.compose.setBackgroundColor
import com.skydoves.balloon.compose.setOverlayColor
import com.skydoves.balloon.compose.setOverlayPaddingColor
import com.skydoves.balloon.overlay.BalloonOverlayRoundRect
import kotlinx.coroutines.delay

/**
 * 基于开源 `skydoves/Balloon` 的圆角聚光灯引导锚点。
 * 当 `activeStep == step` 时自动高亮目标区域并展示步骤卡片；支持一键跳过与平滑跨 Tab 推进。
 */
@Composable
fun OnboardingSpotlightAnchor(
    step: SpotlightTourStep,
    activeStep: SpotlightTourStep?,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    cutoutCornerRadius: Dp = 20.dp,
    alignBottom: Boolean = true,
    content: @Composable () -> Unit
) {
    val isActive = activeStep == step
    val density = LocalDensity.current
    val radiusPx = with(density) { cutoutCornerRadius.toPx() }
    val cardColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val ringColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    val scrimColor = Color.Black.copy(alpha = 0.66f)

    val builder = rememberBalloonBuilder {
        setArrowSize(10)
        setArrowPosition(0.5f)
        setArrowPositionRules(ArrowPositionRules.ALIGN_ANCHOR)
        setWidth(BalloonSizeSpec.WRAP)
        setHeight(BalloonSizeSpec.WRAP)
        setPadding(0)
        setMarginHorizontal(16)
        setCornerRadius(20f)
        setAlpha(1.0f)
        setBackgroundColor(cardColor)
        setBalloonAnimation(BalloonAnimation.FADE)
        setIsVisibleOverlay(true)
        setOverlayColor(scrimColor)
        setOverlayPadding(3f)
        setOverlayPaddingColor(ringColor)
        setOverlayShape(BalloonOverlayRoundRect(radiusPx, radiusPx))
        setDismissWhenTouchOutside(false)
        setDismissWhenClicked(false)
        setDismissWhenOverlayClicked(false)
    }

    var windowRef by remember { mutableStateOf<BalloonWindow?>(null) }

    LaunchedEffect(isActive, windowRef) {
        val win = windowRef ?: return@LaunchedEffect
        if (isActive) {
            // 等待目标 Tab 完成首帧布局与滚动归位后再弹出聚光灯
            delay(120L)
            if (alignBottom) {
                win.showAlignBottom()
            } else {
                win.showAlignTop()
            }
        } else {
            runCatching { win.dismiss() }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { windowRef?.dismiss() }
        }
    }

    Balloon(
        modifier = modifier,
        builder = builder,
        key = cardColor,
        onBalloonWindowInitialized = { windowRef = it },
        balloonContent = {
            SpotlightTooltipCard(
                step = step,
                totalSteps = SpotlightTourStep.entries.size,
                onNext = {
                    runCatching { windowRef?.dismiss() }
                    onNext()
                },
                onSkip = {
                    runCatching { windowRef?.dismiss() }
                    onSkip()
                }
            )
        }
    ) {
        Box {
            content()
        }
    }
}

@Composable
private fun SpotlightTooltipCard(
    step: SpotlightTourStep,
    totalSteps: Int,
    onNext: () -> Unit,
    onSkip: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(308.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = step.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = "${step.stepNumber} / $totalSteps",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }

        Text(
            text = step.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onSkip,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Text(
                    text = "跳过指引",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Button(
                onClick = onNext,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Text(
                    text = step.primaryActionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}
