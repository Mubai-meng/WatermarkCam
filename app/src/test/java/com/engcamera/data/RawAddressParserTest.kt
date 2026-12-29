package com.engcamera.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RawAddressParserTest {
    @Test fun parsesRawSystemAddressWithComplexPoiName() {
        val p = RawAddressParser.parse("郭漯路华陂镇派出所·上蔡县公安局华陂派出所")
        assertEquals("", p.province)
        assertEquals("", p.city)
        assertEquals("上蔡县", p.district)
        assertEquals("华陂镇", p.township)
        assertEquals("郭漯路", p.street)
        assertEquals("华陂派出所", p.place)
        assertTrue(p.hasStructured())
    }

    @Test fun parsesStandardAddressInOrder() {
        val p = RawAddressParser.parse("广东省广州市天河区五山路12号综合楼")
        assertEquals("广东省", p.province)
        assertEquals("广州市", p.city)
        assertEquals("天河区", p.district)
        assertEquals("", p.township)
        assertEquals("五山路12号", p.street)
        assertEquals("综合楼", p.place)
    }

    @Test fun parsesTownshipAndRoadWithoutPoi() {
        val p = RawAddressParser.parse("河南省驻马店市上蔡县华陂镇郭漯路")
        assertEquals("河南省", p.province)
        assertEquals("驻马店市", p.city)
        assertEquals("上蔡县", p.district)
        assertEquals("华陂镇", p.township)
        assertEquals("郭漯路", p.street)
        assertEquals("", p.place)
    }

    @Test fun keepsLatinUnstructuredAndPlainTextAsPlace() {
        assertFalse(RawAddressParser.parse("Amazonas, Itacoatiara").hasStructured())
        val plain = RawAddressParser.parse("工地东门")
        assertEquals("工地东门", plain.place)
        assertEquals("", plain.district)
    }

    @Test fun doesNotTreatNeighborhoodSuffixAsCounty() {
        val p = RawAddressParser.parse("阳光小区3栋")
        assertEquals("", p.district)
    }

    @Test fun shortPoiOnlyStripsPublicSecurityWrapper() {
        assertEquals("华陂派出所", RawAddressParser.shortPoi("上蔡县公安局华陂派出所", "上蔡县"))
        assertEquals("上蔡县人民医院", RawAddressParser.shortPoi("上蔡县人民医院", "上蔡县"))
    }

    @Test fun infersTownshipFromRoadSnippet() {
        assertEquals("华陂镇", RawAddressParser.inferTownship("郭漯路华陂镇派出所"))
        assertEquals("", RawAddressParser.inferTownship("五山路12号"))
    }
}
