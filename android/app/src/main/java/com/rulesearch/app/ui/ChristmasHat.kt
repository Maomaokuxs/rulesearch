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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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

/**
 * 一级标题（32sp ExtraBold），圣诞季在文字右上角斜戴小圣诞帽，
 * 帽子尺寸按字号等比（约一个字宽），矢量绘制不占包体积。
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
        }
    }
}
