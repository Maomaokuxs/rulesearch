package com.rulesearch.app.ui

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.max
import kotlin.math.min

/**
 * 莫奈取色源自动切换（2026-12-15 用户定）：有应用背景图时从背景图
 * 提取主色生成色板，没有背景图时用系统壁纸动态取色，不加额外开关。
 * 提取法：降采样解码后按色相分桶、饱和度加权，取最鲜明的代表色，
 * 再按深浅模式调整明度保可读。换背景图 backgroundVersion 递增即重取。
 */
data class MonetPalette(
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val tertiary: Color,
    val primaryContainer: Color,
)

@Composable
fun rememberBackgroundMonet(
    path: String?,
    version: Int,
    dark: Boolean,
): MonetPalette? = remember(path, version, dark) {
    if (path == null) null else extractMonet(path, dark)
}

private fun extractMonet(path: String, dark: Boolean): MonetPalette? {
    val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
    val bmp = BitmapFactory.decodeFile(path, opts) ?: return null
    // 色相 24 桶，权重=饱和度*出现量，避开灰白黑底色抢主色
    val buckets = FloatArray(24)
    val sums = Array(24) { FloatArray(3) }
    val stepX = max(1, bmp.width / 96)
    val stepY = max(1, bmp.height / 96)
    var y = 0
    while (y < bmp.height) {
        var x = 0
        while (x < bmp.width) {
            val c = bmp.getPixel(x, y)
            val r = android.graphics.Color.red(c) / 255f
            val g = android.graphics.Color.green(c) / 255f
            val b = android.graphics.Color.blue(c) / 255f
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            val sat = if (mx == 0f) 0f else (mx - mn) / mx
            if (sat > 0.18f && mx in 0.15f..0.97f) {
                val hsv = FloatArray(3)
                android.graphics.Color.RGBToHSV(
                    android.graphics.Color.red(c),
                    android.graphics.Color.green(c),
                    android.graphics.Color.blue(c), hsv,
                )
                val idx = ((hsv[0] / 15f).toInt()) % 24
                val w = sat * sat
                buckets[idx] += w
                sums[idx][0] += r * w; sums[idx][1] += g * w; sums[idx][2] += b * w
            }
            x += stepX
        }
        y += stepY
    }
    bmp.recycle()
    val best = buckets.indices.maxByOrNull { buckets[it] } ?: return null
    if (buckets[best] <= 0f) return null
    val w = buckets[best]
    var seed = Color(sums[best][0] / w, sums[best][1] / w, sums[best][2] / w)
    // 明度校正：浅色模式压深保白字可读，深色模式提亮
    seed = if (dark) lerp(seed, Color.White, 0.25f) else lerp(seed, Color.Black, 0.18f)
    val container = if (dark) lerp(seed, Color.Black, 0.65f)
        else lerp(seed, Color.White, 0.82f)
    val luminance = 0.299f * seed.red + 0.587f * seed.green + 0.114f * seed.blue
    return MonetPalette(
        primary = seed,
        // 浅色种子（浅黄/浅绿）配黑字保对比度
        onPrimary = if (luminance > 0.62f) Color(0xFF111111) else Color.White,
        secondary = lerp(seed, Color.Gray, 0.45f),
        tertiary = lerp(seed, if (dark) Color.White else Color.Black, 0.35f),
        primaryContainer = container,
    )
}
