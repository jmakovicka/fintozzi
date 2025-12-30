package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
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