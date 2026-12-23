package com.rulesearch.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import kotlin.math.max
import kotlin.math.sqrt

// 兰花底栏生长动画（2026-12-23 用户定）：素材视频抽 120 帧，只抠花枝
// 转透明 WebP（视频胶囊不进应用），连点同一底栏按钮 3 次开始慢慢
// 生长，播完停在开满状态。帧图底线对齐真实底栏上沿，宽度按底栏
// 实际宽度适配：悬浮胶囊沿弧线（网格弯曲），贴底栏沿直线。
const val ORCHID_FRAME_COUNT = 120

/** 帧缓存：只留最近 16 帧，播放逐帧解码不占满内存。 */
class OrchidFrameCache {
    private val map = LinkedHashMap<Int, Bitmap>(20, 0.75f, true)
    fun get(index: Int, load: () -> Bitmap?): Bitmap? {
        map[index]?.let { return it }
        val bmp = load() ?: return null
        map[index] = bmp
        while (map.size > 16) map.remove(map.keys.first())
        return bmp
    }
}

/**
 * 兰花帧绘制。frame 0..119；width 为帧图显示宽（按底栏实际宽适配，
 * 调用方算好）；arcRadiusDp>0 时按悬浮胶囊弧线弯曲底线（两端下垂
 * 跟随胶囊圆角），=0 时贴底栏直线基线。
 * 帧图裁切：940x330，底线（视频胶囊上沿）在距顶 127/330 处。
 */
@Composable
fun OrchidBarFrame(
    frame: Int,
    width: Dp,
    arcRadiusDp: Float,
    cache: OrchidFrameCache,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val index = frame.coerceIn(0, ORCHID_FRAME_COUNT - 1)
    val bmp = remember(index) {
        cache.get(index) {
            try {
                context.assets.open("orchid/frame_%03d.webp".format(index)).use {
                    BitmapFactory.decodeStream(it)
                }
            } catch (e: Exception) {
                null
            }
        }
    } ?: return
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val paint = Paint().apply { isFilterBitmap = true }
        if (arcRadiusDp <= 0f) {
            drawContext.canvas.nativeCanvas.drawBitmap(
                bmp, null,
                android.graphics.RectF(0f, 0f, w, h),
                paint,
            )
        } else {
            // 网格弯曲：横向 28 格，纵向 1 格；每列按胶囊弧线下垂
            val meshW = 28
            val r = arcRadiusDp * density
            val flatHalf = max(0f, w / 2f - r)
            // drawBitmapMesh 顶点按行主序：先顶行全部列，再底行全部列；
            // 写成列对会把位图拉成竖条纹（2026-12-23 用户截图实证）
            val verts = FloatArray((meshW + 1) * 2 * 2)
            for (row in 0..1) {
                for (i in 0..meshW) {
                    val x = w * i / meshW
                    val dx = kotlin.math.abs(x - w / 2f)
                    val t = max(0f, dx - flatHalf)
                    val drop = if (t >= r) r else r - sqrt(r * r - t * t)
                    val idx = (row * (meshW + 1) + i) * 2
                    verts[idx] = x
                    verts[idx + 1] = (if (row == 0) 0f else h) + drop
                }
            }
            drawContext.canvas.nativeCanvas.drawBitmapMesh(
                bmp, meshW, 1, verts, 0, null, 0, paint,
            )
        }
    }
}

/** 帧图高宽比（裁切 940x330）与底线距顶比例（127/330）。 */
const val ORCHID_ASPECT = 430f / 1150f
const val ORCHID_BASELINE_FRACTION = 150f / 430f
