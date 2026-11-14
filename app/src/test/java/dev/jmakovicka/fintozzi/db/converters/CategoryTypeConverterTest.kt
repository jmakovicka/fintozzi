package dev.jmakovicka.fintozzi.db.converters

import dev.jmakovicka.fintozzi.db.entities.CategoryType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class CategoryTypeConverterTest {

    private val converter = CategoryTypeConverter()

    @Test
    fun `fromCode with all valid category type codes`() {
        assertEquals(CategoryType.EXPENSE, converter.fromCode(0))
        assertEquals(CategoryType.INCOME, converter.fromCode(1))
    }

    @Test
    fun `toCode with all category types`() {
        assertEquals(0, converter.toCode(CategoryType.EXPENSE))
        assertEquals(1, converter.toCode(CategoryType.INCOME))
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
            converter.fromCode(2)
        }
    }

    @Test
    fun `round trip conversion for all CategoryType entries`() {
        for (type in CategoryType.entries) {
            val code = converter.toCode(type)
            val converted = converter.fromCode(code)
            assertEquals(type, converted)
        }
    }
}
