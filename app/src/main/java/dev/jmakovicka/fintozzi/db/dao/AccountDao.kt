package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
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
            sortOrder = :sortOrder,
            isIncludeIntoTotals = :isIncludeIntoTotals,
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
        totalLimit: Long,
        note: String?,
        sortOrder: Int,
        isIncludeIntoTotals: Boolean,
        updateDatetime: Instant,
    )

    @Query("SELECT * FROM Account")
    suspend fun getAll(): List<Account>

    @Query("SELECT * FROM Account")
    fun observeAll(): Flow<List<Account>>

    @Query("SELECT totalAmount FROM Account WHERE id = :accountId")
    suspend fun getTotalAmountForAccount(accountId: AccountId): Long

    @Query("SELECT lastTransactionDatetime FROM Account WHERE id = :accountId")
    suspend fun getLastTransactionDatetimeForAccount(accountId: AccountId): Instant?
}
