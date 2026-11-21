package dev.jmakovicka.fintozzi.db.converters

import dev.jmakovicka.fintozzi.db.entities.AttributeType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class AttributeTypeConverterTest {

    private val converter = AttributeTypeConverter()

    @Test
    fun `fromCode with all valid attribute type codes`() {
        assertEquals(AttributeType.TEXT, converter.fromCode(1))
        assertEquals(AttributeType.NUMBER, converter.fromCode(2))
        assertEquals(AttributeType.LIST, converter.fromCode(3))
        assertEquals(AttributeType.CHECKBOX, converter.fromCode(4))
    }

    @Test
    fun `toCode with all attribute types`() {
        assertEquals(1, converter.toCode(AttributeType.TEXT))
        assertEquals(2, converter.toCode(AttributeType.NUMBER))
        assertEquals(3, converter.toCode(AttributeType.LIST))
        assertEquals(4, converter.toCode(AttributeType.CHECKBOX))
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
            converter.fromCode(0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            converter.fromCode(5)
        }
    }

    @Test
    fun `round trip conversion for all AttributeType entries`() {
        for (type in AttributeType.entries) {
            val code = converter.toCode(type)
            val converted = converter.fromCode(code)
            assertEquals(type, converted)
        }
    }
}
