package dev.jmakovicka.fintozzi.data.totals

import dev.jmakovicka.fintozzi.db.dao.ExchangeRateByDate
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import java.util.SortedMap

/**
 * In-memory index of historical exchange rates keyed by `(from, to)` currency pair and date.
 */
class HistoricalRateTable private constructor(
    private val ratesByPair: Map<Pair<CurrencyId, CurrencyId>, SortedMap<LocalDate, Double>>,
) {
    /**
     * Resolves the effective rate from [fromCurrencyId] to [toCurrencyId] on or before [date],
     * considering both direct and reciprocal entries and preferring the most recent valid rate.
     *
     * When [fallbackToEarliest] is `true` and [date] predates all recorded rates for the pair,
     * falls back to the earliest valid rate on record.
     */
    fun findRate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
        date: LocalDate,
        fallbackToEarliest: Boolean = false,
    ): Double? {
        if (fromCurrencyId == toCurrencyId) return 1.0
        val nextDay = date.plus(1, DateTimeUnit.DAY)

        val directMap = ratesByPair[fromCurrencyId to toCurrencyId]
        val directDate = directMap?.headMap(nextDay)?.keys?.lastOrNull()
        val directRate = directDate?.let { directMap[it] }

        val inverseMap = ratesByPair[toCurrencyId to fromCurrencyId]
        val inverseDate = inverseMap?.headMap(nextDay)?.keys?.lastOrNull()
        val inverseRate = inverseDate?.let { inverseMap[it] }

        TotalsCalculatorUtils.selectValidRate(
            directRate = directRate,
            directDate = directDate,
            inverseRate = inverseRate,
            inverseDate = inverseDate,
        )?.let { return it }

        if (!fallbackToEarliest) return null

        val earliestDirectDate = directMap?.keys?.firstOrNull()
        val earliestDirectRate = earliestDirectDate?.let { directMap[it] }
        val earliestInverseDate = inverseMap?.keys?.firstOrNull()
        val earliestInverseRate = earliestInverseDate?.let { inverseMap[it] }

        return TotalsCalculatorUtils.selectValidRate(
            directRate = earliestDirectRate,
            directDate = earliestDirectDate,
            inverseRate = earliestInverseRate,
            inverseDate = earliestInverseDate,
            preferEarlier = true,
        )
    }

    companion object {
        val EMPTY: HistoricalRateTable = HistoricalRateTable(emptyMap())

        fun fromRates(exchangeRates: Iterable<CurrencyExchangeRate>): HistoricalRateTable {
            val map = HashMap<Pair<CurrencyId, CurrencyId>, SortedMap<LocalDate, Double>>()
            for (rate in exchangeRates) {
                if (!rate.rate.isFinite() || rate.rate <= 0.0) continue
                map.getOrPut(rate.fromCurrencyId to rate.toCurrencyId) { sortedMapOf() }[rate.rateDate] =
                    rate.rate
            }
            return HistoricalRateTable(map)
        }

        /**
         * Builds a [HistoricalRateTable] by batch-loading direct and reciprocal rates up to the
         * maximum date required for each `(from, to)` pair in [maxDateByPair].
         */
        suspend fun loadForPairs(
            maxDateByPair: Map<Pair<CurrencyId, CurrencyId>, LocalDate>,
            fetchRatesUpTo: suspend (
                fromCurrencyId: CurrencyId,
                toCurrencyId: CurrencyId,
                endRateDate: LocalDate,
            ) -> List<ExchangeRateByDate>,
        ): HistoricalRateTable {
            if (maxDateByPair.isEmpty()) return EMPTY

            val directedMaxDate = HashMap<Pair<CurrencyId, CurrencyId>, LocalDate>()
            for ((pair, maxDate) in maxDateByPair) {
                val (from, to) = pair
                if (from == to) continue
                directedMaxDate.mergeMax(from to to, maxDate)
                directedMaxDate.mergeMax(to to from, maxDate)
            }

            val map = HashMap<Pair<CurrencyId, CurrencyId>, SortedMap<LocalDate, Double>>()
            for ((pair, maxDate) in directedMaxDate) {
                val rates = fetchRatesUpTo(pair.first, pair.second, maxDate)
                if (rates.isEmpty()) continue
                val dateMap = sortedMapOf<LocalDate, Double>()
                for (entry in rates) {
                    if (entry.rate.isFinite() && entry.rate > 0.0) {
                        dateMap[entry.rateDate] = entry.rate
                    }
                }
                if (dateMap.isNotEmpty()) {
                    map[pair] = dateMap
                }
            }
            return HistoricalRateTable(map)
        }

        private fun MutableMap<Pair<CurrencyId, CurrencyId>, LocalDate>.mergeMax(
            key: Pair<CurrencyId, CurrencyId>,
            date: LocalDate,
        ) {
            val existing = this[key]
            if (existing == null || date > existing) {
                this[key] = date
            }
        }
    }
}
