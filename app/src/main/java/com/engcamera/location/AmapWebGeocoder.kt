package com.engcamera.location

import com.engcamera.data.AddressParts
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 高德 Web 服务逆地理结果：成功给出结构化地址；失败带可读错误码（供设置页提示） */
internal sealed interface AmapRegeoResult {
    data class Success(val parts: AddressParts) : AmapRegeoResult
    data class Failure(val code: String) : AmapRegeoResult
}

/**
 * 高德 Web 服务 API 逆地理编码客户端（v0.8.1）。
 *
 * 只依赖系统 HttpURLConnection 与项目已有的 kotlinx.serialization，不引入任何 SDK。
 * 高德 REST 接口接收的坐标是 GCJ-02，而本项目定位源给出的是 WGS-84，请求前先做
 * WGS-84 → GCJ-02 转换（境外坐标不转换），否则国内地址会偏移到隔壁街道/店铺。
 */
internal object AmapWebGeocoder {
    const val ENDPOINT = "https://restapi.amap.com/v3/geocode/regeo"
    const val CONNECT_TIMEOUT_MS = 5_000
    const val READ_TIMEOUT_MS = 5_000

    private val json = Json { ignoreUnknownKeys = true }

    /** 拼接逆地理请求地址：经度在前、纬度在后，保留 6 位小数 */
    internal fun buildUrl(lat: Double, lng: Double, apiKey: String): String {
        val (gLat, gLng) = wgs84ToGcj02(lat, lng)
        val location = String.format(Locale.US, "%.6f,%.6f", gLng, gLat)
        val key = URLEncoder.encode(apiKey, "UTF-8")
        return "$ENDPOINT?key=$key&location=$location&extensions=all&output=JSON"
    }

    /** 发起一次逆地理请求；任何异常都转为 Failure，不向调用方抛出 */
    fun reverse(
        lat: Double,
        lng: Double,
        apiKey: String,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
    ): AmapRegeoResult = runCatching {
        val conn = URL(buildUrl(lat, lng, apiKey)).openConnection() as HttpURLConnection
        conn.connectTimeout = connectTimeoutMs
        conn.readTimeout = readTimeoutMs
        conn.setRequestProperty("Accept", "application/json")
        try {
            val code = conn.responseCode
            if (code != 200) return AmapRegeoResult.Failure("HTTP_$code")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            parseResponse(body, lat, lng)
        } finally {
            runCatching { conn.disconnect() }
        }
    }.getOrElse { AmapRegeoResult.Failure(failureCode(it)) }

    /** 网络异常 → 可读错误码（在设置页提示里展示） */
    private fun failureCode(t: Throwable): String = when {
        t is SocketTimeoutException -> "TIMEOUT"
        t is UnknownHostException -> "DNS_FAIL"
        t is SSLException -> "TLS_FAIL"
        t is ConnectException -> "CONNECT_FAIL"
        t is IOException && t.message?.contains("timeout", ignoreCase = true) == true -> "TIMEOUT"
        else -> "NETWORK"
    }

