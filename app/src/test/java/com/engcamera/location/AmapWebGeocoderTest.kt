package com.engcamera.location

import com.engcamera.util.PlaceSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AmapWebGeocoderTest {
    private val lat = 23.1291
    private val lng = 113.2644

    @Test
    fun parsesTownshipRoadAndAoiAddress() {
        val result = AmapWebGeocoder.buildParts(
            country = "中国",
            province = "广东省",
            city = "广州市",
            district = "白云区",
            township = "太和镇",
            road = "某某路",
            houseNumber = "12号",
            aois = listOf("某某村" to 50.0, "某某广场" to 200.0),
            pois = listOf("某某便利店" to 10.0),
            neighborhood = "",
            building = "",
            formatted = "广东省广州市白云区太和镇某某路12号",
            lat = lat,
            lng = lng,
        )
        assertTrue(result is AmapRegeoResult.Success)
        val p = (result as AmapRegeoResult.Success).parts
        assertEquals("中国", p.country)
        assertEquals("广东省", p.province)
        assertEquals("广州市", p.city)
        assertEquals("白云区", p.district)
        assertEquals("太和镇", p.township)
        assertEquals("白云区太和镇", p.regionLine())
        assertEquals("某某路12号", p.street)
        // 今日口径：地点名取高德首个 POI（pois[0]），没有 POI 才退回首个 AOI
        assertEquals("某某便利店", p.place)
        assertEquals("广东省广州市白云区太和镇某某路12号", p.rawLine)
        assertEquals(lat, p.lat, 0.0)
        assertEquals(lng, p.lng, 0.0)
        assertTrue(p.hasStructured())
    }

    @Test
    fun municipalityKeepsCityEmptyAndFallsBackToPoi() {
        val result = AmapWebGeocoder.buildParts(
            country = "中国",
            province = "北京市",
            city = "",
            district = "朝阳区",
            township = "望京街道",
            road = "阜通东大街",
            houseNumber = "6号",
            aois = emptyList(),
            pois = listOf("望京SOHO" to 30.0),
            neighborhood = "",
            building = "",
            formatted = "北京市朝阳区阜通东大街6号",
            lat = 39.99,
            lng = 116.48,
        )
        val p = (result as AmapRegeoResult.Success).parts
        assertEquals("", p.city)
        assertEquals("朝阳区", p.district)
        assertEquals("望京街道", p.township)
        assertEquals("阜通东大街6号", p.street)
        assertEquals("望京SOHO", p.place)
    }

    @Test
    fun prefersFirstPoiThenFirstAoiInSdkOrder() {
        // 今日水印相机 regeoSimply：先取高德返回的首个 POI（不按距离重挑），没有 POI 才取首个 AOI
        val result = AmapWebGeocoder.buildParts(
            country = "中国",
            province = "河南省",
            city = "驻马店市",
            district = "上蔡县",
            township = "华陂镇",
            road = "郭漯路",
            houseNumber = "",
            aois = listOf("华陂镇" to 5.0),
            pois = listOf("华陂派出所" to 60.0, "华陂派出所户籍室" to 10.0),
            neighborhood = "",
            building = "",
            formatted = "河南省驻马店市上蔡县华陂镇郭漯路",
            lat = lat,
            lng = lng,
        )
        val p = (result as AmapRegeoResult.Success).parts
        assertEquals("华陂派出所", p.place)
        assertEquals("上蔡县", p.district)
        assertEquals("华陂镇", p.township)
        assertEquals("上蔡县华陂镇", p.regionLine())
        assertEquals("郭漯路", p.street)

        val aoiOnly = AmapWebGeocoder.buildParts(
            country = "中国", province = "河南省", city = "驻马店市", district = "上蔡县",
            township = "华陂镇", road = "郭漯路", houseNumber = "",
            aois = listOf("华陂镇" to 60.0, "近村" to 10.0),
            pois = emptyList(),
            neighborhood = "邻里", building = "楼宇", formatted = "",
            lat = lat, lng = lng,
        )
        assertEquals("华陂镇", (aoiOnly as AmapRegeoResult.Success).parts.place)
    }

    @Test
    fun fallsBackToNeighborhoodAndBuildingAndDoesNotRepeatHouseNumber() {
        val result = AmapWebGeocoder.buildParts(
            country = "中国", province = "广东省", city = "广州市", district = "白云区",
            township = "太和镇", road = "某某路12号", houseNumber = "12号",
            aois = emptyList(), pois = emptyList(), neighborhood = "某某小区", building = "某栋",
            formatted = "", lat = lat, lng = lng,
        )
        val p = (result as AmapRegeoResult.Success).parts
        assertEquals("白云区", p.district)
        assertEquals("太和镇", p.township)
        assertEquals("某某路12号", p.street)
        assertEquals("某某小区", p.place)
    }

    @Test
    fun rejectsOnlyCountryAsUnusable() {
        val result = AmapWebGeocoder.buildParts(
            country = "中国", province = "", city = "", district = "", township = "",
            road = "", houseNumber = "", aois = emptyList(), pois = emptyList(),
            neighborhood = "", building = "", formatted = "中国", lat = lat, lng = lng,
        )
        assertEquals(AmapRegeoResult.Failure("EMPTY_ADDRESS"), result)
    }

    @Test
    fun nearbyPoiPartsKeepsTitleSnippetAndConvertsCoordinate() {
        val p = AmapWebGeocoder.nearbyPoiParts(
            title = "华陂派出所",
            snippet = "郭漯路华陂镇派出所",
            province = "河南省",
            city = "驻马店市",
            district = "上蔡县",
            gLat = 33.6,
            gLng = 114.2,
            township = "华陂镇",
        )
        requireNotNull(p)
        assertEquals("华陂派出所", p.place)
        assertEquals("郭漯路华陂镇派出所", p.street)
        assertEquals("上蔡县", p.district)
        assertEquals("华陂镇", p.township)
        assertEquals("上蔡县华陂镇", p.regionLine())
        // 高德 POI 坐标是 GCJ-02，需转回项目统一的 WGS-84
        val (wLat, wLng) = AmapWebGeocoder.gcj02ToWgs84(33.6, 114.2)
        assertEquals(wLat, p.lat, 1e-9)
        assertEquals(wLng, p.lng, 1e-9)
        assertTrue(p.lat != 33.6 || p.lng != 114.2)
    }

    @Test
    fun nearbyRoadPartsLeavesStreetEmptySoSubtitleFallsBackToDistrict() {
        val p = AmapWebGeocoder.nearbyRoadParts(
            name = "郭漯路",
            province = "河南省",
            city = "驻马店市",
            district = "上蔡县",
            gLat = 33.6,
            gLng = 114.2,
            township = "华陂镇",
        )
        requireNotNull(p)
        assertEquals("郭漯路", p.place)
        assertEquals("", p.street)
        // 乡镇单独存 township，列表副行仍按区县「上蔡县」显示（与今日列表一致）
        assertEquals("华陂镇", p.township)
        val result = PlaceSearch.resultFor(p, 33.6 to 114.2)
        requireNotNull(result)
        assertEquals("上蔡县", result.shortAddress)
        assertEquals("上蔡县华陂镇", p.regionLine())
    }

    @Test
    fun nearbyPartsRejectBlankNameOrInvalidCoordinate() {
        assertEquals(
            null,
            AmapWebGeocoder.nearbyPoiParts(" ", "s", "河南省", "驻马店市", "上蔡县", 33.6, 114.2),
        )
        assertEquals(
            null,
            AmapWebGeocoder.nearbyRoadParts("郭漯路", "河南省", "驻马店市", "上蔡县", 0.0, 0.0),
        )
        // snippet 与标题相同时街道留空（避免副行重复标题）
        val same = AmapWebGeocoder.nearbyPoiParts("华陂镇", "华陂镇", "河南省", "驻马店市", "上蔡县", 33.6, 114.2)
        assertEquals("", same?.street)
    }

    @Test
    fun gcj02ToWgs84RoundTripsWithinMeter() {
        val wLat = 23.1291
        val wLng = 113.2644
        val (gLat, gLng) = AmapWebGeocoder.wgs84ToGcj02(wLat, wLng)
        val (backLat, backLng) = AmapWebGeocoder.gcj02ToWgs84(gLat, gLng)
        assertEquals(wLat, backLat, 0.00001)
        assertEquals(wLng, backLng, 0.00001)
        val (oLat, oLng) = AmapWebGeocoder.gcj02ToWgs84(35.6762, 139.6503)
        assertEquals(35.6762, oLat, 0.0)
        assertEquals(139.6503, oLng, 0.0)
    }

    @Test
    fun wgs84ToGcj02IsIdentityOutsideChina() {
        assertTrue(AmapWebGeocoder.outOfChina(40.7128, -74.0060))
        assertTrue(AmapWebGeocoder.outOfChina(35.6762, 139.6503))
        assertFalse(AmapWebGeocoder.outOfChina(39.9, 116.4))
        val (la, ln) = AmapWebGeocoder.wgs84ToGcj02(35.6762, 139.6503)
        assertEquals(35.6762, la, 0.0)
        assertEquals(139.6503, ln, 0.0)
        val (gLa, gLn) = AmapWebGeocoder.wgs84ToGcj02(39.908692, 116.397477)
        assertTrue(gLa > 39.908692 && gLa - 39.908692 < 0.005)
        assertTrue(gLn > 116.397477 && gLn - 116.397477 < 0.01)
    }
}
