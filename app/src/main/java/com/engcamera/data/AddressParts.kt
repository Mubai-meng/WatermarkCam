package com.engcamera.data

import kotlinx.serialization.Serializable

/**
 * 结构化地址（v0.6.21，Issue #3 用户需求 2026-11-12）。
 *
 * 此前位置文本是"拼完即弃"的一整串：系统 Geocoder 的 `getAddressLine(0)` 原样返回，
 * 于是巴西地址自带「邮政编码: 69100-000」、`Unnamed Road` 被译成「未命名的道路」，
 * 用户既关不掉邮编也控制不了任何层级。现在把各级拆开保存，由 [assembleAddress]
 * 按用户的顺序/开关重新拼装。
 *
 * 所有字段为空串时表示"没有结构化地址"（此时回退 [rawLine]）。
 */
@Serializable
data class AddressParts(
    /** 国家（如「巴西」「中国」） */
    val country: String = "",
    /** 省/州（Address.adminArea，巴西场景=Amazonas） */
    val province: String = "",
    /** 市（Address.locality） */
    val city: String = "",
    /** 区/县（高德逆地理只放区县，如「上蔡县」；列表副行与层级显隐仍以它为准） */
    val district: String = "",
    /** 镇/乡/街道（v0.9.12 单独保存，点格式「县+镇/乡 · 具体地点」与今日 largeposition 用它拼在区县后） */
    val township: String = "",
    /** 路（thoroughfare / 高德逆地理道路门牌，不再重复乡镇） */
    val street: String = "",
    /** 地点/小区（featureName 或 premises） */
    val place: String = "",
    /** 邮政编码 */
    val postcode: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    /** 结构化字段太稀疏时的整行兜底（系统 Geocoder 原文，可能含邮编等杂质） */
    val rawLine: String = "",
) {

    /** 除 rawLine / 经纬度外，是否有任何可显示的层级 */
    fun hasStructured(): Boolean = listOf(
        country, province, city, district, township, street, place, postcode,
    ).any { it.isNotBlank() }

    /** 区县 + 镇/乡/街道（去重），如「上蔡县 + 华陂镇」→「上蔡县华陂镇」 */
    internal fun regionLine(): String = RawAddressParser.region(district, township)

    /** 是否有有效坐标（0,0 视为无——几内亚湾海面不会有人拍工作照） */
    fun hasCoords(): Boolean = lat != 0.0 || lng != 0.0

    companion object {
        /** 层级 key（拼装顺序用逗号分隔串持久化，避免多一层嵌套结构） */
        const val KEY_COUNTRY = "country"
        const val KEY_PROVINCE = "province"
        const val KEY_CITY = "city"
        const val KEY_DISTRICT = "district"
        const val KEY_STREET = "street"
        const val KEY_PLACE = "place"
        const val KEY_COORDS = "coords"
        const val KEY_POSTCODE = "postcode"

        /** 全部层级（编辑器按此渲染列表，顺序以 style.addressOrder 为准） */
        val ALL_KEYS = listOf(
            KEY_COUNTRY, KEY_PROVINCE, KEY_CITY, KEY_DISTRICT,
            KEY_STREET, KEY_PLACE, KEY_COORDS, KEY_POSTCODE,
        )

        /**
         * 默认顺序（v0.6.34 用户拍板 2026-11-16）：**国家排最前**，保留旧坐标键用于兼容，显示时坐标始终独立成行。
         * 国家默认隐藏（见 [DEFAULT_HIDDEN]），所以默认输出仍与历史一致；
         * 但用户打开「国家」开关时它会出现在最前面。
         */
        const val DEFAULT_ORDER = "country,province,city,district,street,place,coords,postcode"

        /**
         * 默认隐藏 = 国家 + 邮编。
         * 这两项正是历史输出里从不出现的（结构化拼接刻意不读 countryName/postalCode），
         * 所以默认状态下地址文本与升级前**完全一致**，不会有用户觉得被改了。
         */
        const val DEFAULT_HIDDEN = "country,postcode"

        /** v0.6.33 及更早的默认顺序（国家在倒数第二位）：迁移用，见 WatermarkRepository */
        const val LEGACY_DEFAULT_ORDER = "province,city,district,street,place,coords,country,postcode"
    }
}

/** 层级的本地化标签（编辑器列表与拼装时前缀用） */
fun addressKeyLabel(key: String): String = when (key) {
    AddressParts.KEY_COUNTRY -> com.engcamera.i18n.I18n.t("国家")
    AddressParts.KEY_PROVINCE -> com.engcamera.i18n.I18n.t("省·州")
    AddressParts.KEY_CITY -> com.engcamera.i18n.I18n.t("市")
    AddressParts.KEY_DISTRICT -> com.engcamera.i18n.I18n.t("区·街道")
    AddressParts.KEY_STREET -> com.engcamera.i18n.I18n.t("路")
    AddressParts.KEY_PLACE -> com.engcamera.i18n.I18n.t("地点·小区")
    AddressParts.KEY_COORDS -> com.engcamera.i18n.I18n.t("经纬度")
    AddressParts.KEY_POSTCODE -> com.engcamera.i18n.I18n.t("邮编")
    else -> key
}

