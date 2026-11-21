package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import kotlinx.coroutines.flow.Flow

@Dao
interface CurrencyExchangeRateDao {
    @Insert
    suspend fun insertAll(vararg currencyExchangeRates: CurrencyExchangeRate): List<Long>

    @Insert
    suspend fun insert(currencyExchangeRate: CurrencyExchangeRate): Long

    @Delete
    suspend fun delete(currency: CurrencyExchangeRate)

    @Query("SELECT * FROM CurrencyExchangeRate")
    suspend fun getAll(): List<CurrencyExchangeRate>

    @Query("SELECT * FROM CurrencyExchangeRate")
    fun observeAll(): Flow<List<CurrencyExchangeRate>>
}
