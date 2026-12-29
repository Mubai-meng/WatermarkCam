package com.engcamera.data

/**
 * 纯文本中文地址 → 结构化 [AddressParts]（v0.9.12）。
 *
 * 只在结构化字段缺失时兜底：
 * - 系统 Geocoder 只返回一行原文（vivo 等机型，如「郭漯路华陂镇派出所·上蔡县公安局华陂派出所」）；
 * - 旧版地点面板/搜索保存的、只有街道与地点全名的地点快照。
 *
 * 正常高德逆地理（[com.engcamera.location.AmapWebGeocoder.buildParts]）不经过这里。
 */
internal object RawAddressParser {

    private const val CJK = "\\u4e00-\\u9fa5"
    private val PROVINCE = Regex("^([$CJK]{2,7}?(?:省|自治区|特别行政区))")
    private val CITY = Regex("^([$CJK]{2,6}?(?:市|自治州|地区|盟))")
    private val COUNTY = Regex("^([$CJK]{2,3}?(?:县|区|旗))")
    private val TOWN = Regex("^([$CJK]{1,4}?(?:镇|乡|街道))")
    /** 道路 + 可选门牌号，如「郭漯路」「五山路12号」 */
    private val ROAD = Regex("^([$CJK]{1,6}?(?:路|大道|大街|街|巷|弄|胡同))(\\d+号(?:附?\\d+号)?)?")
    /** 单位全名前缀：如「上蔡县公安局华陂派出所」→ 华陂派出所 */
    private val PUBLIC_ORG = Regex("^(?:公安局|公安分局|分局)")
    private val SEGMENT_SPLIT = Regex("[·•・,，、/\\\\|\\s]+")
    private val NON_DISTRICT_SUFFIX = listOf("小区", "社区", "园区", "景区", "片区")

    /** 区县 + 镇/乡/街道（去重拼接），如「上蔡县」+「华陂镇」→「上蔡县华陂镇」。 */
    internal fun region(district: String, township: String): String {
        val d = district.trim()
        val t = township.trim()
        return when {
            t.isEmpty() -> d
            d.isEmpty() -> t
            d.contains(t) -> d
            else -> d + t
        }
    }

    /** 从街道/地点文本里补出镇/乡/街道名（先去掉开头的路名或县区前缀再匹配）。 */
    internal fun inferTownship(text: String): String {
        val s = text.trim()
        if (s.isEmpty()) return ""
        var rest = stripRoad(s)
        if (rest == s) {
            COUNTY.find(rest)?.let { rest = rest.removePrefix(it.value) }
        }
        if (rest.isEmpty() || rest == s) return ""
        return TOWN.find(rest)?.value.orEmpty()
    }

    /**
     * 地点全名去掉行政区前缀与「公安局/分局」这类单位前缀：
     * 「上蔡县公安局华陂派出所」→「华陂派出所」；不是这类结构时原样返回。
     */
    internal fun shortPoi(name: String, district: String): String {
        val n = name.trim()
        if (n.isEmpty()) return ""
        var s = n
        val d = district.trim()
        if (d.isNotEmpty() && s.startsWith(d)) {
            val tail = s.removePrefix(d)
            if (PUBLIC_ORG.containsMatchIn(tail)) s = tail
        }
        val stripped = PUBLIC_ORG.replaceFirst(s, "").trim()
        return stripped.ifEmpty { n }
    }

    private fun stripRoad(seg: String): String {
        val m = ROAD.find(seg) ?: return seg
        return seg.removePrefix(m.value)
    }

    /**
     * 尽力解析中文地址原文；拉丁地址或无任何可识别结构时退回整行 rawLine，
     * 交给调用方继续用原文显示。
     */
    internal fun parse(raw: String): AddressParts {
        val text = raw.trim()
        if (text.isEmpty() || !text.isMostlyCjk()) return AddressParts(rawLine = text)
        val segments = text.split(SEGMENT_SPLIT).filter { it.isNotBlank() }

        // ① 标准顺序：省 → 市 → 区县 → 乡镇，从开头依次剥离
        var rest = text
        var province = ""
        var city = ""
        var district = ""
        var township = ""
        PROVINCE.find(rest)?.let { province = it.value; rest = rest.removePrefix(it.value) }
        CITY.find(rest)?.let { city = it.value; rest = rest.removePrefix(it.value) }
        COUNTY.find(rest)?.let { m ->
            val v = m.value
            if (NON_DISTRICT_SUFFIX.none { v.endsWith(it) }) {
                district = v
                rest = rest.removePrefix(v)
            }
        }
        TOWN.find(rest)?.let { township = it.value; rest = rest.removePrefix(it.value) }
        val unstructured = province.isEmpty() && city.isEmpty() && district.isEmpty() && township.isEmpty()

        // ② 区县：原文把路/镇写在前面、区县藏在 POI 全名里时，逐段找
        if (district.isEmpty()) {
            district = segments.firstNotNullOfOrNull { seg ->
                COUNTY.find(seg)?.value?.takeUnless { v -> NON_DISTRICT_SUFFIX.any { v.endsWith(it) } }
            }.orEmpty()
        }
        // ③ 镇/乡/街道：段首若有路名先去掉，再取段首的镇/乡/街道
        if (township.isEmpty()) {
            township = segments.firstNotNullOfOrNull { seg ->
                val s = stripRoad(seg)
                if (s == seg && COUNTY.find(seg) != null) return@firstNotNullOfOrNull null
                TOWN.find(s)?.value?.takeUnless { it == district }
            }.orEmpty()
        }

        var street: String
        var place: String
        if (!unstructured) {
            // 标准顺序：剩余文本 = 道路门牌 + 具体地点
            val road = ROAD.find(rest)?.value.orEmpty()
            street = road
            place = rest.removePrefix(road).trim()
        } else {
            // 非标准顺序：道路取首个以路名开头的段；具体地点取含区县那一段（没有就取末段）
            street = segments.firstNotNullOfOrNull { seg -> ROAD.find(seg)?.value }
                ?: segments.firstNotNullOfOrNull { seg ->
                    COUNTY.find(seg)?.let { ROAD.find(seg.removePrefix(it.value))?.value }
                }.orEmpty()
            val poiSeg = segments.firstOrNull { COUNTY.find(it) != null } ?: segments.last()
            place = shortPoi(poiSeg, district)
            if (place == district || place == township) place = ""
        }
        if (province.isEmpty() && city.isEmpty() && district.isEmpty() && township.isEmpty() &&
            street.isEmpty() && place.isEmpty()
        ) {
            return AddressParts(rawLine = text)
        }
        return AddressParts(
            province = province, city = city, district = district, township = township,
            street = street, place = place, rawLine = text,
        )
    }
}

/** 是否以中日韩字符为主（决定拼装分隔符与是否走中文地址解析）。 */
internal fun String.isMostlyCjk(): Boolean {
    if (isEmpty()) return true
    val cjk = count { c ->
        c.code in 0x4E00..0x9FFF || c.code in 0x3400..0x4DBF ||
            c.code in 0x3040..0x30FF || c.code in 0xAC00..0xD7AF
    }
    return cjk * 2 >= length
}
