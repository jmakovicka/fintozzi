package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionTag
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionTagDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(vararg transactionTags: TransactionTag): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(transactionTags: List<TransactionTag>): List<Long>

    @Query("DELETE FROM TransactionTag WHERE transactionId = :transactionId")
    suspend fun deleteByTransactionId(transactionId: TransactionId)

    @Query("DELETE FROM TransactionTag WHERE transactionId IN (:transactionIds)")
    suspend fun deleteByTransactionIds(transactionIds: List<TransactionId>)

    @Query("DELETE FROM TransactionTag WHERE transactionId IN (:transactionIds) AND tagId IN (:tagIds)")
    suspend fun deleteByTransactionIdsAndTagIds(
        transactionIds: List<TransactionId>,
        tagIds: List<TagId>,
    )

    @Query("SELECT * FROM TransactionTag")
    suspend fun getAll(): List<TransactionTag>

    @Query("SELECT * FROM TransactionTag")
    fun observeAll(): Flow<List<TransactionTag>>

    @Query("SELECT * FROM TransactionTag WHERE transactionId = :transactionId")
    suspend fun getByTransactionId(transactionId: TransactionId): List<TransactionTag>

    @Query("SELECT * FROM TransactionTag WHERE transactionId IN (:transactionIds)")
    suspend fun getByTransactionIds(transactionIds: List<TransactionId>): List<TransactionTag>

    @Query(
        """
        SELECT t.* FROM Tag t
        INNER JOIN TransactionTag tt ON tt.tagId = t.id
        WHERE tt.transactionId = :transactionId
        ORDER BY t.sortOrder ASC, t.title COLLATE NOCASE ASC, t.id ASC
        """,
    )
    suspend fun getTagsForTransaction(transactionId: TransactionId): List<Tag>
}
