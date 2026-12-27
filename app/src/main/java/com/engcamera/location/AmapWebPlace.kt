package com.engcamera.location

import com.engcamera.data.AddressParts
import com.engcamera.util.CATEGORY_RADIUS_M
import com.engcamera.util.PlaceCategory
import com.engcamera.util.validCoordinates
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 高德 Web 服务 API 地点检索（v0.8.2）：为「选择地点」面板的附近推荐与搜索补全国内 POI。
 *
 * 与 [AmapWebGeocoder] 一样只走系统 HttpURLConnection + kotlinx.serialization，不引入 SDK；
 * 任何失败返回 null，由 [com.engcamera.util.PlaceSearch] 回退原有系统 Geocoder / Photon 链路。
 */
internal object AmapWebPlace {
    const val ENDPOINT_AROUND = "https://restapi.amap.com/v3/place/around"
    const val ENDPOINT_TEXT = "https://restapi.amap.com/v3/place/text"
    const val NEARBY_RADIUS_M = 5_000
    const val DEFAULT_LIMIT = 25
    const val CONNECT_TIMEOUT_MS = 5_000
    const val READ_TIMEOUT_MS = 5_000
    private const val MAX_RADIUS_M = 50_000

    private val json = Json { ignoreUnknownKeys = true }

    /** 附近推荐：按距离排序的周边 POI（店铺、小区、道路、写字楼等） */
    fun around(
        lat: Double,
        lng: Double,
        key: String,
        keywords: String = "",
        types: String = "",
        radius: Int = NEARBY_RADIUS_M,
        limit: Int = DEFAULT_LIMIT,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
    ): List<AddressParts>? = runCatching {
        val url = buildAroundUrl(lat, lng, key, keywords, types, radius, limit)
        request(url, connectTimeoutMs, readTimeoutMs)?.let { parsePois(it) }
    }.getOrNull()

    /** 关键词/类别检索：附近优先，找不到时回退全国文本检索（调用方按距离过滤）。 */
    fun search(
        query: String,
        lat: Double,
        lng: Double,
        key: String,
        localOnly: Boolean,
        category: PlaceCategory? = null,
        limit: Int = DEFAULT_LIMIT,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
    ): List<AddressParts>? {
        val hasNear = validCoordinates(lat, lng)
        val types = category?.let { typeFor(it) }.orEmpty()
        val keywords = when {
            category == null -> query
            types.isNotEmpty() -> ""
            else -> category.label
        }
        if (hasNear && localOnly) {
            val radius = if (category != null) CATEGORY_RADIUS_M.toInt() else MAX_RADIUS_M
            val nearby = around(
                lat, lng, key, keywords, types, radius, limit, connectTimeoutMs, readTimeoutMs,
            )
            if (!nearby.isNullOrEmpty()) return nearby
        }
        return text(keywords, key, types, limit, connectTimeoutMs, readTimeoutMs)
    }

    /** 全国文本检索（keywords / types 至少一个非空） */
    fun text(
        keywords: String,
        key: String,
        types: String = "",
        limit: Int = DEFAULT_LIMIT,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
    ): List<AddressParts>? {
        if (keywords.isBlank() && types.isBlank()) return null
        return runCatching {
            val url = buildTextUrl(key, keywords, types, limit)
            request(url, connectTimeoutMs, readTimeoutMs)?.let { parsePois(it) }
        }.getOrNull()
    }

    /** 拼接周边检索地址：坐标先转 GCJ-02 且经度在前；radius 上限 50km，offset 上限 25 */
    internal fun buildAroundUrl(
        lat: Double,
        lng: Double,
        key: String,
        keywords: String,
        types: String,
        radius: Int,
        limit: Int,
    ): String {
        val (gLat, gLng) = AmapWebGeocoder.wgs84ToGcj02(lat, lng)
        val location = String.format(Locale.US, "%.6f,%.6f", gLng, gLat)
        return buildString {
            append(ENDPOINT_AROUND)
            append("?key=").append(enc(key))
            append("&location=").append(location)
            append("&radius=").append(radius.coerceIn(1, MAX_RADIUS_M))
            append("&sortrule=distance")
            append("&offset=").append(limit.coerceIn(1, 25))
            append("&page=1&extensions=base&output=JSON")
            if (keywords.isNotBlank()) append("&keywords=").append(enc(keywords))
            if (types.isNotBlank()) append("&types=").append(enc(types))
        }
    }

