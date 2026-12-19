package com.rulesearch.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rulesearch.app.UiStyle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 漏斗筛选图标：Canvas 手绘线形漏斗（material-icons-core 里没有）。 */
@Composable
internal fun FunnelIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.09f
        // 漏斗主体：上宽下窄的梯形 + 底部出水管
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.12f, h * 0.18f)
            lineTo(w * 0.88f, h * 0.18f)
            lineTo(w * 0.58f, h * 0.55f)
            lineTo(w * 0.58f, h * 0.85f)
            lineTo(w * 0.42f, h * 0.85f)
            lineTo(w * 0.42f, h * 0.55f)
            close()
        }
        drawPath(
            path = path,
            color = tint,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
        )
    }
}

/**
 * 分段控件：经典浅灰圆角容器、选中项白底黑字+阴影；
 * Miuix 全圆胶囊、选中项 primary 底（默认黑、深色反白）+ onPrimary 字。
 * 选中底是滑动指示器（offset 动画）+ 文字颜色过渡，点击无水波纹，
 * 避免底色瞬间跳变 + ripple 闪层（两种样式同病，2026-12-14 修复闪烁）。
 */
@Composable
internal fun SegmentedControl(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hyper = LocalUiStyle.current == UiStyle.HYPER
    val dark = LocalIsDark.current
    val track = if (hyper) {
        if (dark) Color(0xFF2A2A2D) else Color(0xFFE9E9EC)
    } else {
        cardGray()
    }
    // 指示器两样式都跟随高亮色 primary，全域点缀
    val indicatorBg = MiuixTheme.colorScheme.primary
    val selectedText = MiuixTheme.colorScheme.onPrimary
    val pad = if (hyper) 3.dp else 4.dp
    val gap = if (hyper) 3.dp else 4.dp
    val outerShape = if (hyper) RoundedCornerShape(50) else RoundedCornerShape(12.dp)
    val innerShape = if (hyper) RoundedCornerShape(50) else RoundedCornerShape(8.dp)
    BoxWithConstraints(
        modifier = modifier
            // 底色不透明度恢复 0.2.1：搜索中冻结玻璃采样后 haze tint
            // 无源变透明（用户实证比 0.2.1 更透），改同 alpha 实心压层
            .clip(outerShape)
            .background(
                if (LocalGlass.current.active) {
                    track.copy(alpha = if (dark) 0.80f else 0.85f)
                } else {
                    track
                }
            )
            .padding(pad),
    ) {
        val count = tabs.size.coerceAtLeast(1)
        val segWidth = (maxWidth - gap * (count - 1)) / count
        val indicatorOffset by animateDpAsState(
            targetValue = (segWidth + gap) * selectedIndex.coerceIn(0, count - 1),
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            label = "segmentedIndicator",
        )
        // 滑动指示器：选中底色在标签间滑过去，不再瞬间跳变；
        // 高度跟随标签行实测值，不参与撑高
        var rowHeight by remember { mutableStateOf(0.dp) }
        val density = LocalDensity.current
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segWidth)
                .height(rowHeight)
                .then(
                    if (hyper) Modifier
                    else Modifier.shadow(2.dp, innerShape)
                )
                .clip(innerShape)
                .background(indicatorBg),
        )
        Row(
            modifier = Modifier.onSizeChanged {
                rowHeight = with(density) { it.height.toDp() }
            },
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            tabs.forEachIndexed { i, label ->
                val selected = i == selectedIndex
                val textColor by animateColorAsState(
                    targetValue = if (selected) selectedText
                    else MiuixTheme.colorScheme.secondary,
                    animationSpec = tween(durationMillis = 200),
                    label = "segmentedText",
                )
                Box(
                    modifier = Modifier.weight(1f)
                        .clip(innerShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(i) }
                        .padding(vertical = if (hyper) 7.dp else 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        fontSize = if (hyper) 14.sp else 15.sp,
                        color = textColor,
                        // 字重恒定，避免选中切换时文字宽度跳动
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
