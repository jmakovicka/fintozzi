package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.BudgetEntity

@Dao
interface BudgetDao {
    @Insert
    fun insertAll(vararg budgets: BudgetEntity): List<Long>

    @Delete
    fun delete(budget: BudgetEntity)

    @Query("SELECT * FROM budget")
    fun getAll(): List<BudgetEntity>
}