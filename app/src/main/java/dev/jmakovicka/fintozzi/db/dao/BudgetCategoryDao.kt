package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.BudgetCategory
import dev.jmakovicka.fintozzi.db.entities.BudgetId

@Dao
interface BudgetCategoryDao {
    @Insert
    suspend fun insertAll(vararg budgetCategories: BudgetCategory): List<Long>

    @Delete
    suspend fun delete(budgetCategory: BudgetCategory)

    @Query("SELECT * FROM BudgetCategory")
    suspend fun getAll(): List<BudgetCategory>

    @Query("SELECT * FROM BudgetCategory WHERE budgetId = :budgetId")
    suspend fun getByBudgetId(budgetId: BudgetId): List<BudgetCategory>
}
