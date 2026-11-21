package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.BudgetProject

@Dao
interface BudgetProjectDao {
    @Insert
    suspend fun insertAll(vararg budgetProjects: BudgetProject): List<Long>

    @Delete
    suspend fun delete(budgetProject: BudgetProject)

    @Query("SELECT * FROM BudgetProject")
    suspend fun getAll(): List<BudgetProject>

    @Query("SELECT * FROM BudgetProject WHERE budgetId = :budgetId")
    suspend fun getByBudgetId(budgetId: BudgetId): List<BudgetProject>
}
