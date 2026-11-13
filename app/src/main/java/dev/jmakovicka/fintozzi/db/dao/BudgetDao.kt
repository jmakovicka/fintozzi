package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.Budget

@Dao
interface BudgetDao {
    @Insert
    fun insertAll(vararg budgets: Budget): List<Long>

    @Delete
    fun delete(budget: Budget)

    @Query("SELECT * FROM Budget")
    fun getAll(): List<Budget>
}