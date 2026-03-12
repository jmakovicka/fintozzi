package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.TransactionAttributeEntity

@Dao
interface TransactionAttributeDao {
    @Insert
    fun insertAll(vararg transactionAttributes: TransactionAttributeEntity): List<Long>

    @Delete
    fun delete(transaction: TransactionAttributeEntity)

    @Query("SELECT * FROM transaction_attribute")
    fun getAll(): List<TransactionAttributeEntity>
}