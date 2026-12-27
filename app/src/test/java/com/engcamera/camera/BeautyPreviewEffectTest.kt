package com.engcamera.camera

import com.engcamera.data.BeautyFilters
import com.engcamera.data.BeautySettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 实时取景参数包与色彩矩阵兜底（v0.6.86）。 */
class BeautyPreviewEffectTest {

    @Test
    fun paramsNormalizeStrengths() {
        val p = BeautySettings(smooth = 45, white = 40, slim = 20).shaderParams()
        assertEquals(0.45f, p.smooth, 1e-4f)
        assertEquals(0.40f, p.white, 1e-4f)
        assertEquals(0.20f, p.slim, 1e-4f)
        // 原图编号 0：不论强度值多少，滤镜强度恒为 0
        assertEquals(0f, p.filterStrength, 1e-4f)
        assertEquals(1f, p.saturation, 1e-4f)
    }

    @Test
    fun paramsCarryFilterSpec() {
        val p = BeautySettings(filter = 3, filterStrength = 60).shaderParams()
        val spec = BeautyTone.filters[3]
        assertEquals(0.6f, p.filterStrength, 1e-4f)
        assertEquals(spec.saturation, p.saturation, 1e-4f)
        assertEquals(spec.contrast, p.contrast, 1e-4f)
        assertEquals(spec.lift / 255f, p.lift, 1e-4f)
        assertEquals(spec.rTint, p.rTint, 1e-4f)
        assertEquals(spec.gTint, p.gTint, 1e-4f)
        assertEquals(spec.bTint, p.bTint, 1e-4f)
    }

    @Test
    fun paramsClampOutOfRangeValues() {
        val p = BeautySettings(smooth = 180, white = -5, slim = 999, filter = 99, filterStrength = 250).shaderParams()
        assertEquals(1f, p.smooth, 1e-4f)
        assertEquals(0f, p.white, 1e-4f)
        assertEquals(1f, p.slim, 1e-4f)
        // 滤镜编号越界与成片一致：clamped() 夹到最后一个滤镜（胶片），强度夹到 100
        val last = BeautyTone.filters[BeautyFilters.count - 1]
        assertEquals(1f, p.filterStrength, 1e-4f)
        assertEquals(last.gTint, p.gTint, 1e-4f)
    }

    @Test
    fun everyFilterIdMapsToItsSpec() {
        for (id in 1 until BeautyFilters.count) {
            val p = BeautySettings(filter = id, filterStrength = 100).shaderParams()
            val spec = BeautyTone.filters[id]
            assertEquals(1f, p.filterStrength, 1e-4f)
            assertEquals(spec.saturation, p.saturation, 1e-4f)
            assertEquals(spec.bTint, p.bTint, 1e-4f)
        }
    }

    @Test
    fun colorMatrixIdentityWhenStrengthZero() {
        val p = BeautySettings().shaderParams()
        val m = beautyFilterColorMatrix(p)
        assertEquals(20, m.size)
        val identity = floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
        for (i in identity.indices) assertEquals(identity[i], m[i], 1e-5f)
    }

    @Test
    fun colorMatrixKeepsGrayForBlackWhiteFilter() {
        // 黑白滤镜（编号 5）：饱和度 0，三通道输出应只与亮度有关（三行系数相同、偏置相同）
        val p = BeautySettings(filter = 5, filterStrength = 100).shaderParams()
        val m = beautyFilterColorMatrix(p)
        for (c in 0..2) {
            assertEquals(m[c], m[5 + c], 1e-4f)
            assertEquals(m[c], m[10 + c], 1e-4f)
            assertEquals(m[4], m[9], 1e-4f)
            assertEquals(m[4], m[14], 1e-4f)
        }
        // 红通道系数 = contrast * lum(0.299)（100% 强度）
        assertEquals(p.contrast * 0.299f, m[0], 1e-4f)
    }

    @Test
    fun colorMatrixBlendsWithOriginalByStrength() {
        val p = BeautySettings(filter = 4, filterStrength = 50).shaderParams()
        val m = beautyFilterColorMatrix(p)
        val full = beautyFilterColorMatrix(p.copy(filterStrength = 1f))
        // 半强度：输出 = 0.5 * 原图 + 0.5 * 调色，行和应仍在 1 附近（不含偏置）
        val rowSum = m[0] + m[1] + m[2]
        val fullSum = full[0] + full[1] + full[2]
        assertTrue(rowSum > 0.9f && rowSum < 1.4f)
        assertTrue(fullSum > rowSum - 0.2f)
        // 强度 0 与 50 明显不同；强度越大偏置越接近整档
        assertNotEquals(full[4], m[4], 1e-5f)
        assertTrue(kotlin.math.abs(m[4]) < kotlin.math.abs(full[4]) + 1e-4f)
    }

    @Test
    fun colorMatrixAlphaRowIsIdentity() {
        val m = beautyFilterColorMatrix(BeautySettings(filter = 6, filterStrength = 80).shaderParams())
        assertEquals(0f, m[15], 0f)
        assertEquals(0f, m[16], 0f)
        assertEquals(0f, m[17], 0f)
        assertEquals(1f, m[18], 0f)
        assertEquals(0f, m[19], 0f)
    }
}
