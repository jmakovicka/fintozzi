package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.db.entities.parseTagIdsCsv
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

data class TotalByCurrency(
    val currencyId: CurrencyId,
    val total: Amount = Amount.ZERO
)

data class BlotterTotalSummaryRow(
    val rowCount: Int,
    val directSum: Amount,
    val needsConversionCount: Int,
)

data class BlotterCurrencyTotalSummaryRow(
    val nativeCurrencyId: CurrencyId?,
    val itemCount: Int,
    val nativeSum: Amount,
    val directConvertedSum: Amount,
    val needsConversionCount: Int,
)

data class BlotterTotalConversionRow(
    val datetime: Instant,
    val nativeCurrencyId: CurrencyId,
    val nativeAmount: Amount,
)

data class ExchangeRateByDate(
    val rateDate: LocalDate,
    val rate: Double
)

data class TransactionAttributeDetail(
    val name: String?,
    val type: AttributeType,
    val listValues: String?,
    val value: String?,
)

data class ReportTransactionRow(
    val id: TransactionId,
    val datetime: Instant,
    val fromAccountId: AccountId,
    val toAccountId: AccountId?,
    val fromAccountCurrencyId: CurrencyId,
    val fromAmount: Amount,
    val originalCurrencyId: CurrencyId?,
    val originalFromAmount: Amount,
    val categoryId: CategoryId?,
    val payeeId: PayeeId?,
    val tagIdsCsv: String? = null,
) {
    val tagIds: Set<TagId>
        get() = parseTagIdsCsv(tagIdsCsv).toSet()
}

