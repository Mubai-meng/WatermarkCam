package com.engcamera.location

import com.engcamera.util.PlaceCategory
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmapWebPlaceTest {
    private val key = "abcdef0123456789abcdef0123456789"

    @Test
    fun aroundUrlUsesGcj02LongitudeFirstAndDistanceSort() {
        val url = AmapWebPlace.buildAroundUrl(23.1291, 113.2644, key, "", "", 5000, 25)
        assertTrue(url.startsWith(AmapWebPlace.ENDPOINT_AROUND + "?key=$key&location="))
        assertTrue(url.contains("&radius=5000&sortrule=distance&offset=25&page=1&extensions=base&output=JSON"))
        val loc = url.substringAfter("location=").substringBefore("&")
        val (lngStr, latStr) = loc.split(",")
        // 请求前做 WGS-84 → GCJ-02，且经度在前、保留 6 位小数
        val (gLat, gLng) = AmapWebGeocoder.wgs84ToGcj02(23.1291, 113.2644)
        assertEquals(String.format(Locale.US, "%.6f,%.6f", gLng, gLat), loc)
        assertEquals(6, lngStr.substringAfter(".").length)
        assertEquals(6, latStr.substringAfter(".").length)
    }

    @Test
    fun aroundUrlEncodesKeywordsAndTypesAndCapsLimits() {
        val url = AmapWebPlace.buildAroundUrl(23.1291, 113.2644, key, "便利店 24小时", "060200", 99999, 99)
        assertTrue(url.contains("&radius=50000&"))
        assertTrue(url.contains("&offset=25&"))
        assertTrue(url.contains("&keywords=%E4%BE%BF%E5%88%A9%E5%BA%97%2024%E5%B0%8F%E6%97%B6"))
        assertTrue(url.contains("&types=060200"))
    }

    @Test
    fun textUrlOmitsEmptyFields() {
        val url = AmapWebPlace.buildTextUrl(key, "万达广场", "", 10)
        assertTrue(url.startsWith(AmapWebPlace.ENDPOINT_TEXT + "?key=$key&keywords="))
        assertTrue(url.contains("&offset=10&page=1&extensions=base&output=JSON"))
        assertFalse(url.contains("types="))
        assertNull(AmapWebPlace.text("", key))
    }

    @Test
    fun parsesPoisAndConvertsLocationBackToWgs84() {
        val wLat = 23.1291
        val wLng = 113.2644
        val (gLat, gLng) = AmapWebGeocoder.wgs84ToGcj02(wLat, wLng)
        val location = String.format(Locale.US, "%.6f,%.6f", gLng, gLat)
        val body = """
        {"status":"1","count":"2","info":"OK","infocode":"10000","pois":[
          {"name":"某某便利店","type":"购物服务;便利店;便利店","typecode":"060200",
           "address":"太和镇某某路12号","location":"$location","distance":"18",
           "pname":"广东省","cityname":"广州市","adname":"白云区"},
          {"name":"某某广场","address":[],"location":"113.2710,23.1355","distance":"60",
           "pname":"北京市","cityname":"北京市","adname":"朝阳区"},
          {"name":"坏了","location":"invalid","pname":"广东省"}
        ]}
        """.trimIndent()
        val pois = requireNotNull(AmapWebPlace.parsePois(body))
        assertEquals(2, pois.size)
        val p = pois[0]
        assertEquals("中国", p.country)
        assertEquals("广东省", p.province)
        assertEquals("广州市", p.city)
        assertEquals("白云区", p.district)
        assertEquals("太和镇某某路12号", p.street)
        assertEquals("某某便利店", p.place)
        // GCJ-02 → WGS-84 回到请求前的 WGS 坐标（米级误差）
        assertEquals(wLat, p.lat, 0.00001)
        assertEquals(wLng, p.lng, 0.00001)
        val plaza = pois[1]
        assertEquals("", plaza.city) // 直辖市不重复
        assertEquals("", plaza.street) // address 为 [] 按空串
        assertEquals("某某广场", plaza.place)
    }

    @Test
    fun returnsNullOnErrorStatusOrMalformedBody() {
        assertNull(AmapWebPlace.parsePois("""{"status":"0","info":"INVALID_USER_KEY","infocode":"10001"}"""))
        assertNull(AmapWebPlace.parsePois("not json"))
        assertTrue(AmapWebPlace.parsePois("""{"status":"1","pois":[]}""").orEmpty().isEmpty())
    }

    @Test
    fun mapsKnownCategoriesToAmapTypesAndLeavesUncertainOnesToKeywords() {
        assertEquals("060200", AmapWebPlace.typeFor(PlaceCategory.CONVENIENCE))
        assertEquals("120300", AmapWebPlace.typeFor(PlaceCategory.COMMUNITY))
        assertEquals("060000", AmapWebPlace.typeFor(PlaceCategory.STORE))
        assertEquals("120200", AmapWebPlace.typeFor(PlaceCategory.OFFICE))
        assertEquals("190000", AmapWebPlace.typeFor(PlaceCategory.ROAD))
        assertEquals("", AmapWebPlace.typeFor(PlaceCategory.PARKING))
    }
}
