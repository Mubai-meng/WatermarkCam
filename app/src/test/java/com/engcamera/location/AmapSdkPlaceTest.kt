package com.engcamera.location

import com.amap.api.services.core.LatLonPoint
import com.amap.api.services.core.PoiItem
import com.engcamera.util.PlaceCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmapSdkPlaceTest {
    @Test
    fun partsOfMapsSnippetToStreetAndClearsDuplicateCity() {
        val parts = AmapSdkPlace.partsOf(
            title = "华陂派出所户籍室",
            snippet = "中国联通东侧",
            province = "河南省",
            city = "驻马店市",
            district = "上蔡县",
            lat = 33.35,
            lng = 114.20,
        )
        assertEquals("中国", parts.country)
        assertEquals("河南省", parts.province)
        assertEquals("驻马店市", parts.city)
        assertEquals("上蔡县", parts.district)
        assertEquals("中国联通东侧", parts.street)
        assertEquals("华陂派出所户籍室", parts.place)
        val municipality = AmapSdkPlace.partsOf("某某广场", "", "北京市", "北京市", "朝阳区", 39.9, 116.4)
        assertEquals("", municipality.city)
        assertEquals("", municipality.street)
        assertEquals("朝阳区", municipality.district)
    }

    @Test
    fun snippetEqualToTitleOrEmptyIsNotRepeatedAsStreet() {
        val same = AmapSdkPlace.partsOf("华陂镇", "华陂镇", "河南省", "驻马店市", "上蔡县", 33.35, 114.20)
        assertEquals("", same.street)
        val blank = AmapSdkPlace.partsOf("华陂镇", "[]", "河南省", "驻马店市", "上蔡县", 33.35, 114.20)
        assertEquals("", blank.street)
        val noProvince = AmapSdkPlace.partsOf("某店", "某路1号", "", "", "", 33.35, 114.20)
        assertEquals("", noProvince.country)
        assertEquals("某路1号", noProvince.street)
    }

    @Test
    fun toPartsConvertsGcj02BackToWgs84() {
        val wLat = 23.1291
        val wLng = 113.2644
        val (gLat, gLng) = AmapWebGeocoder.wgs84ToGcj02(wLat, wLng)
        val item = PoiItem("B0FF000001", LatLonPoint(gLat, gLng), "某某便利店", "太和镇某某路12号").apply {
            provinceName = "广东省"
            cityName = "广州市"
            adName = "白云区"
        }
        val parts = requireNotNull(AmapSdkPlace.toParts(item))
        assertEquals("某某便利店", parts.place)
        assertEquals("太和镇某某路12号", parts.street)
        assertEquals("广东省", parts.province)
        assertEquals("广州市", parts.city)
        assertEquals("白云区", parts.district)
        assertEquals(wLat, parts.lat, 0.00001)
        assertEquals(wLng, parts.lng, 0.00001)
        assertNull(AmapSdkPlace.toParts(PoiItem("id", LatLonPoint(23.0, 113.0), "  ", "x")))
        assertNull(AmapSdkPlace.toParts(PoiItem("id", LatLonPoint(0.0, 0.0), "某店", "x")))
    }

    @Test
    fun mapsKnownCategoriesToAmapTypesAndLeavesUncertainOnesToKeywords() {
        assertEquals("060200", AmapSdkPlace.typeFor(PlaceCategory.CONVENIENCE))
        assertEquals("120300", AmapSdkPlace.typeFor(PlaceCategory.COMMUNITY))
        assertEquals("060000", AmapSdkPlace.typeFor(PlaceCategory.STORE))
        assertEquals("120200", AmapSdkPlace.typeFor(PlaceCategory.OFFICE))
        assertEquals("190000", AmapSdkPlace.typeFor(PlaceCategory.ROAD))
        assertEquals("", AmapSdkPlace.typeFor(PlaceCategory.PARKING))
    }
}
