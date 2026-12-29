package com.engcamera.location

import android.content.Context
import com.amap.api.services.core.AMapException
import com.amap.api.services.core.LatLonPoint
import com.amap.api.services.geocoder.GeocodeSearch
import com.amap.api.services.geocoder.RegeocodeAddress
import com.amap.api.services.geocoder.RegeocodeQuery
import com.engcamera.data.AddressParts
import com.engcamera.util.distanceMeters
import com.engcamera.util.validCoordinates
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** 高德逆地理结果：成功给出结构化地址；失败带可读错误码（供设置页提示） */
internal sealed interface AmapRegeoResult {
    data class Success(val parts: AddressParts) : AmapRegeoResult
    data class Failure(val code: String) : AmapRegeoResult
}

/**
 * 高德 Android 搜索 SDK 逆地理编码（v0.9.7，替换原 Web 服务 /v3/geocode/regeo）。
 *
 * 与地点检索共用同一个 Android 平台 Key，SDK 内部完成 GCJ-02 坐标请求；
 * 项目定位源给出的是 WGS-84，请求前先做 WGS-84 → GCJ-02 转换（境外坐标不转换）。
 */
internal object AmapWebGeocoder {
    private const val REGEO_RADIUS_M = 1_000f

    /**
     * 发起一次逆地理请求；任何异常都转为 Failure，不向调用方抛出。
     * 同步方法，必须在后台线程调用（上层在 Dispatchers.IO）。
     */
    fun reverse(
        context: Context,
        lat: Double,
        lng: Double,
        apiKey: String,
    ): AmapRegeoResult = runCatching {
        AmapSdk.prepare(context, apiKey)
        val (gLat, gLng) = wgs84ToGcj02(lat, lng)
        val search = GeocodeSearch(context.applicationContext)
        val query = RegeocodeQuery(LatLonPoint(gLat, gLng), REGEO_RADIUS_M, GeocodeSearch.AMAP).apply {
            // 今日水印相机同款：extensions=all 才带完整 POI / AOI / 道路列表
            setExtensions("all")
        }
        val address = search.getFromLocation(query)
            ?: return@runCatching AmapRegeoResult.Failure("EMPTY_ADDRESS")
        parseAddress(address, lat, lng)
    }.getOrElse { AmapRegeoResult.Failure(failureCode(it)) }

    /** 网络/SDK 异常 → 可读错误码（在设置页提示里展示） */
    private fun failureCode(t: Throwable): String = when {
        t is AMapException -> when (t.errorCode) {
            AMapException.CODE_AMAP_INVALID_USER_KEY -> "INVALID_USER_KEY"
            AMapException.CODE_AMAP_USERKEY_PLAT_NOMATCH -> "USERKEY_PLAT_NOMATCH"
            AMapException.CODE_AMAP_SIGNATURE_ERROR,
            AMapException.CODE_AMAP_INVALID_USER_SCODE -> "INVALID_USER_SCODE"
            AMapException.CODE_AMAP_DAILY_QUERY_OVER_LIMIT -> "DAILY_QUERY_OVER_LIMIT"
            AMapException.CODE_AMAP_ACCESS_TOO_FREQUENT -> "ACCESS_TOO_FREQUENT"
            AMapException.CODE_AMAP_INSUFFICIENT_PRIVILEGES -> "INSUFFICIENT_PRIVILEGES"
            AMapException.CODE_AMAP_SERVICE_NOT_AVAILBALE -> "SERVICE_NOT_AVAILABLE"
            AMapException.CODE_AMAP_ENGINE_CONNECT_TIMEOUT,
            AMapException.CODE_AMAP_ENGINE_RETURN_TIMEOUT,
            AMapException.CODE_AMAP_CLIENT_SOCKET_TIMEOUT_EXCEPTION -> "TIMEOUT"
            AMapException.CODE_AMAP_CLIENT_UNKNOWHOST_EXCEPTION -> "DNS_FAIL"
            AMapException.CODE_AMAP_CLIENT_NETWORK_EXCEPTION,
            AMapException.CODE_AMAP_CLIENT_URL_EXCEPTION -> "NETWORK"
            else -> "SDK_${t.errorCode}"
        }
        t is SocketTimeoutException -> "TIMEOUT"
        t is UnknownHostException -> "DNS_FAIL"
        t is SSLException -> "TLS_FAIL"
        t is ConnectException -> "CONNECT_FAIL"
        t is IOException && t.message?.contains("timeout", ignoreCase = true) == true -> "TIMEOUT"
        else -> "NETWORK"
    }

