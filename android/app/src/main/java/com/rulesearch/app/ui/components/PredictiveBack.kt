package com.rulesearch.app.ui.components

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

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
    var progress by remember { mutableFloatStateOf(0f) }
    var edge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    PredictiveBackHandler(enabled = enabled) { flow ->
        try {
            flow.collect { event ->
                progress = event.progress
                edge = event.swipeEdge
                onProgress(progress)
            }
            // 手势完成（或返回键）：执行返回，进度清零避免下一页带着缩放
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
                    val dir = if (edge == BackEventCompat.EDGE_LEFT) 1f else -1f
                    scaleX = 1f - 0.08f * p
                    scaleY = 1f - 0.08f * p
                    translationX = dir * size.width * 0.16f * p
                    shape = RoundedCornerShape((28f * p).dp)
                    clip = true
                    shadowElevation = 36f * p
                }
            },
    ) {
        content()
    }
}
