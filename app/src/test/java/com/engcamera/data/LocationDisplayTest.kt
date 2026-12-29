package com.engcamera.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LocationDisplayTest {
    private val loc = WatermarkField("loc", FieldType.LOCATION, "地点", "")
    private val point = AddressParts(city = "广州市", district = "天河区", street = "五山路",
        place = "综合楼", lat = 23.125, lng = 113.25, postcode = "510000")
    private val gps = DynamicValues(location = "原定位 (1.0,2.0)", addressParts = point,
        navigationFix = point.lat to point.lng)
    private val style = WatermarkStyle(showLatLng = true)

    @Test fun todayClock3CentersTimeAndShowsStreetWithoutCoordinates() {
        val template = requireNotNull(TemplatePresets.find("today_clock3"))
        assertEquals("今日-打卡3", template.name)
        assertEquals(0.5f, template.anchorX)
        assertEquals(1f, template.anchorY)
        assertEquals(listOf(FieldType.DATETIME, FieldType.LOCATION), template.fields.map { it.type })
        assertFalse(com.engcamera.util.TimeFormat.supported(template.style.layout))
        val fix = DynamicValues(addressParts = AddressParts(city = "东莞市", street = "东莞大道",
            lat = 23.0, lng = 113.7))
        assertEquals("东莞市 · 东莞大道", loc.locationText(fix, template.style))
    }

    @Test fun legacySortAndVisiblePostcodeCannotInsertCoordinatesInAddress() {
        val weak = style.copy(addressOrder = "coords,place,district,city,postcode", addressHidden = "")
        val lines = loc.locationLines(gps, weak)
        assertEquals("综合楼, 天河区, 广州市, 510000, 五山路", lines.address)
        assertEquals("23.125000, 113.250000", lines.coordinates)
        assertEquals(lines.address + "\n" + lines.coordinates, loc.locationText(gps, weak))
        assertEquals(lines.address, loc.locationText(gps, weak.copy(showLatLng = false)))
        assertEquals("天河区 · 综合楼\n23.125000, 113.250000",
            loc.locationText(gps, style.copy(addressDotSep = true)))
    }

    @Test fun dotSeparatorIsFixedToCountyTownThenSpecificPlaceRegardlessOfLevels() {
        // 开启点分隔后固定「县+镇/乡 · 具体地点」：层级全显、全隐、乱序都不改变这两段
        val parts = AddressParts(
            country = "中国", province = "河南省", city = "驻马店市", district = "上蔡县华陂镇",
            street = "郭漯路", place = "华陂派出所", lat = 33.35, lng = 114.20,
        )
        val shape = loc.copy(pickedAddress = parts)
        val empty = DynamicValues()
        val dotted = style.copy(addressDotSep = true, showLatLng = false)
        assertEquals("上蔡县华陂镇 · 华陂派出所",
            shape.locationText(empty, dotted.copy(addressHidden = "")))
        assertEquals("上蔡县华陂镇 · 华陂派出所",
            shape.locationText(empty, dotted.copy(addressHidden = AddressParts.DEFAULT_ORDER)))
        assertEquals("上蔡县华陂镇 · 华陂派出所",
            shape.locationText(empty, dotted.copy(addressOrder = "place,street,district")))
        // 没有具体地点退回道路门牌；没有区县退回市
        assertEquals("上蔡县华陂镇 · 郭漯路",
            shape.copy(pickedAddress = parts.copy(place = "")).locationText(empty, dotted))
        assertEquals("东莞市 · 东莞大道",
            shape.copy(pickedAddress = AddressParts(city = "东莞市", street = "东莞大道", lat = 23.0, lng = 113.7))
                .locationText(empty, dotted))
        // 地点与行政区同名只显示一段；自带行政区前缀时剥离前缀再接点
        assertEquals("上蔡县华陂镇",
            shape.copy(pickedAddress = parts.copy(place = "上蔡县华陂镇")).locationText(empty, dotted))
        assertEquals("上蔡县华陂镇 · 华陂派出所",
            shape.copy(pickedAddress = parts.copy(place = "上蔡县华陂镇华陂派出所")).locationText(empty, dotted))
    }

    @Test fun dotSeparatorUsesDistrictTownshipAndStripsOrgPrefix() {
        val parts = AddressParts(
            province = "河南省", city = "驻马店市", district = "上蔡县", township = "华陂镇",
            street = "郭漯路", place = "华陂派出所", lat = 33.35, lng = 114.2,
        )
        val dotted = style.copy(addressDotSep = true, showLatLng = false)
        assertEquals("上蔡县华陂镇 · 华陂派出所", loc.copy(pickedAddress = parts).locationText(DynamicValues(), dotted))
        // 只有区县、街道 snippet 里带镇名：从 snippet 补出镇
        val noTown = parts.copy(township = "", street = "郭漯路华陂镇派出所")
        assertEquals("上蔡县华陂镇 · 华陂派出所", loc.copy(pickedAddress = noTown).locationText(DynamicValues(), dotted))
        // 地点全名带行政区+公安局前缀：点后只留短地点名
        val longName = parts.copy(place = "上蔡县公安局华陂派出所")
        assertEquals("上蔡县华陂镇 · 华陂派出所", loc.copy(pickedAddress = longName).locationText(DynamicValues(), dotted))
    }

    @Test fun rawLineOnlySourceIsParsedSoDotFormatAndLevelsApply() {
        // 系统 Geocoder 只回一行原文（vivo 等）：套用「今日原版地点格式」应得 上蔡县华陂镇 · 华陂派出所
        val raw = AddressParts(rawLine = "郭漯路华陂镇派出所·上蔡县公安局华陂派出所", lat = 33.35, lng = 114.2)
        val gpsRaw = DynamicValues(addressParts = raw)
        val dotted = style.copy(addressDotSep = true, addressHidden = "country,province,city,street,postcode", showLatLng = false)
        assertEquals("上蔡县华陂镇 · 华陂派出所", loc.locationText(gpsRaw, dotted))
        // 未开点格式时也按层级拼装，而不是把整行原文照搬
        assertEquals("上蔡县华陂镇郭漯路华陂派出所", loc.locationText(gpsRaw, style.copy(showLatLng = false)))
    }

    @Test fun legacySparsePickedSnapshotRecoversRegionAndPoi() {
        // 旧版推荐列表保存的快照：没有省市区，只有 snippet 与 POI 全名
        val legacy = AddressParts(street = "郭漯路华陂镇派出所", place = "上蔡县公安局华陂派出所", lat = 33.35, lng = 114.2)
        val f = loc.copy(pickedAddress = legacy)
        val dotted = style.copy(addressDotSep = true, showLatLng = false)
        assertEquals("上蔡县华陂镇 · 华陂派出所", f.locationText(DynamicValues(), dotted))
    }

    @Test fun todayOriginalLocationFormatMatchesDotSeparatorPreset() {
        // 今日原版：上蔡县华陂镇 · 华陂派出所（district 含乡镇，地点前用「 · 」隔开）
        val todayParts = AddressParts(
            province = "河南省", city = "驻马店市", district = "上蔡县华陂镇",
            place = "华陂派出所", lat = 33.35, lng = 114.20,
        )
        val preset = WatermarkStyle(
            addressOrder = AddressParts.DEFAULT_ORDER,
            addressHidden = "country,province,city,street,postcode",
            addressDotSep = true,
        )
        assertEquals("上蔡县华陂镇 · 华陂派出所", loc.copy(pickedAddress = todayParts).locationText(DynamicValues(), preset))
        assertEquals("上蔡县华陂镇 · 华陂派出所", loc.locationText(gps.copy(addressParts = todayParts), preset))
    }

    @Test fun manualTailIsSeparatedWithoutTreatingStreetNumbersAsGps() {
        for (text in listOf("东门 (23.125, 113.25)", "东门（23.125，113.25）", "东门 23.125,113.25", "东门\n23.125, 113.25")) {
            val f = loc.copy(value = text)
            assertEquals("东门\n23.125000, 113.250000", f.locationText(gps, style))
            assertEquals("东门", f.locationText(gps, style.copy(showLatLng = false)))
        }
        for (address in listOf("门牌 (101)", "2号楼 (3.1)", "路口 1,2", "工地 (91,120)", "广州(2,3)东门", "A(101, 110)")) {
            assertEquals(address, loc.copy(value = address).locationText(gps, style))
        }
    }

    @Test fun legacyLiveTextAndRawAddressNeverDoubleCoordinates() {
        val legacy = DynamicValues(location = "市中心 (23.125,113.25)")
        val expected = "市中心\n23.125000, 113.250000"
        assertEquals(expected, loc.locationText(legacy, style))
        val raw = AddressParts(rawLine = "市中心 (23.125,113.25)", lat = 23.125, lng = 113.25)
        assertEquals(expected, loc.locationText(legacy.copy(addressParts = raw), style))
        assertEquals("市中心", loc.locationText(legacy.copy(addressParts = raw), WatermarkStyle()))
        assertEquals("23.125000, 113.250000", loc.locationText(DynamicValues(location = "23.125, 113.25"), style))
    }

    @Test fun searchAndManualAddressNeverBorrowCurrentGps() {
        val other = point.copy(city = "深圳市", district = "", street = "", place = "", lat = 22.5, lng = 114.1)
        val f = loc.copy(pickedAddress = other, value = "旧快照 (4.567,8.905)")
        assertEquals("深圳市\n22.500000, 114.100000", f.locationText(gps, style))
        assertEquals("深圳市", f.copy(pickedAddress = other.copy(lat=0.0, lng=0.0)).locationText(gps, style))
        assertEquals("固定地址", loc.copy(value = "固定地址").locationText(gps, style))
        assertEquals("22.500000, 114.100000", f.locationText(gps, style.copy(addressHidden = AddressParts.DEFAULT_ORDER)))
        assertEquals("", f.locationText(gps, style.copy(addressHidden = AddressParts.DEFAULT_ORDER, showLatLng=false)))
    }

    @Test fun decimalDirectionsMinutesSecondsAndAxisOrder() {
        val a = CoordinateStyle()
        assertEquals("-23.125000, -113.250000", a.format(-23.125,-113.25))
        assertEquals("113.2500°W, 23.1250°S", CoordinateStyle(CoordinateFormat.DIRECTION,true,0).format(-23.125,-113.25))
        assertEquals("23°07.500′N, 113°15.000′E", CoordinateStyle(CoordinateFormat.DM,false,1).format(23.125,113.25))
        assertEquals("113°15′00.00″E, 23°07′30.00″N", CoordinateStyle(CoordinateFormat.DMS,true).format(23.125,113.25))
        assertEquals("23°07′30″S, 113°15′00″W", CoordinateStyle(CoordinateFormat.DMS,false,0).format(-23.125,-113.25))
        assertEquals("0.0000, 100.0000", a.copy(precision=-10).format(-0.0000002,100.0))
    }

    @Test fun carryCrossesDegreesAndBadNumbersDoNotLeak() {
        val f = CoordinateStyle(CoordinateFormat.DMS)
        assertEquals("90°00′00.00″N, 180°00′00.00″W", f.format(89.99999999,-179.99999999))
        assertEquals("12°00.00′N, 24°00.00′E", f.copy(format = CoordinateFormat.DM,precision=0).format(11.9999999,23.9999999))
        assertNull(f.format(91.0,5.0))
        assertNull(f.format(1.0,Double.NaN))
        assertNull(f.format(0.0,0.0))
    }

    @Test fun automaticLocationUsesCaptureFixBeforeCachedOrLegacyAddressCoordinates() {
        val state = WatermarkState(fields = listOf(loc, defaultNavigationField().copy(enabled = true)), style = style)
        val fix = 23.129112 to 113.264385
        for (parts in listOf(point, AddressParts(), AddressParts(city = "广州"))) {
            val moved = gps.copy(addressParts = parts, navigationFix = fix)
            assertEquals("23.129112, 113.264385", loc.locationLines(moved, style).coordinates)
            assertEquals(WatermarkCoordinates(fix.first, fix.second), loc.sourceCoordinates(moved, style))
            assertEquals("https://engcamera.vgcad.com/nav/?lat=23.129112&lng=113.264385&map=gcj02",
                state.navigationStamp(moved)?.url)
        }
        // 失去可用定位时，地址缓存只能提供文字，不能冒充导航点。
        assertNull(state.navigationStamp(gps.copy(navigationFix = null)))
    }

    @Test fun formattingKeepsAxesAndMatchesDecimalPrecisionWithoutRoundingMinutesAsDegrees() {
        val state = WatermarkState(fields = listOf(loc, defaultNavigationField().copy(enabled = true)), style = style)
        val sample = gps.copy(navigationFix = 23.129112 to 113.264385)
        for (format in CoordinateFormat.entries) for (order in listOf(true, false)) for (n in 0..2) {
            val updated = style.copy(coordinateStyle = CoordinateStyle(format, order, n))
            val digits = if (format == CoordinateFormat.DECIMAL || format == CoordinateFormat.DIRECTION) n else 2
            val lat = listOf("23.1291", "23.12911", "23.129112")[digits]
            val lng = listOf("113.2644", "113.26439", "113.264385")[digits]
            assertEquals("https://engcamera.vgcad.com/nav/?lat=$lat&lng=$lng&map=gcj02",
                state.copy(style = updated).navigationStamp(sample)?.url)
            if (format == CoordinateFormat.DECIMAL) {
                assertEquals(if (order) "$lng, $lat" else "$lat, $lng", loc.locationLines(sample, updated).coordinates)
            }
        }
    }

    @Test fun qrAndTextRoundNegativeZeroAndCarryIdentically() {
        val state = WatermarkState(fields = listOf(loc, defaultNavigationField().copy(enabled = true)), style = style)
        val values = gps.copy(navigationFix = -0.0000002 to -113.99999999)
        assertEquals("0.000000, -114.000000", loc.locationLines(values, style).coordinates)
        assertEquals("https://engcamera.vgcad.com/nav/?lat=0.000000&lng=-114.000000", state.navigationStamp(values)?.url)
        assertNull(NavigationLinks.url(0.000001, -0.000001, 4))
    }

    @Test fun snapshotsAndOldStyles() {
        val json=Json { encodeDefaults=true }
        val old=json.decodeFromString<WatermarkStyle>("""{"layout":"TODAY_CLOCK2","showLatLng":true}""")
        assertEquals(CoordinateFormat.DIRECTION,old.coordinates.format)
        assertEquals(0xFF202831L,old.photoFooterColor)
        val new=old.copy(coordinateStyle=CoordinateStyle(CoordinateFormat.DMS,true,1),photoFooterColor=0xFF122232)
        assertEquals(new,json.decodeFromString<WatermarkStyle>(json.encodeToString(new)))
    }

    @Test fun allBuiltinsGetOnlyOneCoordinateRow() {
        for (tpl in TemplatePresets.all) {
            val state=WatermarkState(fields=listOf(loc),templateId=tpl.id,
                style=tpl.style.copy(showLatLng=true,coordinateStyle=CoordinateStyle(CoordinateFormat.DMS,true,0)))
            val coords="113°15′00″E, 23°07′30″N"
            val value=loc.locationText(gps, state.style)
            assertEquals(tpl.id,2,value.lines().size)
            assertEquals(tpl.id,coords,value.lines().last())
        }
    }

}
