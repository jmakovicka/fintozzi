package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.RunningBalanceEntity
import kotlin.time.Instant

@Dao
interface RunningBalanceDao {
    @Insert
    fun insertAll(vararg runningBalances: RunningBalanceEntity): List<Long>

    @Delete
    fun delete(runningBalance: RunningBalanceEntity)

    @Query("SELECT * FROM running_balance")
    fun getAll(): List<RunningBalanceEntity>

    @Query("SELECT balance FROM running_balance WHERE account_id=:accountId ORDER BY datetime DESC, transaction_id DESC limit 1")
    fun getLastAccountRunningBalance(accountId: AccountId): Long

    @Query("SELECT datetime FROM running_balance WHERE account_id=:accountId ORDER BY datetime DESC, transaction_id DESC limit 1")
    fun getLastAccountTransactionDatetime(accountId: AccountId): Instant
}