package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Embedded
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

data class PayeeWithUsage(
    @Embedded val payee: Payee,
    val transactionCount: Int,
)

@Dao
interface PayeeDao {
    @Insert
    suspend fun insert(payee: Payee): Long

    @Insert
    suspend fun insertAll(vararg payees: Payee): List<Long>

    @Delete
    suspend fun delete(payee: Payee)

    @Query("SELECT * FROM Payee")
    suspend fun getAll(): List<Payee>

    @Query("SELECT * FROM Payee")
    fun observeAll(): Flow<List<Payee>>

    @Query(
        """
        SELECT p.*,
               (SELECT COUNT(*) FROM `Transaction` t WHERE t.payeeId = p.id) AS transactionCount
        FROM Payee p
        WHERE p.id > 0
        ORDER BY p.isActive DESC, p.title COLLATE NOCASE ASC, p.id ASC
        """,
    )
    fun observeAllWithUsage(): Flow<List<PayeeWithUsage>>

    @Query("SELECT * FROM Payee WHERE id = :payeeId")
    suspend fun getById(payeeId: PayeeId): Payee?

    @Query(
        """
        SELECT p.*
        FROM Payee p
        LEFT JOIN (
            SELECT payeeId, MAX(datetime) AS lastUsed
            FROM `Transaction`
            WHERE payeeId IS NOT NULL AND type = 0
            GROUP BY payeeId
        ) recent ON recent.payeeId = p.id
        WHERE p.id > 0
          AND p.isActive = 1
          AND p.title IS NOT NULL
          AND TRIM(p.title) != ''
        ORDER BY
            recent.lastUsed IS NULL ASC,
            recent.lastUsed DESC,
            p.updateDatetime IS NULL ASC,
            p.updateDatetime DESC,
            p.title COLLATE NOCASE ASC,
            p.id ASC
        LIMIT :limit
        """,
    )
    suspend fun getMostRecentlyUsedActive(limit: Int): List<Payee>

    @Query(
        """
        UPDATE Payee SET
            title = :title,
            aliases = :aliases,
            isActive = :isActive,
            updateDatetime = :updateDatetime
        WHERE id = :payeeId
        """,
    )
    suspend fun updateEditableFields(
        payeeId: PayeeId,
        title: String,
        aliases: String?,
        isActive: Boolean,
        updateDatetime: Instant,
    )

    @Query(
        """
        SELECT categoryId
        FROM `Transaction`
        WHERE payeeId = :payeeId
          AND categoryId IS NOT NULL
          AND type = 0
        ORDER BY datetime DESC, id DESC
        LIMIT 1
        """,
    )
    suspend fun findLastCategoryIdForPayee(payeeId: PayeeId): CategoryId?

    @Query("UPDATE Payee SET isActive = :isActive, updateDatetime = :updateDatetime WHERE id = :payeeId")
    suspend fun setActive(
        payeeId: PayeeId,
        isActive: Boolean,
        updateDatetime: Instant,
    )

    @Query("SELECT * FROM Payee WHERE id IN (:payeeIds)")
    suspend fun getByIds(payeeIds: List<PayeeId>): List<Payee>

    @Query("UPDATE Payee SET aliases = :aliases, updateDatetime = :updateDatetime WHERE id = :payeeId")
    suspend fun updateAliases(
        payeeId: PayeeId,
        aliases: String?,
        updateDatetime: Instant,
    )

    @Query("UPDATE `Transaction` SET payeeId = :keepPayeeId WHERE payeeId IN (:sourcePayeeIds)")
    suspend fun reassignTransactionsPayee(
        keepPayeeId: PayeeId,
        sourcePayeeIds: List<PayeeId>,
    ): Int

    @Query("UPDATE NotificationTemplate SET payeeId = :keepPayeeId WHERE payeeId IN (:sourcePayeeIds)")
    suspend fun reassignNotificationTemplatesPayee(
        keepPayeeId: PayeeId,
        sourcePayeeIds: List<PayeeId>,
    ): Int

    @Query("DELETE FROM Payee WHERE id = :payeeId")
    suspend fun deleteById(payeeId: PayeeId): Int

    @Query("DELETE FROM Payee WHERE id IN (:payeeIds)")
    suspend fun deleteByIds(payeeIds: List<PayeeId>): Int

    @Query(
        """
        DELETE FROM Payee
        WHERE id > 0
          AND NOT EXISTS (SELECT 1 FROM `Transaction` t WHERE t.payeeId = Payee.id)
        """,
    )
    suspend fun deleteOrphans(): Int
}
