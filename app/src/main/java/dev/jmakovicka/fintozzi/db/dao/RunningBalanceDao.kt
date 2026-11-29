package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.RunningBalance
import kotlin.time.Instant

@Dao
interface RunningBalanceDao {
    @Insert
    suspend fun insertAll(vararg runningBalances: RunningBalance): List<Long>

    @Insert
    suspend fun insertList(runningBalances: List<RunningBalance>): List<Long>

    @Delete
    suspend fun delete(runningBalance: RunningBalance)

    @Query("DELETE FROM RunningBalance WHERE accountId IN (:accountIds)")
    suspend fun deleteForAccounts(accountIds: List<AccountId>)

    @Query("SELECT * FROM RunningBalance")
    suspend fun getAll(): List<RunningBalance>

    @Query("SELECT COALESCE((SELECT balance FROM RunningBalance WHERE accountId=:accountId ORDER BY datetime DESC, transactionId DESC LIMIT 1), 0)")
    suspend fun getLastAccountRunningBalance(accountId: AccountId): Amount

    @Query("SELECT datetime FROM RunningBalance WHERE accountId=:accountId ORDER BY datetime DESC, transactionId DESC limit 1")
    suspend fun getLastAccountTransactionDatetime(accountId: AccountId): Instant?

    @Query(
        """
        SELECT * FROM RunningBalance
        WHERE datetime < :endExclusive
        ORDER BY accountId ASC, datetime ASC, transactionId ASC
        """
    )
    suspend fun getAllOrderedUpTo(endExclusive: Instant): List<RunningBalance>

    @Query(
        """
        SELECT * FROM RunningBalance
        WHERE accountId = :accountId AND datetime < :endExclusive
        ORDER BY datetime ASC, transactionId ASC
        """
    )
    suspend fun getForAccountOrderedUpTo(
        accountId: AccountId,
        endExclusive: Instant,
    ): List<RunningBalance>
}
