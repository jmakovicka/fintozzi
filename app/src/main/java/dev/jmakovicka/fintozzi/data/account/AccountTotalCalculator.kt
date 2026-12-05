package dev.jmakovicka.fintozzi.data.account

import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalsBreakdown
import dev.jmakovicka.fintozzi.data.totals.TotalsCalculatorUtils
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Money

sealed interface AccountsTotalResult {
    data object Empty : AccountsTotalResult
    data class Value(val money: Money) : AccountsTotalResult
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
            return AccountsTotalResult.Value(Money.zero(homeCurrency))
        }

        val latestRates = TotalsCalculatorUtils.buildLatestRateMap(exchangeRates)
        var total = Money.zero(homeCurrency)

        for (account in includedAccounts) {
            if (account.currencyId == homeCurrency.id) {
                total += Money(account.totalAmount, homeCurrency)
            } else {
                val accountCurrency = currencies[account.currencyId]
                    ?: CurrencyTotalsBreakdown.fallbackCurrency(account.currencyId)
                val rate = TotalsCalculatorUtils.findLatestRate(latestRates, account.currencyId, homeCurrency.id)
                    ?: return AccountsTotalResult.MissingExchangeRate(
                        homeCurrency = homeCurrency,
                        missingCurrency = accountCurrency,
                    )
                total += ExchangeRateMath.convert(
                    from = Money(account.totalAmount, accountCurrency),
                    toCurrency = homeCurrency,
                    rate = rate,
                )
            }
        }

        return AccountsTotalResult.Value(total)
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
