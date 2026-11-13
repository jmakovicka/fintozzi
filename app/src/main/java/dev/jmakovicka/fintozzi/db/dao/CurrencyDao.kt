package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert
import dev.jmakovicka.fintozzi.db.entities.Currency

@Dao
interface CurrencyDao {
    @Insert
    fun insert(currency: Currency): Long

    @Upsert
    fun upsert(currency: Currency): Long

    @Insert
    fun insertAll(vararg currencies: Currency): List<Long>

    @Delete
    fun delete(currency: Currency)

    @Query("SELECT * FROM Currency")
    fun getAll(): List<Currency>
}