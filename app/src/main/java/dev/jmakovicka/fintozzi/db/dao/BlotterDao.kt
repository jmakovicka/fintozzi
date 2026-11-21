package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

data class TotalByCurrency(
    val currencyId: CurrencyId,
    val total: Long = 0
)

data class ExchangeRateByDate(
    val rateDate: LocalDate,
    val rate: Double
)

@Dao
interface BlotterDao {
    companion object {
        // Split amounts with fromAccountId = :accountId are already included in the parent transaction
        private const val V_ACCOUNT_FILTER = """
            (`Transaction`.fromAccountId = :accountId AND `Transaction`.parentId IS NULL) OR
            (`Transaction`.toAccountId = :accountId AND
                (`Transaction`.parentId IS NULL OR `Transaction`.fromAccountId != :accountId)
            )
        """

        private const val V_BLOTTER_FILTER = """
            (:periodStart IS NULL OR `Transaction`.datetime BETWEEN :periodStart AND :periodEnd) AND
            (:accountId IS NULL OR ($V_ACCOUNT_FILTER)) AND
            (:currencyId IS NULL OR a1.currencyId = :currencyId) AND
            (:categoryIds IS NULL OR cat.id IN (:categoryIds))
        """

        private const val V_BLOTTER = """
            SELECT
                ${BlotterEntry.V_BLOTTER_ENTRY_COLUMNS}
            FROM
                `Transaction`
                ${BlotterEntry.V_BLOTTER_ENTRY_COMMON_JOINS}
        """
    }

    @Query("SELECT * FROM Currency WHERE isDefault = 1 LIMIT 1")
    suspend fun getHomeCurrency(): Currency?

    @Query(
        """
        SELECT rateDate, rate FROM CurrencyExchangeRate
        WHERE
            fromCurrencyId = :fromCurrencyId AND
            toCurrencyId = :toCurrencyId AND
            rateDate <= :endRateDate
        """
    )
    suspend fun getCurrencyExchangeRatesUpTo(
        fromCurrencyId: CurrencyId,
        toCurrencyId: CurrencyId,
        endRateDate: LocalDate
    ): List<ExchangeRateByDate>

    @Query(
        """
        $V_BLOTTER
        WHERE
            $V_ACCOUNT_FILTER
        """
    )
    suspend fun getTransactionsForAccount(accountId: AccountId): List<BlotterEntry>

    @Query(
        """
        $V_BLOTTER
        WHERE
            `Transaction`.type = :type AND
            `Transaction`.isSplitParent = 0
        """
    )
    suspend fun getAllTransactionsExcludeSplits(
        type: TransactionType = TransactionType.REGULAR
    ): List<BlotterEntry>

    @Query(
        """
        $V_BLOTTER
        WHERE
            `Transaction`.type = :type AND
            `Transaction`.parentId IS NULL
        ORDER BY `Transaction`.datetime DESC, `Transaction`.id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getGlobalBlotterPage(
        limit: Int,
        offset: Int,
        type: TransactionType = TransactionType.REGULAR
    ): List<BlotterEntry>

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM `Transaction` WHERE type = :type AND parentId IS NULL)
            + CASE WHEN EXISTS(SELECT 1 FROM Account) THEN 0 ELSE 0 END
            + CASE WHEN EXISTS(SELECT 1 FROM Category) THEN 0 ELSE 0 END
            + CASE WHEN EXISTS(SELECT 1 FROM RunningBalance) THEN 0 ELSE 0 END
            + CASE WHEN EXISTS(SELECT 1 FROM Location) THEN 0 ELSE 0 END
            + CASE WHEN EXISTS(SELECT 1 FROM Project) THEN 0 ELSE 0 END
            + CASE WHEN EXISTS(SELECT 1 FROM Payee) THEN 0 ELSE 0 END
        """
    )
    fun observeGlobalBlotterCount(
        type: TransactionType = TransactionType.REGULAR
    ): Flow<Int>

    @Query(
        """
        $V_BLOTTER
        WHERE
            $V_BLOTTER_FILTER
        ORDER BY `Transaction`.datetime DESC
        """
    )
    suspend fun getTransactionsForAccountFiltered(
        periodStart: Instant?,
        periodEnd: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        categoryIds: Set<CategoryId>?
    ): List<BlotterEntry>

    @Query(
        """
        $V_BLOTTER
        ORDER BY `Transaction`.datetime DESC
        """
    )
    suspend fun getAllTransactions(): List<BlotterEntry>

    @Query(
        """
        SELECT
            a1.currencyId AS currencyId,
            SUM(fromAmount) AS total
        FROM
            `Transaction`
            ${BlotterEntry.V_BLOTTER_ENTRY_COMMON_JOINS}
        WHERE
            $V_BLOTTER_FILTER
            AND a1.isIncludeIntoTotals = 1 AND `Transaction`.isSplitParent = 0
        GROUP BY
            a1.currencyId
        """
    )
    suspend fun getTransactionsSumByCurrencyFrom(
        periodStart: Instant?,
        periodEnd: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        categoryIds: Set<CategoryId>?
    ): List<TotalByCurrency>

    @Query(
        """
        SELECT
            a2.currencyId AS currencyId,
            SUM(toAmount) AS total
        FROM
            `Transaction`
            ${BlotterEntry.V_BLOTTER_ENTRY_COMMON_JOINS}
        WHERE
            `Transaction`.toAccountId IS NOT NULL AND
            $V_BLOTTER_FILTER
            AND a2.isIncludeIntoTotals = 1 AND `Transaction`.isSplitParent = 0
        GROUP BY
            a2.currencyId
        """
    )
    suspend fun getTransactionsSumByCurrencyTo(
        periodStart: Instant?,
        periodEnd: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        categoryIds: Set<CategoryId>?
    ): List<TotalByCurrency>
}