    /** 拼接全国文本检索地址 */
    internal fun buildTextUrl(key: String, keywords: String, types: String, limit: Int): String = buildString {
        append(ENDPOINT_TEXT)
        append("?key=").append(enc(key))
        if (keywords.isNotBlank()) append("&keywords=").append(enc(keywords))
        if (types.isNotBlank()) append("&types=").append(enc(types))
        append("&offset=").append(limit.coerceIn(1, 25))
        append("&page=1&extensions=base&output=JSON")
    }

    /** 发起请求；非 200 或网络异常返回 null，由上层回退 */
    private fun request(url: String, connectTimeoutMs: Int, readTimeoutMs: Int): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = connectTimeoutMs
        conn.readTimeout = readTimeoutMs
        conn.setRequestProperty("Accept", "application/json")
        try {
            if (conn.responseCode != 200) return null
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    /**
     * 解析高德 POI 检索响应。空字段可能是 `[]`，统一按空串处理；
     * POI 的 `location` 是 GCJ-02（经度,纬度），转回 WGS-84 与项目定位坐标一致。
     */
    internal fun parsePois(body: String): List<AddressParts>? {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        if (root.string("status") != "1") return null
        val pois = root["pois"] as? JsonArray ?: return emptyList()
        return pois.mapNotNull { element ->
            val poi = element as? JsonObject ?: return@mapNotNull null
            val name = poi.string("name").trim()
            if (name.isEmpty()) return@mapNotNull null
            val (lat, lng) = parseLocation(poi.string("location")) ?: return@mapNotNull null
            val province = poi.string("pname")
            val rawCity = poi.string("cityname")
            // 直辖市 pname 与 cityname 相同（北京市 / 北京市），留空避免「北京市北京市」
            val city = if (rawCity == province) "" else rawCity
            val address = poi.string("address")
            AddressParts(
                country = if (province.isNotBlank()) "中国" else "",
                province = province,
                city = city,
                district = poi.string("adname"),
                street = address.takeUnless { it == name }.orEmpty(),
                place = name,
                postcode = "",
                lat = lat,
                lng = lng,
            )
        }
    }

    /** 解析高德 `location`（经度,纬度，GCJ-02）并转为 WGS-84 */
    internal fun parseLocation(value: String): Pair<Double, Double>? {
        val parts = value.split(",")
        if (parts.size != 2) return null
        val gcjLng = parts[0].trim().toDoubleOrNull() ?: return null
        val gcjLat = parts[1].trim().toDoubleOrNull() ?: return null
        if (!validCoordinates(gcjLat, gcjLng)) return null
        return AmapWebGeocoder.gcj02ToWgs84(gcjLat, gcjLng)
    }

    /**
     * 类别 → 高德 POI 类型码。仅映射有把握的类别；返回空串的类别改用类别词做 keywords 检索，
     * 避免错误类型码直接查不到结果。
     */
    internal fun typeFor(category: PlaceCategory): String = when (category) {
        PlaceCategory.CONVENIENCE -> "060200"
        PlaceCategory.SUPERMARKET -> "060400"
        PlaceCategory.PHARMACY -> "090600"
        PlaceCategory.RESTAURANT -> "050000"
        PlaceCategory.PARKING -> ""
        PlaceCategory.FUEL -> "010300"
        PlaceCategory.BANK -> "160100"
        PlaceCategory.HOTEL -> "100000"
        PlaceCategory.COFFEE -> "050500"
        PlaceCategory.HOSPITAL -> "090100"
        PlaceCategory.SCHOOL -> "141200"
        PlaceCategory.MALL -> "060100"
        PlaceCategory.PARK -> ""
        PlaceCategory.BUS -> "150700"
        PlaceCategory.TOILETS -> ""
        PlaceCategory.ROAD -> "190000"
        PlaceCategory.COMMUNITY -> "120300"
        PlaceCategory.STORE -> "060000"
        PlaceCategory.OFFICE -> "120200"
    }

    private fun JsonObject.string(key: String): String {
        val el = this[key] ?: return ""
        if (el !is JsonPrimitive) return ""
        return el.content.trim().takeIf { it.isNotEmpty() && it != "null" }.orEmpty()
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
