package com.engcamera.data

/**
 * 美颜与滤镜设置（v0.6.85，对齐今日水印相机「美颜 / 滤镜」面板）。
 *
 * 全部为 0..100 的强度档位：
 * - [smooth] 磨皮：肤色区域轻磨皮（去瑕疵、匀肤）
 * - [white] 美白：肤色提亮 + 轻微去黄
 * - [slim] 瘦脸：画面中央人像区域水平内收
 * - [filter] 滤镜编号（见 [BeautyFilters]），[filterStrength] 为其强度
 *
 * 成片由 [com.engcamera.camera.BeautyProcessor] 做单帧后处理；实时取景由
 * [com.engcamera.camera.BeautyPreviewController] 在取景器上即时套用同一套参数（v0.6.86），
 * 录像文件本身不做处理。
 */
data class BeautySettings(
    val smooth: Int = 0,
    val white: Int = 0,
    val slim: Int = 0,
    val filter: Int = 0,
    val filterStrength: Int = 60,
) {
    /** 是否有任何美颜/滤镜生效（用于设置卡片激活态与跳过处理） */
    val active: Boolean
        get() = smooth > 0 || white > 0 || slim > 0 || (filter != 0 && filterStrength > 0)

    fun clamped(): BeautySettings = copy(
        smooth = smooth.coerceIn(0, 100),
        white = white.coerceIn(0, 100),
        slim = slim.coerceIn(0, 100),
        filter = filter.coerceIn(0, BeautyFilters.count - 1),
        filterStrength = filterStrength.coerceIn(0, 100),
    )

    companion object {
        /** 一键美颜的默认档位：磨皮 + 美白为主，瘦脸轻收 */
        val ONE_TAP = BeautySettings(smooth = 45, white = 40, slim = 20)
    }
}

/** 滤镜清单（顺序即编号；中文名作为 I18n 键，英文查词典） */
object BeautyFilters {
    val names = listOf("原图", "自然", "清透", "冷调", "暖阳", "黑白", "胶片")
    val count: Int get() = names.size
}
