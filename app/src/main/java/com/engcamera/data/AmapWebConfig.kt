package com.engcamera.data

import kotlinx.serialization.Serializable

/**
 * 高德 Android 搜索 SDK 配置（v0.9.7，地点检索 + 逆地理编码）。
 *
 * Key 由用户在设置页自行填写（高德开放平台「Android 平台」Key，绑定包名与签名 SHA1），
 * 运行时通过 ServiceSettings.setApiKey 交给搜索 SDK；未配置或请求失败时仍回退系统 Geocoder 与 Photon。
 */
@Serializable
data class AmapWebConfig(
    /** 总开关：关闭后不再请求高德，仅使用系统定位服务解析地址 */
    val enabled: Boolean = true,
    /** 高德开放平台「Android 平台」类型 Key（32 位十六进制） */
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

        /** 高德 Android 平台 Key 固定 32 位十六进制字符 */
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
