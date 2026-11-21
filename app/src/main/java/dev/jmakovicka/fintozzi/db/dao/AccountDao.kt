package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import kotlin.time.Instant

@Dao
interface AccountDao {
    @Insert
    fun insert(account: Account): Long

    @Upsert
    fun upsert(account: Account): Long

    @Insert
    fun insertAll(accounts: List<Account>): List<Long>

    @Delete
    fun delete(account: Account)

    @Query("SELECT * FROM Account")
    fun getAll(): List<Account>

    @Query("SELECT totalAmount FROM Account WHERE id = :accountId")
    fun getTotalAmountForAccount(accountId: AccountId): Long

    @Query("SELECT lastTransactionDatetime FROM Account WHERE id = :accountId")
    fun getLastTransactionDatetimeForAccount(accountId: AccountId): Instant?
}