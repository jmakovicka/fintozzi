package dev.jmakovicka.fintozzi.data.reports

import dev.jmakovicka.fintozzi.data.totals.TotalsCalculatorUtils
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.RunningBalance
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import java.util.SortedMap
import kotlin.math.roundToLong

object TotalsTimeSeriesCalculator {

    private data class RatePair(
        val from: CurrencyId,
        val to: CurrencyId,
    )

    /**
     * Includes active accounts marked [Account.isIncludeIntoTotals], plus closed accounts marked
     * [Account.isIncludeIntoTotals] whose current balance is zero so historical net worth stays
     * continuous across account transfers/closures without disagreeing with today's active total.
     */
    fun isIncludedInNetWorth(account: Account): Boolean =
        account.isIncludeIntoTotals && (account.isActive || account.totalAmount == 0L)

    fun buildSampleDates(
        range: TotalsTimeRange,
        earliestDate: LocalDate?,
        today: LocalDate,
    ): List<LocalDate> {
        val rawStart = when (range) {
            TotalsTimeRange.ONE_MONTH -> today.minus(1, DateTimeUnit.MONTH)
            TotalsTimeRange.THREE_MONTHS -> today.minus(3, DateTimeUnit.MONTH)
            TotalsTimeRange.SIX_MONTHS -> today.minus(6, DateTimeUnit.MONTH)
            TotalsTimeRange.ONE_YEAR -> today.minus(1, DateTimeUnit.YEAR)
            TotalsTimeRange.FIVE_YEARS -> today.minus(5, DateTimeUnit.YEAR)
            TotalsTimeRange.ALL -> earliestDate ?: today.minus(1, DateTimeUnit.MONTH)
        }
        val startDate = if (rawStart > today) today else rawStart
        val spanDays = startDate.daysUntil(today)
        if (spanDays <= 0) return listOf(today)

        val dates = ArrayList<LocalDate>()
        when {
            spanDays <= 45 -> {
                var current = startDate
                while (current < today) {
                    dates.add(current)
                    current = current.plus(1, DateTimeUnit.DAY)
                }
            }
            spanDays <= 110 -> {
                var current = startDate
                while (current < today) {
                    dates.add(current)
                    current = current.plus(3, DateTimeUnit.DAY)
                }
            }
            spanDays <= 400 -> {
                var current = startDate
                while (current < today) {
                    dates.add(current)
                    current = current.plus(7, DateTimeUnit.DAY)
                }
            }
            else -> {
                dates.add(startDate)
                val totalMonthsApprox = (spanDays / 30).coerceAtLeast(1)
                val monthStep = when {
                    totalMonthsApprox > 240 -> 3
                    totalMonthsApprox > 140 -> 2
                    else -> 1
                }
                var monthEnd = lastDayOfMonth(startDate)
                if (monthEnd == startDate) {
                    monthEnd = lastDayOfMonth(firstDayOfNextMonth(startDate, monthStep))
                }
                while (monthEnd < today) {
                    dates.add(monthEnd)
                    monthEnd = lastDayOfMonth(firstDayOfNextMonth(monthEnd, monthStep))
                }
            }
        }

        if (dates.lastOrNull() != today) {
            dates.add(today)
        }
        return dates
    }

    internal fun sampleAccountBalances(
        orderedEntries: List<RunningBalance>,
        sampleDates: List<LocalDate>,
        timeZone: TimeZone,
    ): LongArray {
        val result = LongArray(sampleDates.size)
        if (orderedEntries.isEmpty() || sampleDates.isEmpty()) return result

        var entryIndex = 0
        var currentBalance = 0L
        val entryCount = orderedEntries.size

        for (i in sampleDates.indices) {
            val cutoffExclusive = sampleDates[i]
                .plus(1, DateTimeUnit.DAY)
                .atStartOfDayIn(timeZone)
            while (entryIndex < entryCount && orderedEntries[entryIndex].datetime < cutoffExclusive) {
                currentBalance = orderedEntries[entryIndex].balance
                entryIndex += 1
            }
            result[i] = currentBalance
        }
        return result
    }

