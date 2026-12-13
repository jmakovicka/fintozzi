package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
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

    @Query("SELECT * FROM Account WHERE id = :accountId")
    suspend fun getById(accountId: AccountId): Account?

    @Query("SELECT * FROM Account WHERE id IN (:accountIds)")
    suspend fun getByIds(accountIds: List<AccountId>): List<Account>

    @Query(
        """
        SELECT id FROM Account
        WHERE :numberNeedle != ''
          AND INSTR(LOWER(COALESCE(number, '')), LOWER(:numberNeedle)) > 0
        ORDER BY isActive DESC, sortOrder DESC, id ASC
        """,
    )
    suspend fun findIdsByNumberSubstring(numberNeedle: String): List<AccountId>

    @Query(
        """
        UPDATE Account
        SET
            totalAmount = :totalAmount,
            lastTransactionDatetime = :lastTransactionDatetime
        WHERE id = :accountId
        """
    )
    suspend fun updateBalanceSummary(
        accountId: AccountId,
        totalAmount: Amount,
        lastTransactionDatetime: Instant?,
    )

    @Query(
        """
        UPDATE Account
        SET
            totalAmount = :totalAmount,
            totalLimit = :totalLimit,
            lastTransactionDatetime = :lastTransactionDatetime
        WHERE id = :accountId
        """
    )
    suspend fun updateBalanceAndLimit(
        accountId: AccountId,
        totalAmount: Amount,
        totalLimit: Amount,
        lastTransactionDatetime: Instant?,
    )

    @Query(
        """
        UPDATE Account
        SET
            title = :title,
            type = :type,
            currencyId = :currencyId,
            issuer = :issuer,
            number = :number,
            totalLimit = :totalLimit,
            note = :note,
            isIncludeIntoTotals = :isIncludeIntoTotals,
            isIncludeIntoReports = :isIncludeIntoReports,
            updateDatetime = :updateDatetime
        WHERE id = :accountId
        """
    )
    suspend fun updateEditableFields(
        accountId: AccountId,
        title: String,
        type: AccountType,
        currencyId: CurrencyId,
        issuer: String?,
        number: String?,
        totalLimit: Amount,
        note: String?,
        isIncludeIntoTotals: Boolean,
        isIncludeIntoReports: Boolean,
        updateDatetime: Instant,
    )

    @Query(
        """
        UPDATE Account
        SET
            sortOrder = :sortOrder,
            updateDatetime = :updateDatetime
        WHERE id = :accountId
        """
    )
    suspend fun updateSortOrder(
        accountId: AccountId,
        sortOrder: Int,
        updateDatetime: Instant,
    )

    @Query(
        """
        UPDATE Account
        SET
            isActive = :isActive,
            updateDatetime = :updateDatetime
        WHERE id = :accountId
        """
    )
    suspend fun updateActiveStatus(
        accountId: AccountId,
        isActive: Boolean,
        updateDatetime: Instant,
    ): Int

    @Query("SELECT * FROM Account")
    suspend fun getAll(): List<Account>

    @Query("SELECT * FROM Account")
    fun observeAll(): Flow<List<Account>>

    @Query("SELECT COUNT(*) FROM Account")
    fun observeCount(): Flow<Int>

    @Query("SELECT COALESCE((SELECT totalAmount FROM Account WHERE id = :accountId), 0)")
    suspend fun getTotalAmountForAccount(accountId: AccountId): Amount

    @Query("SELECT lastTransactionDatetime FROM Account WHERE id = :accountId")
    suspend fun getLastTransactionDatetimeForAccount(accountId: AccountId): Instant?

    @Query(
        """
        UPDATE `Transaction`
        SET
            toAccountId = NULL,
            toAmount = 0,
            parentId = CASE
                WHEN parentId IN (
                    SELECT id FROM `Transaction`
                    WHERE fromAccountId = :accountId AND parentId IS NULL
                )
                THEN NULL
                ELSE parentId
            END,
            updateDatetime = :updateDatetime
        WHERE toAccountId = :accountId AND fromAccountId != :accountId
        """
    )
    suspend fun orphanTransfersToAccount(
        accountId: AccountId,
        updateDatetime: Instant,
    )

    @Query(
        """
        UPDATE `Transaction`
        SET
            fromAccountId = toAccountId,
            fromAmount = toAmount,
            toAccountId = NULL,
            toAmount = 0,
            parentId = CASE
                WHEN parentId IN (
                    SELECT id FROM `Transaction`
                    WHERE fromAccountId = :accountId AND parentId IS NULL
                )
                THEN NULL
                ELSE parentId
            END,
            originalCurrencyId = NULL,
            originalFromAmount = 0,
            updateDatetime = :updateDatetime
        WHERE fromAccountId = :accountId AND toAccountId IS NOT NULL AND toAccountId != :accountId
        """
    )
    suspend fun orphanTransfersFromAccount(
        accountId: AccountId,
        updateDatetime: Instant,
    )

    @Query("DELETE FROM RunningBalance WHERE accountId = :accountId")
    suspend fun deleteRunningBalancesForAccount(accountId: AccountId)

    @Query("DELETE FROM `Transaction` WHERE fromAccountId = :accountId AND parentId IS NOT NULL")
    suspend fun deleteSplitChildrenForAccount(accountId: AccountId)

    @Query("DELETE FROM `Transaction` WHERE fromAccountId = :accountId")
    suspend fun deleteTransactionsForAccount(accountId: AccountId)

    @Query("DELETE FROM Account WHERE id = :accountId")
    suspend fun deleteById(accountId: AccountId): Int
}
