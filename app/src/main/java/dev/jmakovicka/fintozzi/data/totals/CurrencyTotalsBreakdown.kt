package dev.jmakovicka.fintozzi.data.totals

import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId

sealed interface HomeTotalSummary {
    data object Unavailable : HomeTotalSummary

    data class Value(
        val amount: Long,
        val currency: Currency,
    ) : HomeTotalSummary

    data class MissingExchangeRates(
        val homeCurrency: Currency,
        val missingCurrencies: List<Currency>,
    ) : HomeTotalSummary
}

data class CurrencyTotalEntry(
    val currency: Currency,
    val amount: Long,
    val itemCount: Int,
    val isHomeCurrency: Boolean,
    val convertedAmount: Long? = null,
    val exchangeRate: Double? = null,
)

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
    }
}
