package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert
import dev.jmakovicka.fintozzi.db.entities.AccountEntity
import dev.jmakovicka.fintozzi.db.entities.AccountId
import kotlin.time.Instant

@Dao
interface AccountDao {
    @Insert
    fun insert(account: AccountEntity): Long

    @Upsert
    fun upsert(account: AccountEntity): Long

    @Insert
    fun insertAll(accounts: List<AccountEntity>): List<Long>

    @Delete
    fun delete(account: AccountEntity)

    @Query("SELECT * FROM account")
    fun getAll(): List<AccountEntity>

    @Query("SELECT totalAmount FROM account WHERE id = :accountId")
    fun getTotalAmountForAccount(accountId: AccountId): Long

    @Query("SELECT lastTransactionDatetime FROM account WHERE id = :accountId")
    fun getLastTransactionDatetimeForAccount(accountId: AccountId): Instant
}