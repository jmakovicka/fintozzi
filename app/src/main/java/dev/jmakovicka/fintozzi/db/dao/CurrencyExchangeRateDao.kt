package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRateEntity

@Dao
interface CurrencyExchangeRateDao {
    @Insert
    fun insertAll(vararg currencyExchangeRates: CurrencyExchangeRateEntity): List<Long>

    @Insert
    fun insert(currencyExchangeRate: CurrencyExchangeRateEntity): Long

    @Delete
    fun delete(currency: CurrencyExchangeRateEntity)

    @Query("SELECT * FROM currency_exchange_rate")
    fun getAll(): List<CurrencyExchangeRateEntity>
}