@Dao
interface BlotterDao {
    companion object {
        // Split amounts on parent_tx.fromAccountId are already included in the parent transaction;
        // only the counterparty leg (toAccountId for transfer-out, fromAccountId for transfer-in)
        // appears separately on that counterparty account's blotter.
        private const val V_ACCOUNT_FILTER = """
            (`Transaction`.parentId IS NULL AND (
                `Transaction`.fromAccountId = :accountId OR `Transaction`.toAccountId = :accountId
            )) OR
            (`Transaction`.parentId IS NOT NULL AND (
                (`Transaction`.fromAccountId = :accountId AND `Transaction`.fromAccountId != parent_tx.fromAccountId) OR
                (`Transaction`.toAccountId = :accountId AND `Transaction`.toAccountId != parent_tx.fromAccountId)
            ))
        """

        private const val V_BLOTTER_FILTER = """
            (:periodStart IS NULL OR `Transaction`.datetime BETWEEN :periodStart AND :periodEnd) AND
            (:accountId IS NULL OR ($V_ACCOUNT_FILTER)) AND
            (:currencyId IS NULL OR a1.currencyId = :currencyId OR `Transaction`.originalCurrencyId = :currencyId) AND
            (:categoryIds IS NULL OR cat.id IN (:categoryIds))
        """

        private const val V_BLOTTER = """
            SELECT
                ${BlotterEntry.V_BLOTTER_ENTRY_COLUMNS}
            FROM
                `Transaction`
                ${BlotterEntry.V_BLOTTER_ENTRY_COMMON_JOINS}
        """

        private const val V_FILTERED_BLOTTER_COMMON = """
            `Transaction`.type = :type AND
            (:periodStart IS NULL OR `Transaction`.datetime >= :periodStart) AND
            (:periodEndExclusive IS NULL OR `Transaction`.datetime < :periodEndExclusive) AND
            (:currencyId IS NULL OR a1.currencyId = :currencyId OR COALESCE(`Transaction`.originalCurrencyId, parent_tx.originalCurrencyId) = :currencyId) AND
            (
                (:hasCategoryFilter = 0 AND :includeNoCategory = 0) OR
                (:hasCategoryFilter = 1 AND `Transaction`.categoryId IN (:categoryIds)) OR
                (:includeNoCategory = 1 AND `Transaction`.categoryId IS NULL)
            ) AND
            (
                (:hasPayeeFilter = 0 AND :includeNoPayee = 0) OR
                (:hasPayeeFilter = 1 AND COALESCE(`Transaction`.payeeId, parent_tx.payeeId) IN (:payeeIds)) OR
                (:includeNoPayee = 1 AND COALESCE(`Transaction`.payeeId, parent_tx.payeeId) IS NULL)
            ) AND
            (:hasTagFilter = 0 OR EXISTS (
                SELECT 1 FROM TransactionTag AS filter_tt
                WHERE (filter_tt.transactionId = `Transaction`.id
                    OR (`Transaction`.parentId IS NOT NULL AND filter_tt.transactionId = `Transaction`.parentId))
                  AND filter_tt.tagId IN (:tagIds)
            )) AND
            (:notePattern IS NULL OR
                LOWER(COALESCE(`Transaction`.note, '')) LIKE :notePattern ESCAPE '\' OR
                LOWER(COALESCE(parent_tx.note, '')) LIKE :notePattern ESCAPE '\'
            ) AND
            (:hasStatusFilter = 0 OR `Transaction`.status IN (:statuses))
        """

        private const val V_REPORTS_ONLY_WHERE = """
            (:reportsOnly = 0 OR (
                a1.isIncludeIntoReports = 1 AND
                (`Transaction`.toAccountId IS NULL OR a2.isIncludeIntoReports = 0)
            ))
        """

        private const val V_FILTERED_BLOTTER_PAGE_WHERE = """
            $V_FILTERED_BLOTTER_COMMON AND
            $V_REPORTS_ONLY_WHERE AND
            (
                (:expandSplits = 0 AND (
                    (:accountId IS NULL AND `Transaction`.parentId IS NULL) OR
                    (:accountId IS NOT NULL AND ($V_ACCOUNT_FILTER))
                ))
                OR
                (:expandSplits = 1 AND `Transaction`.isSplitParent = 0 AND (
                    :accountId IS NULL OR
                    `Transaction`.fromAccountId = :accountId OR
                    `Transaction`.toAccountId = :accountId
                ))
            )
        """

        private const val V_FILTERED_BLOTTER_SEARCH_JOINS = """
            INNER JOIN Account AS a1 ON a1.id = `Transaction`.fromAccountId
            LEFT OUTER JOIN `Transaction` AS parent_tx ON parent_tx.id = `Transaction`.parentId
            LEFT OUTER JOIN Account AS a2 ON a2.id = `Transaction`.toAccountId
            LEFT OUTER JOIN Category AS cat ON cat.id = `Transaction`.categoryId
            LEFT OUTER JOIN Payee AS pp ON pp.id = `Transaction`.payeeId
            LEFT OUTER JOIN Payee AS parent_pp ON parent_pp.id = parent_tx.payeeId
        """

        private const val V_TX_SCALED_FROM_AMOUNT = """
            (ABS(`Transaction`.fromAmount) * CASE MAX(0, MIN(3, COALESCE(
                (SELECT cur.decimals FROM Currency AS cur WHERE cur.id = a1.currencyId),
                2
            )))
                WHEN 0 THEN 1000
                WHEN 1 THEN 100
                WHEN 2 THEN 10
                ELSE 1
            END)
        """

        private const val V_TX_SCALED_TO_AMOUNT = """
            (ABS(`Transaction`.toAmount) * CASE MAX(0, MIN(3, COALESCE(
                (SELECT cur.decimals FROM Currency AS cur WHERE cur.id = a2.currencyId),
                2
            )))
                WHEN 0 THEN 1000
                WHEN 1 THEN 100
                WHEN 2 THEN 10
                ELSE 1
            END)
        """

        private const val V_TX_SCALED_ORIG_AMOUNT = """
            (ABS(`Transaction`.originalFromAmount) * CASE MAX(0, MIN(3, COALESCE(
                (SELECT cur.decimals FROM Currency AS cur WHERE cur.id = `Transaction`.originalCurrencyId),
                2
            )))
                WHEN 0 THEN 1000
                WHEN 1 THEN 100
                WHEN 2 THEN 10
                ELSE 1
            END)
        """

        private const val V_PARENT_SCALED_FROM_AMOUNT = """
            (ABS(parent_tx.fromAmount) * CASE MAX(0, MIN(3, COALESCE(
                (SELECT cur.decimals
                 FROM Account AS parent_a1
                 INNER JOIN Currency AS cur ON cur.id = parent_a1.currencyId
                 WHERE parent_a1.id = parent_tx.fromAccountId),
                2
            )))
                WHEN 0 THEN 1000
                WHEN 1 THEN 100
                WHEN 2 THEN 10
                ELSE 1
            END)
        """

        private const val V_PARENT_SCALED_ORIG_AMOUNT = """
            (ABS(parent_tx.originalFromAmount) * CASE MAX(0, MIN(3, COALESCE(
                (SELECT cur.decimals FROM Currency AS cur WHERE cur.id = parent_tx.originalCurrencyId),
                2
            )))
                WHEN 0 THEN 1000
                WHEN 1 THEN 100
                WHEN 2 THEN 10
                ELSE 1
            END)
        """

        private const val V_SPLIT_SCALED_FROM_AMOUNT = """
            (ABS(split_tx.fromAmount) * CASE
                WHEN COALESCE(split_c1.decimals, 2) <= 0 THEN 1000
                WHEN split_c1.decimals = 1 THEN 100
                WHEN split_c1.decimals = 2 THEN 10
                ELSE 1
            END)
        """

        private const val V_SPLIT_SCALED_TO_AMOUNT = """
            (ABS(split_tx.toAmount) * CASE
                WHEN COALESCE(split_c2.decimals, 2) <= 0 THEN 1000
                WHEN split_c2.decimals = 1 THEN 100
                WHEN split_c2.decimals = 2 THEN 10
                ELSE 1
            END)
        """

        private const val V_SPLIT_SCALED_ORIG_AMOUNT = """
            (ABS(split_tx.originalFromAmount) * CASE
                WHEN COALESCE(split_orig_c.decimals, 2) <= 0 THEN 1000
                WHEN split_orig_c.decimals = 1 THEN 100
                WHEN split_orig_c.decimals = 2 THEN 10
                ELSE 1
            END)
        """

        private const val V_SEARCH_AMOUNT_ACTIVE =
            "(:searchAmountMin IS NOT NULL OR :searchAmountMax IS NOT NULL)"

        private const val V_TX_AMOUNT_SEARCH_MATCH = """
            ($V_SEARCH_AMOUNT_ACTIVE AND (
                ((:searchAmountMin IS NULL OR $V_TX_SCALED_FROM_AMOUNT >= :searchAmountMin)
                    AND (:searchAmountMax IS NULL OR $V_TX_SCALED_FROM_AMOUNT <= :searchAmountMax))
                OR (`Transaction`.toAccountId IS NOT NULL
                    AND (:searchAmountMin IS NULL OR $V_TX_SCALED_TO_AMOUNT >= :searchAmountMin)
                    AND (:searchAmountMax IS NULL OR $V_TX_SCALED_TO_AMOUNT <= :searchAmountMax))
                OR (`Transaction`.originalCurrencyId IS NOT NULL
                    AND (:searchAmountMin IS NULL OR $V_TX_SCALED_ORIG_AMOUNT >= :searchAmountMin)
                    AND (:searchAmountMax IS NULL OR $V_TX_SCALED_ORIG_AMOUNT <= :searchAmountMax))
                OR (`Transaction`.parentId IS NOT NULL
                    AND :hasCategoryFilter = 0
                    AND :includeNoCategory = 0
                    AND :hasTagFilter = 0
                    AND (:accountId IS NULL OR parent_tx.fromAccountId = :accountId)
                    AND (
                        ((:searchAmountMin IS NULL OR $V_PARENT_SCALED_FROM_AMOUNT >= :searchAmountMin)
                            AND (:searchAmountMax IS NULL OR $V_PARENT_SCALED_FROM_AMOUNT <= :searchAmountMax))
                        OR (parent_tx.originalCurrencyId IS NOT NULL
                            AND (:searchAmountMin IS NULL OR $V_PARENT_SCALED_ORIG_AMOUNT >= :searchAmountMin)
                            AND (:searchAmountMax IS NULL OR $V_PARENT_SCALED_ORIG_AMOUNT <= :searchAmountMax))
                    ))
            ))
        """

        private const val V_SPLIT_AMOUNT_SEARCH_MATCH = """
            ($V_SEARCH_AMOUNT_ACTIVE AND (
                ((:searchAmountMin IS NULL OR $V_SPLIT_SCALED_FROM_AMOUNT >= :searchAmountMin)
                    AND (:searchAmountMax IS NULL OR $V_SPLIT_SCALED_FROM_AMOUNT <= :searchAmountMax))
                OR (split_tx.toAccountId IS NOT NULL
                    AND (:searchAmountMin IS NULL OR $V_SPLIT_SCALED_TO_AMOUNT >= :searchAmountMin)
                    AND (:searchAmountMax IS NULL OR $V_SPLIT_SCALED_TO_AMOUNT <= :searchAmountMax))
                OR (split_tx.originalCurrencyId IS NOT NULL
                    AND (:searchAmountMin IS NULL OR $V_SPLIT_SCALED_ORIG_AMOUNT >= :searchAmountMin)
                    AND (:searchAmountMax IS NULL OR $V_SPLIT_SCALED_ORIG_AMOUNT <= :searchAmountMax))
            ))
        """

        private const val V_FILTERED_BLOTTER_SEARCH_WHERE = """
            (:searchPattern IS NULL OR
                LOWER(
                    COALESCE(a1.title, '') || ' ' ||
                    COALESCE(a2.title, '') || ' ' ||
                    COALESCE(cat.title, '') || ' ' ||
                    COALESCE(pp.title, '') || ' ' ||
                    COALESCE(pp.aliases, '') || ' ' ||
                    COALESCE(parent_pp.title, '') || ' ' ||
                    COALESCE(parent_pp.aliases, '') || ' ' ||
                    COALESCE(`Transaction`.note, '') || ' ' ||
                    COALESCE(parent_tx.note, '')
                ) LIKE :searchPattern ESCAPE '\' OR
                $V_TX_AMOUNT_SEARCH_MATCH OR
                EXISTS (
                    SELECT 1
                    FROM TransactionTag AS search_tt
                    INNER JOIN Tag AS search_tag ON search_tag.id = search_tt.tagId
                    WHERE (search_tt.transactionId = `Transaction`.id
                        OR (`Transaction`.parentId IS NOT NULL AND search_tt.transactionId = `Transaction`.parentId))
                      AND LOWER(COALESCE(search_tag.title, '')) LIKE :searchPattern ESCAPE '\'
                ) OR
                (`Transaction`.isSplitParent = 1 AND EXISTS (
                    SELECT 1
                    FROM `Transaction` AS split_tx
                    LEFT OUTER JOIN Category AS split_cat ON split_cat.id = split_tx.categoryId
                    LEFT OUTER JOIN Account AS split_a1 ON split_a1.id = split_tx.fromAccountId
                    LEFT OUTER JOIN Account AS split_a2 ON split_a2.id = split_tx.toAccountId
                    LEFT OUTER JOIN Currency AS split_c1 ON split_c1.id = split_a1.currencyId
                    LEFT OUTER JOIN Currency AS split_c2 ON split_c2.id = split_a2.currencyId
                    LEFT OUTER JOIN Currency AS split_orig_c ON split_orig_c.id = split_tx.originalCurrencyId
                    WHERE split_tx.parentId = `Transaction`.id AND (
                        LOWER(
                            COALESCE(split_cat.title, '') || ' ' ||
                            COALESCE(split_a1.title, '') || ' ' ||
                            COALESCE(split_a2.title, '') || ' ' ||
                            COALESCE(split_tx.note, '')
                        ) LIKE :searchPattern ESCAPE '\' OR
                        $V_SPLIT_AMOUNT_SEARCH_MATCH OR
                        EXISTS (
                            SELECT 1
                            FROM TransactionTag AS split_tt
                            INNER JOIN Tag AS split_tag ON split_tag.id = split_tt.tagId
                            WHERE split_tt.transactionId = split_tx.id
                              AND LOWER(COALESCE(split_tag.title, '')) LIKE :searchPattern ESCAPE '\'
                        )
                    )
                ))
            )
        """

        private const val V_FILTERED_TOTAL_WHERE = """
            $V_FILTERED_BLOTTER_COMMON AND
            $V_REPORTS_ONLY_WHERE AND
            $V_FILTERED_BLOTTER_SEARCH_WHERE AND
            `Transaction`.isSplitParent = 0 AND
            (
                :accountId IS NULL OR
                `Transaction`.fromAccountId = :accountId OR
                `Transaction`.toAccountId = :accountId
            )
        """

        private const val V_TOTAL_IS_INCLUDED = """
            (
                :reportsOnly = 1 OR
                :accountId IS NOT NULL OR
                (`Transaction`.toAccountId IS NULL AND a1.isIncludeIntoTotals = 1) OR
                (`Transaction`.toAccountId IS NOT NULL AND a1.isIncludeIntoTotals != a2.isIncludeIntoTotals)
            )
        """

        private const val V_TOTAL_IS_FROM_SIDE = """
            (
                :reportsOnly = 1 OR
                COALESCE(`Transaction`.fromAccountId = :accountId, a1.isIncludeIntoTotals = 1)
            )
        """

        private const val V_FILTERED_TOTAL_BASE = """
            SELECT
                `Transaction`.datetime AS datetime,
                CASE WHEN $V_TOTAL_IS_INCLUDED THEN 1 ELSE 0 END AS isIncluded,
                CASE WHEN $V_TOTAL_IS_FROM_SIDE THEN 1 ELSE 0 END AS isFromSide,
                a1.currencyId AS fromCurrencyId,
                `Transaction`.fromAmount AS fromAmount,
                `Transaction`.toAccountId AS toAccountId,
                a2.currencyId AS toCurrencyId,
                `Transaction`.toAmount AS toAmount,
                `Transaction`.originalCurrencyId AS originalCurrencyId,
                `Transaction`.originalFromAmount AS originalFromAmount
            FROM `Transaction`
            $V_FILTERED_BLOTTER_SEARCH_JOINS
            WHERE
                $V_FILTERED_TOTAL_WHERE
        """

        private const val V_BASE_DIRECT_AMOUNT_IN_TARGET = """
            CASE
                WHEN isIncluded = 0 THEN 0
                WHEN fromCurrencyId = :targetCurrencyId THEN
                    CASE WHEN isFromSide = 1 THEN fromAmount ELSE -fromAmount END
                WHEN toAccountId IS NOT NULL AND toCurrencyId = :targetCurrencyId THEN
                    CASE WHEN isFromSide = 1 THEN -toAmount ELSE toAmount END
                WHEN originalCurrencyId = :targetCurrencyId THEN
                    CASE WHEN isFromSide = 1 THEN originalFromAmount ELSE -originalFromAmount END
                ELSE 0
            END
        """

        private const val V_BASE_NEEDS_CONVERSION = """
            (
                isIncluded = 1 AND
                fromCurrencyId != :targetCurrencyId AND
                (toAccountId IS NULL OR toCurrencyId != :targetCurrencyId) AND
                (originalCurrencyId IS NULL OR originalCurrencyId != :targetCurrencyId)
            )
        """

        // For report drill-down blotters (reportsOnly = 1), compute the running balance from the
        // filtered transactions themselves (accumulated oldest-to-newest per currency) instead of
        // showing each account's overall RunningBalance.
        private const val V_REPORT_BLOTTER = """
            WITH filtered AS (
                SELECT
                    `Transaction`.id AS txId,
                    `Transaction`.datetime AS txDatetime,
                    a1.currencyId AS fromCurrencyId,
                    `Transaction`.fromAmount AS txFromAmount
                FROM `Transaction`
                $V_FILTERED_BLOTTER_SEARCH_JOINS
                WHERE
                    $V_FILTERED_BLOTTER_PAGE_WHERE AND
                    $V_FILTERED_BLOTTER_SEARCH_WHERE
            ),
            running AS (
                SELECT
                    txId,
                    SUM(txFromAmount) OVER (
                        PARTITION BY fromCurrencyId
                        ORDER BY txDatetime ASC, txId ASC
                        ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW
                    ) AS runningBalance
                FROM filtered
            )
            SELECT
                ${BlotterEntry.V_BLOTTER_ENTRY_BASE_COLUMNS},
                running.runningBalance AS fromAccountBalance,
                NULL AS toAccountBalance
            FROM running
            INNER JOIN `Transaction` ON `Transaction`.id = running.txId
            ${BlotterEntry.V_BLOTTER_ENTRY_BASE_JOINS}
        """
    }

