package dev.jmakovicka.fintozzi.data.currency

import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

/**
 * Resolved exchange rate for a directed currency pair ([fromCurrencyId] -> [toCurrencyId]) on a
 * single calendar date.
 */
data class ExchangeRateEntry(
    val fromCurrencyId: CurrencyId,
    val toCurrencyId: CurrencyId,
    val rateDate: LocalDate,
    val rate: Double,
    val updateDatetime: Instant? = null,
)

/**
 * Pure-Kotlin helpers for resolving bidirectional exchange rate rows and managing currency pair
 * selection in the Exchange Rates editor.
 */
object ExchangeRatePairHelper {

    fun isValidRate(rate: Double): Boolean {
        if (!rate.isFinite() || rate <= 0.0) return false
        val reciprocal = 1.0 / rate
        return reciprocal.isFinite() && reciprocal > 0.0
    }

    /**
     * Resolves a list of raw [CurrencyExchangeRate] rows (which may contain both direct and
     * reciprocal rows for the same date, or only one direction from an older backup) into a
     * deduplicated history ordered by [LocalDate] descending for [fromCurrencyId] ->
     * [toCurrencyId].
     *
     * When both directions exist on a date, the direct row is preferred to avoid floating-point
     * round-trip drift.
     */
    fun resolvePairHistory(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
        rawRates: List<CurrencyExchangeRate>,
    ): List<ExchangeRateEntry> {
        if (fromCurrencyId == toCurrencyId || rawRates.isEmpty()) return emptyList()

        val directByDate = HashMap<LocalDate, CurrencyExchangeRate>()
        val inverseByDate = HashMap<LocalDate, CurrencyExchangeRate>()

        for (row in rawRates) {
            if (!isValidRate(row.rate)) continue
            when {
                row.fromCurrencyId == fromCurrencyId && row.toCurrencyId == toCurrencyId -> {
                    directByDate[row.rateDate] = row
                }
                row.fromCurrencyId == toCurrencyId && row.toCurrencyId == fromCurrencyId -> {
                    inverseByDate[row.rateDate] = row
                }
            }
        }

        val allDates = (directByDate.keys + inverseByDate.keys).sortedDescending()
        return allDates.mapNotNull { date ->
            val direct = directByDate[date]
            if (direct != null) {
                ExchangeRateEntry(
                    fromCurrencyId = fromCurrencyId,
                    toCurrencyId = toCurrencyId,
                    rateDate = date,
                    rate = direct.rate,
                    updateDatetime = direct.updateDatetime,
                )
            } else {
                val inverse = inverseByDate[date] ?: return@mapNotNull null
                val inverted = 1.0 / inverse.rate
                if (!isValidRate(inverted)) return@mapNotNull null
                ExchangeRateEntry(
                    fromCurrencyId = fromCurrencyId,
                    toCurrencyId = toCurrencyId,
                    rateDate = date,
                    rate = inverted,
                    updateDatetime = inverse.updateDatetime,
                )
            }
        }
    }

    /**
     * Resolves the rate for [fromCurrencyId] -> [toCurrencyId] from rows belonging to a single
     * date, preferring the direct row over the reciprocal.
     */
    fun resolveRateForDate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
        rowsOnDate: List<CurrencyExchangeRate>,
    ): Double? {
        if (fromCurrencyId == toCurrencyId || rowsOnDate.isEmpty()) return null
        val direct = rowsOnDate.firstOrNull {
            it.fromCurrencyId == fromCurrencyId &&
                it.toCurrencyId == toCurrencyId &&
                isValidRate(it.rate)
        }
        if (direct != null) return direct.rate

        val inverse = rowsOnDate.firstOrNull {
            it.fromCurrencyId == toCurrencyId &&
                it.toCurrencyId == fromCurrencyId &&
                isValidRate(it.rate)
        } ?: return null

        val inverted = 1.0 / inverse.rate
        return inverted.takeIf(::isValidRate)
    }

    /**
     * Validates a persisted `(fromId, toId)` pair read from preferences, returning `null` if
     * either ID is missing, non-positive, or identical to the other.
     */
    fun parsePersistedPair(
        fromCurrencyId: Long?,
        toCurrencyId: Long?,
    ): Pair<CurrencyId, CurrencyId>? {
        if (fromCurrencyId == null || toCurrencyId == null) return null
        if (fromCurrencyId <= 0L || toCurrencyId <= 0L || fromCurrencyId == toCurrencyId) return null
        return CurrencyId(fromCurrencyId) to CurrencyId(toCurrencyId)
    }

    /**
     * Resolves a valid distinct `(fromId, toId)` pair from [currencies], preserving valid
     * existing selections. Defaults `from` to the home currency (or first currency) and `to` to
     * the first other currency, matching Financisto's `ExchangeRatesListActivity`.
     */
    fun resolveInitialPair(
        currencies: List<Currency>,
        currentFromId: CurrencyId?,
        currentToId: CurrencyId?,
    ): Pair<CurrencyId, CurrencyId>? {
        if (currencies.size < 2) return null
        val availableIds = currencies.mapTo(HashSet(currencies.size)) { it.id }

        val fromId = when {
            currentFromId != null && currentFromId in availableIds -> currentFromId
            else -> currencies.firstOrNull { it.isDefault }?.id ?: currencies.first().id
        }

        val toId = when {
            currentToId != null && currentToId in availableIds && currentToId != fromId -> currentToId
            else -> currencies.firstOrNull { it.id != fromId }?.id ?: return null
        }

        return fromId to toId
    }

    /**
     * Updates the `From` currency; if [newFromId] matches [currentToId], swaps the pair so the
     * two currencies always remain distinct (mirroring Financisto's `lastSelectedCurrencyId`).
     */
    fun selectFromCurrency(
        currencies: List<Currency>,
        newFromId: CurrencyId,
        currentFromId: CurrencyId?,
        currentToId: CurrencyId?,
    ): Pair<CurrencyId, CurrencyId>? {
        if (currencies.size < 2) return null
        val availableIds = currencies.mapTo(HashSet(currencies.size)) { it.id }
        if (newFromId !in availableIds) return resolveInitialPair(currencies, currentFromId, currentToId)

        val nextToId = when {
            newFromId == currentToId && currentFromId != null && currentFromId in availableIds && currentFromId != newFromId ->
                currentFromId
            currentToId != null && currentToId in availableIds && currentToId != newFromId ->
                currentToId
            else -> currencies.firstOrNull { it.id != newFromId }?.id ?: return null
        }
        return newFromId to nextToId
    }

    /**
     * Updates the `To` currency; if [newToId] matches [currentFromId], swaps the pair so the two
     * currencies always remain distinct.
     */
    fun selectToCurrency(
        currencies: List<Currency>,
        newToId: CurrencyId,
        currentFromId: CurrencyId?,
        currentToId: CurrencyId?,
    ): Pair<CurrencyId, CurrencyId>? {
        if (currencies.size < 2) return null
        val availableIds = currencies.mapTo(HashSet(currencies.size)) { it.id }
        if (newToId !in availableIds) return resolveInitialPair(currencies, currentFromId, currentToId)

        val nextFromId = when {
            newToId == currentFromId && currentToId != null && currentToId in availableIds && currentToId != newToId ->
                currentToId
            currentFromId != null && currentFromId in availableIds && currentFromId != newToId ->
                currentFromId
            else -> currencies.firstOrNull { it.id != newToId }?.id ?: return null
        }
        return nextFromId to newToId
    }

    fun flipPair(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
    ): Pair<CurrencyId, CurrencyId> = toCurrencyId to fromCurrencyId
}
