package dev.jmakovicka.fintozzi.data.receipt

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GeminiNanoVersionParserTest {

    @Test
    fun `parses known Gemini Nano version formats`() {
        assertEquals(2, GeminiNanoVersionParser.parseMajorVersion("nano-v2"))
        assertEquals(3, GeminiNanoVersionParser.parseMajorVersion("nano-v3"))
        assertEquals(4, GeminiNanoVersionParser.parseMajorVersion("nano-v4"))
        assertEquals(3, GeminiNanoVersionParser.parseMajorVersion("gemini-nano-v3"))
        assertEquals(3, GeminiNanoVersionParser.parseMajorVersion("NANO_V3_2026"))
        assertEquals(4, GeminiNanoVersionParser.parseMajorVersion("Gemini Nano 4"))
        assertEquals(10, GeminiNanoVersionParser.parseMajorVersion("nano-v10"))
    }

    @Test
    fun `enforces minimum Nano 3 requirement`() {
        assertFalse(GeminiNanoVersionParser.isAtLeastNano3("nano-v1"))
        assertFalse(GeminiNanoVersionParser.isAtLeastNano3("nano-v2"))
        assertFalse(GeminiNanoVersionParser.isAtLeastNano3("gemini-nano-v2"))
        assertTrue(GeminiNanoVersionParser.isAtLeastNano3("nano-v3"))
        assertTrue(GeminiNanoVersionParser.isAtLeastNano3("nano-v4"))
        assertTrue(GeminiNanoVersionParser.isAtLeastNano3("gemini-nano-v3-beta"))
    }

    @Test
    fun `returns null and false for blank or unknown model names`() {
        assertNull(GeminiNanoVersionParser.parseMajorVersion(null))
        assertNull(GeminiNanoVersionParser.parseMajorVersion(""))
        assertNull(GeminiNanoVersionParser.parseMajorVersion("   "))
        assertNull(GeminiNanoVersionParser.parseMajorVersion("gemma-3n"))
        assertFalse(GeminiNanoVersionParser.isAtLeastNano3(null))
        assertFalse(GeminiNanoVersionParser.isAtLeastNano3("unknown-model"))
    }
}
