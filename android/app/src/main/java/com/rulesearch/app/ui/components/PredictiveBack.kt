package com.rulesearch.app.ui.components

import android.os.Build
import android.view.RoundedCorner
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
 * 预测性返回容器：手势拖动时当前页跟随进度缩放、向滑动方向平移、圆角收起，
 * 露出下层页面预览；松手完成执行 [onBack]，取消则动画弹回原位。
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
    var edge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    PredictiveBackHandler(enabled = enabled) { flow ->
        try {
            flow.collect { event ->
                progress = event.progress
                edge = event.swipeEdge
                onProgress(progress)
            }
            // 手势完成（或返回键）：先整页滑出屏外再执行返回，恢复原版
            // 滑入/滑出对称手感（2026-12-15 用户定，缩放预览与原版不同）
            animate(
                initialValue = progress,
                targetValue = 1f,
                animationSpec = tween(240),
            ) { value, _ -> progress = value; onProgress(value) }
            progress = 0f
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
                if (p > 0f) {
                    // 原版手感：整页跟手横向滑出，不缩放；下层整层暗罩
                    // 随进度消退（onProgress），左缘圆角匹配屏幕物理圆角
                    val dir = if (edge == BackEventCompat.EDGE_LEFT) 1f else -1f
                    translationX = dir * size.width * p
                    shape = RoundedCornerShape(screenCorner)
                    clip = true
                    shadowElevation = 36f * (1f - p)
                }
            },
    ) {
        content()
    }
}
