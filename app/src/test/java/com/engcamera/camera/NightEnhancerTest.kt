package com.engcamera.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NightEnhancerTest {
    private fun argb(a: Int, r: Int, g: Int, b: Int) =
        (a shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun liftsDarkPixelsAndKeepsAlpha() {
        val px = intArrayOf(argb(0x80, 20, 20, 24), argb(0xFF, 64, 48, 32))
        NightTone.enhancePixels(px)
        val (a0, r0, g0, b0) = listOf(px[0] ushr 24, (px[0] ushr 16) and 0xFF, (px[0] ushr 8) and 0xFF, px[0] and 0xFF)
        assertEquals(0x80, a0)
        assertTrue("暗部应明显提亮", r0 in 40..70 && g0 in 40..70 && b0 in 45..75)
        val r1 = (px[1] ushr 16) and 0xFF
        val b1 = px[1] and 0xFF
        assertTrue("中间调应提亮", r1 in 70..120)
        assertTrue("暖色不能被提成灰色", r1 > b1)
    }

    @Test
    fun keepsBlackAndWhiteBoundaries() {
        val px = intArrayOf(argb(0xFF, 0, 0, 0), argb(0xFF, 255, 255, 255), argb(0x00, 0, 0, 0))
        NightTone.enhancePixels(px)
        assertEquals(argb(0xFF, 0, 0, 0), px[0])
        assertEquals(argb(0xFF, 255, 255, 255), px[1])
        assertEquals(argb(0x00, 0, 0, 0), px[2])
    }

    @Test
    fun grayStaysGray() {
        val px = intArrayOf(argb(0xFF, 100, 100, 100))
        NightTone.enhancePixels(px)
        val r = (px[0] ushr 16) and 0xFF
        val g = (px[0] ushr 8) and 0xFF
        val b = px[0] and 0xFF
        assertEquals(r, g)
        assertEquals(g, b)
        assertTrue(r > 100)
    }
}
