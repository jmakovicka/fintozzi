package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute

@Dao
interface TransactionAttributeDao {
    @Insert
    suspend fun insertAll(vararg transactionAttributes: TransactionAttribute): List<Long>

    @Delete
    suspend fun delete(transaction: TransactionAttribute)

    @Query("SELECT * FROM TransactionAttribute")
    suspend fun getAll(): List<TransactionAttribute>
}