    /**
     * 逆地理周边地点列表（v0.9.9，今日水印相机 placeListGroup 同款）：GeocodeSearch 半径 1000m、
     * extensions=all，按 SDK 返回顺序取 pois（标题 + snippet 地址），再追加 roads。
     * 任何失败返回 null，由调用方回退 PoiSearch 周边或 Photon。
     */
    fun nearbyPlaces(
        context: Context,
        lat: Double,
        lng: Double,
        apiKey: String,
        radius: Float = REGEO_RADIUS_M,
    ): List<AddressParts>? = runCatching {
        if (!validCoordinates(lat, lng)) return@runCatching null
        AmapSdk.prepare(context, apiKey)
        val (gLat, gLng) = wgs84ToGcj02(lat, lng)
        val search = GeocodeSearch(context.applicationContext)
        val query = RegeocodeQuery(LatLonPoint(gLat, gLng), radius, GeocodeSearch.AMAP).apply {
            setExtensions("all")
        }
        val address = search.getFromLocation(query) ?: return@runCatching null
        // v0.9.12：逆地理内的 pois 条目常常不带省/市/区县（PoiItem 这些字段为空），
        // 选中后就成了没有行政区的快照；缺的字段一律用外层 RegeocodeAddress 补齐，
        // 乡镇单独带上，点格式才能拼出「上蔡县华陂镇 · 华陂派出所」
        val baseProvince = address.province.clean()
        val baseCity = address.city.clean()
        val baseDistrict = address.district.clean()
        val baseTownship = address.township.clean()
        val list = ArrayList<AddressParts>()
        address.pois.orEmpty().forEach { poi ->
            val point = poi.latLonPoint ?: return@forEach
            nearbyPoiParts(
                title = poi.title.orEmpty(),
                snippet = poi.snippet.orEmpty(),
                province = poi.provinceName.orEmpty().clean().ifEmpty { baseProvince },
                city = poi.cityName.orEmpty().clean().ifEmpty { baseCity },
                district = poi.adName.orEmpty().clean().ifEmpty { baseDistrict },
                gLat = point.latitude,
                gLng = point.longitude,
                township = baseTownship,
            )?.let(list::add)
        }
        address.roads.orEmpty().forEach { road ->
            val point = road.latLngPoint ?: return@forEach
            nearbyRoadParts(
                name = road.name.orEmpty(),
                province = baseProvince,
                city = baseCity,
                district = baseDistrict,
                gLat = point.latitude,
                gLng = point.longitude,
                township = baseTownship,
            )?.let(list::add)
        }
        list
    }.getOrNull()

    /** 逆地理 POI → AddressParts（纯字段映射，单测覆盖）：标题为地点名、snippet 为街道地址，坐标 GCJ-02 → WGS-84 */
    internal fun nearbyPoiParts(
        title: String,
        snippet: String,
        province: String,
        city: String,
        district: String,
        gLat: Double,
        gLng: Double,
        township: String = "",
    ): AddressParts? {
        val name = title.clean()
        if (name.isEmpty() || !validCoordinates(gLat, gLng)) return null
        val (lat, lng) = gcj02ToWgs84(gLat, gLng)
        return AmapSdkPlace.partsOf(
            name, snippet.clean(), province.clean(), city.clean(), district.clean(), lat, lng,
            township = township.clean(),
        )
    }

    /** 逆地理道路 → AddressParts（单测覆盖）：道路名作地点名，街道留空使副行退回区县（与今日 snippet=道路名一致） */
    internal fun nearbyRoadParts(
        name: String,
        province: String,
        city: String,
        district: String,
        gLat: Double,
        gLng: Double,
        township: String = "",
    ): AddressParts? {
        val road = name.clean()
        if (road.isEmpty() || !validCoordinates(gLat, gLng)) return null
        val (lat, lng) = gcj02ToWgs84(gLat, gLng)
        return AmapSdkPlace.partsOf(
            road, road, province.clean(), city.clean(), district.clean(), lat, lng,
            township = township.clean(),
        )
    }

