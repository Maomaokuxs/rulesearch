package com.rulesearch.app.ui

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.rulesearch.app.GlassEffect
import com.rulesearch.app.UiStyle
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
    // 采样冻结期（切页/搜索中）：采样源已摘除，高斯真采样无源会
    // 变透明露空（标签底色实证），此时走同档压层模拟不透空。
    val frozen: Boolean = false,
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
fun Modifier.glassSurface(
    shape: Shape,
    solid: Color,
    // 输入类表面（搜索框）重点压层：液态浅色普通卡片 20% 压层下
    // 占位灰字压在背景图上看不清（2026-12-15 用户截图），
    // emphasis 时液态仍通透带边缘折射、高斯仍毛玻璃，只是压层更实。
    emphasis: Boolean = false,
): Modifier {
    val glass = LocalGlass.current
    if (!glass.active) return this.clip(shape).background(solid)
    val dark = LocalIsDark.current
    return if (glass.liquid) {
        // 液态在内容层内不能真采样：组件位于 backdrop 录制层内部，
        // drawBackdrop 采样自身所在层会无限递归（RenderNode prepareTree
        // 栈溢出闪退，2026-12-14 实测）。真折射只留给录制层外的底栏/
        // 多选胶囊；内容层组件走开放模拟：调透压层 + 强高光描边。
        this.clip(shape)
            .background(solid.copy(alpha = when { emphasis && dark -> 0.26f; emphasis -> 0.34f; dark -> 0.24f; else -> 0.20f }))
            .glassEdge(shape, strong = emphasis)
    } else if (glass.frozen) {
        // 冻结期高斯模拟：与真采样同档 tint 压层 + 描边，
        // 背景不消失，解冻后切回真毛玻璃无跳变感
        this.clip(shape)
            .background(
                solid.copy(
                    alpha = if (emphasis) 0.90f else if (dark) 0.80f else 0.85f,
                ),
            )
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = if (dark) 0.16f else 0.65f),
                shape = shape,
            )
    } else if (glass.hazeState != null) {
        val style = remember(dark, solid, emphasis) {
            HazeBlurStyle {
                blurRadius(20.dp)
                noiseFactor(0.04f)
                backgroundColor(Color.Transparent)
                colorEffects(
                    listOf(
                        HazeColorEffect.tint(
                            solid.copy(alpha = if (emphasis) 0.90f else if (dark) 0.80f else 0.85f),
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
 * 弹层压层不透明度：弹层压在内容之上，下层文字透出来会叠层难读
 * （2026-12-15 用户反馈详情弹层穿透）。液态靠窗口模糊挡字、压层
 * 约 74-76% 仍透光；无窗口模糊的低版本（Android 11 以下）压到 94%
 * 防穿透；高斯重压层 95-96%。经典/关闭走原实心，不进这里。
 */
private fun sheetAlpha(glass: GlassState, dark: Boolean): Float = when {
    glass.effect == GlassEffect.LIQUID ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (dark) 0.76f else 0.74f
        } else {
            0.94f
        }
    else -> if (dark) 0.96f else 0.95f
}

/**
 * 弹层窗口模糊：独立窗口采不到页面内容做真采样，改用系统窗口级
 * blur-behind（Android 12+）把下层内容糊掉防穿透。液态轻模糊但
 * 足够让下层文字不可辨认，高斯重模糊；经典/关闭不模糊（实心）。
 * 必须在 Dialog/ModalBottomSheet 内容里调用，LocalView 才是弹层窗口。
 */
@Composable
fun SheetWindowBlur() {
    val glass = LocalGlass.current
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val view = LocalView.current
    val radius = if (glass.effect == GlassEffect.LIQUID) 110 else 170
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window
            ?: return@SideEffect
        if (glass.active) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            val attrs = window.attributes
            attrs.blurBehindRadius = radius
            window.attributes = attrs
        } else {
            // 弹层开着时关玻璃：撤销窗口模糊，不留残影
            window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        }
    }
}

/**
 * 独立窗口组件（Dialog/ModalBottomSheet）的玻璃模拟：采不到页面内容，
 * 用压层 + 高光描边，配合 SheetWindowBlur 窗口模糊防穿透。
 * 未生效时原实心。
 */
@Composable
fun Modifier.glassSimulated(shape: Shape, solid: Color): Modifier {
    val glass = LocalGlass.current
    if (!glass.active) return this.clip(shape).background(solid)
    val dark = LocalIsDark.current
    val alpha = sheetAlpha(glass, dark)
    val base = this.clip(shape).background(solid.copy(alpha = alpha))
    return if (glass.liquid) {
        base.glassEdge(shape)
    } else {
        base.border(
            width = 1.dp,
            color = Color.White.copy(alpha = if (dark) 0.16f else 0.60f),
            shape = shape,
        )
    }
}

/** 底 sheet 的 containerColor：全局适配时半透明模拟，否则原色。 */
@Composable
fun glassContainerColor(solid: Color): Color {
    val glass = LocalGlass.current
    if (!glass.active) return solid
    val dark = LocalIsDark.current
    return solid.copy(alpha = sheetAlpha(glass, dark))
}

/** Dialog 里 Miuix Card 的玻璃色：全局适配时半透明模拟，否则默认实心。 */
@Composable
fun glassCardColors(): CardColors = CardDefaults.defaultColors(
    color = glassContainerColor(MiuixTheme.colorScheme.surfaceContainer),
)

/**
 * 液态玻璃边缘折射模拟：内容层组件不能真采样（递归闪退），用绘制
 * 模拟玻璃边缘——双层倒角弱化：外层细高光 + 内层极淡暗线，
 * 边缘更透不强调双层。纯绘制不采样，滚动性能
 * 无影响。仅液态生效，高斯/经典原样返回。
 */
@Composable
fun Modifier.glassEdge(shape: Shape, strong: Boolean = false): Modifier {
    val glass = LocalGlass.current
    if (!glass.liquid) return this
    val dark = LocalIsDark.current
    return this.drawWithContent {
        drawContent()
        // 双层倒角保留但弱化（2026-12-15 用户定）：外层高光更细更淡，
        // 内层暗线更淡更细，不再叠青/品红色散描边，避免太强调双层。
        // 折射弯折靠真采样组件的 lens；模拟组件靠边缘高光渐变暗示弯折。
        val radius = (shape as? RoundedCornerShape)
            ?.topStart?.toPx(size, this) ?: 0f
        val corner = androidx.compose.ui.geometry.CornerRadius(radius, radius)
        // 外层倒角高光：左上亮、中间近乎透明、右下微亮，细线
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (strong) 0.85f else if (dark) 0.45f else 0.60f),
                    Color.White.copy(alpha = if (strong) 0.18f else if (dark) 0.05f else 0.10f),
                    Color.White.copy(alpha = if (strong) 0.55f else if (dark) 0.28f else 0.40f),
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
            cornerRadius = corner,
            style = Stroke(width = (if (strong) 1.5.dp else 1.dp).toPx()),
        )
        // 内层倒角暗线：内缩 2dp、极淡细线，只留倒角层次感
        val inset = (if (strong) 3.dp else 2.dp).toPx()
        if (size.width > inset * 2 && size.height > inset * 2) {
            val innerRadius = (radius - inset).coerceAtLeast(0f)
            drawRoundRect(
                color = Color.Black.copy(alpha = if (dark) 0.10f else 0.06f),
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                    innerRadius, innerRadius,
                ),
                style = Stroke(width = 0.75.dp.toPx()),
            )
        }
    }
}

/** 卡片形状（2026-12-15 用户定案）：除经典外全部统一液态圆角 30dp，Miuix 关闭玻璃/高斯/液态同形状只换材质，经典保持原圆角。 */
@Composable
fun glassCardShape(default: Dp): Shape =
    if (LocalUiStyle.current == UiStyle.HYPER) RoundedCornerShape(30.dp)
    else RoundedCornerShape(default)
