package dev.jmakovicka.fintozzi.data.notification.specialization

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class GoogleWalletNotificationParserTest {

    @Test
    fun `parses amount in title and merchant in text`() {
        val parsed = GoogleWalletNotificationParser.parse(
            title = "$4.50 with Visa •••• 1234",
            text = "STARBUCKS",
        )
        assertNotNull(parsed)
        assertEquals(BigDecimal("4.50"), parsed!!.amount)
        // Symbol-only currency stays null to avoid ambiguity (e.g. $ = USD vs CAD/AUD/TWD)
        assertNull(parsed.currencyCode)
        assertEquals("1234", parsed.cardLast4)
        assertEquals("STARBUCKS", parsed.merchant)
        assertEquals("Visa •••• 1234", parsed.cardLabel)
    }

    @Test
    fun `parses UA device format with named card and ISO currency`() {
        val parsed = GoogleWalletNotificationParser.parse(
            title = "VM33",
            text = "UAH192.18 with Сільпо",
        )
        assertNotNull(parsed)
        assertEquals(BigDecimal("192.18"), parsed!!.amount)
        assertEquals("UAH", parsed.currencyCode)
        assertEquals("VM33", parsed.merchant)
        assertEquals("Сільпо", parsed.cardLabel)
        assertNull(parsed.cardLast4)
    }

    @Test
    fun `parses card label with last 4 digits`() {
        val parsed = GoogleWalletNotificationParser.parse(
            title = "SILPO",
            text = "UAH198.00 with Visa PrivatBank ••6810",
        )
        assertNotNull(parsed)
        assertEquals(BigDecimal("198.00"), parsed!!.amount)
        assertEquals("UAH", parsed.currencyCode)
        assertEquals("SILPO", parsed.merchant)
        assertEquals("Visa PrivatBank ••6810", parsed.cardLabel)
        assertEquals("6810", parsed.cardLast4)
    }

    @Test
    fun `parses European comma amount in text`() {
        val parsed = GoogleWalletNotificationParser.parse(
            title = "McDonald's",
            text = "12,34 € · Mastercard •• 4321",
        )
        assertNotNull(parsed)
        assertEquals(BigDecimal("12.34"), parsed!!.amount)
        assertNull(parsed.currencyCode)
        assertEquals("4321", parsed.cardLast4)
        assertEquals("McDonald's", parsed.merchant)
    }

    @Test
    fun `parses Ukrainian localized connector and hryvnia marker`() {
        val parsed = GoogleWalletNotificationParser.parse(
            title = "123,45 грн через Visa •••• 9876",
            text = "СІЛЬПО",
        )
        assertNotNull(parsed)
        assertEquals(BigDecimal("123.45"), parsed!!.amount)
        assertNull(parsed.currencyCode)
        assertEquals("9876", parsed.cardLast4)
        assertEquals("Visa •••• 9876", parsed.cardLabel)
        assertEquals("СІЛЬПО", parsed.merchant)
    }

    @Test
    fun `parses hryvnia symbol with space and narrow NBSP thousands separator`() {
        val parsed = GoogleWalletNotificationParser.parse(
            title = "₴1\u202F234,56 · Mastercard •••• 1111",
            text = "АТБ-МАРКЕТ",
        )
        assertNotNull(parsed)
        assertEquals(BigDecimal("1234.56"), parsed!!.amount)
        assertNull(parsed.currencyCode)
        assertEquals("1111", parsed.cardLast4)
        assertEquals("АТБ-МАРКЕТ", parsed.merchant)
    }

    @Test
    fun `parses trailing ISO currency code`() {
        val parsed = GoogleWalletNotificationParser.parse(
            title = "25.00 PLN with Visa •••• 2222",
            text = "Żabka",
        )
        assertNotNull(parsed)
        assertEquals(BigDecimal("25.00"), parsed!!.amount)
        assertEquals("PLN", parsed.currencyCode)
        assertEquals("2222", parsed.cardLast4)
        assertEquals("Żabka", parsed.merchant)
    }

    @Test
    fun `parses Taiwan parenthesized CJK connector format`() {
        val parsed = GoogleWalletNotificationParser.parse(
            title = "McDonald's Restaurant",
            text = "$185.00 (使用 國泰世華CUBE卡 (原KOKO卡) ••1234 付款)",
        )
        assertNotNull(parsed)
        assertEquals(BigDecimal("185.00"), parsed!!.amount)
        assertNull(parsed.currencyCode)
        assertEquals("1234", parsed.cardLast4)
        assertEquals("國泰世華CUBE卡 (原KOKO卡) ••1234", parsed.cardLabel)
        assertEquals("McDonald's Restaurant", parsed.merchant)
    }

    @Test
    fun `extracts merchant embedded in payment line`() {
        val parsed = GoogleWalletNotificationParser.parse(
            title = "$5.00 at Starbucks with Visa •••• 1234",
            text = "",
        )
        assertNotNull(parsed)
        assertEquals(BigDecimal("5.00"), parsed!!.amount)
        assertEquals("Starbucks", parsed.merchant)
        assertEquals("1234", parsed.cardLast4)
    }

    @Test
    fun `ignores app name as merchant`() {
        val parsed = GoogleWalletNotificationParser.parse(
            title = "Google Wallet",
            text = "$3.00 with Visa •••• 1234",
        )
        assertNotNull(parsed)
        assertEquals(BigDecimal("3.00"), parsed!!.amount)
        assertNull(parsed.merchant)
    }

    @Test
    fun `ignores non-payment and bare-card-digit notifications`() {
        assertNull(
            GoogleWalletNotificationParser.parse(
                title = "Google Wallet",
                text = "Card was added to your device",
            ),
        )
        assertNull(
            GoogleWalletNotificationParser.parse(
                title = "Visa •••• 1234",
                text = "Contactless setup complete",
            ),
        )
    }

    @Test
    fun `prefers payment line when merchant title also contains digits`() {
        val parsed = GoogleWalletNotificationParser.parse(
            title = "WOG 555",
            text = "75.00 UAH with Visa •••• 3333",
        )
        assertNotNull(parsed)
        assertEquals(BigDecimal("75.00"), parsed!!.amount)
        assertEquals("UAH", parsed.currencyCode)
        assertEquals("3333", parsed.cardLast4)
        assertEquals("WOG 555", parsed.merchant)
    }

    @Test
    fun `parses payment without card last 4 digits`() {
        val parsed = GoogleWalletNotificationParser.parse(
            title = "$7.25 with Visa",
            text = "TARGET",
        )
        assertNotNull(parsed)
        assertEquals(BigDecimal("7.25"), parsed!!.amount)
        assertNull(parsed.cardLast4)
        assertEquals("Visa", parsed.cardLabel)
        assertEquals("TARGET", parsed.merchant)
    }
}