    @Query("SELECT * FROM Currency WHERE isDefault = 1 LIMIT 1")
    suspend fun getHomeCurrency(): Currency?

    @Query("SELECT * FROM Currency")
    suspend fun getAllCurrencies(): List<Currency>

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
            `Transaction`.type = :type AND
            ($V_ACCOUNT_FILTER)
        """
    )
    suspend fun getTransactionsForAccount(
        accountId: AccountId,
        type: TransactionType = TransactionType.REGULAR,
    ): List<BlotterEntry>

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
        LEFT OUTER JOIN Payee AS parent_pp ON parent_pp.id = parent_tx.payeeId
        WHERE
            $V_FILTERED_BLOTTER_PAGE_WHERE AND
            $V_FILTERED_BLOTTER_SEARCH_WHERE
        ORDER BY `Transaction`.datetime DESC, `Transaction`.id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getFilteredBlotterPage(
        periodStart: Instant?,
        periodEndExclusive: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        hasCategoryFilter: Boolean,
        categoryIds: List<CategoryId>,
        hasPayeeFilter: Boolean,
        payeeIds: List<PayeeId>,
        hasTagFilter: Boolean,
        tagIds: List<TagId>,
        notePattern: String?,
        hasStatusFilter: Boolean,
        statuses: List<TransactionStatus>,
        expandSplits: Boolean,
        limit: Int,
        offset: Int,
        searchPattern: String? = null,
        searchAmountMin: Long? = null,
        searchAmountMax: Long? = null,
        reportsOnly: Boolean = false,
        includeNoCategory: Boolean = false,
        includeNoPayee: Boolean = false,
        type: TransactionType = TransactionType.REGULAR,
    ): List<BlotterEntry>

    @Query(
        """
        $V_BLOTTER
        LEFT OUTER JOIN Payee AS parent_pp ON parent_pp.id = parent_tx.payeeId
        WHERE
            $V_FILTERED_BLOTTER_PAGE_WHERE AND
            $V_FILTERED_BLOTTER_SEARCH_WHERE
        ORDER BY `Transaction`.datetime ASC, `Transaction`.id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getFilteredBlotterPageAsc(
        periodStart: Instant?,
        periodEndExclusive: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        hasCategoryFilter: Boolean,
        categoryIds: List<CategoryId>,
        hasPayeeFilter: Boolean,
        payeeIds: List<PayeeId>,
        hasTagFilter: Boolean,
        tagIds: List<TagId>,
        notePattern: String?,
        hasStatusFilter: Boolean,
        statuses: List<TransactionStatus>,
        expandSplits: Boolean,
        limit: Int,
        offset: Int,
        searchPattern: String? = null,
        searchAmountMin: Long? = null,
        searchAmountMax: Long? = null,
        reportsOnly: Boolean = false,
        includeNoCategory: Boolean = false,
        includeNoPayee: Boolean = false,
        type: TransactionType = TransactionType.REGULAR,
    ): List<BlotterEntry>

