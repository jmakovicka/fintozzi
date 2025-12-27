package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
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