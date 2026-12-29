package com.engcamera.watermark

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 今日原版地点分隔符「 · 」的视觉度量（1272px 画布、TODAY_CARD 正文 0.036w、textScaleX 0.84）：
 * 点 8×9px、两侧各 19px。今日字体（汉仪旗黑）的 U+00B7 是实心小方块，
 * 内置思源黑体原为圆点，故把 noto_sc_medium.ttf 的 periodcentered 字形改为同尺寸矩形。
 */
class DotSepMetricsTest {
    @Test
    fun matchesTodayOriginalDotSizeAndSpacing() {
        val textSize = 1272f * 0.036f
        val pxPerXUnit = textSize * 0.84f / 1000f
        val pxPerYUnit = textSize / 1000f
        // 字形矩形 x 269..477、y 288..486；advance 746，配合两侧空格(225)每侧留白 494 单位
        assertEquals(8.0f, (477 - 269) * pxPerXUnit, 0.2f)
        assertEquals(9.0f, (486 - 288) * pxPerYUnit, 0.2f)
        assertEquals(19.0f, (269 + 225) * pxPerXUnit, 0.2f)
        assertEquals(46.0f, ((269 + 225) * 2 + (477 - 269)) * pxPerXUnit, 0.3f)
    }
}
