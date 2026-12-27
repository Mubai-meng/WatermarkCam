package com.engcamera.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenOptimizerTest {
    private fun argb(a: Int, r: Int, g: Int, b: Int) =
        (a shl 24) or (r shl 16) or (g shl 8) or b

    private fun rOf(c: Int) = (c ushr 16) and 0xFF
    private fun gOf(c: Int) = (c ushr 8) and 0xFF
    private fun bOf(c: Int) = c and 0xFF

    @Test
    fun blendPixelMovesTowardAverageAndKeepsAlpha() {
        val orig = argb(0x80, 10, 20, 30)
        val out = ScreenTone.blendPixel(orig, 110, 120, 130)
        assertEquals(0x80, out ushr 24)
        assertEquals(75, rOf(out))
        assertEquals(85, gOf(out))
        assertEquals(95, bOf(out))
    }

    @Test
    fun uniformAreaIsUnchanged() {
        val src = IntArray(8) { argb(0xFF, 120, 130, 140) }
        val h = IntArray(8)
        val out = IntArray(8)
        ScreenTone.horizontalBlurRow(src, h, 8)
        ScreenTone.blendRow(src, h, h, h, out, 8)
        assertTrue(out.all { it == src[0] })
    }

    @Test
    fun checkerboardMoireContrastIsReduced() {
        // 高频黑白棋盘（模拟屏幕像素网格干涉）：平滑后亮/暗都应向中间灰靠拢
        val bright = argb(0xFF, 255, 255, 255)
        val dark = argb(0xFF, 0, 0, 0)
        val row = IntArray(9) { if (it % 2 == 0) bright else dark }
        val h = IntArray(9)
        ScreenTone.horizontalBlurRow(row, h, 9)
        // 中心像素取同一行 3-tap 平均：0,255,0 -> 128；原亮(255)混合 -> 约 172，明显小于 255
        val out = IntArray(9)
        ScreenTone.blendRow(row, h, h, h, out, 9)
        val center = out[4]
        assertTrue("高频亮部应被压低: $center", rOf(center) in 150..200)
        val darkCenter = out[5]
        assertTrue("高频暗部应被抬高: $darkCenter", rOf(darkCenter) in 50..110)
    }

    @Test
    fun preservesColorHueOnConvergence() {
        val orig = argb(0xFF, 200, 100, 50)
        val out = ScreenTone.blendPixel(orig, 0, 0, 0)
        assertTrue(rOf(out) > gOf(out) && gOf(out) > bOf(out))
    }
}
