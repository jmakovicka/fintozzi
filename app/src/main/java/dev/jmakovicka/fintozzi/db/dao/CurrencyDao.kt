package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import dev.jmakovicka.fintozzi.db.entities.CurrencyEntity

@Dao
interface CurrencyDao {
    @Insert
    fun insertAll(vararg currencies: CurrencyEntity): List<Long>

    @Delete
    fun delete(currency: CurrencyEntity)

    @Query("SELECT * FROM currency")
    fun getAll(): List<CurrencyEntity>
}