package com.engcamera.data

import com.engcamera.i18n.I18n
import com.engcamera.util.TimeFormat

/**
 * 字段当前显示文本（v0.9.6 收口）：水印成片/预览、网页模板、编辑列表共用同一套规则。
 *
 * - 时间：手动值优先，空则用动态当前时间；按模板时间格式重排（解析不了原样保留）
 * - 位置：结构化地址按地址层级开关/顺序与坐标格式拼装（见 [locationLines]）
 * - 计数：只保留数字，空为 1
 * - 天气：空则用自动天气；开了天气图标加 emoji 前缀
 * - 验证：空则用本地化默认文案
 * - 图片水印 / 导航二维码没有文字内容
 */
fun WatermarkField.displayText(dynamic: DynamicValues, style: WatermarkStyle): String {
    val text = when (type) {
        FieldType.DATETIME -> TimeFormat.apply(
            value.ifBlank { dynamic.time },
            style.timeFormat,
        )
        FieldType.LOCATION -> locationText(dynamic, style)
        FieldType.COUNT -> value.filter { it.isDigit() }.ifBlank { "1" }
        FieldType.WEATHER -> value.ifBlank {
            dynamic.weather.ifBlank { I18n.t("未获取天气") }
        }
        FieldType.VERIFY -> value.ifBlank { I18n.t("已验证照片真实性") }
        FieldType.IMAGE, FieldType.NAV_QR -> ""
        else -> value
    }
    // LocationSource 的初始值/回退值是中文原文（如"未获取定位"），英文模式下要按当前语言显示
    val localized = localizeDynamicPlaceholder(text)
    return if (type == FieldType.WEATHER && style.weatherEmoji) {
        weatherEmojiPrefix(localized) + localized
    } else {
        localized
    }
}
