package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

@Dao
interface CategoryDao {
    @Insert
    suspend fun insert(category: Category): Long

    @Upsert
    suspend fun upsert(category: Category): Long

    @Insert
    suspend fun insertAll(vararg categories: Category): List<Long>

    @Delete
    suspend fun delete(category: Category)

    @Query("SELECT * FROM Category")
    suspend fun getAll(): List<Category>

    @Query("SELECT * FROM Category")
    fun observeAll(): Flow<List<Category>>

    @Query("SELECT * FROM Category WHERE id = :categoryId")
    suspend fun getById(categoryId: CategoryId): Category?

    @Query(
        """
        SELECT t.categoryId
        FROM (
            SELECT id, categoryId, datetime
            FROM `Transaction`
            WHERE fromAccountId = :accountId
              AND type = :type
              AND categoryId IS NOT NULL
              AND datetime >= :since
            UNION
            SELECT id, categoryId, datetime
            FROM (
                SELECT id, categoryId, datetime
                FROM `Transaction`
                WHERE fromAccountId = :accountId
                  AND type = :type
                  AND categoryId IS NOT NULL
                ORDER BY datetime DESC, id DESC
                LIMIT :recentTransactionLimit
            )
        ) AS t
        INNER JOIN Category AS c ON c.id = t.categoryId
        WHERE c.isActive = 1
        GROUP BY t.categoryId
        ORDER BY COUNT(*) DESC, MAX(t.datetime) DESC, t.categoryId ASC
        LIMIT :limit
        """,
    )
    suspend fun getRecentlyUsedCategoryIdsForAccount(
        accountId: AccountId,
        since: Instant,
        recentTransactionLimit: Int = RECENT_TRANSACTIONS_WINDOW_LIMIT,
        limit: Int = DEFAULT_RECENT_CATEGORIES_LIMIT,
        type: TransactionType = TransactionType.REGULAR,
    ): List<CategoryId>

    @Query(
        """
        SELECT t.categoryId
        FROM (
            SELECT id, categoryId, datetime
            FROM `Transaction`
            WHERE type = :type
              AND categoryId IS NOT NULL
              AND datetime >= :since
            UNION
            SELECT id, categoryId, datetime
            FROM (
                SELECT id, categoryId, datetime
                FROM `Transaction`
                WHERE type = :type
                  AND categoryId IS NOT NULL
                ORDER BY datetime DESC, id DESC
                LIMIT :recentTransactionLimit
            )
        ) AS t
        INNER JOIN Category AS c ON c.id = t.categoryId
        WHERE c.isActive = 1
        GROUP BY t.categoryId
        ORDER BY COUNT(*) DESC, MAX(t.datetime) DESC, t.categoryId ASC
        LIMIT :limit
        """,
    )
    suspend fun getRecentlyUsedCategoryIds(
        since: Instant,
        recentTransactionLimit: Int = RECENT_TRANSACTIONS_WINDOW_LIMIT,
        limit: Int = DEFAULT_RECENT_CATEGORIES_LIMIT,
        type: TransactionType = TransactionType.REGULAR,
    ): List<CategoryId>

    @Query(
        """
        SELECT t.categoryId
        FROM (
            SELECT id, categoryId, datetime
            FROM `Transaction`
            WHERE fromAccountId = :accountId
              AND type = :type
              AND categoryId IS NOT NULL
              AND datetime >= :since
            UNION
            SELECT id, categoryId, datetime
            FROM (
                SELECT id, categoryId, datetime
                FROM `Transaction`
                WHERE fromAccountId = :accountId
                  AND type = :type
                  AND categoryId IS NOT NULL
                ORDER BY datetime DESC, id DESC
                LIMIT :recentTransactionLimit
            )
        ) AS t
        INNER JOIN Category AS c ON c.id = t.categoryId
        WHERE c.isActive = 1
        GROUP BY t.categoryId
        ORDER BY COUNT(*) DESC, MAX(t.datetime) DESC, t.categoryId ASC
        LIMIT :limit
        """,
    )
    fun observeRecentlyUsedCategoryIdsForAccount(
        accountId: AccountId,
        since: Instant,
        recentTransactionLimit: Int = RECENT_TRANSACTIONS_WINDOW_LIMIT,
        limit: Int = DEFAULT_RECENT_CATEGORIES_LIMIT,
        type: TransactionType = TransactionType.REGULAR,
    ): Flow<List<CategoryId>>

