package com.engcamera.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AmapWebGeocoderTest {
    private val lat = 23.1291
    private val lng = 113.2644

    @Test
    fun parsesTownshipRoadAndAoiAddress() {
        val body = """
        {
          "status": "1", "info": "OK", "infocode": "10000",
          "regeocode": {
            "formatted_address": "广东省广州市白云区太和镇某某路12号",
            "addressComponent": {
              "country": "中国",
              "province": "广东省",
              "city": "广州市",
              "district": "白云区",
              "township": "太和镇",
              "streetNumber": {"street": "某某路", "number": "12号"},
              "neighborhood": {"name": []},
              "building": {"name": []}
            },
            "aois": [{"name": "某某村"}, {"name": "某某广场"}],
            "pois": [{"name": "某某便利店"}]
          }
        }
        """.trimIndent()
        val result = AmapWebGeocoder.parseResponse(body, lat, lng)
        assertTrue(result is AmapRegeoResult.Success)
        val p = (result as AmapRegeoResult.Success).parts
        assertEquals("中国", p.country)
        assertEquals("广东省", p.province)
        assertEquals("广州市", p.city)
        assertEquals("白云区", p.district)
        assertEquals("太和镇某某路12号", p.street)
        assertEquals("某某村", p.place)
        assertEquals("广东省广州市白云区太和镇某某路12号", p.rawLine)
        assertEquals(lat, p.lat, 0.0)
        assertEquals(lng, p.lng, 0.0)
        assertTrue(p.hasStructured())
    }

    @Test
    fun municipalityKeepsCityEmptyAndFallsBackToPoi() {
        val body = """
        {"status":"1","regeocode":{"formatted_address":"北京市朝阳区阜通东大街6号",
          "addressComponent":{"country":"中国","province":"北京市","city":[],"district":"朝阳区",
            "township":"望京街道","streetNumber":{"street":"阜通东大街","number":"6号"},
            "neighborhood":{"name":[]},"building":{"name":[]}},
          "aois":[],"pois":[{"name":"望京SOHO"}]}}
        """.trimIndent()
        val p = (AmapWebGeocoder.parseResponse(body, 39.99, 116.48) as AmapRegeoResult.Success).parts
        assertEquals("", p.city)
        assertEquals("望京街道阜通东大街6号", p.street)
        assertEquals("望京SOHO", p.place)
    }

    @Test
    fun picksNearestAoiAndPoiByDistance() {
        val body = """
        {"status":"1","regeocode":{"formatted_address":"广东省广州市白云区太和镇某某路12号",
          "addressComponent":{"country":"中国","province":"广东省","city":"广州市","district":"白云区",
            "township":"太和镇","streetNumber":{"street":"某某路","number":"12号"},
            "neighborhood":{"name":[]},"building":{"name":[]}},
          "aois":[{"name":"远村","distance":"800"},{"name":"近村","distance":"35"},{"name":"中村","distance":"200"}],
          "pois":[{"name":"远店","distance":"500"},{"name":"近店","distance":"18"}]}}
        """.trimIndent()
        val p = (AmapWebGeocoder.parseResponse(body, lat, lng) as AmapRegeoResult.Success).parts
        assertEquals("近村", p.place)
        assertEquals("太和镇某某路12号", p.street)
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
    fun reportsAmapErrorInfo() {
        val result = AmapWebGeocoder.parseResponse(
            """{"status":"0","info":"INVALID_USER_KEY","infocode":"10001"}""",
            lat, lng,
        )
        assertEquals(AmapRegeoResult.Failure("INVALID_USER_KEY"), result)
    }

    @Test
    fun rejectsUnusableOrMalformedResponses() {
        val onlyCountry = """
        {"status":"1","regeocode":{"formatted_address":"中国","addressComponent":{
          "country":"中国","province":[],"city":[],"district":[],"township":[]},"aois":[],"pois":[]}}
        """.trimIndent()
        assertEquals(AmapRegeoResult.Failure("EMPTY_ADDRESS"), AmapWebGeocoder.parseResponse(onlyCountry, lat, lng))
        assertEquals(AmapRegeoResult.Failure("PARSE"), AmapWebGeocoder.parseResponse("not json", lat, lng))
    }

    @Test
    fun requestConvertsToGcj02WithLongitudeFirst() {
        val key = "abcdef0123456789abcdef0123456789"
        val url = AmapWebGeocoder.buildUrl(39.908692, 116.397477, key)
        assertTrue(url.startsWith(AmapWebGeocoder.ENDPOINT + "?key=$key&location="))
        assertTrue(url.endsWith("&extensions=all&output=JSON"))
        val loc = url.substringAfter("location=").substringBefore("&")
        val (lngStr, latStr) = loc.split(",")
        val gcjLng = lngStr.toDouble()
        val gcjLat = latStr.toDouble()
        // 北京 WGS-84 转 GCJ-02：纬度约 +0.0014，经度约 +0.0063，且不能超过合理范围
        assertTrue(gcjLat > 39.908692 && gcjLat - 39.908692 < 0.005)
        assertTrue(gcjLng > 116.397477 && gcjLng - 116.397477 < 0.01)
        assertEquals(6, lngStr.substringAfter(".").length)
        assertEquals(6, latStr.substringAfter(".").length)
    }

    @Test
    fun wgs84ToGcj02IsIdentityOutsideChina() {
        assertTrue(AmapWebGeocoder.outOfChina(40.7128, -74.0060))
        assertTrue(AmapWebGeocoder.outOfChina(35.6762, 139.6503))
        assertFalse(AmapWebGeocoder.outOfChina(39.9, 116.4))
        val (la, ln) = AmapWebGeocoder.wgs84ToGcj02(35.6762, 139.6503)
        assertEquals(35.6762, la, 0.0)
        assertEquals(139.6503, ln, 0.0)
    }
}