/** 逗号分隔串 → key 列表（过滤未知项，保持持久化数据向前兼容） */
fun parseAddressKeys(csv: String): List<String> =
    csv.split(',').map { it.trim() }.filter { it in AddressParts.ALL_KEYS }.distinct()

/** 只有实际的地址层级参与排序。旧数据的 coords 键仍可识别，但不参与分隔和折行。 */
internal fun addressLevels(parts: AddressParts, order: String, hidden: String, dotSep: Boolean): String {
    // v0.9.11（用户拍板）：开启「 · 」分隔后格式固定为「县+镇/乡 · 具体地点」，
    // 不再按层级逐个插点，也不再受层级显隐/排序影响（层级胶囊只用于未开启点分隔时的拼装）。
    if (dotSep) dottedTodayAddress(parts)?.let { return it }
    val hiddenKeys = parseAddressKeys(hidden).toSet()
    // order 里缺失的层级补在末尾，避免新增层级在老数据里永远不显示
    val ordered = (parseAddressKeys(order) + AddressParts.ALL_KEYS)
        .distinct()

    val pairs = mutableListOf<Pair<String, String>>()
    for (key in ordered) {
        if (key in hiddenKeys) continue
        val text = when (key) {
            AddressParts.KEY_COUNTRY -> parts.country
            AddressParts.KEY_PROVINCE -> parts.province
            AddressParts.KEY_CITY -> parts.city
            AddressParts.KEY_DISTRICT -> parts.regionLine()
            AddressParts.KEY_STREET -> parts.street
            AddressParts.KEY_PLACE -> parts.place
            AddressParts.KEY_POSTCODE -> parts.postcode
            else -> ""
        }.trim()
        if (text.isNotEmpty() && text != "null") pairs += key to text
    }

    // 分隔符：全 CJK 沿用无分隔（历史中文地址「广东省广州市天河区…」的观感）；
    // 只要混入非 CJK 就用 ", "，否则「AmazonasItacoatiara」会粘成一坨。
    val allCjk = pairs.all { it.second.isMostlyCjk() }
    return pairs.joinToString(if (allCjk) "" else ", ") { it.second }
}

/**
 * 今日原版「 · 」格式（v0.9.11 起）：点前固定 = 县+镇/乡（行政区），点后 = 具体地点。
 *
 * v0.9.12 补强：
 * - 区县与乡镇来自结构化字段（district + township）；
 * - 只有区县没有乡镇时，从街道/地点文本里补镇/乡（如 poi.snippet「郭漯路华陂镇派出所」）；
 * - 省市区全空的旧快照（只有 street/place）或只有 rawLine 的系统原文，交给
 *   [RawAddressParser] 解析出行政区与短地点名（「上蔡县公安局华陂派出所」→「华陂派出所」）。
 */
private fun dottedTodayAddress(parts: AddressParts): String? {
    val street = parts.street.trim()
    var place = parts.place.trim()
    var region = parts.regionLine().ifEmpty { parts.city.trim() }.ifEmpty { parts.province.trim() }
    val hasTown = region.endsWith("镇") || region.endsWith("乡") || region.endsWith("街道")
    if (region.isNotEmpty() && !hasTown) {
        val town = RawAddressParser.inferTownship(street.ifEmpty { place })
        if (town.isNotEmpty() && !region.contains(town)) region += town
    }
    if (region.isNotEmpty()) {
        place = RawAddressParser.shortPoi(place, parts.district.trim())
    }
    // 兼容旧快照：只有街道 snippet 与地点全名、没有任何行政区字段
    if (region.isEmpty() && (street.isNotEmpty() || place.isNotEmpty())) {
        val inferred = RawAddressParser.parse(listOf(street, place).filter { it.isNotEmpty() }.joinToString("·"))
        region = inferred.regionLine().ifEmpty { inferred.city }.ifEmpty { inferred.province }
        if (region.isNotEmpty() && inferred.place.isNotBlank()) place = inferred.place
    }
    val head: String
    val tail: String
    if (region.isNotEmpty()) {
        head = region
        // 点后：具体地点（POI/小区），没有具体地点才退回道路门牌
        tail = place.ifEmpty { street }
    } else if (street.isNotEmpty()) {
        head = street
        tail = place
    } else if (place.isNotEmpty()) {
        head = place
        tail = ""
    } else {
        return null
    }
    // 只对中文地址启用固定点格式，拉丁地址继续走逐级 ", " 拼装
    if (!head.isMostlyCjk() || (tail.isNotEmpty() && !tail.isMostlyCjk())) return null
    return when {
        tail.isEmpty() -> head
        tail == head -> head
        // 具体地点自带完整行政区前缀（如「上蔡县华陂镇华陂派出所」）时剥离前缀再接点，避免重复
        tail.startsWith(head) -> {
            val rest = tail.removePrefix(head).trimStart(' ', '·', ',', '，', '-', '—')
            if (rest.isEmpty()) head else "$head · $rest"
        }
        else -> "$head · $tail"
    }
}
