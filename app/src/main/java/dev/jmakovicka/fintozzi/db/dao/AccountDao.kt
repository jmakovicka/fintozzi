package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

@Dao
interface AccountDao {
    @Insert
    suspend fun insert(account: Account): Long

    @Upsert
    suspend fun upsert(account: Account): Long

    @Insert
    suspend fun insertAll(accounts: List<Account>): List<Long>

    @Delete
    suspend fun delete(account: Account)

    @Query("SELECT * FROM Account")
    suspend fun getAll(): List<Account>

    @Query("SELECT * FROM Account")
    fun observeAll(): Flow<List<Account>>

    @Query("SELECT totalAmount FROM Account WHERE id = :accountId")
    suspend fun getTotalAmountForAccount(accountId: AccountId): Long

    @Query("SELECT lastTransactionDatetime FROM Account WHERE id = :accountId")
    suspend fun getLastTransactionDatetimeForAccount(accountId: AccountId): Instant?
}
