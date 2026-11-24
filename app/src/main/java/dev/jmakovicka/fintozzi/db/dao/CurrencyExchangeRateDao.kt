package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

@Dao
interface CurrencyExchangeRateDao {
    @Insert
    suspend fun insertAll(vararg currencyExchangeRates: CurrencyExchangeRate): List<Long>

    @Insert
    suspend fun insert(currencyExchangeRate: CurrencyExchangeRate): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(vararg currencyExchangeRates: CurrencyExchangeRate)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(currencyExchangeRates: List<CurrencyExchangeRate>)

    @Delete
    suspend fun delete(currency: CurrencyExchangeRate)

    @Query("SELECT * FROM CurrencyExchangeRate")
    suspend fun getAll(): List<CurrencyExchangeRate>

    @Query("SELECT * FROM CurrencyExchangeRate")
    fun observeAll(): Flow<List<CurrencyExchangeRate>>

    @Query(
        """
        SELECT * FROM CurrencyExchangeRate
        WHERE (fromCurrencyId = :fromCurrencyId AND toCurrencyId = :toCurrencyId)
           OR (fromCurrencyId = :toCurrencyId AND toCurrencyId = :fromCurrencyId)
        ORDER BY rateDate DESC
        """
    )
    fun observePairRates(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
    ): Flow<List<CurrencyExchangeRate>>

    @Query(
        """
        SELECT * FROM CurrencyExchangeRate
        WHERE ((fromCurrencyId = :fromCurrencyId AND toCurrencyId = :toCurrencyId)
            OR (fromCurrencyId = :toCurrencyId AND toCurrencyId = :fromCurrencyId))
          AND rateDate = :rateDate
        """
    )
    suspend fun findPairRatesOnDate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
        rateDate: LocalDate,
    ): List<CurrencyExchangeRate>

    @Query(
        """
        SELECT * FROM CurrencyExchangeRate
        WHERE ((fromCurrencyId = :fromCurrencyId AND toCurrencyId = :toCurrencyId)
            OR (fromCurrencyId = :toCurrencyId AND toCurrencyId = :fromCurrencyId))
          AND rateDate = (
              SELECT MAX(rateDate) FROM CurrencyExchangeRate
              WHERE (fromCurrencyId = :fromCurrencyId AND toCurrencyId = :toCurrencyId)
                 OR (fromCurrencyId = :toCurrencyId AND toCurrencyId = :fromCurrencyId)
          )
        """
    )
    suspend fun findLatestPairRates(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
    ): List<CurrencyExchangeRate>

    @Query(
        """
        DELETE FROM CurrencyExchangeRate
        WHERE ((fromCurrencyId = :fromCurrencyId AND toCurrencyId = :toCurrencyId)
            OR (fromCurrencyId = :toCurrencyId AND toCurrencyId = :fromCurrencyId))
          AND rateDate = :rateDate
        """
    )
    suspend fun deletePairRateOnDate(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
        rateDate: LocalDate,
    ): Int

    @Query(
        """
        SELECT * FROM CurrencyExchangeRate
        WHERE (fromCurrencyId = :fromCurrencyId AND toCurrencyId = :toCurrencyId)
           OR (fromCurrencyId = :toCurrencyId AND toCurrencyId = :fromCurrencyId)
        ORDER BY rateDate DESC
        LIMIT 1
        """
    )
    suspend fun findLatestRateBetween(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
    ): CurrencyExchangeRate?
}
