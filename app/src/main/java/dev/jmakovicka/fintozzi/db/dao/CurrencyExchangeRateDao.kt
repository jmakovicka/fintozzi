package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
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