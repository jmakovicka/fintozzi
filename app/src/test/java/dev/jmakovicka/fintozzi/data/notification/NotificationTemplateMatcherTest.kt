package dev.jmakovicka.fintozzi.data.notification

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class NotificationTemplateMatcherTest {

    @Test
    fun `matches standard bank notification with card digits amount payee and wildcard`() {
        val template = "Card *{{a}}: spent {{p}} {{f}} at {{e}}. Balance: {{b}}{{*}}"
        val body = "Card *4321: spent 1,234.50 USD at ALPHA THEATRES. Balance: 9,876.50 USD"

        val match = NotificationTemplateMatcher.match(template, body)
        assertNotNull(match)
        assertEquals("4321", match!!.accountDigits)
        assertEquals(BigDecimal("1234.50"), match.price)
        assertEquals("USD", match.currencyCode)
        assertEquals("ALPHA THEATRES", match.payeeText)
        assertEquals("9,876.50", match.balanceText)
    }

    @Test
    fun `extends lazy payee capture at end of template or before trailing wildcard to end of line`() {
        val body = "Purchase 45.00 at NeoShop Central\nThank you for using Bank"

        val matchAtEnd = NotificationTemplateMatcher.match("Purchase {{p}} at {{e}}", body)
        assertEquals("NeoShop Central", matchAtEnd?.payeeText)

        val matchBeforeAny = NotificationTemplateMatcher.match("Purchase {{p}} at {{e}}{{*}}", body)
        assertEquals("NeoShop Central", matchBeforeAny?.payeeText)
    }

    @Test
    fun `supports legacy angle-bracket placeholders and case insensitivity`() {
        val template = "ECMC<:A:> <:D:> purchase <:P:> <:E:> - <::>Bal: <:B:>"
        val body = "ECMC9876 01.02.25 14:35 purchase 250,50 TEREMOK CAFE - OK Bal: 10 000,00"

        val match = NotificationTemplateMatcher.match(template, body)
        assertNotNull(match)
        assertEquals("9876", match!!.accountDigits)
        assertEquals("01.02.25 14:35", match.dateText)
        assertEquals(BigDecimal("250.50"), match.price)
        assertEquals("TEREMOK CAFE", match.payeeText)
        assertEquals("10 000,00", match.balanceText)

        val upperMatch = NotificationTemplateMatcher.match("Paid {{P}} at {{E}}", "Paid 19.99 at Coffee Bar")
        assertEquals(BigDecimal("19.99"), upperMatch?.price)
        assertEquals("Coffee Bar", upperMatch?.payeeText)
    }

    @Test
    fun `escapes regex metacharacters in template literals`() {
        val template = "[Bank] (Card {{a}}): +\$ {{p}} * {{e}}?"
        val body = "[Bank] (Card 1111): +\$ 42.00 * Coffee & Co?"

        val match = NotificationTemplateMatcher.match(template, body)
        assertNotNull(match)
        assertEquals("1111", match!!.accountDigits)
        assertEquals(BigDecimal("42.00"), match.price)
        assertEquals("Coffee & Co", match.payeeText)

        // Ensure '.' in template doesn't act as wildcard
        assertNull(NotificationTemplateMatcher.match("Amt. {{p}}", "AmtX 10.00"))
    }

    @Test
    fun `extracts account name transfer destination tag timestamp and text`() {
        val template = "From {{c}} to {{x}} amount {{p}} tag {{r}} ts={{g}} note={{u}}"
        val body = "From Checking-1 to Savings(2) amount 500 tag Trip ts=1740000000000 note=Hotel & Flight"

        val match = NotificationTemplateMatcher.match(template, body)
        assertNotNull(match)
        assertEquals("Checking-1", match!!.accountName)
        assertEquals("Savings(2)", match.transferToAccountName)
        assertEquals(BigDecimal("500"), match.price)
        assertEquals("Trip", match.tagText)
        assertEquals(1_740_000_000_000L, match.timestampMillis)
        assertEquals("Hotel & Flight", match.text)
    }

    @Test
    fun `parses amounts with NBSP NNBSP spaces apostrophes European and US formats`() {
        assertEquals(BigDecimal("1234.56"), NotificationTemplateMatcher.toBigDecimal("1,234.56"))
        assertEquals(BigDecimal("1234.56"), NotificationTemplateMatcher.toBigDecimal("1.234,56"))
        assertEquals(BigDecimal("1234.56"), NotificationTemplateMatcher.toBigDecimal("1\u00A0234,56"))
        assertEquals(BigDecimal("1234.56"), NotificationTemplateMatcher.toBigDecimal("1\u202F234.56"))
        assertEquals(BigDecimal("1234.56"), NotificationTemplateMatcher.toBigDecimal("1'234.56"))
        assertEquals(BigDecimal("4550000"), NotificationTemplateMatcher.toBigDecimal("4,550,000"))
        assertEquals(BigDecimal("4550000"), NotificationTemplateMatcher.toBigDecimal("4.550.000"))
        assertEquals(BigDecimal("1500"), NotificationTemplateMatcher.toBigDecimal("1,500"))
        assertEquals(BigDecimal("45.3"), NotificationTemplateMatcher.toBigDecimal("45,3"))
        assertEquals(BigDecimal("-25.50"), NotificationTemplateMatcher.toBigDecimal("(25.50)"))
        assertEquals(BigDecimal("-25.50"), NotificationTemplateMatcher.toBigDecimal("25.50-"))
        assertNull(NotificationTemplateMatcher.toBigDecimal(""))
        assertNull(NotificationTemplateMatcher.toBigDecimal("abc"))
    }

    @Test
    fun `scales minor units according to currency decimals`() {
        assertEquals(1234L, NotificationTemplateMatcher.scaleToMinorUnits(BigDecimal("12.34"), decimals = 2))
        assertEquals(1500L, NotificationTemplateMatcher.scaleToMinorUnits(BigDecimal("1500"), decimals = 0))
        assertEquals(1235L, NotificationTemplateMatcher.scaleToMinorUnits(BigDecimal("1.235"), decimals = 3))
    }

    @Test
    fun `requires price placeholder`() {
        assertFalse(NotificationTemplateMatcher.hasRequiredPricePlaceholder("Paid at {{e}}"))
        assertTrue(NotificationTemplateMatcher.hasRequiredPricePlaceholder("Paid {{p}} at {{e}}"))
        assertNull(NotificationTemplateMatcher.match("Paid at {{e}}", "Paid at Cafe"))
    }

    @Test
    fun `resolves note with template precedence and literal dollar safety`() {
        // Template note substitutes {{t}} literally (including $)
        assertEquals(
            "Card: \$50 bonus",
            NotificationTemplateMatcher.resolveNote(
                templateNote = "Card: {{t}}",
                matchedText = "\$50 bonus",
                fullBody = "Full notification",
                saveBodyToNote = true,
            ),
        )
        // Extracted text used when template note is absent
        assertEquals(
            "Coffee",
            NotificationTemplateMatcher.resolveNote(
                templateNote = null,
                matchedText = "Coffee",
                fullBody = "Full notification",
                saveBodyToNote = true,
            ),
        )
        // Full body fallback controlled by preference
        assertEquals(
            "Full notification",
            NotificationTemplateMatcher.resolveNote(
                templateNote = null,
                matchedText = null,
                fullBody = "Full notification",
                saveBodyToNote = true,
            ),
        )
        assertNull(
            NotificationTemplateMatcher.resolveNote(
                templateNote = null,
                matchedText = null,
                fullBody = "Full notification",
                saveBodyToNote = false,
            ),
        )
    }
}
