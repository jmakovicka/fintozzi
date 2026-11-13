package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate

@Dao
interface CurrencyExchangeRateDao {
    @Insert
    fun insertAll(vararg currencyExchangeRates: CurrencyExchangeRate): List<Long>

    @Insert
    fun insert(currencyExchangeRate: CurrencyExchangeRate): Long

    @Delete
    fun delete(currency: CurrencyExchangeRate)

    @Query("SELECT * FROM CurrencyExchangeRate")
    fun getAll(): List<CurrencyExchangeRate>
}