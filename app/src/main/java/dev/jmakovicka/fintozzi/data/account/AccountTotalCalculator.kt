package dev.jmakovicka.fintozzi.data.account

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlin.math.roundToLong

sealed interface AccountsTotalResult {
    data object Empty : AccountsTotalResult
    data class Value(val amount: Long, val currency: Currency) : AccountsTotalResult
    data class MissingExchangeRate(
        val homeCurrency: Currency,
        val missingCurrency: Currency,
    ) : AccountsTotalResult
}

object AccountTotalCalculator {

    fun calculateHomeTotal(
        accounts: List<Account>,
        currencies: Map<CurrencyId, Currency>,
        exchangeRates: List<CurrencyExchangeRate>,
    ): AccountsTotalResult {
        if (currencies.isEmpty()) return AccountsTotalResult.Empty

        val includedAccounts = accounts.filter { it.isActive && it.isIncludeIntoTotals }
        val homeCurrency = resolveHomeCurrency(includedAccounts, currencies)
            ?: return AccountsTotalResult.Empty

        if (includedAccounts.isEmpty()) {
            return AccountsTotalResult.Value(amount = 0L, currency = homeCurrency)
        }

        val latestRates = buildLatestRateMap(exchangeRates)
        var total = 0L

        for (account in includedAccounts) {
            if (account.currencyId == homeCurrency.id) {
                total += account.totalAmount
            } else {
                val rate = findLatestRate(latestRates, account.currencyId, homeCurrency.id)
                if (rate == null) {
                    val missingCurrency = currencies[account.currencyId]
                        ?: Currency(
                            id = account.currencyId,
                            name = "#${account.currencyId.value}",
                            title = "#${account.currencyId.value}",
                            symbol = "",
                        )
                    return AccountsTotalResult.MissingExchangeRate(
                        homeCurrency = homeCurrency,
                        missingCurrency = missingCurrency,
                    )
                }
                total += (account.totalAmount * rate).roundToLong()
            }
        }

        return AccountsTotalResult.Value(amount = total, currency = homeCurrency)
    }

    private fun resolveHomeCurrency(
        includedAccounts: List<Account>,
        currencies: Map<CurrencyId, Currency>,
    ): Currency? {
        val defaultCurrency = currencies.values
            .filter { it.isDefault }
            .minWithOrNull(compareBy<Currency> { it.sortOrder }.thenBy { it.id.value })
        if (defaultCurrency != null) return defaultCurrency

        val distinctAccountCurrencies = includedAccounts
            .mapNotNull { currencies[it.currencyId] }
            .distinctBy { it.id }
        if (distinctAccountCurrencies.size == 1) {
            return distinctAccountCurrencies.first()
        }

        return currencies.values
            .minWithOrNull(compareBy<Currency> { it.sortOrder }.thenBy { it.id.value })
    }

    private fun buildLatestRateMap(
        exchangeRates: List<CurrencyExchangeRate>,
    ): Map<Pair<CurrencyId, CurrencyId>, CurrencyExchangeRate> {
        val latest = HashMap<Pair<CurrencyId, CurrencyId>, CurrencyExchangeRate>()
        for (rate in exchangeRates) {
            val key = rate.fromCurrencyId to rate.toCurrencyId
            val existing = latest[key]
            if (existing == null || rate.rateDate > existing.rateDate) {
                latest[key] = rate
            }
        }
        return latest
    }

    private fun findLatestRate(
        latestRates: Map<Pair<CurrencyId, CurrencyId>, CurrencyExchangeRate>,
        from: CurrencyId,
        to: CurrencyId,
    ): Double? {
        val direct = latestRates[from to to]
        val inverse = latestRates[to to from]?.takeIf { it.rate > 0.0 }

        return when {
            direct != null && inverse != null -> {
                if (direct.rateDate >= inverse.rateDate) direct.rate else 1.0 / inverse.rate
            }
            direct != null -> direct.rate
            inverse != null -> 1.0 / inverse.rate
            else -> null
        }
    }
}
