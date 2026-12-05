package dev.jmakovicka.fintozzi.data.totals

import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Money
import dev.jmakovicka.fintozzi.db.entities.sumOfMoney

sealed interface HomeTotalSummary {
    data object Unavailable : HomeTotalSummary

    data class Value(
        val money: Money,
    ) : HomeTotalSummary

    data class MissingExchangeRates(
        val homeCurrency: Currency,
        val missingCurrencies: List<Currency>,
    ) : HomeTotalSummary
}

data class CurrencyTotalEntry(
    val total: Money,
    val itemCount: Int,
    val isHomeCurrency: Boolean,
    val convertedTotal: Money? = null,
    val exchangeRate: Double? = null,
) {
    val currency: Currency get() = total.currency
    val amount: Amount get() = total.amount
}

data class CurrencyTotalsBreakdown(
    val entries: List<CurrencyTotalEntry>,
    val homeTotal: HomeTotalSummary,
) {
    companion object {
        val EMPTY = CurrencyTotalsBreakdown(
            entries = emptyList(),
            homeTotal = HomeTotalSummary.Unavailable,
        )

        fun fallbackCurrency(id: CurrencyId): Currency = Currency(
            id = id,
            name = "#${id.value}",
            title = "#${id.value}",
            symbol = "",
        )

        val ENTRY_COMPARATOR: Comparator<CurrencyTotalEntry> =
            compareByDescending<CurrencyTotalEntry> { it.isHomeCurrency }
                .thenBy { it.currency.name.lowercase() }
                .thenBy { it.currency.id.value }

        fun fromEntries(
            entries: List<CurrencyTotalEntry>,
            homeCurrency: Currency,
        ): CurrencyTotalsBreakdown {
            val sorted = entries.sortedWith(ENTRY_COMPARATOR)
            val missingCurrencies = sorted
                .filter { !it.isHomeCurrency && it.convertedTotal == null }
                .map { it.currency }

            val homeTotal = if (missingCurrencies.isNotEmpty()) {
                HomeTotalSummary.MissingExchangeRates(
                    homeCurrency = homeCurrency,
                    missingCurrencies = missingCurrencies,
                )
            } else {
                HomeTotalSummary.Value(
                    money = sorted.sumOfMoney(homeCurrency) {
                        it.convertedTotal ?: Money.zero(homeCurrency)
                    },
                )
            }

            return CurrencyTotalsBreakdown(
                entries = sorted,
                homeTotal = homeTotal,
            )
        }
    }
}
