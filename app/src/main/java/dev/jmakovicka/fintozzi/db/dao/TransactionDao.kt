package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import dev.jmakovicka.fintozzi.db.entities.TransactionEntity

@Dao
interface TransactionDao {
    @Insert
    fun insertAll(vararg transactions: TransactionEntity): List<Long>

    @Delete
    fun delete(transaction: TransactionEntity)

    @Query("SELECT * FROM transactions")
    fun getAll(): List<TransactionEntity>
}
