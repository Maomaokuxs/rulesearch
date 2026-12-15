package com.rulesearch.app.ui.components

import android.os.Build
import android.view.RoundedCorner
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.CubicBezierEasing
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
 * 返回容器：[predictive] 开时手势拖动整页向右平移跟随手指，不缩放，
 * 露出下层页面预览，手指停住保持位置；松手完成继续滑出并执行 [onBack]，
 * 取消则动画弹回原位（2026-12-15 用户定：不要两边缩小，直接平移过去）。
 * [predictive] 关时不跟手：长时间拉动页面也不滑动，触发返回后
 * 直接播放流畅横移退出动画（2026-12-15 用户定）。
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
    // 预测性返回开关：开才跟手平移预览，关不跟手、触发后直接横移退出
    predictive: Boolean = true,
    onBack: () -> Unit,
    // 手势进度回调：下层变暗随进度消退，进出立体感一致
    onProgress: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val screenCorner = rememberScreenCornerRadius()
    // 单一平移进度：手势阶段跟随手指，完成阶段从当前进度继续滑到屏外，
    // 下层阴影模糊按同进度早退（进度 35% 前消退完），不跳变
    var progress by remember { mutableFloatStateOf(0f) }

    PredictiveBackHandler(enabled = enabled) { flow ->
        try {
            flow.collect { event ->
                if (predictive) {
                    progress = event.progress
                    onProgress(progress)
                }
                // 关时忽略手势进度：页面纹丝不动，不跟手
            }
            // 手势完成（或返回键）：滑出屏外再执行返回。
            // 开时从当前跟手进度继续、全程 420ms 按剩余距离等比；
            // 关时从 0 完整播放 420ms 横移退出，动画流畅不跳变。
            animate(
                initialValue = progress,
                targetValue = 1f,
                animationSpec = tween(
                    (420 * (1f - progress)).toInt().coerceAtLeast(160),
                    easing = CubicBezierEasing(0.2f, 0f, 0f, 1f),
                ),
            ) { value, _ -> progress = value; onProgress(value) }
            progress = 0f
            onProgress(0f)
            onBack()
        } catch (e: CancellationException) {
            // 手势取消：开时弹回原位；关时页面本就没动，无需动画。
            // 协程已被取消，动画须在 NonCancellable 里跑
            if (progress > 0f) withContext(NonCancellable) {
                animate(
                    initialValue = progress,
                    targetValue = 0f,
                    animationSpec = tween(360, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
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
                    // 整页平移跟随手势：不缩放、不淡出，左缘圆角匹配屏幕
                    translationX = size.width * p
                    shadowElevation = 48f * p * (1f - p * 0.85f)
                    shape = RoundedCornerShape(topStart = screenCorner, bottomStart = screenCorner)
                    clip = true
                }
            },
    ) {
        content()
    }
}
