package dev.jmakovicka.fintozzi.db.converters

import dev.jmakovicka.fintozzi.db.entities.TransactionType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class TransactionTypeConverterTest {

    private val converter = TransactionTypeConverter()

    @Test
    fun `fromCode with all valid type codes`() {
        assertEquals(TransactionType.REGULAR, converter.fromCode(0))
        assertEquals(TransactionType.TEMPLATE, converter.fromCode(1))
        assertEquals(TransactionType.SCHEDULED, converter.fromCode(2))
    }

    @Test
    fun `toCode with all type values`() {
        assertEquals(0, converter.toCode(TransactionType.REGULAR))
        assertEquals(1, converter.toCode(TransactionType.TEMPLATE))
        assertEquals(2, converter.toCode(TransactionType.SCHEDULED))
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
            converter.fromCode(-1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            converter.fromCode(3)
        }
    }

    @Test
    fun `round trip conversion for all TransactionType entries`() {
        for (type in TransactionType.entries) {
            val code = converter.toCode(type)
            val converted = converter.fromCode(code)
            assertEquals(type, converted)
        }
    }
}
