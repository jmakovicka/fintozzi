package dev.jmakovicka.fintozzi.data.receipt

import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReceiptAutofillMapperTest {

    private val tz = TimeZone.of("Europe/Prague")
    private val fallbackInstant = LocalDateTime(
        LocalDate(2026, 11, 27),
        LocalTime(19, 30, 0),
    ).toInstant(tz)

    private val czk = Currency(id = CurrencyId(1), name = "CZK", title = "Czech Koruna", symbol = "Kč", isDefault = true)
    private val eur = Currency(id = CurrencyId(2), name = "EUR", title = "Euro", symbol = "€")
    private val usd = Currency(id = CurrencyId(3), name = "USD", title = "US Dollar", symbol = "$")

    private val homeCat = Category(id = CategoryId(10), title = "Home", type = CategoryType.EXPENSE)
    private val furnitureCat = Category(
        id = CategoryId(11),
        title = "Furniture",
        parentId = CategoryId(10),
        type = CategoryType.EXPENSE,
    )
    private val groceriesCat = Category(id = CategoryId(12), title = "Potraviny", type = CategoryType.EXPENSE)

    private val ikeaPayee = Payee(id = PayeeId(100), title = "IKEA")
    private val albertPayee = Payee(id = PayeeId(101), title = "Albert")
    private val olderPayee = Payee(id = PayeeId(102), title = "Česká pošta")

    @Test
    fun `maps IKEA CZK receipt fields accurately into CZK account`() {
        // Mirrors scratch/ikea-receipt-test.png (1654,00 CZK on 10.10.26 12:35 at IKEA)
        val extracted = ExtractedReceiptData(
            totalAmount = "1 654,00",
            currencyCode = "CZK",
            date = "2026-10-10",
            time = "12:35",
            matchedPayee = "IKEA",
            merchantName = "IKEA Ceska republika, s.r.o.",
            matchedCategory = "Home > Furniture",
            isExpense = true,
            note = "Standing lamp, cushion covers, plants",
        )

        val result = ReceiptAutofillMapper.map(
            extracted = extracted,
            categories = listOf(homeCat, furnitureCat, groceriesCat),
            allActivePayees = listOf(ikeaPayee, albertPayee, olderPayee),
            recentPayees = listOf(ikeaPayee, albertPayee),
            currencies = listOf(czk, eur, usd),
            fromAccountCurrency = czk,
            fallbackDatetime = fallbackInstant,
            timeZone = tz,
        )

        assertTrue(result.hasAnyField)
        assertEquals("1654.00", result.primaryAmountText)
        assertEquals(true, result.isExpense)
        assertTrue(result.currencyMatched)
        assertNull(result.originalCurrencyId) // Same as fromAccountCurrency
        assertEquals(100L, result.payeeId?.value)
        assertEquals(11L, result.categoryId?.value)
        assertEquals("Standing lamp, cushion covers, plants", result.note)
        assertEquals(
            LocalDateTime(LocalDate(2026, 10, 10), LocalTime(12, 35, 0)),
            result.datetime!!.toLocalDateTime(tz),
        )
    }

    @Test
    fun `sets originalCurrencyId when receipt currency differs from account currency`() {
        val extracted = ExtractedReceiptData(
            totalAmount = "1654.00",
            currencyCode = "Kč",
            date = "10.10.26",
            time = "",
            matchedPayee = "IKEA",
            merchantName = "IKEA",
            matchedCategory = "",
            isExpense = true,
            note = "Lamp and cushions",
        )

        val result = ReceiptAutofillMapper.map(
            extracted = extracted,
            categories = listOf(homeCat, furnitureCat, groceriesCat),
            allActivePayees = listOf(ikeaPayee, albertPayee),
            recentPayees = listOf(ikeaPayee),
            currencies = listOf(czk, eur),
            fromAccountCurrency = eur,
            fallbackDatetime = fallbackInstant,
            timeZone = tz,
        )

        assertEquals(1L, result.originalCurrencyId?.value)
        assertEquals("1654.00", result.primaryAmountText)
        assertNull(result.categoryId)
        // Missing time preserves fallback time of day (19:30)
        assertEquals(
            LocalDateTime(LocalDate(2026, 10, 10), LocalTime(19, 30, 0)),
            result.datetime!!.toLocalDateTime(tz),
        )
    }

    @Test
    fun `matches older active payee outside top-N recent list via merchantName diacritic-insensitively`() {
        val extracted = ExtractedReceiptData(
            totalAmount = "89.00",
            currencyCode = "CZK",
            date = "2026-10-12",
            time = "10:15",
            matchedPayee = "",
            merchantName = "Ceska posta",
            matchedCategory = "",
            isExpense = true,
            note = "Registered letter",
        )

        val result = ReceiptAutofillMapper.map(
            extracted = extracted,
            categories = listOf(homeCat, furnitureCat),
            allActivePayees = listOf(ikeaPayee, albertPayee, olderPayee),
            recentPayees = listOf(ikeaPayee), // olderPayee is outside top-N
            currencies = listOf(czk),
            fromAccountCurrency = czk,
            fallbackDatetime = fallbackInstant,
            timeZone = tz,
        )

        assertEquals(102L, result.payeeId?.value)
        assertEquals("Registered letter", result.note)
    }

    @Test
    fun `keeps payeeId null and includes merchant name in note when payee is unmatched`() {
        val extracted = ExtractedReceiptData(
            totalAmount = "42.50",
            currencyCode = "EUR",
            date = "2026-10-15",
            time = "14:00",
            matchedPayee = "Unknown Shop",
            merchantName = "Cafe Louvre",
            matchedCategory = "Potraviny",
            isExpense = false,
            note = "Coffee refund",
        )

        val result = ReceiptAutofillMapper.map(
            extracted = extracted,
            categories = listOf(groceriesCat),
            allActivePayees = listOf(ikeaPayee, albertPayee),
            recentPayees = listOf(ikeaPayee),
            currencies = listOf(czk, eur),
            fromAccountCurrency = eur,
            fallbackDatetime = fallbackInstant,
            timeZone = tz,
        )

        assertNull(result.payeeId)
        assertEquals(12L, result.categoryId?.value)
        assertEquals(false, result.isExpense)
        assertEquals("Cafe Louvre — Coffee refund", result.note)
    }

    @Test
    fun `empty extraction produces no autofill fields`() {
        val result = ReceiptAutofillMapper.map(
            extracted = ExtractedReceiptData(),
            categories = listOf(homeCat),
            allActivePayees = listOf(ikeaPayee),
            recentPayees = listOf(ikeaPayee),
            currencies = listOf(czk),
            fromAccountCurrency = czk,
            fallbackDatetime = fallbackInstant,
            timeZone = tz,
        )

        assertFalse(result.hasAnyField)
        assertNull(result.primaryAmountText)
        assertNull(result.datetime)
        assertNull(result.payeeId)
        assertNull(result.categoryId)
        assertNull(result.note)
    }

    @Test
    fun `buildPromptContext formats category hierarchy and currency codes`() {
        val context = ReceiptAutofillMapper.buildPromptContext(
            categories = listOf(homeCat, furnitureCat),
            recentPayees = listOf(ikeaPayee, albertPayee),
            currencies = listOf(czk, eur),
            today = LocalDate(2026, 10, 10),
        )

        assertEquals(listOf("Home", "Home > Furniture"), context.categoryPaths)
        assertEquals(listOf("IKEA", "Albert"), context.recentPayees)
        assertEquals(listOf("CZK", "EUR"), context.currencyCodes)
    }

    @Test
    fun `parses 3-decimal comma amounts accurately without treating decimal comma as thousands`() {
        val kwd = Currency(
            id = CurrencyId(4),
            name = "KWD",
            title = "Kuwaiti Dinar",
            symbol = "KD",
            decimals = 3,
            decimalSeparator = ",",
            groupSeparator = " ",
        )
        val kwdUsGrouping = kwd.copy(decimalSeparator = ".", groupSeparator = ",")

        // 12,345 KWD -> 12.345 KWD (12_345 minor units), not 12_345_000
        assertEquals(12_345L, ReceiptAutofillMapper.parseAmountMinorUnits("12,345", kwd)?.value)
        // Default separators (null) with 3-decimal currency still parse comma decimal cleanly
        assertEquals(
            12_345L,
            ReceiptAutofillMapper.parseAmountMinorUnits("12,345", kwd.copy(decimalSeparator = null, groupSeparator = null))?.value,
        )
        // Explicit comma thousands grouping preserves thousands for 1,500 while 0,125 stays fractional
        assertEquals(1_500_000L, ReceiptAutofillMapper.parseAmountMinorUnits("1,500", kwdUsGrouping)?.value)
        assertEquals(125L, ReceiptAutofillMapper.parseAmountMinorUnits("0,125", kwdUsGrouping)?.value)
        // 2-decimal currency still treats 1,500 as thousands separator (1500.00)
        assertEquals(150_000L, ReceiptAutofillMapper.parseAmountMinorUnits("1,500", usd)?.value)
    }

    @Test
    fun `matches payee via exact and prefix alias`() {
        val payeeWithAlias = albertPayee.copy(aliases = "AHOLD CR\nHYPERMARKET ALBERT")
        val exact = ReceiptAutofillMapper.matchPayee(
            modelPayee = "",
            merchantName = "Ahold CR",
            recentPayees = emptyList(),
            allActivePayees = listOf(ikeaPayee, payeeWithAlias),
        )
        assertEquals(payeeWithAlias.id, exact?.id)

        val prefix = ReceiptAutofillMapper.matchPayee(
            modelPayee = "",
            merchantName = "HYPERMARKET ALBERT PRAGUE 4",
            recentPayees = emptyList(),
            allActivePayees = listOf(ikeaPayee, payeeWithAlias),
        )
        assertEquals(payeeWithAlias.id, prefix?.id)
    }
}
