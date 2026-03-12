package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert
import dev.jmakovicka.fintozzi.db.entities.CurrencyEntity

@Dao
interface CurrencyDao {
    @Insert
    fun insert(currency: CurrencyEntity): Long

    @Upsert
    fun upsert(currency: CurrencyEntity): Long

    @Insert
    fun insertAll(vararg currencies: CurrencyEntity): List<Long>

    @Delete
    fun delete(currency: CurrencyEntity)

    @Query("SELECT * FROM currency")
    fun getAll(): List<CurrencyEntity>
}