    /** 把 SDK 的 RegeocodeAddress 映射为项目的 AddressParts（首个 POI 优先，其次首个 AOI） */
    internal fun parseAddress(address: RegeocodeAddress, lat: Double, lng: Double): AmapRegeoResult {
        val (gLat, gLng) = wgs84ToGcj02(lat, lng)
        val aois = address.aois.orEmpty().mapNotNull { aoi ->
            val name = aoi.aoiName.clean()
            if (name.isEmpty()) return@mapNotNull null
            val center = aoi.aoiCenterPoint
            val distance = if (center != null) {
                distanceMeters(gLat, gLng, center.latitude, center.longitude)
            } else {
                Double.MAX_VALUE
            }
            name to distance
        }
        val pois = address.pois.orEmpty().mapNotNull { poi ->
            val name = poi.title.clean()
            if (name.isEmpty()) return@mapNotNull null
            name to poi.distance.toDouble()
        }
        val street = address.streetNumber
        return buildParts(
            country = address.country.clean(),
            province = address.province.clean(),
            city = address.city.clean(),
            district = address.district.clean(),
            township = address.township.clean(),
            road = street?.street.clean().orEmpty(),
            houseNumber = street?.number.clean().orEmpty(),
            aois = aois,
            pois = pois,
            neighborhood = address.neighborhood.clean(),
            building = address.building.clean(),
            formatted = address.formatAddress.clean(),
            lat = lat,
            lng = lng,
        )
    }

    /**
     * 纯字段拼装（单测覆盖）：
     * 乡镇并入 district（今日 largeposition「区县+乡镇」，如「上蔡县华陂镇」）、道路与门牌号并入 street；
     * 地点名与今日水印相机 regeoSimply 一致 ——
     * 先取高德返回的首个 POI（如「华陂派出所」），没有 POI 才取首个 AOI，再退回邻里、楼宇；
     * 只有国家一项视为无可用地址。
     */
    internal fun buildParts(
        country: String,
        province: String,
        city: String,
        district: String,
        township: String,
        road: String,
        houseNumber: String,
        aois: List<Pair<String, Double>>,
        pois: List<Pair<String, Double>>,
        neighborhood: String,
        building: String,
        formatted: String,
        lat: Double,
        lng: Double,
    ): AmapRegeoResult {
        val cleanProvince = province.clean()
        val cleanCity = city.clean()
        val cleanDistrict = district.clean()
        val cleanTownship = township.clean()
        val cleanRoad = road.clean()
        val cleanHouseNumber = houseNumber.clean()
        // 镇/街道 + 道路 + 门牌号：AddressParts 无乡镇与门牌层级，一并并入 street
        val roadWithNumber = when {
            cleanRoad.isBlank() -> ""
            cleanHouseNumber.isBlank() || cleanRoad.endsWith(cleanHouseNumber) -> cleanRoad
            else -> cleanRoad + cleanHouseNumber
        }
        // v0.9.12：区县与乡镇分开保存（district=上蔡县、township=华陂镇），
        // 列表副行仍取区县，点格式与普通拼装用 regionLine() 合成「上蔡县华陂镇」
        val districtWithTownship = cleanDistrict + cleanTownship
        // 地点名：首个 POI 优先（今日水印相机 regeoSimply 即取 result.pois[0].title），
        // 没有 POI 再取首个 AOI，最后退回邻里/楼宇；列表顺序直接沿用 SDK 返回，不再按距离重挑
        val place = firstNonBlank(
            pois.firstOrNull { it.first.isNotBlank() }?.first,
            aois.firstOrNull { it.first.isNotBlank() }?.first,
            neighborhood.clean(),
            building.clean(),
        )
        val parts = AddressParts(
            country = country.clean(),
            province = cleanProvince,
            city = cleanCity,
            district = cleanDistrict,
            township = cleanTownship,
            street = roadWithNumber,
            place = place,
            postcode = "",
            lat = lat,
            lng = lng,
            rawLine = formatted.clean(),
        )
        // 只有国家一项视为无可用地址（境外或高德未收录），交给下一级反查
        val detailed = listOf(cleanProvince, cleanCity, districtWithTownship, roadWithNumber, place).any { it.isNotBlank() }
        return if (detailed) AmapRegeoResult.Success(parts) else AmapRegeoResult.Failure("EMPTY_ADDRESS")
    }

    private fun firstNonBlank(vararg values: String?): String =
        values.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

    private fun String?.clean(): String =
        this?.trim()?.takeUnless { it == "null" || it == "[]" }.orEmpty()

    /**
     * WGS-84 → GCJ-02（火星坐标）。高德 SDK 只接受 GCJ-02；境外不转换。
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
