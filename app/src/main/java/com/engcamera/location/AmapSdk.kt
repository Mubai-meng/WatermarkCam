package com.engcamera.location

import android.content.Context
import com.amap.api.services.core.ServiceSettings
import com.engcamera.data.AmapWebConfig

/**
 * 高德 Android 搜索 SDK（v0.9.7）：PoiSearch / GeocodeSearch 共用的初始化。
 *
 * 高德 SDK 要求调用前完成隐私合规声明，并支持运行时设置 Key（Android 平台 Key，
 * 需绑定包名与签名 SHA1）。Key 与开关由用户在「高德地点服务」设置里自行填写；
 * 关闭或 Key 无效时上层不调用这里，继续走系统 Geocoder / Photon 回退链路。
 */
internal object AmapSdk {
    @Volatile private var privacyReady = false
    @Volatile private var appliedKey = ""

    /** 可作为 SDK Key 使用的规范化 Key；格式不合法返回 null */
    fun keyOrNull(raw: String): String? {
        val key = AmapWebConfig.normalizeKey(raw)
        return key.takeIf { AmapWebConfig.isValidKey(it) }
    }

    /**
     * 每次调用 SDK 前调用：首次启用时声明隐私合规，Key 变化时同步给 SDK。
     * 同一 Key 重复调用只有一次判空开销。
     */
    @Synchronized
    fun prepare(context: Context, rawKey: String) {
        val key = keyOrNull(rawKey) ?: return
        val app = context.applicationContext
        if (!privacyReady) {
            // 用户在设置页填写并主动启用 Key，即视为已阅读并同意高德开放平台隐私政策
            ServiceSettings.updatePrivacyShow(app, true, true)
            ServiceSettings.updatePrivacyAgree(app, true)
            privacyReady = true
        }
        if (appliedKey != key) {
            val settings = ServiceSettings.getInstance()
            settings.setApiKey(key)
            settings.protocol = ServiceSettings.HTTPS
            // 默认连接/读取超时各 20 秒，上层只等 4 秒；调短避免失败时长期占用线程
            settings.connectionTimeOut = 4_000
            settings.soTimeOut = 4_000
            appliedKey = key
        }
    }
}
