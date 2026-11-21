package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.Payee
import kotlinx.coroutines.flow.Flow

@Dao
interface PayeeDao {
    @Insert
    suspend fun insertAll(vararg payees: Payee): List<Long>

    @Delete
    suspend fun delete(payee: Payee)

    @Query("SELECT * FROM Payee")
    suspend fun getAll(): List<Payee>

    @Query("SELECT * FROM Payee")
    fun observeAll(): Flow<List<Payee>>
}