    /**
     * 解析高德逆地理响应。高德 JSON 里空字段可能是 `[]`（如直辖市 city 为空数组），
     * 统一按空串处理；assembleAddress 依赖非空字段拼接，不会出现「null」或「[]」。
     */
    internal fun parseResponse(body: String, lat: Double, lng: Double): AmapRegeoResult {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: return AmapRegeoResult.Failure("PARSE")
        val status = root.string("status")
        if (status != "1") {
            val info = root.string("info").ifBlank { "UNKNOWN" }
            return AmapRegeoResult.Failure(info)
        }
        val regeocode = root["regeocode"] as? JsonObject
            ?: return AmapRegeoResult.Failure("PARSE")
        val comp = regeocode["addressComponent"] as? JsonObject
            ?: return AmapRegeoResult.Failure("PARSE")

        val province = comp.string("province")
        val city = comp.string("city")
        val district = comp.string("district")
        val township = comp.string("township")
        val streetNumber = comp["streetNumber"] as? JsonObject
        val road = streetNumber?.string("street").orEmpty()
        val houseNumber = streetNumber?.string("number").orEmpty()
        // 镇/街道 + 道路 + 门牌号：AddressParts 无乡镇与门牌层级，一并并入 road
        val roadWithNumber = when {
            road.isBlank() -> ""
            houseNumber.isBlank() || road.endsWith(houseNumber) -> road
            else -> road + houseNumber
        }
        val street = township + roadWithNumber
        // 地点/小区：AOI（村、小区、园区）优先，其次 POI（店铺、地标），同层取距离最近的一条，再退回邻里/楼宇
        val place = firstNonBlank(
            (regeocode["aois"] as? JsonArray)?.nearestName(),
            (regeocode["pois"] as? JsonArray)?.nearestName(),
            (comp["neighborhood"] as? JsonObject)?.string("name"),
            (comp["building"] as? JsonObject)?.string("name"),
        )
        val parts = AddressParts(
            country = comp.string("country"),
            province = province,
            // 直辖市 city 为 []，保持空串，避免「北京市北京市」重复
            city = city,
            district = district,
            street = street,
            place = place,
            postcode = "",
            lat = lat,
            lng = lng,
            rawLine = regeocode.string("formatted_address"),
        )
        // 只有国家一项视为无可用地址（境外或高德未收录），交给下一级反查
        val detailed = listOf(province, city, district, street, place).any { it.isNotBlank() }
        return if (detailed) AmapRegeoResult.Success(parts) else AmapRegeoResult.Failure("EMPTY_ADDRESS")
    }

    private fun JsonObject.string(key: String): String {
        val el = this[key] ?: return ""
        if (el !is JsonPrimitive) return ""
        // 高德对空值返回数组 []，上面类型判断已排除；字符串 "null" 也当空
        return el.content.trim().takeIf { it.isNotEmpty() && it != "null" }.orEmpty()
    }

    /** 同层多个 AOI/POI 时取离定位点最近的一条（高德按 distance 字段返回，缺失按原顺序取第一条） */
    private fun JsonArray.nearestName(): String {
        var bestName = ""
        var bestDistance = Double.MAX_VALUE
        for (el in this) {
            val obj = el as? JsonObject ?: continue
            val name = obj.string("name")
            if (name.isBlank()) continue
            val distance = obj.string("distance").toDoubleOrNull() ?: Double.MAX_VALUE
            if (bestName.isEmpty() || distance < bestDistance) {
                bestName = name
                bestDistance = distance
            }
        }
        return bestName
    }

    private fun firstNonBlank(vararg values: String?): String =
        values.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

    /**
     * WGS-84 → GCJ-02（火星坐标）。高德 Web 服务只接受 GCJ-02；境外不转换。
     * 算法为公开的标准偏移公式，纯数学计算，无额外依赖。
     */
    internal fun wgs84ToGcj02(lat: Double, lng: Double): Pair<Double, Double> {
        if (outOfChina(lat, lng)) return lat to lng
        var dLat = transformLat(lng - 105.0, lat - 35.0)
        var dLng = transformLng(lng - 105.0, lat - 35.0)
        val radLat = lat / 180.0 * PI
        var magic = sin(radLat)
        magic = 1 - EE * magic * magic
        val sqrtMagic = sqrt(magic)
        dLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * PI)
        dLng = (dLng * 180.0) / (A / sqrtMagic * cos(radLat) * PI)
        return (lat + dLat) to (lng + dLng)
    }

    /** GCJ-02 → WGS-84（高德 POI 坐标转回项目统一的 WGS-84）：两次迭代反向修正，误差在米级内 */
    internal fun gcj02ToWgs84(lat: Double, lng: Double): Pair<Double, Double> {
        if (outOfChina(lat, lng)) return lat to lng
        var wLat = lat
        var wLng = lng
        repeat(2) {
            val (gLat, gLng) = wgs84ToGcj02(wLat, wLng)
            wLat -= gLat - lat
            wLng -= gLng - lng
        }
        return wLat to wLng
    }

    internal fun outOfChina(lat: Double, lng: Double): Boolean =
        lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271

    private fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        ret += (160.0 * sin(y / 12.0 * PI) + 320.0 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return ret
    }

    private fun transformLng(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        ret += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return ret
    }

    private const val PI = 3.1415926535897932384626
    private const val A = 6378245.0
    private const val EE = 0.00669342162296594323
}
