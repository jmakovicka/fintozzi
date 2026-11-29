package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.db.entities.parseTagIdsCsv
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

data class BudgetTransactionSlice(
    val id: TransactionId,
    val fromAccountId: AccountId,
    val toAccountId: AccountId?,
    val categoryId: CategoryId?,
    val tagIdsCsv: String? = null,
    val fromAmount: Amount,
    val toAmount: Amount,
    val datetime: Instant,
) {
    val tagIds: Set<TagId>
        get() = parseTagIdsCsv(tagIdsCsv).toSet()
}

@Dao
interface BudgetDao {
    @Insert
    suspend fun insert(budget: Budget): Long

    @Insert
    suspend fun insertAll(vararg budgets: Budget): List<Long>

    @Delete
    suspend fun delete(budget: Budget)

    @Query("DELETE FROM Budget WHERE id = :id")
    suspend fun deleteById(id: BudgetId)

    @Query("DELETE FROM Budget WHERE id = :id OR parentBudgetId = :id")
    suspend fun deleteByIdOrParentId(id: BudgetId)

    @Query("SELECT * FROM Budget WHERE id = :id")
    suspend fun getById(id: BudgetId): Budget?

    @Query("UPDATE Budget SET amount = :amount WHERE id = :budgetId")
    suspend fun updateAmount(
        budgetId: BudgetId,
        amount: Amount,
    )

    @Query("SELECT * FROM Budget")
    suspend fun getAll(): List<Budget>

    @Query("SELECT * FROM Budget")
    fun observeAll(): Flow<List<Budget>>

    @Query(
        """
        SELECT
            id,
            fromAccountId,
            toAccountId,
            categoryId,
            (
                SELECT GROUP_CONCAT(DISTINCT bt_tt.tagId)
                FROM TransactionTag AS bt_tt
                WHERE bt_tt.transactionId = `Transaction`.id
                   OR (`Transaction`.parentId IS NOT NULL AND bt_tt.transactionId = `Transaction`.parentId)
            ) AS tagIdsCsv,
            fromAmount,
            toAmount,
            datetime
        FROM `Transaction`
        WHERE type = :type AND isSplitParent = 0
        """
    )
    fun observeRegularLeafTransactions(
        type: TransactionType = TransactionType.REGULAR,
    ): Flow<List<BudgetTransactionSlice>>
}
