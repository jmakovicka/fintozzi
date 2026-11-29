package dev.jmakovicka.fintozzi.data.totals

import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.sumOfAmount
import kotlinx.datetime.LocalDate

object TotalsCalculatorUtils {

    private val CURRENCY_ORDER: Comparator<Currency> =
        compareBy<Currency> { it.sortOrder }.thenBy { it.id.value }

    fun findDefaultCurrency(currencies: Map<CurrencyId, Currency>): Currency? =
        currencies.values
            .filter { it.isDefault }
            .minWithOrNull(CURRENCY_ORDER)

    fun resolveHomeCurrency(
        currencies: Map<CurrencyId, Currency>,
        preferredCurrencies: Collection<Currency> = emptyList(),
        fallbackCurrency: Currency? = null,
    ): Currency? {
        findDefaultCurrency(currencies)?.let { return it }

        val distinctPreferred = preferredCurrencies.distinctBy { it.id }
        if (distinctPreferred.size == 1) {
            return distinctPreferred.first()
        }

        fallbackCurrency?.let { return it }

        return currencies.values.minWithOrNull(CURRENCY_ORDER)
    }

    fun buildLatestRateMap(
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

    fun findLatestRate(
        latestRates: Map<Pair<CurrencyId, CurrencyId>, CurrencyExchangeRate>,
        from: CurrencyId,
        to: CurrencyId,
        viaCurrencyId: CurrencyId? = null,
    ): Double? {
        if (from == to) return 1.0
        findDirectOrInverseLatestRate(latestRates, from, to)?.let { return it }
        if (viaCurrencyId != null && viaCurrencyId != from && viaCurrencyId != to) {
            val toVia = findDirectOrInverseLatestRate(latestRates, from, viaCurrencyId) ?: return null
            val fromVia = findDirectOrInverseLatestRate(latestRates, viaCurrencyId, to) ?: return null
            return (toVia * fromVia).takeIf { it.isFinite() && it > 0.0 }
        }
        return null
    }

    private fun findDirectOrInverseLatestRate(
        latestRates: Map<Pair<CurrencyId, CurrencyId>, CurrencyExchangeRate>,
        from: CurrencyId,
        to: CurrencyId,
    ): Double? {
        val direct = latestRates[from to to]
        val inverse = latestRates[to to from]
        return selectValidRate(
            directRate = direct?.rate,
            directDate = direct?.rateDate,
            inverseRate = inverse?.rate,
            inverseDate = inverse?.rateDate,
        )
    }

    fun selectValidRate(
        directRate: Double?,
        directDate: LocalDate?,
        inverseRate: Double?,
        inverseDate: LocalDate?,
        preferEarlier: Boolean = false,
    ): Double? {
        val validDirect = directRate?.takeIf { it.isFinite() && it > 0.0 }
        val validReciprocal = inverseRate
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?.let { 1.0 / it }
            ?.takeIf { it.isFinite() && it > 0.0 }

        return when {
            validDirect != null && validReciprocal != null -> {
                val useDirect = when {
                    directDate == null || inverseDate == null -> true
                    preferEarlier -> directDate <= inverseDate
                    else -> directDate >= inverseDate
                }
                if (useDirect) validDirect else validReciprocal
            }
            validDirect != null -> validDirect
            validReciprocal != null -> validReciprocal
            else -> null
        }
    }

    fun <T> calculateTotalsBreakdown(
        items: List<T>,
        currencies: Map<CurrencyId, Currency>,
        exchangeRates: List<CurrencyExchangeRate>,
        homeCurrency: Currency,
        currencyIdSelector: (T) -> CurrencyId,
        amountSelector: (T) -> Amount,
        fallbackCurrencyProvider: (CurrencyId, List<T>) -> Currency = { id, _ ->
            CurrencyTotalsBreakdown.fallbackCurrency(id)
        },
    ): CurrencyTotalsBreakdown {
        if (items.isEmpty()) {
            return CurrencyTotalsBreakdown(
                entries = emptyList(),
                homeTotal = HomeTotalSummary.Value(amount = Amount.ZERO, currency = homeCurrency),
            )
        }

        val latestRates = buildLatestRateMap(exchangeRates)
        val entries = items
            .groupBy(currencyIdSelector)
            .map { (currencyId, group) ->
                val currency = currencies[currencyId]
                    ?: fallbackCurrencyProvider(currencyId, group)
                val nativeAmount = group.sumOfAmount(amountSelector)
                val isHome = currencyId == homeCurrency.id
                if (isHome) {
                    CurrencyTotalEntry(
                        currency = currency,
                        amount = nativeAmount,
                        itemCount = group.size,
                        isHomeCurrency = true,
                        convertedAmount = nativeAmount,
                        exchangeRate = null,
                    )
                } else {
                    val rate = findLatestRate(latestRates, currencyId, homeCurrency.id)
                    val convertedAmount = rate?.let { r ->
                        group.sumOfAmount {
                            ExchangeRateMath.convertAmount(
                                fromAmount = amountSelector(it),
                                rate = r,
                                fromCurrency = currency,
                                toCurrency = homeCurrency,
                            )
                        }
                    }
                    CurrencyTotalEntry(
                        currency = currency,
                        amount = nativeAmount,
                        itemCount = group.size,
                        isHomeCurrency = false,
                        convertedAmount = convertedAmount,
                        exchangeRate = rate,
                    )
                }
            }

        return CurrencyTotalsBreakdown.fromEntries(entries, homeCurrency)
    }
}