    @Query(
        """
        SELECT t.categoryId
        FROM (
            SELECT id, categoryId, datetime
            FROM `Transaction`
            WHERE type = :type
              AND categoryId IS NOT NULL
              AND datetime >= :since
            UNION
            SELECT id, categoryId, datetime
            FROM (
                SELECT id, categoryId, datetime
                FROM `Transaction`
                WHERE type = :type
                  AND categoryId IS NOT NULL
                ORDER BY datetime DESC, id DESC
                LIMIT :recentTransactionLimit
            )
        ) AS t
        INNER JOIN Category AS c ON c.id = t.categoryId
        WHERE c.isActive = 1
        GROUP BY t.categoryId
        ORDER BY COUNT(*) DESC, MAX(t.datetime) DESC, t.categoryId ASC
        LIMIT :limit
        """,
    )
    fun observeRecentlyUsedCategoryIds(
        since: Instant,
        recentTransactionLimit: Int = RECENT_TRANSACTIONS_WINDOW_LIMIT,
        limit: Int = DEFAULT_RECENT_CATEGORIES_LIMIT,
        type: TransactionType = TransactionType.REGULAR,
    ): Flow<List<CategoryId>>

    @Query(
        """
        SELECT COALESCE(MAX(sortOrder), -1) + 1
        FROM Category
        WHERE (:parentId IS NULL AND parentId IS NULL) OR parentId = :parentId
        """,
    )
    suspend fun nextSortOrder(parentId: CategoryId?): Int

    @Query(
        """
        UPDATE Category SET
            title = :title,
            parentId = :parentId,
            type = :type,
            sortOrder = :sortOrder,
            updateDatetime = :updateDatetime
        WHERE id = :categoryId
        """,
    )
    suspend fun updateEditableFields(
        categoryId: CategoryId,
        title: String,
        parentId: CategoryId?,
        type: CategoryType,
        sortOrder: Int,
        updateDatetime: Instant,
    )

    @Query("UPDATE Category SET type = :type, updateDatetime = :updateDatetime WHERE id IN (:categoryIds)")
    suspend fun updateTypeForIds(
        categoryIds: List<CategoryId>,
        type: CategoryType,
        updateDatetime: Instant,
    )

    @Query("UPDATE Category SET sortOrder = :sortOrder, updateDatetime = :updateDatetime WHERE id = :categoryId")
    suspend fun updateSortOrder(
        categoryId: CategoryId,
        sortOrder: Int,
        updateDatetime: Instant,
    )

    @Query("DELETE FROM Category WHERE id IN (:categoryIds)")
    suspend fun deleteByIds(categoryIds: List<CategoryId>): Int

    companion object {
        const val RECENT_LOOKBACK_DAYS = 60
        const val RECENT_TRANSACTIONS_WINDOW_LIMIT = 100
        const val DEFAULT_RECENT_CATEGORIES_LIMIT = 10

        fun recentCategoriesCutoff(now: Instant = Clock.System.now()): Instant =
            now - RECENT_LOOKBACK_DAYS.days
    }
}

suspend fun CategoryDao.getRecentlyUsedCategoryIds(
    accountId: AccountId?,
    now: Instant = Clock.System.now(),
    recentTransactionLimit: Int = CategoryDao.RECENT_TRANSACTIONS_WINDOW_LIMIT,
    limit: Int = CategoryDao.DEFAULT_RECENT_CATEGORIES_LIMIT,
): List<CategoryId> {
    val since = CategoryDao.recentCategoriesCutoff(now)
    return if (accountId != null) {
        getRecentlyUsedCategoryIdsForAccount(
            accountId = accountId,
            since = since,
            recentTransactionLimit = recentTransactionLimit,
            limit = limit,
        )
    } else {
        getRecentlyUsedCategoryIds(
            since = since,
            recentTransactionLimit = recentTransactionLimit,
            limit = limit,
        )
    }
}

fun CategoryDao.observeRecentlyUsedCategoryIds(
    accountId: AccountId?,
    now: Instant = Clock.System.now(),
    recentTransactionLimit: Int = CategoryDao.RECENT_TRANSACTIONS_WINDOW_LIMIT,
    limit: Int = CategoryDao.DEFAULT_RECENT_CATEGORIES_LIMIT,
): Flow<List<CategoryId>> {
    val since = CategoryDao.recentCategoriesCutoff(now)
    return if (accountId != null) {
        observeRecentlyUsedCategoryIdsForAccount(
            accountId = accountId,
            since = since,
            recentTransactionLimit = recentTransactionLimit,
            limit = limit,
        )
    } else {
        observeRecentlyUsedCategoryIds(
            since = since,
            recentTransactionLimit = recentTransactionLimit,
            limit = limit,
        )
    }
}
