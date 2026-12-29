package com.engcamera.location

import android.content.Context
import com.amap.api.services.core.LatLonPoint
import com.amap.api.services.core.PoiItem
import com.amap.api.services.poisearch.PoiSearch
import com.engcamera.data.AddressParts
import com.engcamera.util.CATEGORY_RADIUS_M
import com.engcamera.util.PlaceCategory
import com.engcamera.util.validCoordinates

/**
 * 高德 Android 搜索 SDK 地点检索（v0.9.7，替换原 Web 服务 /v3/place 接口）。
 *
 * 对齐今日水印相机 GaodeSdkDataSource 的调用参数：`PoiSearch.Query` 扩展字段取 all，
 * 周边检索用综合权重排序（`SearchBound` 的排序标志必须显式传 false —— SDK 在设置
 * bound 后请求里的 sortrule 取的是 bound 的标志而不是 Query 的，默认构造是按距离），
 * 返回 PoiItem 自带 snippet 地址与 distance。任何失败返回 null，由
 * [com.engcamera.util.PlaceSearch] 回退 Photon 链路。
 */
internal object AmapSdkPlace {
    const val NEARBY_RADIUS_M = 1_000
    const val DEFAULT_LIMIT = 25
    private const val MAX_RADIUS_M = 50_000
    private const val MAX_LIMIT = 25

    /**
     * 以真实定位点的 GCJ-02 坐标做周边检索。
     * [sortByDistance] 默认 false（综合权重，今日「推荐」周边同款）；分类页签按距离排序。
     */
    fun around(
        context: Context,
        lat: Double,
        lng: Double,
        apiKey: String,
        keywords: String = "",
        types: String = "",
        radius: Int = NEARBY_RADIUS_M,
        limit: Int = DEFAULT_LIMIT,
        sortByDistance: Boolean = false,
    ): List<AddressParts>? = runCatching {
        if (!validCoordinates(lat, lng)) return@runCatching null
        AmapSdk.prepare(context, apiKey)
        val (gLat, gLng) = AmapWebGeocoder.wgs84ToGcj02(lat, lng)
        val point = LatLonPoint(gLat, gLng)
        val query = PoiSearch.Query(keywords, types, "").apply {
            pageSize = limit.coerceIn(1, MAX_LIMIT)
            pageNum = 1
            setExtensions(PoiSearch.EXTENSIONS_ALL)
            setLocation(point)
            setDistanceSort(sortByDistance)
        }
        val search = PoiSearch(context.applicationContext, query)
        search.bound = PoiSearch.SearchBound(point, radius.coerceIn(1, MAX_RADIUS_M), sortByDistance)
        search.searchPOI()?.pois.orEmpty().mapNotNull(::toParts)
    }.getOrNull()

    /** 关键词/类别检索：附近优先，附近无结果回退全国文本检索（调用方再按本地范围过滤）。 */
    fun search(
        context: Context,
        query: String,
        lat: Double,
        lng: Double,
        apiKey: String,
        localOnly: Boolean,
        category: PlaceCategory? = null,
        limit: Int = DEFAULT_LIMIT,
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
            // 分类页签（门店/小区/道路…）与今日 V2 一致按距离排；关键词检索走综合权重
            val nearby = around(
                context, lat, lng, apiKey, keywords, types, radius, limit,
                sortByDistance = category != null,
            )
            if (!nearby.isNullOrEmpty()) return nearby
        }
        if (keywords.isBlank() && types.isBlank()) return null
        return text(context, keywords, types, apiKey, limit)
    }

    /** 全国文本检索（keywords / types 至少一个非空） */
    fun text(
        context: Context,
        keywords: String,
        types: String,
        apiKey: String,
        limit: Int = DEFAULT_LIMIT,
    ): List<AddressParts>? {
        if (keywords.isBlank() && types.isBlank()) return null
        return runCatching {
            AmapSdk.prepare(context, apiKey)
            val query = PoiSearch.Query(keywords, types, "").apply {
                pageSize = limit.coerceIn(1, MAX_LIMIT)
                pageNum = 1
                setExtensions(PoiSearch.EXTENSIONS_ALL)
                setDistanceSort(false)
            }
            val search = PoiSearch(context.applicationContext, query)
            search.searchPOI()?.pois.orEmpty().mapNotNull(::toParts)
        }.getOrNull()
    }

    /** PoiItem → AddressParts；坐标是 GCJ-02，转回项目统一的 WGS-84 */
    internal fun toParts(item: PoiItem): AddressParts? {
        val title = item.title.orEmpty().trim()
        if (title.isEmpty()) return null
        val point = item.latLonPoint ?: return null
        if (!validCoordinates(point.latitude, point.longitude)) return null
        val (lat, lng) = AmapWebGeocoder.gcj02ToWgs84(point.latitude, point.longitude)
        return partsOf(
            title = title,
            snippet = item.snippet.orEmpty().trim(),
            province = item.provinceName.orEmpty().trim(),
            city = item.cityName.orEmpty().trim(),
            district = item.adName.orEmpty().trim(),
            lat = lat,
            lng = lng,
        )
    }

    /**
     * 纯字段映射（单测覆盖）：snippet 是高德 POI 的地址描述（如「郭漯路华陂镇派出所」
     * 「中国联通东侧」），作为 street；直辖市 city 与省同名时留空避免重复。
     */
    internal fun partsOf(
        title: String,
        snippet: String,
        province: String,
        city: String,
        district: String,
        lat: Double,
        lng: Double,
        township: String = "",
    ): AddressParts {
        val p = province.clean()
        val rawCity = city.clean()
        val c = if (rawCity == p) "" else rawCity
        val address = snippet.clean()
        return AddressParts(
            country = if (p.isNotBlank()) "中国" else "",
            province = p,
            city = c,
            district = district.clean(),
            township = township.clean(),
            street = address.takeUnless { it == title }.orEmpty(),
            place = title,
            postcode = "",
            lat = lat,
            lng = lng,
        )
    }

    /** 类别 → 高德 POI 类型码（与 Web 版映射保持一致；空串改用类别词做 keywords 检索） */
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

    private fun String.clean(): String = trim().takeUnless { it == "null" || it == "[]" }.orEmpty()
}
