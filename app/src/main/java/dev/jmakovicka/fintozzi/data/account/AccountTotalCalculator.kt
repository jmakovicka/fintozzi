package dev.jmakovicka.fintozzi.data.account

import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalsBreakdown
import dev.jmakovicka.fintozzi.data.totals.TotalsCalculatorUtils
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId

sealed interface AccountsTotalResult {
    data object Empty : AccountsTotalResult
    data class Value(val amount: Amount, val currency: Currency) : AccountsTotalResult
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
        val homeCurrency = TotalsCalculatorUtils.resolveHomeCurrency(
            currencies = currencies,
            preferredCurrencies = includedAccounts.mapNotNull { currencies[it.currencyId] },
        ) ?: return AccountsTotalResult.Empty

        if (includedAccounts.isEmpty()) {
            return AccountsTotalResult.Value(amount = Amount.ZERO, currency = homeCurrency)
        }

        val latestRates = TotalsCalculatorUtils.buildLatestRateMap(exchangeRates)
        var total = Amount.ZERO

        for (account in includedAccounts) {
            if (account.currencyId == homeCurrency.id) {
                total += account.totalAmount
            } else {
                val rate = TotalsCalculatorUtils.findLatestRate(latestRates, account.currencyId, homeCurrency.id)
                if (rate == null) {
                    val missingCurrency = currencies[account.currencyId]
                        ?: CurrencyTotalsBreakdown.fallbackCurrency(account.currencyId)
                    return AccountsTotalResult.MissingExchangeRate(
                        homeCurrency = homeCurrency,
                        missingCurrency = missingCurrency,
                    )
                }
                total += ExchangeRateMath.convertAmount(
                    fromAmount = account.totalAmount,
                    rate = rate,
                    fromCurrency = currencies[account.currencyId],
                    toCurrency = homeCurrency,
                )
            }
        }

        return AccountsTotalResult.Value(amount = total, currency = homeCurrency)
    }

    fun calculateTotalsBreakdown(
        accounts: List<Account>,
        currencies: Map<CurrencyId, Currency>,
        exchangeRates: List<CurrencyExchangeRate>,
    ): CurrencyTotalsBreakdown {
        if (currencies.isEmpty()) return CurrencyTotalsBreakdown.EMPTY

        val includedAccounts = accounts.filter { it.isActive && it.isIncludeIntoTotals }
        val homeCurrency = TotalsCalculatorUtils.resolveHomeCurrency(
            currencies = currencies,
            preferredCurrencies = includedAccounts.mapNotNull { currencies[it.currencyId] },
        ) ?: return CurrencyTotalsBreakdown.EMPTY

        return TotalsCalculatorUtils.calculateTotalsBreakdown(
            items = includedAccounts,
            currencies = currencies,
            exchangeRates = exchangeRates,
            homeCurrency = homeCurrency,
            currencyIdSelector = { it.currencyId },
            amountSelector = { it.totalAmount },
        )
    }
}
