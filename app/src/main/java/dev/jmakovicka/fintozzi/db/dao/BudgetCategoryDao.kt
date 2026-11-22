package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.BudgetCategory
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetCategoryDao {
    @Insert
    suspend fun insertAll(vararg budgetCategories: BudgetCategory): List<Long>

    @Insert
    suspend fun insertAll(budgetCategories: List<BudgetCategory>): List<Long>

    @Delete
    suspend fun delete(budgetCategory: BudgetCategory)

    @Query("DELETE FROM BudgetCategory WHERE budgetId = :budgetId")
    suspend fun deleteByBudgetId(budgetId: BudgetId)

    @Query("SELECT * FROM BudgetCategory")
    suspend fun getAll(): List<BudgetCategory>

    @Query("SELECT * FROM BudgetCategory")
    fun observeAll(): Flow<List<BudgetCategory>>

    @Query("SELECT * FROM BudgetCategory WHERE budgetId = :budgetId")
    suspend fun getByBudgetId(budgetId: BudgetId): List<BudgetCategory>
}
