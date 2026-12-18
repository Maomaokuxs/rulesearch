package com.rulesearch.app.ui

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * 背景图已解码位图缓存（只留当前一张）。
 * 全局背景（AppRoot）与二级页背景（MineScreen）共用同一份：
 * 二级页进场若重新 decodeFile 整图，主线程首帧必卡、滑入顿挫
 * （2026-12-15 用户实证）。换图 backgroundVersion 递增即失效重解。
 * 解码按最长边 2048 采样，50MP 大图不全尺寸进内存。
 */
object BackgroundBitmapCache {
    private var key: String? = null
    private var bmp: ImageBitmap? = null

    fun get(path: String, version: Int): ImageBitmap? {
        val k = "$path#$version"
        if (k == key) return bmp
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2048) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
        key = k
        bmp = decoded
        return decoded
    }

    fun clear() {
        key = null
        bmp = null
    }
}
