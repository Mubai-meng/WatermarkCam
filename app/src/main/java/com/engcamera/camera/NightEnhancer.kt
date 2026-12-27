package com.engcamera.camera

import android.graphics.Bitmap
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 夜景成片算法兜底（v0.6.82）。
 *
 * 设备既没有 CameraX 低光增强、也没有可用的夜景场景模式时，选「夜景」仍要能用：
 * 把成片暗部按伽马曲线抬升，再补一点饱和度，模拟夜景增强的观感。
 * 只做单帧后处理（不叠多帧），在保存流程的后台线程执行，不阻塞预览。
 */
internal object NightTone {
    /** 暗部提亮的伽马表（γ=0.72）：例如 25→48、64→94、128→155、230→237 */
    private val LUT = IntArray(256) { i ->
        ((i / 255f).pow(0.72f) * 255f).roundToInt().coerceIn(0, 255)
    }

    /** 轻微提饱和：提亮后容易发灰，补一点色彩 */
    private const val SATURATION = 1.08f

    /** 原地处理 ARGB_8888 打包像素（纯 Kotlin，供单测直接验证）；[count] 为有效像素数。 */
    fun enhancePixels(pixels: IntArray, count: Int = pixels.size) {
        for (i in 0 until count.coerceAtMost(pixels.size)) {
            val p = pixels[i]
            val a = p ushr 24
            val r = LUT[(p ushr 16) and 0xFF]
            val g = LUT[(p ushr 8) and 0xFF]
            val b = LUT[p and 0xFF]
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            val nr = (luma + (r - luma) * SATURATION).roundToInt().coerceIn(0, 255)
            val ng = (luma + (g - luma) * SATURATION).roundToInt().coerceIn(0, 255)
            val nb = (luma + (b - luma) * SATURATION).roundToInt().coerceIn(0, 255)
            pixels[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
    }
}

internal object NightEnhancer {
    /** 返回提亮后的新位图（不改原图）；任何异常都原样返回，绝不让拍照保存失败。 */
    fun enhance(src: Bitmap): Bitmap {
        var out: Bitmap? = null
        return try {
            val w = src.width
            val h = src.height
            if (w <= 0 || h <= 0) return src
            val dst = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out = dst
            // 分块（约 1MB 缓冲）处理：4096 长边的大图整幅 IntArray 要 50MB+，低端机易 OOM
            val rowsPerChunk = (262144 / w.coerceAtLeast(1)).coerceIn(1, h)
            val buf = IntArray(w * rowsPerChunk)
            var y = 0
            while (y < h) {
                val rows = minOf(rowsPerChunk, h - y)
                src.getPixels(buf, 0, w, 0, y, w, rows)
                NightTone.enhancePixels(buf, w * rows)
                dst.setPixels(buf, 0, w, 0, y, w, rows)
                y += rows
            }
            dst
        } catch (t: Throwable) {
            out?.let { if (it !== src) it.recycle() }
            src
        }
    }
}
