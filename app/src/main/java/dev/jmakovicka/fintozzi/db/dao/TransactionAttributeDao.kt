package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.TransactionAttribute
import dev.jmakovicka.fintozzi.db.entities.TransactionId

@Dao
interface TransactionAttributeDao {
    @Insert
    suspend fun insertAll(vararg transactionAttributes: TransactionAttribute): List<Long>

    @Insert
    suspend fun insertAll(transactionAttributes: List<TransactionAttribute>): List<Long>

    @Delete
    suspend fun delete(transaction: TransactionAttribute)

    @Query("DELETE FROM TransactionAttribute WHERE transactionId = :transactionId")
    suspend fun deleteForTransaction(transactionId: TransactionId)

    @Query("SELECT * FROM TransactionAttribute WHERE transactionId IN (:transactionIds)")
    suspend fun getForTransactions(transactionIds: List<TransactionId>): List<TransactionAttribute>

    @Query("SELECT * FROM TransactionAttribute")
    suspend fun getAll(): List<TransactionAttribute>
}
