package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert
import dev.jmakovicka.fintozzi.db.entities.Currency
import kotlinx.coroutines.flow.Flow

@Dao
interface CurrencyDao {
    @Insert
    suspend fun insert(currency: Currency): Long

    @Upsert
    suspend fun upsert(currency: Currency): Long

    @Insert
    suspend fun insertAll(vararg currencies: Currency): List<Long>

    @Delete
    suspend fun delete(currency: Currency)

    @Query("SELECT * FROM Currency")
    suspend fun getAll(): List<Currency>

    @Query("SELECT * FROM Currency")
    fun observeAll(): Flow<List<Currency>>
}
