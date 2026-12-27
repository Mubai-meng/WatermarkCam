package com.engcamera.camera

import com.engcamera.data.BeautyFilters
import com.engcamera.data.BeautySettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BeautyProcessorTest {

    private fun argb(r: Int, g: Int, b: Int, a: Int = 0xFF) =
        (a shl 24) or (r shl 16) or (g shl 8) or b

    private fun rOf(c: Int) = (c ushr 16) and 0xFF
    private fun gOf(c: Int) = (c ushr 8) and 0xFF
    private fun bOf(c: Int) = c and 0xFF

    // ---------- 设置模型 ----------

    @Test
    fun settingsClampAndActive() {
        assertEquals(false, BeautySettings().active)
        assertEquals(false, BeautySettings(filter = 2, filterStrength = 0).active)
        assertEquals(true, BeautySettings(smooth = 10).active)
        assertEquals(true, BeautySettings(filter = 2).active)
        val clamped = BeautySettings(smooth = 180, white = -5, slim = 140, filter = 99, filterStrength = 300).clamped()
        assertEquals(100, clamped.smooth)
        assertEquals(0, clamped.white)
        assertEquals(100, clamped.slim)
        assertEquals(BeautyFilters.count - 1, clamped.filter)
        assertEquals(100, clamped.filterStrength)
        assertTrue(BeautySettings.ONE_TAP.active)
        assertEquals(BeautyFilters.count, BeautyTone.filters.size)
    }

    // ---------- 肤色蒙版 ----------

    @Test
    fun skinMaskMatchesSkinOnly() {
        assertTrue("常见肤色应被识别", BeautyTone.skinMask(224, 172, 140) > 0.5f)
        assertTrue("偏白肤色应被识别", BeautyTone.skinMask(245, 220, 205) > 0.3f)
        assertEquals("中性灰不是肤色", 0f, BeautyTone.skinMask(128, 128, 128), 0f)
        assertEquals("蓝色不是肤色", 0f, BeautyTone.skinMask(30, 60, 200), 0f)
        assertEquals("绿色不是肤色", 0f, BeautyTone.skinMask(40, 160, 60), 0f)
    }

    // ---------- 美白 ----------

    @Test
    fun whiteBrightensSkinMoreThanBackground() {
        val skin = argb(200, 150, 120)
        val out = BeautyTone.beautifyPixel(skin, skin, 0f, 0.5f, 0, 0f)
        assertTrue(rOf(out) > 200 && gOf(out) > 150 && bOf(out) > 120)
        // 蓝通道提得略多，去黄显白
        val dr = (rOf(out) - 200) / 200f
        val db = (bOf(out) - 120) / 120f
        assertTrue("蓝通道提亮比例应高于红通道", db > dr)
        // 背景中性灰：等量提亮，保持中性
        val gray = argb(128, 128, 128)
        val g2 = BeautyTone.beautifyPixel(gray, gray, 0f, 1f, 0, 0f)
        assertEquals(rOf(g2), gOf(g2))
        assertEquals(gOf(g2), bOf(g2))
        assertTrue("背景仅轻微提亮", rOf(g2) - 128 in 1..20)
    }

    // ---------- 磨皮 ----------

    @Test
    fun smoothMovesSkinTowardBlurredLowFrequency() {
        val skin = argb(190, 140, 120)
        val low = argb(230, 190, 175)
        val out = BeautyTone.beautifyPixel(skin, low, 1f, 0f, 0, 0f)
        assertTrue("肤色应被磨向低频底图", rOf(out) > 190 && gOf(out) > 140 && bOf(out) > 120)
        assertTrue("不应超过低频值", rOf(out) <= 230)
        // 非肤色（灰）不受磨皮影响
        val gray = argb(100, 100, 100)
        val grayLow = argb(220, 220, 220)
        assertEquals(gray, BeautyTone.beautifyPixel(gray, grayLow, 1f, 0f, 0, 0f))
        // 强度 0 不改变肤色
        assertEquals(skin, BeautyTone.beautifyPixel(skin, low, 0f, 0f, 0, 0f))
        // Alpha 保留
        val translucent = argb(190, 140, 120, 0x80)
        assertEquals(0x80, BeautyTone.beautifyPixel(translucent, low, 1f, 0f, 0, 0f) ushr 24)
    }

    // ---------- 滤镜 ----------

    @Test
    fun filterBlackWhiteAndStrength() {
        val warm = argb(200, 100, 50)
        val mono = BeautyTone.applyFilter(warm, 5, 1f)
        assertEquals(rOf(mono), gOf(mono))
        assertEquals(gOf(mono), bOf(mono))
        // 强度 0 或原图编号：原样返回
        assertEquals(warm, BeautyTone.applyFilter(warm, 5, 0f))
        assertEquals(warm, BeautyTone.applyFilter(warm, 0, 1f))
        assertEquals(warm, BeautyTone.applyFilter(warm, 99, 1f))
        // 清透偏冷：中性灰的蓝通道高于红通道
        val gray = argb(128, 128, 128)
        val cool = BeautyTone.applyFilter(gray, 2, 1f)
        assertTrue(bOf(cool) > rOf(cool))
        // 暖阳偏暖：红通道高于蓝通道
        val warmOut = BeautyTone.applyFilter(gray, 4, 1f)
        assertTrue(rOf(warmOut) > bOf(warmOut))
        // 半强度介于原图与全强度之间（红通道，黑白滤镜）
        val half = BeautyTone.applyFilter(warm, 5, 0.5f)
        assertTrue(rOf(half) < 200 && rOf(half) > rOf(mono))
    }

    @Test
    fun filterComposesAfterSmoothAndWhite() {
        val skin = argb(190, 140, 120)
        val out = BeautyTone.beautifyPixel(skin, skin, 0f, 0.4f, 5, 1f)
        assertEquals(rOf(out), gOf(out))
        assertEquals(gOf(out), bOf(out))
        assertNotEquals(skin, out)
    }

    // ---------- 瘦脸 ----------

    @Test
    fun warpRowSqueezesCenterEllipseOnly() {
        val w = 100
        val h = 100
        val src = IntArray(w) { x -> argb(x, x, x) }
        val dst = IntArray(w)
        // 脸部中心行：中线不动，右脸颊像素从更外侧采样（数值变大 = 内容内收）
        BeautyTone.warpRow(src, dst, w, h, y = 42, amount = 1f)
        assertEquals(50, rOf(dst[50]))
        assertTrue("右脸颊应向中心收", rOf(dst[65]) > 65)
        assertTrue("左脸颊应向中心收", rOf(dst[34]) < 34)
        // 椭圆外（贴近画面边缘）保持不变
        assertEquals(95, rOf(dst[95]))
        assertEquals(4, rOf(dst[4]))
        // 远离脸部的行（顶部）保持不变
        BeautyTone.warpRow(src, dst, w, h, y = 0, amount = 1f)
        for (x in 0 until w) assertEquals(src[x], dst[x])
        // 强度 0：整行原样
        BeautyTone.warpRow(src, dst, w, h, y = 42, amount = 0f)
        for (x in 0 until w) assertEquals(src[x], dst[x])
    }

    @Test
    fun warpRowKeepsAlphaAndEdgePixels() {
        val w = 60
        val h = 80
        val src = IntArray(w) { x -> argb(x, 200, 100, 0xCC) }
        val dst = IntArray(w)
        BeautyTone.warpRow(src, dst, w, h, y = 34, amount = 0.8f)
        for (x in 0 until w) assertEquals(0xCC, dst[x] ushr 24)
        // 端点邻域不应越界
        assertEquals(src[0], dst[0])
        assertEquals(src[w - 1], dst[w - 1])
    }

    // ---------- 低频底图辅助 ----------

    @Test
    fun boxBlurPreservesConstantAndSpreadsSpot() {
        val w = 9
        val h = 9
        val flat = IntArray(w * h) { argb(180, 120, 90) }
        BeautyTone.boxBlur(flat, w, h, radius = 2, passes = 2)
        for (p in flat) assertEquals(argb(180, 120, 90), p)

        val spot = IntArray(w * h) { argb(0, 0, 0) }
        spot[4 * w + 4] = argb(255, 255, 255)
        BeautyTone.boxBlur(spot, w, h, radius = 1, passes = 1)
        assertTrue("亮点应向邻居扩散", rOf(spot[4 * w + 5]) > 0)
        assertTrue("中心被摊平", rOf(spot[4 * w + 4]) < 255)
        assertEquals(0, rOf(spot[0]))
    }

    @Test
    fun sampleBilinearHandlesCornersAndDegenerateSize() {
        val px = intArrayOf(argb(10, 20, 30), argb(110, 120, 130), argb(210, 220, 230), argb(250, 250, 250))
        // 2x2：左上角 / 右下角精确命中
        assertEquals(px[0], BeautyTone.sampleBilinear(px, 2, 2, 0f, 0f))
        assertEquals(px[3], BeautyTone.sampleBilinear(px, 2, 2, 1f, 1f))
        // 中心 = 四像素平均
        val mid = BeautyTone.sampleBilinear(px, 2, 2, 0.5f, 0.5f)
        assertEquals((10 + 110 + 210 + 250) / 4, rOf(mid))
        // 越界坐标夹取
        assertEquals(px[3], BeautyTone.sampleBilinear(px, 2, 2, 9f, 9f))
        // 1x1 退化
        assertEquals(argb(1, 2, 3), BeautyTone.sampleBilinear(intArrayOf(argb(1, 2, 3)), 1, 1, 0.5f, 0.5f))
    }
}
