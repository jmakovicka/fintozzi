package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.Budget
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetDao {
    @Insert
    suspend fun insertAll(vararg budgets: Budget): List<Long>

    @Delete
    suspend fun delete(budget: Budget)

    @Query("SELECT * FROM Budget")
    suspend fun getAll(): List<Budget>

    @Query("SELECT * FROM Budget")
    fun observeAll(): Flow<List<Budget>>
}
