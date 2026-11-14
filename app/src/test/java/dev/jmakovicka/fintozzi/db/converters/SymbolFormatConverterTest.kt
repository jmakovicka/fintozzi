package dev.jmakovicka.fintozzi.db.converters

import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class SymbolFormatConverterTest {

    private val converter = SymbolFormatConverter()

    @Test
    fun `fromCode with all valid symbol format codes`() {
        assertEquals(SymbolFormat.RIGHT_SPACE, converter.fromCode("RS"))
        assertEquals(SymbolFormat.RIGHT, converter.fromCode("R"))
        assertEquals(SymbolFormat.LEFT_SPACE, converter.fromCode("LS"))
        assertEquals(SymbolFormat.LEFT, converter.fromCode("L"))
    }

    @Test
    fun `toCode with all symbol formats`() {
        assertEquals("RS", converter.toCode(SymbolFormat.RIGHT_SPACE))
        assertEquals("R", converter.toCode(SymbolFormat.RIGHT))
        assertEquals("LS", converter.toCode(SymbolFormat.LEFT_SPACE))
        assertEquals("L", converter.toCode(SymbolFormat.LEFT))
    }

    @Test
    fun `fromCode with null input returns null`() {
        assertNull(converter.fromCode(null))
    }

    @Test
    fun `toCode with null input returns null`() {
        assertNull(converter.toCode(null))
    }

    @Test
    fun `fromCode with invalid code throws IllegalArgumentException`() {
        assertThrows(IllegalArgumentException::class.java) {
            converter.fromCode("XX")
        }
        assertThrows(IllegalArgumentException::class.java) {
            converter.fromCode("")
        }
        assertThrows(IllegalArgumentException::class.java) {
            converter.fromCode("rs")
        }
    }

    @Test
    fun `round trip conversion for all SymbolFormat entries`() {
        for (format in SymbolFormat.entries) {
            val code = converter.toCode(format)
            val converted = converter.fromCode(code)
            assertEquals(format, converted)
        }
    }
}
