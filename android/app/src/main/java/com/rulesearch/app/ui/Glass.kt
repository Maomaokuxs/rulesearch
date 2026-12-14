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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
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
 * 主窗口内组件的玻璃表面：BLUR 真毛玻璃采样，LIQUID 真折射采样。
 * 可读性优先：压层比底栏更实（毛玻璃 tint 约 80%、液态约 62%），
 * 液态模糊加重、折射克制，文字区不被扭曲。未生效时回退原实心色。
 * 调用方负责 clip 之前的阴影等；本修饰符含 clip + 表面 + 高光描边。
 */
@Composable
fun Modifier.glassSurface(shape: Shape, solid: Color): Modifier {
    val glass = LocalGlass.current
    if (!glass.active) return this.clip(shape).background(solid)
    val dark = LocalIsDark.current
    val density = LocalDensity.current
    return if (glass.liquid && glass.backdrop != null) {
        this.drawBackdrop(
            backdrop = glass.backdrop,
            shape = { shape },
            effects = {
                vibrancy()
                // 模糊比底栏（4dp）重一倍，折射只留边缘，保文字清晰
                blur(with(density) { 8.dp.toPx() })
                lens(
                    refractionHeight = with(density) { 14.dp.toPx() },
                    refractionAmount = with(density) { 18.dp.toPx() },
                    depthEffect = true,
                    chromaticAberration = true,
                )
            },
            onDrawSurface = {
                drawRect(solid.copy(alpha = if (dark) 0.68f else 0.62f))
            },
        ).border(
            width = 1.dp,
            color = Color.White.copy(alpha = if (dark) 0.20f else 0.65f),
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
 * 用高不透明压层 + 高光描边。压层 88-92%，文字可读性优先，
 * 液态比毛玻璃略透、描边更亮以区分材质。未生效时原实心。
 */
@Composable
fun Modifier.glassSimulated(shape: Shape, solid: Color): Modifier {
    val glass = LocalGlass.current
    if (!glass.active) return this.clip(shape).background(solid)
    val dark = LocalIsDark.current
    val alpha = when {
        glass.effect == GlassEffect.LIQUID -> if (dark) 0.90f else 0.88f
        else -> if (dark) 0.93f else 0.92f
    }
    return this.clip(shape)
        .background(solid.copy(alpha = alpha))
        .border(
            width = 1.dp,
            color = Color.White.copy(
                alpha = if (glass.effect == GlassEffect.LIQUID) {
                    if (dark) 0.24f else 0.75f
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
        glass.effect == GlassEffect.LIQUID -> if (dark) 0.90f else 0.88f
        else -> if (dark) 0.93f else 0.92f
    }
    return solid.copy(alpha = alpha)
}

/** Dialog 里 Miuix Card 的玻璃色：全局适配时半透明模拟，否则默认实心。 */
@Composable
fun glassCardColors(): CardColors = CardDefaults.defaultColors(
    color = glassContainerColor(MiuixTheme.colorScheme.surfaceContainer),
)
