package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import dev.jmakovicka.fintozzi.db.entities.TransactionEntity

@Dao
interface TransactionDao {
    @Insert
    fun insert(transaction: TransactionEntity): Long

    @Insert
    fun insertAll(vararg transactions: TransactionEntity): List<Long>

    @Upsert
    fun upsert(transaction: TransactionEntity): Long

    @Delete
    fun delete(transaction: TransactionEntity)

    @Query("SELECT * FROM transactions")
    fun getAll(): List<TransactionEntity>

    @Query(
        """
        SELECT
            IFNULL((
                SELECT SUM(
                    CASE
                        WHEN from_account_id = :accountId THEN from_amount
                        WHEN to_account_id = :accountId THEN to_amount
                        ELSE 0
                    END
                )
                FROM transactions
                WHERE from_account_id = :accountId OR to_account_id = :accountId
            ), 0)
        """
    )
    fun getTotalAmountForAccount(accountId: Long): Long
}