    fun buildTotalNetWorthChart(
        accounts: List<Account>,
        runningBalances: List<RunningBalance>,
        currencies: Map<CurrencyId, Currency>,
        exchangeRates: List<CurrencyExchangeRate>,
        range: TotalsTimeRange,
        today: LocalDate,
        timeZone: TimeZone,
    ): TotalsChartData {
        val includedAccounts = accounts.filter(::isIncludedInNetWorth)
        val homeCurrency = TotalsCalculatorUtils.resolveHomeCurrency(
            currencies = currencies,
            preferredCurrencies = includedAccounts.mapNotNull { currencies[it.currencyId] },
        ) ?: return TotalsChartData.empty(
            selection = TotalsSeriesSelection.TotalNetWorth,
            range = range,
        )

        val includedIds = includedAccounts.mapTo(HashSet(includedAccounts.size)) { it.id }
        val entriesByAccount = HashMap<AccountId, MutableList<RunningBalance>>(includedAccounts.size)
        var earliestDate: LocalDate? = null

        for (entry in runningBalances) {
            if (entry.accountId !in includedIds) continue
            entriesByAccount.getOrPut(entry.accountId) { ArrayList() }.add(entry)
            val entryDate = entry.datetime.toLocalDateTime(timeZone).date
            if (earliestDate == null || entryDate < earliestDate) {
                earliestDate = entryDate
            }
        }

        if (entriesByAccount.isEmpty()) {
            return TotalsChartData(
                selection = TotalsSeriesSelection.TotalNetWorth,
                range = range,
                currency = homeCurrency,
                points = emptyList(),
                currentAmount = 0L,
                startAmount = 0L,
                hasMissingExchangeRates = false,
                includedAccountCount = includedAccounts.count { it.isActive },
            )
        }

        val sampleDates = buildSampleDates(
            range = range,
            earliestDate = earliestDate,
            today = today,
        )
        val rateLookup = buildRateLookup(exchangeRates)
        val totalsBySample = LongArray(sampleDates.size)
        var hasMissingRates = false

        for (account in includedAccounts) {
            val entries = entriesByAccount[account.id] ?: continue
            entries.sortWith(compareBy<RunningBalance> { it.datetime }.thenBy { it.transactionId.value })
            val nativeBalances = sampleAccountBalances(
                orderedEntries = entries,
                sampleDates = sampleDates,
                timeZone = timeZone,
            )

            if (account.currencyId == homeCurrency.id) {
                for (i in sampleDates.indices) {
                    totalsBySample[i] += nativeBalances[i]
                }
            } else {
                for (i in sampleDates.indices) {
                    val nativeAmount = nativeBalances[i]
                    if (nativeAmount == 0L) continue
                    val rate = lookupHistoricalRate(
                        fromCurrencyId = account.currencyId,
                        toCurrencyId = homeCurrency.id,
                        date = sampleDates[i],
                        rateLookup = rateLookup,
                    )
                    if (rate == null) {
                        hasMissingRates = true
                    } else {
                        totalsBySample[i] += (nativeAmount * rate).roundToLong()
                    }
                }
            }
        }

        val points = sampleDates.indices.map { index ->
            BalancePoint(
                date = sampleDates[index],
                amount = totalsBySample[index],
            )
        }

        return TotalsChartData(
            selection = TotalsSeriesSelection.TotalNetWorth,
            range = range,
            currency = homeCurrency,
            points = points,
            currentAmount = points.lastOrNull()?.amount ?: 0L,
            startAmount = points.firstOrNull()?.amount ?: 0L,
            hasMissingExchangeRates = hasMissingRates,
            includedAccountCount = includedAccounts.count { it.isActive },
        )
    }

