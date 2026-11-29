package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.BudgetTag
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetTagDao {
    @Insert
    suspend fun insertAll(vararg budgetTags: BudgetTag): List<Long>

    @Insert
    suspend fun insertAll(budgetTags: List<BudgetTag>): List<Long>

    @Delete
    suspend fun delete(budgetTag: BudgetTag)

    @Query("DELETE FROM BudgetTag WHERE budgetId = :budgetId")
    suspend fun deleteByBudgetId(budgetId: BudgetId)

    @Query("SELECT * FROM BudgetTag")
    suspend fun getAll(): List<BudgetTag>

    @Query("SELECT * FROM BudgetTag")
    fun observeAll(): Flow<List<BudgetTag>>

    @Query("SELECT * FROM BudgetTag WHERE budgetId = :budgetId")
    suspend fun getByBudgetId(budgetId: BudgetId): List<BudgetTag>
}
