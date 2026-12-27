package com.engcamera.camera

import android.graphics.Bitmap

/**
 * 电子屏拍摄优化的像素算法（v0.6.88，对齐今日水印相机「电子屏拍摄优化」）。
 *
 * 拍电脑、电视、投影等电子屏时，相机像素阵列与屏幕像素网格干涉会产生摩尔纹和
 * 彩色条纹；开启后硬件侧同时锁定 50Hz 抗闪烁并关闭边缘锐化（见 CameraEngine），
 * 成片侧再做一次很轻的 3×3 高斯低通，削弱高频干涉条纹，同时保留文字轮廓可读。
 */
internal object ScreenTone {
    /** 平滑混合强度：0.35 原图 + 0.65 3×3 高斯平均（轻微柔化但不变糊） */
    const val BLEND = 0.65f

    /** 单像素混合：orig 与 3×3 高斯平均 RGB 按 [BLEND] 线性混合，alpha 保持原值。 */
    fun blendPixel(orig: Int, avgR: Int, avgG: Int, avgB: Int): Int {
        val a = orig ushr 24
        val r = (orig ushr 16) and 0xFF
        val g = (orig ushr 8) and 0xFF
        val b = orig and 0xFF
        val nr = (r + (avgR - r) * BLEND + 0.5f).toInt().coerceIn(0, 255)
        val ng = (g + (avgG - g) * BLEND + 0.5f).toInt().coerceIn(0, 255)
        val nb = (b + (avgB - b) * BLEND + 0.5f).toInt().coerceIn(0, 255)
        return (a shl 24) or (nr shl 16) or (ng shl 8) or nb
    }

    /** 横向 3-tap 高斯（1,2,1）/4，边界像素重复；RGB 通道独立处理，alpha 置 0xFF。 */
    fun horizontalBlurRow(src: IntArray, dst: IntArray, w: Int) {
        for (x in 0 until w) {
            val l = src[if (x > 0) x - 1 else 0]
            val m = src[x]
            val r = src[if (x < w - 1) x + 1 else w - 1]
            val pr = (((l ushr 16) and 0xFF) + 2 * ((m ushr 16) and 0xFF) + ((r ushr 16) and 0xFF) + 2) shr 2
            val pg = (((l ushr 8) and 0xFF) + 2 * ((m ushr 8) and 0xFF) + ((r ushr 8) and 0xFF) + 2) shr 2
            val pb = ((l and 0xFF) + 2 * (m and 0xFF) + (r and 0xFF) + 2) shr 2
            dst[x] = (0xFF shl 24) or (pr shl 16) or (pg shl 8) or pb
        }
    }

    /**
     * 纵向 3-tap 高斯（1,2,1）/4 后与原行按 [BLEND] 混合。
     * [orig] 为原图当前行；[top] / [mid] / [bot] 为上下中三行的横向模糊结果。
     */
    fun blendRow(
        orig: IntArray,
        top: IntArray,
        mid: IntArray,
        bot: IntArray,
        dst: IntArray,
        w: Int,
    ) {
        for (x in 0 until w) {
            val avgR = (((top[x] ushr 16) and 0xFF) + 2 * ((mid[x] ushr 16) and 0xFF) +
                ((bot[x] ushr 16) and 0xFF) + 2) shr 2
            val avgG = (((top[x] ushr 8) and 0xFF) + 2 * ((mid[x] ushr 8) and 0xFF) +
                ((bot[x] ushr 8) and 0xFF) + 2) shr 2
            val avgB = ((top[x] and 0xFF) + 2 * (mid[x] and 0xFF) + (bot[x] and 0xFF) + 2) shr 2
            dst[x] = blendPixel(orig[x], avgR, avgG, avgB)
        }
    }
}

internal object ScreenOptimizer {
    /** 返回柔化摩尔纹后的新位图（不改原图）；任何异常都原样返回，绝不让拍照保存失败。 */
    fun optimize(src: Bitmap): Bitmap {
        var out: Bitmap? = null
        return try {
            val w = src.width
            val h = src.height
            if (w <= 1 || h <= 1) return src
            val dst = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out = dst
            // 行级流式处理：只占 5 条 IntArray(w)，避免大图整幅 IntArray OOM
            val raw = IntArray(w)
            val rawTmp = IntArray(w)
            val hPrev = IntArray(w)
            val hCur = IntArray(w)
            val hNext = IntArray(w)
            val outRow = IntArray(w)
            // 预计算第 0 行与第 1 行的横向模糊
            src.getPixels(raw, 0, w, 0, 0, w, 1)
            ScreenTone.horizontalBlurRow(raw, hCur, w)
            if (h > 1) {
                src.getPixels(rawTmp, 0, w, 0, 1, w, 1)
                ScreenTone.horizontalBlurRow(rawTmp, hNext, w)
            } else {
                hNext.fill(0)
                System.arraycopy(hCur, 0, hNext, 0, w)
            }
            hPrev.fill(0)
            System.arraycopy(hCur, 0, hPrev, 0, w) // y=0 时上下边界重复第 0 行
            for (y in 0 until h) {
                src.getPixels(raw, 0, w, 0, y, w, 1)
                // 底边：最后一行重复当前行（此时 hNext 已是 y 行）
                val bottom = if (y < h - 1) hNext else hCur
                ScreenTone.blendRow(raw, hPrev, hCur, bottom, outRow, w)
                dst.setPixels(outRow, 0, w, 0, y, w, 1)
                if (y < h - 1) {
                    // 轮转：hPrev <- hCur，hCur <- hNext，并预计算 y+2 行
                    System.arraycopy(hCur, 0, hPrev, 0, w)
                    System.arraycopy(hNext, 0, hCur, 0, w)
                    if (y + 2 < h) {
                        src.getPixels(rawTmp, 0, w, 0, y + 2, w, 1)
                        ScreenTone.horizontalBlurRow(rawTmp, hNext, w)
                    } else {
                        System.arraycopy(hCur, 0, hNext, 0, w)
                    }
                }
            }
            dst
        } catch (t: Throwable) {
            out?.let { if (it !== src) it.recycle() }
            src
        }
    }
}
