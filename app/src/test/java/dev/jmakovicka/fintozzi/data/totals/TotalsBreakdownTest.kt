package dev.jmakovicka.fintozzi.data.totals

import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.repository.BlotterRepository
import dev.jmakovicka.fintozzi.db.dao.BlotterCurrencyTotalSummaryRow
import dev.jmakovicka.fintozzi.db.dao.BlotterTotalConversionRow
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Money
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import dev.jmakovicka.fintozzi.ui.blotter.api.BlotterTotalsNavKey
import dev.jmakovicka.fintozzi.ui.common.AmountSign
import dev.jmakovicka.fintozzi.ui.common.HomeTotalCardUiModel
import dev.jmakovicka.fintozzi.ui.common.toUiState
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class TotalsBreakdownTest {

    private val eur = Currency(
        id = CurrencyId(1),
        name = "EUR",
        title = "Euro",
        symbol = "€",
        isDefault = true,
    )
    private val usd = Currency(
        id = CurrencyId(2),
        name = "USD",
        title = "US Dollar",
        symbol = "$",
        isDefault = false,
    )
    private val czk = Currency(
        id = CurrencyId(3),
        name = "CZK",
        title = "Czech Koruna",
        symbol = "Kč",
        isDefault = false,
    )
    private val currencies = listOf(eur, usd, czk).associateBy { it.id }

    @Test
    fun `global blotter breakdown groups by currency and ignores internal transfers and excluded accounts`() {
        val entries = listOf(
            // Regular EUR expense (-100 EUR)
            sampleEntry(
                id = 1,
                fromAccountId = 1,
                fromCurrencyId = eur.id,
                fromAmount = -10_000L,
            ),
            // Regular USD income (+200 USD), converted at historical rate 0.9 -> +180 EUR
            sampleEntry(
                id = 2,
                fromAccountId = 2,
                fromCurrencyId = usd.id,
                fromAmount = 20_000L,
            ),
            // Regular USD expense (-50 USD) with original amount in EUR (-42 EUR) -> uses original directly
            sampleEntry(
                id = 3,
                fromAccountId = 2,
                fromCurrencyId = usd.id,
                fromAmount = -5_000L,
                originalCurrencyId = eur.id,
                originalFromAmount = -4_200L,
            ),
            // Excluded account transaction -> ignored in global blotter
            sampleEntry(
                id = 4,
                fromAccountId = 9,
                fromCurrencyId = eur.id,
                fromAmount = -99_999L,
                fromIncludeIntoTotals = false,
            ),
            // Transfer between two included accounts -> ignored in global blotter
            sampleEntry(
                id = 5,
                fromAccountId = 1,
                fromCurrencyId = eur.id,
                fromAmount = -5_000L,
                toAccountId = 2,
                toCurrencyId = usd.id,
                toAmount = 5_500L,
                fromIncludeIntoTotals = true,
                toIncludeIntoTotals = true,
            ),
            // Transfer from excluded EUR account to included CZK account -> counts +2500 CZK (with toAccount EUR side -> +100 EUR)
            sampleEntry(
                id = 6,
                fromAccountId = 9,
                fromCurrencyId = eur.id,
                fromAmount = -10_000L,
                toAccountId = 3,
                toCurrencyId = czk.id,
                toAmount = 250_000L,
                fromIncludeIntoTotals = false,
                toIncludeIntoTotals = true,
            ),
        )

        val breakdown = BlotterRepository.calculateTotalsBreakdown(
            transactions = entries,
            currencies = currencies,
            homeCurrency = eur,
            accountId = null,
        ) { from, to, _ ->
            if (from == usd.id && to == eur.id) 0.9 else null
        }

        // EUR: -10_000 (converted -10_000)
        // CZK: +250_000 (transfer from EUR -10_000, isFromAccount=false -> -fromAmount = +10_000 EUR)
        // USD: +20_000 - 5_000 = +15_000 (converted: +18_000 + -4_200 = +13_800 EUR)
        // Home total = -10_000 + 10_000 + 13_800 = +13_800
        assertEquals(HomeTotalSummary.Value(Money(Amount(13_800L), eur)), breakdown.homeTotal)
        assertEquals(listOf("EUR", "CZK", "USD"), breakdown.entries.map { it.currency.name })

        val eurRow = breakdown.entries[0]
        assertTrue(eurRow.isHomeCurrency)
        assertEquals(Money(Amount(-10_000L), eur), eurRow.total)
        assertEquals(1, eurRow.itemCount)

        val czkRow = breakdown.entries[1]
        assertFalse(czkRow.isHomeCurrency)
        assertEquals(Money(Amount(250_000L), czk), czkRow.total)
        assertEquals(Money(Amount(10_000L), eur), czkRow.convertedTotal)
        assertEquals(1, czkRow.itemCount)

        val usdRow = breakdown.entries[2]
        assertFalse(usdRow.isHomeCurrency)
        assertEquals(Money(Amount(15_000L), usd), usdRow.total)
        assertEquals(Money(Amount(13_800L), eur), usdRow.convertedTotal)
        assertEquals(2, usdRow.itemCount)
    }

    @Test
    fun `global blotter breakdown reports missing exchange rates while keeping native totals`() {
        val entries = listOf(
            sampleEntry(id = 1, fromAccountId = 1, fromCurrencyId = eur.id, fromAmount = 5_000L),
            sampleEntry(id = 2, fromAccountId = 2, fromCurrencyId = usd.id, fromAmount = 10_000L),
            sampleEntry(id = 3, fromAccountId = 3, fromCurrencyId = czk.id, fromAmount = 25_000L),
        )

        val breakdown = BlotterRepository.calculateTotalsBreakdown(
            transactions = entries,
            currencies = currencies,
            homeCurrency = eur,
            accountId = null,
        ) { from, to, _ ->
            if (from == usd.id && to == eur.id) 0.9 else null
        }

        assertEquals(
            HomeTotalSummary.MissingExchangeRates(homeCurrency = eur, missingCurrencies = listOf(czk)),
            breakdown.homeTotal,
        )
        val czkRow = breakdown.entries.first { it.currency.id == czk.id }
        assertEquals(Money(Amount(25_000L), czk), czkRow.total)
        assertNull(czkRow.convertedTotal)

        val usdRow = breakdown.entries.first { it.currency.id == usd.id }
        assertEquals(Money(Amount(9_000L), eur), usdRow.convertedTotal)
    }

    @Test
    fun `account blotter breakdown includes both outgoing and incoming transfers for selected account`() {
        val usdAccountId = AccountId(2)
        val entries = listOf(
            // Outgoing expense on USD account (-40 USD)
            sampleEntry(
                id = 1,
                fromAccountId = 2,
                fromCurrencyId = usd.id,
                fromAmount = -4_000L,
            ),
            // Incoming transfer from EUR account (-100 EUR) into USD account (+110 USD)
            sampleEntry(
                id = 2,
                fromAccountId = 1,
                fromCurrencyId = eur.id,
                fromAmount = -10_000L,
                toAccountId = 2,
                toCurrencyId = usd.id,
                toAmount = 11_000L,
            ),
        )

        val breakdown = BlotterRepository.calculateTotalsBreakdown(
            transactions = entries,
            currencies = currencies,
            homeCurrency = eur,
            accountId = usdAccountId,
        ) { from, to, _ ->
            if (from == usd.id && to == eur.id) 0.9 else null
        }

        assertEquals(1, breakdown.entries.size)
        val usdRow = breakdown.entries.single()
        assertEquals(usd.id, usdRow.currency.id)
        // Native USD sum: -4_000 + 11_000 = +7_000
        assertEquals(Amount(7_000L), usdRow.amount)
        assertEquals(2, usdRow.itemCount)
        // Converted to EUR: (-4_000 * 0.9 = -3_600) + (+10_000 from EUR side of transfer) = +6_400
        assertEquals(Money(Amount(6_400L), eur), usdRow.convertedTotal)
        assertEquals(HomeTotalSummary.Value(Money(Amount(6_400L), eur)), breakdown.homeTotal)
    }

    @Test
    fun `global blotter with only internal transfers returns zero home total and no currency rows`() {
        val entries = listOf(
            sampleEntry(
                id = 1,
                fromAccountId = 1,
                fromCurrencyId = eur.id,
                fromAmount = -5_000L,
                toAccountId = 2,
                toCurrencyId = usd.id,
                toAmount = 5_500L,
                fromIncludeIntoTotals = true,
                toIncludeIntoTotals = true,
            ),
        )

        val breakdown = BlotterRepository.calculateTotalsBreakdown(
            transactions = entries,
            currencies = currencies,
            homeCurrency = eur,
            accountId = null,
        )

        assertTrue(breakdown.entries.isEmpty())
        assertEquals(HomeTotalSummary.Value(Money.zero(eur)), breakdown.homeTotal)
    }

    @Test
    fun `BlotterTotalsNavKey round-trips filter criteria for preset and custom periods`() {
        val presetCriteria = BlotterFilterCriteria(
            period = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
            accountId = AccountId(5),
            currencyId = CurrencyId(2),
            categoryIds = setOf(CategoryId(10), CategoryId(3)),
            payeeIds = setOf(PayeeId(7)),
            tagIds = setOf(TagId(4)),
            noteQuery = "  coffee shop  ",
            statuses = setOf(TransactionStatus.CLEARED, TransactionStatus.PENDING),
        )
        val presetKey = BlotterTotalsNavKey.from(
            criteria = presetCriteria,
            accountTitle = "Main Checking",
            isAccountBlotter = true,
        )
        val restoredPreset = presetKey.toFilterCriteria()
        assertEquals(presetCriteria.copy(noteQuery = "coffee shop"), restoredPreset)
        assertEquals("Main Checking", presetKey.accountTitle)
        assertTrue(presetKey.isAccountBlotter)

        val customCriteria = BlotterFilterCriteria(
            period = BlotterPeriod.Custom(
                startDate = LocalDate(2026, 1, 10),
                endDate = LocalDate(2026, 2, 20),
            ),
        )
        val customKey = BlotterTotalsNavKey.from(customCriteria)
        assertEquals(customCriteria, customKey.toFilterCriteria())
        assertFalse(customKey.isAccountBlotter)
    }

    @Test
    fun `CurrencyTotalsBreakdown toUiState maps values, rates, and missing rate indicators`() {
        val breakdown = CurrencyTotalsBreakdown(
            entries = listOf(
                CurrencyTotalEntry(
                    total = Money(Amount(10_000L), eur),
                    itemCount = 2,
                    isHomeCurrency = true,
                    convertedTotal = Money(Amount(10_000L), eur),
                    exchangeRate = null,
                ),
                CurrencyTotalEntry(
                    total = Money(Amount(-5_000L), usd),
                    itemCount = 1,
                    isHomeCurrency = false,
                    convertedTotal = Money(Amount(-4_500L), eur),
                    exchangeRate = 0.9,
                ),
                CurrencyTotalEntry(
                    total = Money(Amount(2_500L), czk),
                    itemCount = 3,
                    isHomeCurrency = false,
                    convertedTotal = null,
                    exchangeRate = null,
                ),
            ),
            homeTotal = HomeTotalSummary.MissingExchangeRates(
                homeCurrency = eur,
                missingCurrencies = listOf(czk),
            ),
        )

        val uiState = breakdown.toUiState()
        assertFalse(uiState.isLoading)
        assertEquals(
            HomeTotalCardUiModel.MissingRates(homeCurrencyCode = "EUR", missingCurrencyCodes = listOf("CZK")),
            uiState.homeTotal,
        )
        assertEquals(3, uiState.items.size)

        val eurUi = uiState.items[0]
        assertTrue(eurUi.isHomeCurrency)
        assertEquals(AmountSign.POSITIVE, eurUi.amountSign)
        assertNull(eurUi.formattedConvertedAmount)
        assertFalse(eurUi.isMissingExchangeRate)

        val usdUi = uiState.items[1]
        assertFalse(usdUi.isHomeCurrency)
        assertEquals(AmountSign.NEGATIVE, usdUi.amountSign)
        assertNotNull(usdUi.formattedConvertedAmount)
        assertEquals("0.9", usdUi.formattedExchangeRate)
        assertFalse(usdUi.isMissingExchangeRate)

        val czkUi = uiState.items[2]
        assertTrue(czkUi.isMissingExchangeRate)
        assertNull(czkUi.formattedConvertedAmount)
        assertEquals("EUR", czkUi.homeCurrencyCode)
    }

    @Test
    fun `reportsOnly mode excludes non-report accounts and counts transfers into them as expenses`() {
        val entries = listOf(
            // Regular expense on normal account -> included (-100)
            sampleEntry(
                id = 1L,
                fromAccountId = 1L,
                fromCurrencyId = eur.id,
                fromAmount = -100_00L,
                fromIncludeIntoTotals = true,
                fromIncludeIntoReports = true,
            ),
            // Regular expense on report-excluded envelope account -> excluded
            sampleEntry(
                id = 2L,
                fromAccountId = 2L,
                fromCurrencyId = eur.id,
                fromAmount = -40_00L,
                fromIncludeIntoTotals = true,
                fromIncludeIntoReports = false,
            ),
            // Transfer from normal account into report-excluded envelope -> included (-250)
            sampleEntry(
                id = 3L,
                fromAccountId = 1L,
                fromCurrencyId = eur.id,
                fromAmount = -250_00L,
                toAccountId = 2L,
                toCurrencyId = eur.id,
                toAmount = 250_00L,
                fromIncludeIntoTotals = true,
                toIncludeIntoTotals = true,
                fromIncludeIntoReports = true,
                toIncludeIntoReports = false,
            ),
            // Transfer from report-excluded envelope back to normal account -> excluded
            sampleEntry(
                id = 4L,
                fromAccountId = 2L,
                fromCurrencyId = eur.id,
                fromAmount = -50_00L,
                toAccountId = 1L,
                toCurrencyId = eur.id,
                toAmount = 50_00L,
                fromIncludeIntoTotals = true,
                toIncludeIntoTotals = true,
                fromIncludeIntoReports = false,
                toIncludeIntoReports = true,
            ),
            // Normal transfer between two report-included accounts -> excluded
            sampleEntry(
                id = 5L,
                fromAccountId = 1L,
                fromCurrencyId = eur.id,
                fromAmount = -300_00L,
                toAccountId = 3L,
                toCurrencyId = eur.id,
                toAmount = 300_00L,
                fromIncludeIntoTotals = true,
                toIncludeIntoTotals = true,
                fromIncludeIntoReports = true,
                toIncludeIntoReports = true,
            ),
            // Regular expense on account excluded from totals but included in reports -> included (-60)
            sampleEntry(
                id = 6L,
                fromAccountId = 4L,
                fromCurrencyId = eur.id,
                fromAmount = -60_00L,
                fromIncludeIntoTotals = false,
                fromIncludeIntoReports = true,
            ),
        )

        val breakdown = BlotterRepository.calculateTotalsBreakdown(
            transactions = entries,
            currencies = mapOf(eur.id to eur),
            homeCurrency = eur,
            reportsOnly = true,
        )

        assertEquals(HomeTotalSummary.Value(Money(Amount(-410_00L), eur)), breakdown.homeTotal)
        assertEquals(1, breakdown.entries.size)
        assertEquals(3, breakdown.entries.single().itemCount)
    }

    @Test
    fun `convertRowsSum rounds per row and returns null on missing rate`() {
        val t1 = Instant.parse("2025-02-10T10:00:00Z")
        val t2 = Instant.parse("2025-02-11T10:00:00Z")
        val rows = listOf(
            BlotterTotalConversionRow(datetime = t1, nativeCurrencyId = usd.id, nativeAmount = Amount(101L)),
            BlotterTotalConversionRow(datetime = t2, nativeCurrencyId = usd.id, nativeAmount = Amount(101L)),
        )
        val currencies = mapOf(eur.id to eur, usd.id to usd)

        // 101 * 0.5 = 50.5 -> rounds to 51 per row -> 102 (vs (202 * 0.5) = 101 if pre-summed)
        val converted = BlotterRepository.convertRowsSum(
            rows = rows,
            targetCurrencyId = eur.id,
            currencies = currencies,
        ) { from, to, _ ->
            if (from == usd.id && to == eur.id) 0.5 else null
        }
        assertEquals(Amount(102L), converted)

        val missing = BlotterRepository.convertRowsSum(
            rows = rows,
            targetCurrencyId = eur.id,
            currencies = currencies,
        ) { _, _, date ->
            if (date == LocalDate(2025, 2, 10)) 0.5 else null
        }
        assertNull(missing)
    }

    @Test
    fun `assembleTotalsBreakdown combines direct SQL sums with converted foreign rows and preserves missing rates`() {
        val t1 = Instant.parse("2025-02-10T10:00:00Z")
        val currencies = mapOf(eur.id to eur, usd.id to usd, czk.id to czk)
        val summaries = listOf(
            BlotterCurrencyTotalSummaryRow(
                nativeCurrencyId = eur.id,
                itemCount = 3,
                nativeSum = Amount(100_00L),
                directConvertedSum = Amount(100_00L),
                needsConversionCount = 0,
            ),
            // USD has 1 direct-match row (-20 EUR) + 1 row needing conversion (-50 USD @ 0.8 = -40 EUR)
            BlotterCurrencyTotalSummaryRow(
                nativeCurrencyId = usd.id,
                itemCount = 2,
                nativeSum = Amount(-75_00L),
                directConvertedSum = Amount(-20_00L),
                needsConversionCount = 1,
            ),
            // CZK has 1 row needing conversion with missing rate
            BlotterCurrencyTotalSummaryRow(
                nativeCurrencyId = czk.id,
                itemCount = 1,
                nativeSum = Amount(-500_00L),
                directConvertedSum = Amount.ZERO,
                needsConversionCount = 1,
            ),
        )
        val conversionRowsByCurrency = mapOf(
            usd.id to listOf(
                BlotterTotalConversionRow(datetime = t1, nativeCurrencyId = usd.id, nativeAmount = Amount(-50_00L)),
            ),
            czk.id to listOf(
                BlotterTotalConversionRow(datetime = t1, nativeCurrencyId = czk.id, nativeAmount = Amount(-500_00L)),
            ),
        )

        val missingBreakdown = BlotterRepository.assembleTotalsBreakdown(
            summaries = summaries,
            conversionRowsByCurrency = conversionRowsByCurrency,
            currencies = currencies,
            homeCurrency = eur,
        ) { from, to, _ ->
            if (from == usd.id && to == eur.id) 0.8 else null
        }

        val usdEntry = missingBreakdown.entries.first { it.currency.id == usd.id }
        assertEquals(Money(Amount(-75_00L), usd), usdEntry.total)
        assertEquals(Money(Amount(-60_00L), eur), usdEntry.convertedTotal)
        val czkEntry = missingBreakdown.entries.first { it.currency.id == czk.id }
        assertNull(czkEntry.convertedTotal)
        assertEquals(
            HomeTotalSummary.MissingExchangeRates(homeCurrency = eur, missingCurrencies = listOf(czk)),
            missingBreakdown.homeTotal,
        )

        val completeBreakdown = BlotterRepository.assembleTotalsBreakdown(
            summaries = summaries,
            conversionRowsByCurrency = conversionRowsByCurrency,
            currencies = currencies,
            homeCurrency = eur,
        ) { from, to, _ ->
            when {
                from == usd.id && to == eur.id -> 0.8
                from == czk.id && to == eur.id -> 0.04
                else -> null
            }
        }
        // EUR 100 + USD (-20 + -40) + CZK (-20) = +20 EUR
        assertEquals(
            HomeTotalSummary.Value(Money(Amount(20_00L), eur)),
            completeBreakdown.homeTotal,
        )
    }

    private fun sampleEntry(
        id: Long,
        fromAccountId: Long,
        fromCurrencyId: CurrencyId,
        fromAmount: Long,
        toAccountId: Long? = null,
        toCurrencyId: CurrencyId? = null,
        toAmount: Long = 0L,
        originalCurrencyId: CurrencyId? = null,
        originalFromAmount: Long = 0L,
        fromIncludeIntoTotals: Boolean = true,
        toIncludeIntoTotals: Boolean = true,
        fromIncludeIntoReports: Boolean = true,
        toIncludeIntoReports: Boolean = true,
    ): BlotterEntry = BlotterEntry(
        transaction = Transaction(
            id = TransactionId(id),
            fromAccountId = AccountId(fromAccountId),
            toAccountId = toAccountId?.let(::AccountId),
            datetime = Instant.fromEpochMilliseconds(1_740_000_000_000L),
            fromAmount = Amount(fromAmount),
            toAmount = Amount(toAmount),
            originalCurrencyId = originalCurrencyId,
            originalFromAmount = Amount(originalFromAmount),
        ),
        fromAccount = BlotterEntry.Companion.Account(
            title = "Account $fromAccountId",
            currencyId = fromCurrencyId,
            isIncludeIntoTotals = fromIncludeIntoTotals,
            isIncludeIntoReports = fromIncludeIntoReports,
        ),
        toAccount = if (toAccountId != null && toCurrencyId != null) {
            BlotterEntry.Companion.Account(
                title = "Account $toAccountId",
                currencyId = toCurrencyId,
                isIncludeIntoTotals = toIncludeIntoTotals,
                isIncludeIntoReports = toIncludeIntoReports,
            )
        } else {
            null
        },
        category = null,
        tagIdsCsv = null,
        payeeTitle = null,
        fromAccountBalance = null,
        toAccountBalance = null,
    )
}
