package dev.jmakovicka.fintozzi.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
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