package com.engcamera.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AmapWebConfigTest {
    private val key = "0123456789abcdef0123456789ABCDEF"

    @Test
    fun defaultsAreEnabledWithoutKey() {
        val c = AmapWebConfig()
        assertTrue(c.enabled)
        assertEquals("", c.apiKey)
        assertFalse(c.hasKey)
        assertFalse(c.keyValid)
        assertEquals("", c.maskedKey)
    }

    @Test
    fun validKeyNeeds32HexChars() {
        assertTrue(AmapWebConfig.isValidKey(key))
        assertFalse(AmapWebConfig.isValidKey(key.dropLast(1)))
        assertFalse(AmapWebConfig.isValidKey(key + "0"))
        assertFalse(AmapWebConfig.isValidKey("g" + key.drop(1)))
        assertFalse(AmapWebConfig.isValidKey(""))
    }

    @Test
    fun trimmedKeyIsValidAndMasked() {
        val c = AmapWebConfig(apiKey = "  $key  ")
        assertEquals(key, c.normalizedKey)
        assertTrue(c.keyValid)
        assertEquals("0123" + "*".repeat(24) + "CDEF", c.maskedKey)
        assertFalse(c.maskedKey.contains("456789"))
    }

    @Test
    fun shortKeyIsFullyMasked() {
        assertEquals("****", AmapWebConfig.maskKey("abcd"))
        assertEquals("", AmapWebConfig.maskKey("   "))
    }

    @Test
    fun configRoundTripsThroughJson() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val cfg = AmapWebConfig(enabled = false, apiKey = key)
        assertEquals(cfg, json.decodeFromString<AmapWebConfig>(json.encodeToString(cfg)))
        // 旧数据缺字段 / 多字段时取默认值，不崩
        assertEquals(AmapWebConfig(), json.decodeFromString<AmapWebConfig>("{}"))
        assertEquals(AmapWebConfig(), json.decodeFromString<AmapWebConfig>("{\"extra\":1}"))
    }
}
