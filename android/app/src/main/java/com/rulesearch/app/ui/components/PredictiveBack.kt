package com.rulesearch.app.ui.components

import android.os.Build
import android.view.RoundedCorner
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * 屏幕物理圆角半径（Android 12+ WindowInsets.getRoundedCorner）。
 * 全屏页滑动/缩放时页面圆角与屏幕一致，不露方角（2026-12-15 用户要求）；
 * 低版本或系统未上报时回退 28dp。目标设备 实测 104px@480dpi ≈ 34.7dp。
 */
@Composable
fun rememberScreenCornerRadius(): Dp {
    val view = LocalView.current
    val density = LocalDensity.current
    var radiusPx by remember(view) { mutableStateOf(0) }
    LaunchedEffect(view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            radiusPx = view.rootWindowInsets
                ?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
        }
    }
    return if (radiusPx > 0) with(density) { radiusPx.toDp() } else 28.dp
}

/**
 * 预测性返回容器：手势拖动时当前页先缩放成小窗口（约 0.88）+ 圆角，
 * 露出下层页面预览，手指停住保持预览；松手完成才滑出并执行 [onBack]，
 * 取消则动画弹回原位（2026-12-15 用户定：先缩放成小窗口，不是整页推走）。
 *
 * 背景：Manifest 的 enableOnBackInvokedCallback 只打开系统开关，
 * 状态式导航 + 普通 BackHandler 不消费手势进度，系统无从画预览；
 * 必须用 PredictiveBackHandler 拿到 progress 自己做变换（2026-12-15 实证）。
 *
 * 内层页面自己的 BackHandler（如多选退出）注册更晚、优先级更高，不受影响。
 */
@Composable
fun PredictiveBackPage(
    enabled: Boolean = true,
    onBack: () -> Unit,
    // 手势进度回调：下层变暗随进度消退，进出立体感一致
    onProgress: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val screenCorner = rememberScreenCornerRadius()
    var progress by remember { mutableFloatStateOf(0f) }
    // 松手完成后的滑出进度：预览阶段保持小窗口，完成后才整窗滑出屏外
    var exit by remember { mutableFloatStateOf(0f) }

    PredictiveBackHandler(enabled = enabled) { flow ->
        try {
            flow.collect { event ->
                progress = event.progress
                onProgress(progress)
            }
            // 手势完成（或返回键）：小窗口整窗向右滑出屏外再执行返回
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(240),
            ) { value, _ -> exit = value; onProgress(value) }
            progress = 0f
            exit = 0f
            onProgress(0f)
            onBack()
        } catch (e: CancellationException) {
            // 手势取消：弹回原位。协程已被取消，动画须在 NonCancellable 里跑
            withContext(NonCancellable) {
                animate(
                    initialValue = progress,
                    targetValue = 0f,
                    animationSpec = tween(220),
                ) { value, _ -> progress = value; onProgress(value) }
            }
            throw e
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = progress
                val e = exit
                if (p > 0f || e > 0f) {
                    // 预览映射：进度到约六成即缩放成 0.88 小窗口并保持，
                    // 手指停住预览不动；只轻微右移，不整页推走
                    // （旧映射平移全宽、缩放仅 0.94，拉一下页面就没了，
                    // 2026-12-15 用户实测）。方向统一向右走。
                    val t = (p / 0.6f).coerceIn(0f, 1f)
                    val preview = t * t * (3f - 2f * t)
                    val scale = 1f - 0.12f * preview
                    scaleX = scale
                    scaleY = scale
                    translationX = size.width * (0.05f * preview + e)
                    alpha = 1f - 0.25f * e
                    shape = RoundedCornerShape(screenCorner + 10.dp * preview)
                    clip = true
                    shadowElevation = 36f * preview * (1f - e)
                }
            },
    ) {
        content()
    }
}
