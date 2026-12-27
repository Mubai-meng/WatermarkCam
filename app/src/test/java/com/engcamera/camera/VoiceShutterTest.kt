package com.engcamera.camera

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceShutterTest {
    @Test
    fun matchesCommonChineseCommands() {
        assertTrue(VoicePhrases.matches(listOf("拍照")))
        assertTrue(VoicePhrases.matches(listOf("茄子")))
        assertTrue(VoicePhrases.matches(listOf("请帮我拍一张")))
        assertTrue(VoicePhrases.matches(listOf("咔嚓")))
        assertTrue(VoicePhrases.matches(listOf("开始拍照")))
    }

    @Test
    fun matchesEnglishCommandsCaseInsensitive() {
        assertTrue(VoicePhrases.matches(listOf("Take Photo")))
        assertTrue(VoicePhrases.matches(listOf("CHEESE")))
        assertTrue(VoicePhrases.matches(listOf("capture")))
    }

    @Test
    fun ignoresUnrelatedSpeechAndBlank() {
        assertFalse(VoicePhrases.matches(emptyList()))
        assertFalse(VoicePhrases.matches(listOf("")))
        assertFalse(VoicePhrases.matches(listOf("今天天气不错")))
        assertFalse(VoicePhrases.matches(listOf("hello world")))
    }
}
