package com.rulesearch.app.ui.components

import android.os.Build
import android.os.SystemClock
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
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
            // 首帧 insets 可能还没到：等 attach 后重试几次，免得永远回退 28dp
            repeat(5) {
                radiusPx = view.rootWindowInsets
                    ?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
                if (radiusPx > 0) return@LaunchedEffect
                kotlinx.coroutines.delay(120)
            }
        }
    }
    return if (radiusPx > 0) with(density) { radiusPx.toDp() } else 28.dp
}

/**
 * 返回容器两态（2026-12-15 用户定）：
 * [predictive] 开时用没有开关时设计的同步缩小加模糊：手势拖动当前页
 * 右缘锚定缩放成 0.94 小窗口预览，下层阴影模糊随进度同步消退，
 * 手指停住保持预览；松手完成整窗滑出，取消弹回。
 * [predictive] 关时保持横移样子：不跟手，长时间拉动页面也不滑动，
 * 触发返回后直接播放流畅横移退出，下层模糊提前消失。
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
    // 预测性返回开关：开=右缘锚定缩放预览，关=不跟手直接横移退出
    predictive: Boolean = true,
    // 参数为手势起始时刻（uptimeMillis）：上层据此区分快速连滑的
    // 合法第二次返回与退出动画期间重叠的误触返回；返回是否已执行，
    // 未执行（被上层挡下）时本页恢复原位，已执行则保持退出终态等卸载，
    // 不先清零把页面弹回一帧造成返回闪烁（2026-12-19 用户实证）
    onBack: (Long) -> Boolean,
    // 手势进度回调：下层变暗随进度消退，进出立体感一致
    onProgress: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val screenCorner = rememberScreenCornerRadius()
    val pageActive = com.rulesearch.app.ui.LocalPageActive.current
    var executing by remember { mutableStateOf(false) }
    // 手势进度：开时驱动缩放预览；关时完成阶段驱动横移退出
    var progress by remember { mutableFloatStateOf(0f) }
    // 开时松手完成后的滑出进度：预览阶段保持小窗口，完成才整窗滑出
    var exit by remember { mutableFloatStateOf(0f) }

    PredictiveBackHandler(enabled = enabled && pageActive && !executing) { flow ->
        val gestureStart = SystemClock.uptimeMillis()
        // flow 正常结束 = 手势已提交返回。提交后退出动画若被二次手势
        // 取消（快速连滑），不能弹回原页卡住，必须把返回执行掉。
        var committed = false
        try {
            flow.collect { event ->
                if (predictive) {
                    progress = event.progress
                    onProgress(progress)
                }
                // 关时忽略手势进度：页面纹丝不动，不跟手
            }
            committed = true
            if (predictive) {
                // 手势完成（或返回键）：小窗口整窗向右滑出屏外再执行返回，
                // 420ms 强调减速；下层模糊进度取手势与滑出较大者，不跳变
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = tween(420, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
                ) { value, _ -> exit = value; onProgress(maxOf(progress, value)) }
            } else {
                // 关时从 0 完整播放 420ms 横移退出，动画流畅不跳变
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = tween(420, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
                ) { value, _ -> progress = value; onProgress(value) }
            }
            // 退出动画期间页面仍可交互的窗口已过；执行返回后本页即卸载，
            // executing 挡住动画中途的二次返回把新页面又弹掉。
            // 不先清零 progress/exit/onProgress：清零与卸载之间页面会
            // 弹回原位一帧、闪烁；上层在切页同一帧清 backProgress。
            executing = true
            if (!onBack(gestureStart)) {
                progress = 0f
                exit = 0f
                onProgress(0f)
                executing = false
            }
        } catch (e: CancellationException) {
            if (committed) {
                // 已提交的返回被二次手势打断动画：直接执行返回，
                // 否则页面弹回、快速连滑永远退不出当前页。
                // 同样不先清零，免得弹回一帧闪烁；被挡下才恢复原位
                executing = true
                if (!onBack(gestureStart)) {
                    progress = 0f
                    exit = 0f
                    onProgress(0f)
                    executing = false
                }
                throw e
            }
            // 手势取消：开时小窗口弹回原位；关时页面本就没动，无需动画。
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
                val e = exit
                if (predictive) {
                    // 图层恒定存在（静止为恒等变换）：手势起步才新建
                    // 图层+裁切会整页闪一帧，箭头路复用既有图层不闪
                    // （2026-12-19 用户实证箭头不闪、手势闪）
                    run {
                        // 没有开关时的设计：进度到约六成右缘锚定缩放成
                        // 0.94 小窗口并保持，右缘贴住、左边收进来；
                        // 松手完成才向右滑出，下层阴影模糊同步消退
                        val t = (p / 0.6f).coerceIn(0f, 1f)
                        val preview = t * t * (3f - 2f * t)
                        val scale = 1f - 0.06f * preview
                        transformOrigin = TransformOrigin(1f, 0.5f)
                        scaleX = scale
                        scaleY = scale
                        translationX = size.width * e
                        alpha = 1f - 0.25f * e
                        if (p > 0f || e > 0f) {
                            shape = RoundedCornerShape(screenCorner + 10.dp * preview)
                            clip = true
                        }
                        shadowElevation = 36f * preview * (1f - e)
                    }
                } else {
                    // 关时横移退出：不缩放、不淡出，左缘圆角匹配屏幕。
                    // 图层恒定存在（静止 translationX=0），理由同上
                    translationX = size.width * p
                    shadowElevation = 48f * p * (1f - p * 0.85f)
                    if (p > 0f) {
                        shape = RoundedCornerShape(topStart = screenCorner, bottomStart = screenCorner)
                        clip = true
                    }
                }
            },
    ) {
        content()
        if (exit > 0f || (progress > 0f && !predictive)) {
            // 退出动画期间吞触摸，防点进新页面又被待执行的返回弹掉
            Box(
                modifier = Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    },
            )
        }
    }
}
