package com.rulesearch.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/** 圣诞季：12 月 24-26 日一级标题戴小圣诞帽，其余时间不显示。 */
fun isChristmasSeason(): Boolean {
    val today = LocalDate.now()
    return today.monthValue == 12 && today.dayOfMonth in 24..26
}

/** 元旦：1 月 1-3 日一级标题末字右上角挂小灯笼，其余时间不显示。 */
fun isNewYearSeason(): Boolean {
    val today = LocalDate.now()
    return today.monthValue == 1 && today.dayOfMonth in 1..3
}

/**
 * 一级标题（32sp ExtraBold），圣诞季在文字右上角斜戴小圣诞帽、
 * 元旦在同位置挂小灯笼，尺寸按字号等比，矢量绘制不占包体积。
 */
@Composable
fun ChristmasTitle(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    showHat: Boolean = true,
) {
    Box(modifier = modifier) {
        Text(
            text = text,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 32.sp,
            color = color,
        )
        if (showHat && isChristmasSeason()) {
            Canvas(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 9.dp, y = (-11).dp)
                    .size(width = 36.dp, height = 28.dp),
            ) {
                val w = size.width
                val h = size.height
                rotate(degrees = 24f, pivot = Offset(w * 0.45f, h * 0.75f)) {
                    // 红色帽身：圆顶向右垂下帽尖
                    val dome = Path().apply {
                        moveTo(w * 0.08f, h * 0.72f)
                        cubicTo(
                            w * 0.16f, h * 0.28f,
                            w * 0.34f, h * 0.06f,
                            w * 0.54f, h * 0.08f,
                        )
                        cubicTo(
                            w * 0.74f, h * 0.10f,
                            w * 0.82f, h * 0.30f,
                            w * 0.84f, h * 0.52f,
                        )
                        cubicTo(
                            w * 0.85f, h * 0.66f,
                            w * 0.88f, h * 0.74f,
                            w * 0.92f, h * 0.80f,
                        )
                        lineTo(w * 0.74f, h * 0.78f)
                        cubicTo(
                            w * 0.72f, h * 0.62f,
                            w * 0.68f, h * 0.52f,
                            w * 0.62f, h * 0.48f,
                        )
                        lineTo(w * 0.60f, h * 0.74f)
                        close()
                    }
                    drawPath(dome, Color(0xFFD92323))
                    // 帽身高光
                    val shine = Path().apply {
                        moveTo(w * 0.22f, h * 0.52f)
                        cubicTo(
                            w * 0.30f, h * 0.26f,
                            w * 0.42f, h * 0.14f,
                            w * 0.52f, h * 0.14f,
                        )
                        cubicTo(
                            w * 0.40f, h * 0.26f,
                            w * 0.32f, h * 0.40f,
                            w * 0.28f, h * 0.54f,
                        )
                        close()
                    }
                    drawPath(shine, Color(0xFFF0564A))
                    // 白色毛边：沿帽口一排毛球
                    val brimY = h * 0.74f
                    val puffs = listOf(
                        0.10f to 0.115f, 0.24f to 0.135f, 0.38f to 0.145f,
                        0.52f to 0.140f, 0.65f to 0.125f,
                    )
                    for ((fx, fr) in puffs) {
                        drawCircle(
                            color = Color(0xFFE9EEF3),
                            radius = w * fr,
                            center = Offset(w * fx, brimY),
                        )
                    }
                    // 帽尖毛球
                    drawCircle(
                        color = Color(0xFFE9EEF3),
                        radius = w * 0.14f,
                        center = Offset(w * 0.91f, h * 0.80f),
                    )
                    drawCircle(
                        color = Color(0xFFDDE3E8),
                        radius = w * 0.07f,
                        center = Offset(w * 0.95f, h * 0.87f),
                    )
                }
            }
        } else if (showHat && isNewYearSeason()) {
            // 元旦小灯笼：同圣诞帽位置，压末字右上角，矢量绘制。
            Canvas(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 11.dp, y = (-15).dp)
                    .size(width = 32.dp, height = 40.dp),
            ) {
                val w = size.width
                val h = size.height
                val cx = w * 0.50f
                rotate(degrees = 7f, pivot = Offset(cx, h * 0.04f)) {
                    val gold = Color(0xFFF2B544)
                    val goldDark = Color(0xFFD98E1F)
                    val redDark = Color(0xFF9E1616)
                    // 挂绳与顶部小环
                    drawLine(
                        color = goldDark,
                        start = Offset(cx, 0f),
                        end = Offset(cx, h * 0.10f),
                        strokeWidth = w * 0.045f,
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        color = gold,
                        radius = w * 0.055f,
                        center = Offset(cx, h * 0.10f),
                    )
                    // 灯身：红色椭圆，纵向渐变
                    val bodyTop = h * 0.20f
                    val bodyH = h * 0.46f
                    drawOval(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFF2604D),
                                Color(0xFFD92323),
                                Color(0xFFB71C1C),
                            ),
                            startY = bodyTop,
                            endY = bodyTop + bodyH,
                        ),
                        topLeft = Offset(w * 0.06f, bodyTop),
                        size = Size(w * 0.88f, bodyH),
                    )
                    // 灯骨：同心椭圆描边模拟纵向骨架
                    for (fw in listOf(0.88f, 0.64f, 0.38f, 0.14f)) {
                        drawOval(
                            color = redDark.copy(alpha = 0.45f),
                            topLeft = Offset(cx - w * fw / 2f, bodyTop),
                            size = Size(w * fw, bodyH),
                            style = Stroke(width = w * 0.032f),
                        )
                    }
                    // 左上高光
                    drawOval(
                        color = Color.White.copy(alpha = 0.30f),
                        topLeft = Offset(w * 0.20f, bodyTop + bodyH * 0.14f),
                        size = Size(w * 0.20f, bodyH * 0.34f),
                    )
                    // 中央金色菱形纹
                    val dy = bodyTop + bodyH * 0.50f
                    val diamond = Path().apply {
                        moveTo(cx, dy - h * 0.085f)
                        lineTo(cx + w * 0.13f, dy)
                        lineTo(cx, dy + h * 0.085f)
                        lineTo(cx - w * 0.13f, dy)
                        close()
                    }
                    drawPath(diamond, gold)
                    drawCircle(
                        color = Color(0xFFD92323),
                        radius = w * 0.045f,
                        center = Offset(cx, dy),
                    )
                    // 上下金盖（梯形）
                    val topCap = Path().apply {
                        moveTo(cx - w * 0.17f, h * 0.13f)
                        lineTo(cx + w * 0.17f, h * 0.13f)
                        lineTo(cx + w * 0.24f, h * 0.215f)
                        lineTo(cx - w * 0.24f, h * 0.215f)
                        close()
                    }
                    drawPath(topCap, gold)
                    val bottomCap = Path().apply {
                        moveTo(cx - w * 0.24f, h * 0.645f)
                        lineTo(cx + w * 0.24f, h * 0.645f)
                        lineTo(cx + w * 0.16f, h * 0.72f)
                        lineTo(cx - w * 0.16f, h * 0.72f)
                        close()
                    }
                    drawPath(bottomCap, gold)
                    // 盖沿暗线
                    drawLine(
                        color = goldDark,
                        start = Offset(cx - w * 0.24f, h * 0.215f),
                        end = Offset(cx + w * 0.24f, h * 0.215f),
                        strokeWidth = w * 0.03f,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = goldDark,
                        start = Offset(cx - w * 0.24f, h * 0.645f),
                        end = Offset(cx + w * 0.24f, h * 0.645f),
                        strokeWidth = w * 0.03f,
                        cap = StrokeCap.Round,
                    )
                    // 流苏：金珠 + 红金穗线
                    drawCircle(
                        color = gold,
                        radius = w * 0.065f,
                        center = Offset(cx, h * 0.755f),
                    )
                    for (i in -2..2) {
                        drawLine(
                            color = if (i % 2 == 0) {
                                Color(0xFFD92323)
                            } else {
                                gold
                            },
                            start = Offset(cx + w * 0.035f * i, h * 0.80f),
                            end = Offset(cx + w * 0.075f * i, h * 0.985f),
                            strokeWidth = w * 0.038f,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
}
