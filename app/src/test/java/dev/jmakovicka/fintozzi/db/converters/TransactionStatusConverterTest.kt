package dev.jmakovicka.fintozzi.db.converters

import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class TransactionStatusConverterTest {

    private val converter = TransactionStatusConverter()

    @Test
    fun `fromCode with all valid status codes`() {
        assertEquals(TransactionStatus.RESTORED, converter.fromCode("RS"))
        assertEquals(TransactionStatus.PENDING, converter.fromCode("PN"))
        assertEquals(TransactionStatus.UNRECONCILED, converter.fromCode("UR"))
        assertEquals(TransactionStatus.CLEARED, converter.fromCode("CL"))
        assertEquals(TransactionStatus.RECONCILED, converter.fromCode("RC"))
    }

    @Test
    fun `toCode with all status values`() {
        assertEquals("RS", converter.toCode(TransactionStatus.RESTORED))
        assertEquals("PN", converter.toCode(TransactionStatus.PENDING))
        assertEquals("UR", converter.toCode(TransactionStatus.UNRECONCILED))
        assertEquals("CL", converter.toCode(TransactionStatus.CLEARED))
        assertEquals("RC", converter.toCode(TransactionStatus.RECONCILED))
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
            converter.fromCode("ur")
        }
    }

    @Test
    fun `round trip conversion for all TransactionStatus entries`() {
        for (status in TransactionStatus.entries) {
            val code = converter.toCode(status)
            val converted = converter.fromCode(code)
            assertEquals(status, converted)
        }
    }
}