    fun buildSingleAccountChart(
        account: Account,
        runningBalances: List<RunningBalance>,
        currency: Currency?,
        range: TotalsTimeRange,
        today: LocalDate,
        timeZone: TimeZone,
    ): TotalsChartData {
        val entries = runningBalances
            .filter { it.accountId == account.id }
            .sortedWith(compareBy<RunningBalance> { it.datetime }.thenBy { it.transactionId.value })

        if (entries.isEmpty()) {
            return TotalsChartData(
                selection = TotalsSeriesSelection.SingleAccount(account.id),
                range = range,
                currency = currency,
                points = emptyList(),
                currentAmount = account.totalAmount,
                startAmount = account.totalAmount,
                hasMissingExchangeRates = false,
                includedAccountCount = 1,
            )
        }

        val earliestDate = entries.first().datetime.toLocalDateTime(timeZone).date
        val sampleDates = buildSampleDates(
            range = range,
            earliestDate = earliestDate,
            today = today,
        )
        val balances = sampleAccountBalances(
            orderedEntries = entries,
            sampleDates = sampleDates,
            timeZone = timeZone,
        )
        val points = sampleDates.indices.map { index ->
            BalancePoint(
                date = sampleDates[index],
                amount = balances[index],
            )
        }

        return TotalsChartData(
            selection = TotalsSeriesSelection.SingleAccount(account.id),
            range = range,
            currency = currency,
            points = points,
            currentAmount = points.lastOrNull()?.amount ?: account.totalAmount,
            startAmount = points.firstOrNull()?.amount ?: account.totalAmount,
            hasMissingExchangeRates = false,
            includedAccountCount = 1,
        )
    }

    private fun buildRateLookup(
        exchangeRates: List<CurrencyExchangeRate>,
    ): Map<RatePair, SortedMap<LocalDate, Double>> {
        val map = HashMap<RatePair, SortedMap<LocalDate, Double>>()
        for (rate in exchangeRates) {
            if (!rate.rate.isFinite() || rate.rate <= 0.0) continue
            val pair = RatePair(from = rate.fromCurrencyId, to = rate.toCurrencyId)
            map.getOrPut(pair) { sortedMapOf() }[rate.rateDate] = rate.rate
        }
        return map
    }

    private fun lookupHistoricalRate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
        date: LocalDate,
        rateLookup: Map<RatePair, SortedMap<LocalDate, Double>>,
    ): Double? {
        if (fromCurrencyId == toCurrencyId) return 1.0
        val nextDay = date.plus(1, DateTimeUnit.DAY)

        val directMap = rateLookup[RatePair(fromCurrencyId, toCurrencyId)]
        val directDate = directMap?.headMap(nextDay)?.keys?.lastOrNull()
        val directRate = directDate?.let { directMap[it] }

        val inverseMap = rateLookup[RatePair(toCurrencyId, fromCurrencyId)]
        val inverseDate = inverseMap?.headMap(nextDay)?.keys?.lastOrNull()
        val inverseRate = inverseDate?.let { inverseMap[it] }

        TotalsCalculatorUtils.selectValidRate(
            directRate = directRate,
            directDate = directDate,
            inverseRate = inverseRate,
            inverseDate = inverseDate,
        )?.let { return it }

        // If `date` predates the first recorded rate, fall back to the earliest known rate
        // so foreign-currency balances don't drop artificially to zero before the first rate entry.
        val earliestDirectDate = directMap?.keys?.firstOrNull()
        val earliestDirectRate = earliestDirectDate?.let { directMap[it] }
        val earliestInverseDate = inverseMap?.keys?.firstOrNull()
        val earliestInverseRate = earliestInverseDate?.let { inverseMap[it] }

        return when {
            earliestDirectRate != null && earliestInverseRate != null -> {
                if (earliestDirectDate <= earliestInverseDate) {
                    earliestDirectRate
                } else {
                    1.0 / earliestInverseRate
                }
            }
            earliestDirectRate != null -> earliestDirectRate
            earliestInverseRate != null -> 1.0 / earliestInverseRate
            else -> null
        }
    }

    private fun firstDayOfNextMonth(date: LocalDate, months: Int): LocalDate {
        val firstOfCurrent = LocalDate(date.year, date.month, 1)
        return firstOfCurrent.plus(months, DateTimeUnit.MONTH)
    }

    private fun lastDayOfMonth(date: LocalDate): LocalDate =
        firstDayOfNextMonth(date, 1).minus(1, DateTimeUnit.DAY)
}
