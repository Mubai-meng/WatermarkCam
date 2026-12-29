package com.engcamera.editor

import com.engcamera.data.DynamicValues
import com.engcamera.data.FieldType
import com.engcamera.data.WatermarkField
import com.engcamera.data.WatermarkStyle
import com.engcamera.data.locationLines
import com.engcamera.i18n.I18n
import kotlin.math.roundToInt

/**
 * 水印字段在编辑列表里的展示口径（v0.9.6 收口）。
 *
 * 原生水印编辑器（EditorScreen 的 FieldRow）和今日风格「编辑水印」面板（EwFieldRow）
 * 共用这一份计算：标题、副行值、状态标签、缺坐标警告都在这里决定。任一端调整显示格式，
 * 另一端同步生效，不会再出现「那里改了这里没变」。
 */
internal data class FieldSummary(
    val title: String,
    val subtitle: String,
    /** 标题字段（isTitle）→ 「标题」标签 */
    val isTitleField: Boolean,
    /** 自动字段状态标签：实时 / 自定义 / 规则；null = 不显示 */
    val autoTag: String?,
    /** 「自定义」标签用 tertiaryContainer 配色 */
    val autoTagCustom: Boolean,
    /** 字段开了字段高亮 → 「高亮」标签 */
    val highlightTag: Boolean,
    /** 导航二维码启用但没有可用坐标（副行转错误色） */
    val warning: Boolean,
)

/** 会自动生成内容的字段类型：只有它们才存在「自定义」语义（备注/标题等本来就是用户填的）。 */
internal val AUTO_FIELD_TYPES = setOf(FieldType.DATETIME, FieldType.LOCATION, FieldType.WEATHER)

internal fun WatermarkField.summary(
    style: WatermarkStyle,
    hasNavPoint: Boolean,
    continuousLocation: Boolean = false,
    photoFooter: Boolean = false,
): FieldSummary {
    val qr = type == FieldType.NAV_QR
    val missingPoint = qr && enabled && !hasNavPoint
    val customPoint = type == FieldType.LOCATION && style.showLatLng && customCoordinates != null
    // 图片的 label 保存转换前的标题供重置用，显示时只读图片尺寸。
    val title = when (type) {
        FieldType.IMAGE -> I18n.t("图片水印")
        FieldType.NAV_QR -> I18n.t("导航二维码")
        else -> I18n.t(label)
    }
    val subtitle = when {
        missingPoint -> I18n.t("无坐标，暂不生成二维码")
        qr -> I18n.t("官网选地图") + " · " + (if (photoFooter) I18n.t("照片下方") else navPositionLabel(navPosition)) +
            " · ${navStyle.sizePercent}% · " + I18n.t("扫码可读坐标")
        type == FieldType.IMAGE -> imageFieldSubtitle(this)
        customPoint -> locationLines(DynamicValues(), style).text.replace("\n", " · ")
        type == FieldType.LOCATION && (pickedAddress != null || value.isNotBlank()) ->
            locationLines(DynamicValues(), style).let { it.address.ifBlank { it.coordinates.orEmpty() } }
        else -> value
    }.ifBlank {
        when (type) {
            FieldType.DATETIME -> I18n.t("拍照时自动填写时间")
            FieldType.LOCATION -> if (pickedAddress != null) {
                I18n.t("已选地点，当前地址层级已隐藏")
            } else I18n.t(if (continuousLocation) "持续定位（可点此处手动编辑）" else "自动定位（可点此处手动编辑）")
            FieldType.COUNT -> I18n.t("每次拍照自动 +1")
            FieldType.WEATHER -> I18n.t("自动获取天气（可手动填写）")
            FieldType.VERIFY -> if (style.layout == "WATER_CLOCK") {
                "默认：" + com.engcamera.data.TemplatePresets.WATER_CLOCK_VERIFY
            } else I18n.t("默认：已验证照片真实性")
            FieldType.SUBTITLE -> I18n.t("默认：执勤巡逻")
            FieldType.IMAGE -> I18n.t("未选择图片")
            else -> I18n.t("未填写")
        }
    }
    val autoTag = when {
        type == FieldType.DATETIME -> I18n.t(when {
            timeStep != null -> "规则"
            value.isNotBlank() -> "自定义"
            else -> "实时"
        })
        type in AUTO_FIELD_TYPES && (value.isNotBlank() || pickedAddress != null || customPoint) -> I18n.t("自定义")
        else -> null
    }
    return FieldSummary(
        title = title,
        subtitle = subtitle,
        isTitleField = isTitle,
        autoTag = autoTag,
        autoTagCustom = if (type == FieldType.DATETIME) value.isNotBlank() else autoTag != null,
        highlightTag = highlight && deletable && type != FieldType.IMAGE,
        warning = missingPoint,
    )
}

/**
 * 图片字段在编辑器列表里的副行文案（v0.6.63）：只读文件头 bounds，不解码位图。
 * 尺寸取不到（文件丢失/尚未落盘）时退回「图片水印 · 大小% · 不透明度%」。
 */
internal fun imageFieldSubtitle(field: WatermarkField): String {
    if (field.imageFile.isBlank()) return ""
    val dim = com.engcamera.util.WatermarkImageStore.dimensionsOf(field.imageFile)
    return if (dim != null) {
        "${dim.first}px × ${dim.second}px"
    } else {
        I18n.t("图片水印") + " · " + "${(field.imageSize * 100).roundToInt()}%" +
            " · " + "${field.imageOpacity}%"
    }
}