    @Query(
        """
        $V_REPORT_BLOTTER
        ORDER BY `Transaction`.datetime DESC, `Transaction`.id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getReportBlotterPage(
        periodStart: Instant?,
        periodEndExclusive: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        hasCategoryFilter: Boolean,
        categoryIds: List<CategoryId>,
        hasPayeeFilter: Boolean,
        payeeIds: List<PayeeId>,
        hasTagFilter: Boolean,
        tagIds: List<TagId>,
        notePattern: String?,
        hasStatusFilter: Boolean,
        statuses: List<TransactionStatus>,
        expandSplits: Boolean,
        limit: Int,
        offset: Int,
        searchPattern: String? = null,
        searchAmountMin: Long? = null,
        searchAmountMax: Long? = null,
        reportsOnly: Boolean = true,
        includeNoCategory: Boolean = false,
        includeNoPayee: Boolean = false,
        type: TransactionType = TransactionType.REGULAR,
    ): List<BlotterEntry>

    @Query(
        """
        $V_REPORT_BLOTTER
        ORDER BY `Transaction`.datetime ASC, `Transaction`.id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getReportBlotterPageAsc(
        periodStart: Instant?,
        periodEndExclusive: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        hasCategoryFilter: Boolean,
        categoryIds: List<CategoryId>,
        hasPayeeFilter: Boolean,
        payeeIds: List<PayeeId>,
        hasTagFilter: Boolean,
        tagIds: List<TagId>,
        notePattern: String?,
        hasStatusFilter: Boolean,
        statuses: List<TransactionStatus>,
        expandSplits: Boolean,
        limit: Int,
        offset: Int,
        searchPattern: String? = null,
        searchAmountMin: Long? = null,
        searchAmountMax: Long? = null,
        reportsOnly: Boolean = true,
        includeNoCategory: Boolean = false,
        includeNoPayee: Boolean = false,
        type: TransactionType = TransactionType.REGULAR,
    ): List<BlotterEntry>

    @Query(
        """
        SELECT COUNT(*)
        FROM `Transaction`
        $V_FILTERED_BLOTTER_SEARCH_JOINS
        WHERE
            $V_FILTERED_BLOTTER_PAGE_WHERE AND
            $V_FILTERED_BLOTTER_SEARCH_WHERE AND
            (:minDatetimeInclusive IS NULL OR `Transaction`.datetime >= :minDatetimeInclusive) AND
            (:maxDatetimeExclusive IS NULL OR `Transaction`.datetime < :maxDatetimeExclusive)
        """
    )
    suspend fun getFilteredBlotterCount(
        periodStart: Instant?,
        periodEndExclusive: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        hasCategoryFilter: Boolean,
        categoryIds: List<CategoryId>,
        hasPayeeFilter: Boolean,
        payeeIds: List<PayeeId>,
        hasTagFilter: Boolean,
        tagIds: List<TagId>,
        notePattern: String?,
        hasStatusFilter: Boolean,
        statuses: List<TransactionStatus>,
        expandSplits: Boolean,
        searchPattern: String? = null,
        searchAmountMin: Long? = null,
        searchAmountMax: Long? = null,
        reportsOnly: Boolean = false,
        includeNoCategory: Boolean = false,
        includeNoPayee: Boolean = false,
        minDatetimeInclusive: Instant? = null,
        maxDatetimeExclusive: Instant? = null,
        type: TransactionType = TransactionType.REGULAR,
    ): Int

    @Query(
        """
        SELECT `Transaction`.id
        FROM `Transaction`
        $V_FILTERED_BLOTTER_SEARCH_JOINS
        WHERE
            $V_FILTERED_BLOTTER_PAGE_WHERE AND
            $V_FILTERED_BLOTTER_SEARCH_WHERE
        ORDER BY `Transaction`.datetime DESC, `Transaction`.id DESC
        """
    )
    suspend fun getFilteredBlotterTransactionIds(
        periodStart: Instant?,
        periodEndExclusive: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        hasCategoryFilter: Boolean,
        categoryIds: List<CategoryId>,
        hasPayeeFilter: Boolean,
        payeeIds: List<PayeeId>,
        hasTagFilter: Boolean,
        tagIds: List<TagId>,
        notePattern: String?,
        hasStatusFilter: Boolean,
        statuses: List<TransactionStatus>,
        expandSplits: Boolean,
        searchPattern: String? = null,
        searchAmountMin: Long? = null,
        searchAmountMax: Long? = null,
        reportsOnly: Boolean = false,
        includeNoCategory: Boolean = false,
        includeNoPayee: Boolean = false,
        type: TransactionType = TransactionType.REGULAR,
    ): List<TransactionId>

    @Query(
        """
        WITH base AS (
            $V_FILTERED_TOTAL_BASE
        )
        SELECT
            COUNT(*) AS rowCount,
            COALESCE(SUM($V_BASE_DIRECT_AMOUNT_IN_TARGET), 0) AS directSum,
            COALESCE(SUM(CASE WHEN $V_BASE_NEEDS_CONVERSION THEN 1 ELSE 0 END), 0) AS needsConversionCount
        FROM base
        """
    )
    suspend fun getFilteredBlotterTotalSummary(
        targetCurrencyId: CurrencyId,
        periodStart: Instant?,
        periodEndExclusive: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        hasCategoryFilter: Boolean,
        categoryIds: List<CategoryId>,
        hasPayeeFilter: Boolean,
        payeeIds: List<PayeeId>,
        hasTagFilter: Boolean,
        tagIds: List<TagId>,
        notePattern: String?,
        hasStatusFilter: Boolean,
        statuses: List<TransactionStatus>,
        searchPattern: String? = null,
        searchAmountMin: Long? = null,
        searchAmountMax: Long? = null,
        reportsOnly: Boolean = false,
        includeNoCategory: Boolean = false,
        includeNoPayee: Boolean = false,
        type: TransactionType = TransactionType.REGULAR,
    ): BlotterTotalSummaryRow

    @Query(
        """
        WITH base AS (
            $V_FILTERED_TOTAL_BASE
        ),
        classified AS (
            SELECT
                CASE
                    WHEN isIncluded = 0 THEN NULL
                    WHEN isFromSide = 1 THEN fromCurrencyId
                    ELSE toCurrencyId
                END AS nativeCurrencyId,
                CASE
                    WHEN isIncluded = 0 THEN 0
                    WHEN isFromSide = 1 THEN fromAmount
                    ELSE toAmount
                END AS nativeAmount,
                $V_BASE_DIRECT_AMOUNT_IN_TARGET AS directConvertedAmount,
                CASE WHEN $V_BASE_NEEDS_CONVERSION THEN 1 ELSE 0 END AS needsConversion
            FROM base
        )
        SELECT
            nativeCurrencyId,
            COUNT(*) AS itemCount,
            COALESCE(SUM(nativeAmount), 0) AS nativeSum,
            COALESCE(SUM(directConvertedAmount), 0) AS directConvertedSum,
            COALESCE(SUM(needsConversion), 0) AS needsConversionCount
        FROM classified
        GROUP BY nativeCurrencyId
        """
    )
    suspend fun getFilteredBlotterCurrencyTotalSummaries(
        targetCurrencyId: CurrencyId,
        periodStart: Instant?,
        periodEndExclusive: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        hasCategoryFilter: Boolean,
        categoryIds: List<CategoryId>,
        hasPayeeFilter: Boolean,
        payeeIds: List<PayeeId>,
        hasTagFilter: Boolean,
        tagIds: List<TagId>,
        notePattern: String?,
        hasStatusFilter: Boolean,
        statuses: List<TransactionStatus>,
        searchPattern: String? = null,
        searchAmountMin: Long? = null,
        searchAmountMax: Long? = null,
        reportsOnly: Boolean = false,
        includeNoCategory: Boolean = false,
        includeNoPayee: Boolean = false,
        type: TransactionType = TransactionType.REGULAR,
    ): List<BlotterCurrencyTotalSummaryRow>

    @Query(
        """
        WITH base AS (
            $V_FILTERED_TOTAL_BASE
        )
        SELECT
            datetime,
            CASE WHEN isFromSide = 1 THEN fromCurrencyId ELSE toCurrencyId END AS nativeCurrencyId,
            CASE WHEN isFromSide = 1 THEN fromAmount ELSE toAmount END AS nativeAmount
        FROM base
        WHERE
            $V_BASE_NEEDS_CONVERSION
        """
    )
    suspend fun getFilteredBlotterConversionRows(
        targetCurrencyId: CurrencyId,
        periodStart: Instant?,
        periodEndExclusive: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        hasCategoryFilter: Boolean,
        categoryIds: List<CategoryId>,
        hasPayeeFilter: Boolean,
        payeeIds: List<PayeeId>,
        hasTagFilter: Boolean,
        tagIds: List<TagId>,
        notePattern: String?,
        hasStatusFilter: Boolean,
        statuses: List<TransactionStatus>,
        searchPattern: String? = null,
        searchAmountMin: Long? = null,
        searchAmountMax: Long? = null,
        reportsOnly: Boolean = false,
        includeNoCategory: Boolean = false,
        includeNoPayee: Boolean = false,
        type: TransactionType = TransactionType.REGULAR,
    ): List<BlotterTotalConversionRow>

    @Query(
        """
        SELECT
            `Transaction`.id,
            `Transaction`.datetime,
            `Transaction`.fromAccountId,
            `Transaction`.toAccountId,
            a1.currencyId AS fromAccountCurrencyId,
            `Transaction`.fromAmount,
            `Transaction`.originalCurrencyId,
            `Transaction`.originalFromAmount,
            `Transaction`.categoryId,
            COALESCE(`Transaction`.payeeId, parent_tx.payeeId) AS payeeId,
            (
                SELECT GROUP_CONCAT(DISTINCT rt_tt.tagId)
                FROM TransactionTag AS rt_tt
                WHERE rt_tt.transactionId = `Transaction`.id
                   OR (`Transaction`.parentId IS NOT NULL AND rt_tt.transactionId = `Transaction`.parentId)
            ) AS tagIdsCsv
        FROM `Transaction`
        INNER JOIN Account AS a1 ON a1.id = `Transaction`.fromAccountId
        LEFT OUTER JOIN Account AS a2 ON a2.id = `Transaction`.toAccountId
        LEFT OUTER JOIN `Transaction` AS parent_tx ON parent_tx.id = `Transaction`.parentId
        WHERE
            $V_FILTERED_BLOTTER_COMMON AND
            `Transaction`.isSplitParent = 0 AND
            a1.isIncludeIntoReports = 1 AND
            (:includeTransfers = 1 OR `Transaction`.toAccountId IS NULL OR a2.isIncludeIntoReports = 0) AND
            (:accountId IS NULL OR `Transaction`.fromAccountId = :accountId)
        """
    )
    suspend fun getFilteredTransactionsForReport(
        periodStart: Instant?,
        periodEndExclusive: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        hasCategoryFilter: Boolean,
        categoryIds: List<CategoryId>,
        hasPayeeFilter: Boolean,
        payeeIds: List<PayeeId>,
        hasTagFilter: Boolean,
        tagIds: List<TagId>,
        notePattern: String?,
        hasStatusFilter: Boolean,
        statuses: List<TransactionStatus>,
        includeTransfers: Boolean = false,
        includeNoCategory: Boolean = false,
        includeNoPayee: Boolean = false,
        type: TransactionType = TransactionType.REGULAR,
    ): List<ReportTransactionRow>

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM `Transaction` WHERE type = :type AND parentId IS NULL)
            + CASE WHEN EXISTS(SELECT 1 FROM Account) THEN 0 ELSE 0 END
            + CASE WHEN EXISTS(SELECT 1 FROM Category) THEN 0 ELSE 0 END
            + CASE WHEN EXISTS(SELECT 1 FROM RunningBalance) THEN 0 ELSE 0 END
            + CASE WHEN EXISTS(SELECT 1 FROM Tag) THEN 0 ELSE 0 END
            + CASE WHEN EXISTS(SELECT 1 FROM TransactionTag) THEN 0 ELSE 0 END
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
            `Transaction`.type = :type AND
            `Transaction`.parentId IS NULL
        ORDER BY `Transaction`.datetime DESC, `Transaction`.id DESC
        """
    )
    fun observeTemplates(
        type: TransactionType = TransactionType.TEMPLATE,
    ): Flow<List<BlotterEntry>>

    @Query(
        """
        $V_BLOTTER
        WHERE
            `Transaction`.type = :type AND
            `Transaction`.parentId IS NULL AND
            `Transaction`.datetime >= :startInclusive AND
            `Transaction`.datetime <= :endInclusive
        ORDER BY `Transaction`.datetime ASC, `Transaction`.id ASC
        """
    )
    fun observeRegularTransactionsInRange(
        startInclusive: Instant,
        endInclusive: Instant,
        type: TransactionType = TransactionType.REGULAR,
    ): Flow<List<BlotterEntry>>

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
            COALESCE(SUM(`Transaction`.fromAmount), 0) AS total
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
            COALESCE(SUM(`Transaction`.toAmount), 0) AS total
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

    @Query(
        """
        $V_BLOTTER
        WHERE `Transaction`.id = :transactionId
        LIMIT 1
        """
    )
    suspend fun getBlotterEntryById(transactionId: TransactionId): BlotterEntry?

    @Query(
        """
        $V_BLOTTER
        WHERE `Transaction`.id IN (:transactionIds)
        ORDER BY `Transaction`.datetime DESC, `Transaction`.id DESC
        """
    )
    suspend fun getBlotterEntriesByIds(transactionIds: List<TransactionId>): List<BlotterEntry>

    @Query(
        """
        $V_BLOTTER
        WHERE `Transaction`.parentId = :parentId
        ORDER BY `Transaction`.id ASC
        """
    )
    suspend fun getSplitBlotterEntries(parentId: TransactionId): List<BlotterEntry>

    @Query(
        """
        SELECT
            a.title AS name,
            a.type AS type,
            a.listValues AS listValues,
            ta.value AS value
        FROM TransactionAttribute AS ta
        INNER JOIN Attribute AS a ON a.id = ta.attributeId
        WHERE ta.transactionId = :transactionId
        ORDER BY a.title COLLATE NOCASE ASC, a.id ASC
        """
    )
    suspend fun getAttributesForTransaction(transactionId: TransactionId): List<TransactionAttributeDetail>
}
