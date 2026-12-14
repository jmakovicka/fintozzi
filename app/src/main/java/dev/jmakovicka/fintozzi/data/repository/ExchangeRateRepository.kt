package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import dev.jmakovicka.fintozzi.data.currency.ExchangeRateEntry
import dev.jmakovicka.fintozzi.data.currency.ExchangeRatePairHelper
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.CurrencyDao
import dev.jmakovicka.fintozzi.db.dao.CurrencyExchangeRateDao
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

@Singleton
class ExchangeRateRepository @Inject constructor(
    private val database: MainDatabase,
    private val currencyDao: CurrencyDao,
    private val exchangeRateDao: CurrencyExchangeRateDao,
) {
    fun observeRatesForPair(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
    ): Flow<List<ExchangeRateEntry>> =
        exchangeRateDao.observePairRates(fromCurrencyId, toCurrencyId).map { rawRates ->
            ExchangeRatePairHelper.resolvePairHistory(
                fromCurrencyId = fromCurrencyId,
                toCurrencyId = toCurrencyId,
                rawRates = rawRates,
            )
        }

    suspend fun findRate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
        rateDate: LocalDate,
    ): Double? {
        val rows = exchangeRateDao.findPairRatesOnDate(fromCurrencyId, toCurrencyId, rateDate)
        return ExchangeRatePairHelper.resolveRateForDate(fromCurrencyId, toCurrencyId, rows)
    }

    suspend fun findLatestRate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
    ): Double? {
        val rows = exchangeRateDao.findLatestPairRates(fromCurrencyId, toCurrencyId)
        return ExchangeRatePairHelper.resolveRateForDate(fromCurrencyId, toCurrencyId, rows)
    }

    suspend fun hasRateOnDate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
        rateDate: LocalDate,
    ): Boolean = findRate(fromCurrencyId, toCurrencyId, rateDate) != null

    /**
     * Atomically stores both `(from -> to, rate)` and `(to -> from, 1 / rate)` for [rateDate],
     * matching Financisto's `DatabaseAdapter.replaceRate`.
     *
     * When editing an existing entry whose date changed ([originalDate] != [rateDate]), removes
     * both directions for [originalDate] in the same transaction.
     */
    suspend fun saveRate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
        rateDate: LocalDate,
        rate: Double,
        originalDate: LocalDate? = null,
        now: Instant = Clock.System.now(),
    ) {
        require(fromCurrencyId != toCurrencyId) {
            "Exchange rate currencies must be distinct ($fromCurrencyId)"
        }
        require(ExchangeRatePairHelper.isValidRate(rate)) {
            "Exchange rate must be a finite positive number with a valid reciprocal: $rate"
        }

        val direct = CurrencyExchangeRate(
            fromCurrencyId = fromCurrencyId,
            toCurrencyId = toCurrencyId,
            rateDate = rateDate,
            rate = rate,
            updateDatetime = now,
        )
        val inverse = CurrencyExchangeRate(
            fromCurrencyId = toCurrencyId,
            toCurrencyId = fromCurrencyId,
            rateDate = rateDate,
            rate = 1.0 / rate,
            updateDatetime = now,
        )

        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                if (originalDate != null && originalDate != rateDate) {
                    exchangeRateDao.deletePairRateOnDate(fromCurrencyId, toCurrencyId, originalDate)
                }
                exchangeRateDao.upsertAll(direct, inverse)
            }
        }
    }

    /**
     * Atomically stores direct and reciprocal rows for all [entries] in a single transaction.
     */
    suspend fun saveRates(
        entries: List<ExchangeRateEntry>,
        now: Instant = Clock.System.now(),
    ) {
        if (entries.isEmpty()) return

        val rows = ArrayList<CurrencyExchangeRate>(entries.size * 2)
        for (entry in entries) {
            require(entry.fromCurrencyId != entry.toCurrencyId) {
                "Exchange rate currencies must be distinct (${entry.fromCurrencyId})"
            }
            require(ExchangeRatePairHelper.isValidRate(entry.rate)) {
                "Exchange rate must be a finite positive number with a valid reciprocal: ${entry.rate}"
            }
            rows += CurrencyExchangeRate(
                fromCurrencyId = entry.fromCurrencyId,
                toCurrencyId = entry.toCurrencyId,
                rateDate = entry.rateDate,
                rate = entry.rate,
                updateDatetime = now,
            )
            rows += CurrencyExchangeRate(
                fromCurrencyId = entry.toCurrencyId,
                toCurrencyId = entry.fromCurrencyId,
                rateDate = entry.rateDate,
                rate = 1.0 / entry.rate,
                updateDatetime = now,
            )
        }

        database.useWriterConnection { transactor ->
            transactor.immediateTransaction {
                val existingCurrencyIds = currencyDao.getAll().mapTo(HashSet()) { it.id }
                val validRows = rows.filter { row ->
                    row.fromCurrencyId in existingCurrencyIds &&
                        row.toCurrencyId in existingCurrencyIds
                }
                if (validRows.isNotEmpty()) {
                    exchangeRateDao.upsertAll(validRows)
                }
            }
        }
    }

    /**
     * Atomically deletes both `(from -> to)` and `(to -> from)` rows on [rateDate].
     */
    suspend fun deleteRate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
        rateDate: LocalDate,
    ): Boolean = database.useWriterConnection { transactor ->
        transactor.immediateTransaction {
            exchangeRateDao.deletePairRateOnDate(fromCurrencyId, toCurrencyId, rateDate) > 0
        }
    }
}
