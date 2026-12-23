package dev.jmakovicka.fintozzi.data.blotter

import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalsBreakdown
import dev.jmakovicka.fintozzi.data.totals.TotalsCalculatorUtils
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Money
import dev.jmakovicka.fintozzi.db.entities.sumOfAmount
import dev.jmakovicka.fintozzi.db.views.BlotterEntry

sealed interface BlotterSubtotalResult {
    data object Empty : BlotterSubtotalResult
    data class Value(val money: Money) : BlotterSubtotalResult
    data object MissingExchangeRate : BlotterSubtotalResult
}

/**
 * Pure-Kotlin calculator for ad-hoc blotter subtotal selection.
 *
 * - Single-currency selections sum natively in that currency without conversion.
 * - Multi-currency selections convert each currency subtotal to the home currency using the
 *   latest available exchange rates.
 * - Empty selections display `0` in `fallbackCurrencyId` (typically the last tapped row's
 *   currency) or the home currency when available.
 */
object BlotterSubtotalCalculator {

    fun resolveEntryAmount(
        entry: BlotterEntry,
        viewedAccountId: AccountId? = null,
    ): Pair<CurrencyId, Amount> {
        val tx = entry.transaction
        val toAccount = entry.toAccount
        val isIncomingAccountTransfer = viewedAccountId != null &&
            tx.toAccountId == viewedAccountId &&
            tx.fromAccountId != viewedAccountId &&
            toAccount != null
        return if (isIncomingAccountTransfer) {
            toAccount.currencyId to tx.toAmount
        } else {
            entry.fromAccount.currencyId to tx.fromAmount
        }
    }

    fun calculate(
        entries: List<BlotterEntry>,
        currencies: Map<CurrencyId, Currency>,
        exchangeRates: List<CurrencyExchangeRate>,
        viewedAccountId: AccountId? = null,
        fallbackCurrencyId: CurrencyId? = null,
    ): BlotterSubtotalResult {
        if (entries.isEmpty()) {
            val fallbackCurrency = fallbackCurrencyId?.let { currencies[it] }
                ?: TotalsCalculatorUtils.resolveHomeCurrency(currencies)
                ?: fallbackCurrencyId?.let(CurrencyTotalsBreakdown::fallbackCurrency)
            return if (fallbackCurrency != null) {
                BlotterSubtotalResult.Value(Money.zero(fallbackCurrency))
            } else {
                BlotterSubtotalResult.Empty
            }
        }

        val sumsByCurrency = entries
            .map { resolveEntryAmount(it, viewedAccountId) }
            .groupBy(
                keySelector = { it.first },
                valueTransform = { it.second },
            )
            .mapValues { (_, amounts) -> amounts.sumOfAmount { it } }

        if (sumsByCurrency.size == 1) {
            val (currencyId, totalAmount) = sumsByCurrency.entries.single()
            val currency = currencies[currencyId] ?: CurrencyTotalsBreakdown.fallbackCurrency(currencyId)
            return BlotterSubtotalResult.Value(Money(totalAmount, currency))
        }

        val homeCurrency = TotalsCalculatorUtils.resolveHomeCurrency(currencies)
            ?: return BlotterSubtotalResult.MissingExchangeRate
        val latestRates = TotalsCalculatorUtils.buildLatestRateMap(exchangeRates)

        var homeSum = Amount.ZERO
        for ((currencyId, nativeAmount) in sumsByCurrency) {
            if (currencyId == homeCurrency.id) {
                homeSum += nativeAmount
            } else {
                val fromCurrency = currencies[currencyId] ?: CurrencyTotalsBreakdown.fallbackCurrency(currencyId)
                val rate = TotalsCalculatorUtils.findLatestRate(
                    latestRates = latestRates,
                    from = currencyId,
                    to = homeCurrency.id,
                    viaCurrencyId = homeCurrency.id,
                ) ?: return BlotterSubtotalResult.MissingExchangeRate
                val converted = ExchangeRateMath.convert(
                    from = Money(nativeAmount, fromCurrency),
                    toCurrency = homeCurrency,
                    rate = rate,
                )
                homeSum += converted.amount
            }
        }

        return BlotterSubtotalResult.Value(Money(homeSum, homeCurrency))
    }
}
