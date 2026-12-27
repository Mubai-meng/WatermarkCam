package com.engcamera.camera

import com.engcamera.data.BeautySettings

/**
 * 实时取景用的美颜 / 滤镜参数包（v0.6.86，纯数值，不依赖 Android，便于单元测试）。
 *
 * 与成片处理器 [BeautyTone] 共用同一套档位与滤镜参数：强度字段统一归一化到 0..1，
 * 滤镜的饱和度 / 对比度 / 抬升 / 三通道色调直接取自 [BeautyTone.filters]。
 * 滤镜编号为 0（原图）时 [filterStrength] 固定为 0，着色器与色彩矩阵都走直通。
 */
internal data class BeautyShaderParams(
    val smooth: Float,
    val white: Float,
    val slim: Float,
    val filterStrength: Float,
    val saturation: Float,
    val contrast: Float,
    val lift: Float,
    val rTint: Float,
    val gTint: Float,
    val bTint: Float,
)

/** 把 [BeautySettings] 转成着色器参数（越界值先夹取，与成片处理一致）。 */
internal fun BeautySettings.shaderParams(): BeautyShaderParams {
    val s = clamped()
    val spec = if (s.filter in 1 until BeautyTone.filters.size) BeautyTone.filters[s.filter] else null
    val strength = if (spec != null) s.filterStrength / 100f else 0f
    return BeautyShaderParams(
        smooth = s.smooth / 100f,
        white = s.white / 100f,
        slim = s.slim / 100f,
        filterStrength = strength,
        saturation = spec?.saturation ?: 1f,
        contrast = spec?.contrast ?: 1f,
        lift = (spec?.lift ?: 0f) / 255f,
        rTint = spec?.rTint ?: 1f,
        gTint = spec?.gTint ?: 1f,
        bTint = spec?.bTint ?: 1f,
    )
}

/**
 * 把滤镜调色折算成 Android [android.graphics.ColorMatrix] 的 4×5 行主序浮点数组，
 * 供 API 31–32（没有 AGSL）做纯滤镜的实时取景兜底。
 *
 * 与成片 [BeautyTone.applyFilter] 同一公式：
 * `n = ((l + (c - l) * sat) * tint - 0.5) * contrast + 0.5 + lift`，再按强度 k 与原色混合；
 * 偏置列为 0..255 量纲，故乘以 255。
 */
internal fun beautyFilterColorMatrix(p: BeautyShaderParams): FloatArray {
    val k = p.filterStrength.coerceIn(0f, 1f)
    val s = p.saturation
    val c = p.contrast
    val tint = floatArrayOf(p.rTint, p.gTint, p.bTint)
    val lum = floatArrayOf(0.299f, 0.587f, 0.114f)
    val out = FloatArray(20)
    for (i in 0..2) {
        for (j in 0..2) {
            val a = tint[i] * c * ((if (i == j) s else 0f) + (1f - s) * lum[j])
            out[i * 5 + j] = k * a + if (i == j) (1f - k) else 0f
        }
        out[i * 5 + 4] = k * (0.5f * (1f - c) + p.lift) * 255f
    }
    out[18] = 1f
    return out
}
