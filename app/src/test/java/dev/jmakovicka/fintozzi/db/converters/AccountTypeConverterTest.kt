package dev.jmakovicka.fintozzi.db.converters

import dev.jmakovicka.fintozzi.db.entities.AccountType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class AccountTypeConverterTest {

    private val converter = AccountTypeConverter()

    @Test
    fun `fromName with all valid account types`() {
        assertEquals(AccountType.CASH, converter.fromName("CASH"))
        assertEquals(AccountType.BANK, converter.fromName("BANK"))
        assertEquals(AccountType.DEBIT_CARD, converter.fromName("DEBIT_CARD"))
        assertEquals(AccountType.CREDIT_CARD, converter.fromName("CREDIT_CARD"))
        assertEquals(AccountType.ELECTRONIC, converter.fromName("ELECTRONIC"))
        assertEquals(AccountType.ASSET, converter.fromName("ASSET"))
        assertEquals(AccountType.LIABILITY, converter.fromName("LIABILITY"))
        assertEquals(AccountType.OTHER, converter.fromName("OTHER"))
    }

    @Test
    fun `toName with all account types`() {
        assertEquals("CASH", converter.toName(AccountType.CASH))
        assertEquals("BANK", converter.toName(AccountType.BANK))
        assertEquals("DEBIT_CARD", converter.toName(AccountType.DEBIT_CARD))
        assertEquals("CREDIT_CARD", converter.toName(AccountType.CREDIT_CARD))
        assertEquals("ELECTRONIC", converter.toName(AccountType.ELECTRONIC))
        assertEquals("ASSET", converter.toName(AccountType.ASSET))
        assertEquals("LIABILITY", converter.toName(AccountType.LIABILITY))
        assertEquals("OTHER", converter.toName(AccountType.OTHER))
    }

    @Test
    fun `fromName with null input returns null`() {
        assertNull(converter.fromName(null))
    }

    @Test
    fun `toName with null input returns null`() {
        assertNull(converter.toName(null))
    }

    @Test
    fun `fromName with invalid name throws IllegalArgumentException`() {
        assertThrows(IllegalArgumentException::class.java) {
            converter.fromName("UNKNOWN")
        }
        assertThrows(IllegalArgumentException::class.java) {
            converter.fromName("cash")
        }
    }

    @Test
    fun `round trip conversion for all AccountType entries`() {
        for (type in AccountType.entries) {
            val name = converter.toName(type)
            val converted = converter.fromName(name)
            assertEquals(type, converted)
        }
    }
}
