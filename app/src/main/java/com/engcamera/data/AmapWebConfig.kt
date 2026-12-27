package com.engcamera.data

import kotlinx.serialization.Serializable

/**
 * 高德 Web 服务 API（逆地理编码）配置（v0.8.1）。
 *
 * 只通过一次 HTTP 请求补全水印地址（村 / 道路 / 小区 / 店铺级），不引入高德 SDK
 * 与原生库，APK 体积不增加；未配置或请求失败时仍回退系统 Geocoder 与 Photon。
 */
@Serializable
data class AmapWebConfig(
    /** 总开关：关闭后不再请求高德，仅使用系统定位服务解析地址 */
    val enabled: Boolean = true,
    /** 高德控制台「Web服务」类型 Key（32 位十六进制） */
    val apiKey: String = "",
) {
    /** 去掉首尾空白后的 Key */
    val normalizedKey: String get() = normalizeKey(apiKey)

    val hasKey: Boolean get() = normalizedKey.isNotEmpty()

    /** 格式是否合法（32 位十六进制）；空串视为未配置，不算合法 Key */
    val keyValid: Boolean get() = isValidKey(normalizedKey)

    /** 设置页展示的打码 Key：不显示完整密钥 */
    val maskedKey: String get() = maskKey(normalizedKey)

    companion object {
        const val KEY_LENGTH = 32
        private val KEY_REGEX = Regex("^[0-9A-Fa-f]{32}$")

        fun normalizeKey(key: String): String = key.trim()

        /** 高德 Web 服务 Key 固定 32 位十六进制字符 */
        fun isValidKey(key: String): Boolean = KEY_REGEX.matches(key)

        /** 打码：保留前 4 位与后 4 位，中间以 * 代替；过短则全部打码 */
        fun maskKey(key: String): String {
            val k = normalizeKey(key)
            return when {
                k.isEmpty() -> ""
                k.length <= 8 -> "*".repeat(k.length)
                else -> k.take(4) + "*".repeat(k.length - 8) + k.takeLast(4)
            }
        }
    }
}
