package com.rulesearch.app.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.rulesearch.app.GlassEffect
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import top.yukonga.miuix.kmp.basic.CardColors
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全局玻璃适配状态（底栏/多选胶囊是保底，不受此开关控制）。
 * effect 为用户选的玻璃效果；global 为「全局适配」开关；
 * hazeState/backdrop 是 AppRoot 页面内容的采样源，主窗口内组件真采样，
 * 独立窗口（Dialog/底 sheet）采不到页面内容，走 glassSimulated 模拟。
 */
data class GlassState(
    val effect: GlassEffect = GlassEffect.OFF,
    val global: Boolean = false,
    val hazeState: HazeState? = null,
    val backdrop: Backdrop? = null,
) {
    /** 全局适配实际生效：开关开且效果非关闭。经典样式由调用方保证不提供。 */
    val active: Boolean get() = global && effect != GlassEffect.OFF

    /** 液态真折射可用（AGSL 要 Android 13+，以下回退毛玻璃）。 */
    val liquid: Boolean
        get() = active && effect == GlassEffect.LIQUID &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
}

val LocalGlass = staticCompositionLocalOf { GlassState() }

/**
 * 主窗口内组件的玻璃表面：BLUR 真毛玻璃采样，LIQUID 开放模拟
 * （内容层内真采样会递归闪退，真折射只在底栏/多选胶囊）。
 * 压层按材质分档（2026-12-14 用户定调）：高斯保守偏实（tint 约 80-85%）
 * 文字优先；液态开放调透（约 48-52%）+ 强折射色散，靠字重与描边保可读。
 * 未生效时回退原实心色。
 * 调用方负责 clip 之前的阴影等；本修饰符含 clip + 表面 + 高光描边。
 */
@Composable
fun Modifier.glassSurface(shape: Shape, solid: Color): Modifier {
    val glass = LocalGlass.current
    if (!glass.active) return this.clip(shape).background(solid)
    val dark = LocalIsDark.current
    return if (glass.liquid) {
        // 液态在内容层内不能真采样：组件位于 backdrop 录制层内部，
        // drawBackdrop 采样自身所在层会无限递归（RenderNode prepareTree
        // 栈溢出闪退，2026-12-14 实测）。真折射只留给录制层外的底栏/
        // 多选胶囊；内容层组件走开放模拟：调透压层 + 强高光描边。
        this.clip(shape)
            .background(solid.copy(alpha = if (dark) 0.42f else 0.38f))
            .border(
                width = 1.5.dp,
                color = Color.White.copy(alpha = if (dark) 0.55f else 0.95f),
                shape = shape,
            )
    } else if (glass.hazeState != null) {
        val style = remember(dark, solid) {
            HazeBlurStyle {
                blurRadius(20.dp)
                noiseFactor(0.04f)
                backgroundColor(Color.Transparent)
                colorEffects(
                    listOf(
                        HazeColorEffect.tint(
                            solid.copy(alpha = if (dark) 0.80f else 0.85f),
                        ),
                    ),
                )
                fallbackColorEffect(
                    HazeColorEffect.tint(solid.copy(alpha = 0.95f)),
                )
            }
        }
        this.clip(shape)
            .hazeBlur(input = HazeInput.Sources(glass.hazeState), style = style)
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = if (dark) 0.16f else 0.65f),
                shape = shape,
            )
    } else {
        // 采样源缺失时模拟，不硬凑黑块
        this.glassSimulated(shape, solid)
    }
}

/**
 * 独立窗口组件（Dialog/ModalBottomSheet）的玻璃模拟：采不到页面内容，
 * 用半透明压层 + 高光描边。高斯保守 92-93% 文字优先；
 * 液态开放 68-72%、描边更亮，一眼可分材质。未生效时原实心。
 */
@Composable
fun Modifier.glassSimulated(shape: Shape, solid: Color): Modifier {
    val glass = LocalGlass.current
    if (!glass.active) return this.clip(shape).background(solid)
    val dark = LocalIsDark.current
    val alpha = when {
        glass.effect == GlassEffect.LIQUID -> if (dark) 0.62f else 0.58f
        else -> if (dark) 0.93f else 0.92f
    }
    return this.clip(shape)
        .background(solid.copy(alpha = alpha))
        .border(
            width = 1.dp,
            color = Color.White.copy(
                alpha = if (glass.effect == GlassEffect.LIQUID) {
                    if (dark) 0.38f else 0.90f
                } else {
                    if (dark) 0.16f else 0.60f
                },
            ),
            shape = shape,
        )
}

/** 底 sheet 的 containerColor：全局适配时半透明模拟，否则原色。 */
@Composable
fun glassContainerColor(solid: Color): Color {
    val glass = LocalGlass.current
    if (!glass.active) return solid
    val dark = LocalIsDark.current
    val alpha = when {
        glass.effect == GlassEffect.LIQUID -> if (dark) 0.62f else 0.58f
        else -> if (dark) 0.93f else 0.92f
    }
    return solid.copy(alpha = alpha)
}

/** Dialog 里 Miuix Card 的玻璃色：全局适配时半透明模拟，否则默认实心。 */
@Composable
fun glassCardColors(): CardColors = CardDefaults.defaultColors(
    color = glassContainerColor(MiuixTheme.colorScheme.surfaceContainer),
)

/** 卡片形状：液态模式圆角加大到 30dp 接近胶囊感，其余保持原圆角。 */
@Composable
fun glassCardShape(default: Dp): Shape =
    if (LocalGlass.current.liquid) RoundedCornerShape(30.dp)
    else RoundedCornerShape(default)
