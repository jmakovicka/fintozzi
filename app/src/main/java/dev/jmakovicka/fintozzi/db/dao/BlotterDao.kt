package dev.jmakovicka.fintozzi.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateRange
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import java.util.SortedMap
import kotlin.math.roundToLong
import kotlin.time.Instant


@Dao
abstract class BlotterDao {
    companion object {
        data class BlotterFilter(
            val period: LocalDateRange? = null,
            val accountId: AccountId? = null,
            val currencyId: CurrencyId? = null,
            val categoryIds: Set<CategoryId>? = null,
        )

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

        data class TotalByCurrency(
            val currencyId: CurrencyId,
            val total: Long = 0
        )

        data class ExchangeRateByDate(
            val rateDate: LocalDate,
            val rate: Double
        )

        private data class ExchangeRateRequest(
            val from: CurrencyId,
            val to: CurrencyId
        )

        private const val V_BLOTTER = """
    SELECT
        ${BlotterEntry.V_BLOTTER_ENTRY_COLUMNS}
    FROM
        `Transaction`
        ${BlotterEntry.V_BLOTTER_ENTRY_COMMON_JOINS}
"""

    }

    @Query("SELECT * FROM Currency WHERE isDefault = 1 LIMIT 1")
    abstract suspend fun getHomeCurrency(): Currency?

    @Query(
        """
    SELECT rateDate, rate from CurrencyExchangeRate
    WHERE
        fromCurrencyId = :fromCurrencyId AND
        toCurrencyId = :toCurrencyId AND 
        rateDate <= :endRateDate
        """
    )
    abstract suspend fun getCurrencyExchangeRatesUpTo(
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
    abstract suspend fun getTransactionsForAccount(accountId: AccountId): List<BlotterEntry>

    @Query(
        """
        $V_BLOTTER
        WHERE
            `Transaction`.isSplitParent = 0
    """
    )
    abstract suspend fun getAllTransactionsExcludeSplits(): List<BlotterEntry>

    @Query(
        """
        $V_BLOTTER
        WHERE
            $V_BLOTTER_FILTER
        ORDER BY `Transaction`.datetime DESC
    """
    )
    protected abstract suspend fun getTransactionsForAccountFiltered(
        periodStart: Instant?, periodEnd: Instant?,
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
    protected abstract suspend fun getAllTransactions(): List<BlotterEntry>

    @Query(
        """
        SELECT
            a1.currencyId as currencyId,
            SUM(fromAmount) as total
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
    protected abstract suspend fun getTransactionsSumByCurrencyFrom(
        periodStart: Instant?, periodEnd: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        categoryIds: Set<CategoryId>?
    ): List<TotalByCurrency>

    @Query(
        """
        SELECT
            a2.currencyId as currencyId,
            SUM(toAmount) as total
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
    protected abstract suspend fun getTransactionsSumByCurrencyTo(
        periodStart: Instant?, periodEnd: Instant?,
        accountId: AccountId?,
        currencyId: CurrencyId?,
        categoryIds: Set<CategoryId>?
    ): List<TotalByCurrency>

    protected fun dateRangeToInstants(range: LocalDateRange?): Pair<Instant?, Instant?> =
        Pair(
            range?.start?.atStartOfDayIn(TimeZone.currentSystemDefault()),
            range?.endInclusive?.plus(1, DateTimeUnit.DAY)
                ?.atStartOfDayIn(TimeZone.currentSystemDefault())
        )

    open suspend fun getTransactionsForAccountFiltered(blotterFilter: BlotterFilter = BlotterFilter()): List<BlotterEntry> {
        val (periodStartInstant, periodEndInstant) = dateRangeToInstants(blotterFilter.period)

        return getTransactionsForAccountFiltered(
            periodStartInstant,
            periodEndInstant,
            blotterFilter.accountId,
            blotterFilter.currencyId,
            blotterFilter.categoryIds
        )
    }

    open suspend fun getTransactionsSumByCurrency(blotterFilter: BlotterFilter = BlotterFilter()): List<TotalByCurrency> {
        val (periodStartInstant, periodEndInstant) = dateRangeToInstants(blotterFilter.period)

        val sums: List<List<TotalByCurrency>> = coroutineScope {
            val sumFrom = async {
                getTransactionsSumByCurrencyFrom(
                    periodStartInstant,
                    periodEndInstant,
                    blotterFilter.accountId,
                    blotterFilter.currencyId,
                    blotterFilter.categoryIds
                )
            }
            val sumTo = async {
                getTransactionsSumByCurrencyTo(
                    periodStartInstant,
                    periodEndInstant,
                    blotterFilter.accountId,
                    blotterFilter.currencyId,
                    blotterFilter.categoryIds
                )
            }

            awaitAll(sumFrom, sumTo)
        }

        return sums.flatten()
            .groupBy { it.currencyId }
            .map { (currId, transactions) ->
                TotalByCurrency(currId, transactions.sumOf { it.total })
            }
    }

    private fun getConvertedAmount(
        toCurrencyId: CurrencyId,
        accountId: AccountId?,
        entry: BlotterEntry,
        rateGetter: ((fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId, rateDate: LocalDate) -> Double?)? = null
    ): Long? {
        val transaction = entry.transaction

        if (accountId == null) {
            // Ignore accounts not included into totals.
            if (transaction.toAccountId == null && !entry.fromAccount.isIncludeIntoTotals)
                return 0L

            // Ignore transfers if computing the global balance.
            // Except if only one side is included into totals.
            if (transaction.toAccountId != null && entry.fromAccount.isIncludeIntoTotals == entry.toAccount!!.isIncludeIntoTotals)
                return 0L
        }

        val isFromAccount = (accountId == null && entry.fromAccount.isIncludeIntoTotals) || accountId == transaction.fromAccountId

        // Handle cases where no conversion is needed
        when (toCurrencyId) {
            entry.fromAccount.currencyId -> {
                return if (isFromAccount) transaction.fromAmount else -transaction.fromAmount
            }
            entry.toAccount?.currencyId -> {
                // Note: A 'toAmount' on the 'from' account is a debit, hence the negation.
                return if (isFromAccount) -transaction.toAmount else transaction.toAmount
            }
            transaction.originalCurrencyId -> {
                return if (isFromAccount) transaction.originalFromAmount else -transaction.originalFromAmount
            }
        }

        // If no direct match, proceed with currency conversion
        return performCurrencyConversion(
            toCurrencyId = toCurrencyId,
            accountId = accountId,
            entry = entry,
            rateGetter = rateGetter
        )
    }

    private fun performCurrencyConversion(
        toCurrencyId: CurrencyId,
        accountId: AccountId?,
        entry: BlotterEntry,
        rateGetter: ((fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId, rateDate: LocalDate) -> Double?)?
    ): Long? {
        // If rateGetter is not provided, we cannot proceed.
        if (rateGetter == null) return null

        val transaction = entry.transaction

        // Determine the source currency and amount based on the account.
        val sourceCurrencyId: CurrencyId
        val sourceAmount: Long
        if ((accountId == null && entry.fromAccount.isIncludeIntoTotals) || accountId == transaction.fromAccountId) {
            sourceCurrencyId = entry.fromAccount.currencyId
            sourceAmount = transaction.fromAmount
        } else {
            requireNotNull(entry.toAccount) { "toAccount should be non-null in $entry" }
            sourceCurrencyId = entry.toAccount.currencyId
            sourceAmount = transaction.toAmount
        }

        // Extract the date for the exchange rate lookup.
        val transactionDate = transaction.datetime
            .toLocalDateTime(TimeZone.UTC)
            .date

        // Fetch the exchange rate.
        val exchangeRate = rateGetter(
            sourceCurrencyId,
            toCurrencyId,
            transactionDate
        )

        // Calculate and return the converted amount.
        return exchangeRate?.let { rate ->
            (sourceAmount * rate).roundToLong()
        }
    }

    /**
     * Calculates the total balance of a list of transactions in a specified target currency.
     *
     * This function is optimized to minimize database queries for currency exchange rates by:
     * 1. Grouping all transactions that require currency conversion by their currency pair.
     * 2. For each pair, fetching all necessary historical rates (including a fallback rate before the first transaction)
     *    in a single efficient batch query.
     * 3. Caching these rates in a SortedMap for fast, in-memory lookups.
     * 4. Calculating the total balance by converting each transaction's amount.
     *
     * @return The total balance in the target currency, or null if any transaction could not be converted.
     */
    private suspend fun calculateTotalBalance(
        targetCurrencyId: CurrencyId,
        transactions: List<BlotterEntry>,
        accountId: AccountId? = null
    ): Long? {
        // 1. COLLECT: Identify transactions needing conversion and group them by required exchange rate.
        val transactionsNeedingConversion = transactions
            .filter { getConvertedAmount(targetCurrencyId, accountId, it) == null }
            .groupBy { ExchangeRateRequest(from = it.fromAccount.currencyId, to = targetCurrencyId) }

        if (transactionsNeedingConversion.isEmpty()) {
            // Optimization: If no conversions are needed, calculate the sum directly.
            return transactions.sumOf { getConvertedAmount(targetCurrencyId, accountId, it)!! }
        }

        // 2. FETCH: Build an efficient rate cache for all required conversions.
        val rateCache = buildRateCache(transactionsNeedingConversion)

        // 3. CALCULATE: Map transactions to amounts using the pre-fetched rate cache.
        val amounts = transactions.mapNotNull { entry ->
            getConvertedAmount(targetCurrencyId, accountId, entry) { from, to, date ->
                // This lambda now performs a fast, in-memory lookup.
                findRate(rateCache, from, to, date)
            }
        }

        // If the number of successfully converted amounts is less than the total, a conversion failed.
        if (amounts.size != transactions.size) {
            return null // A transaction failed to convert.
        }

        return amounts.sum()
    }

    /**
     * Builds a cache of exchange rates needed for the given transactions.
     * It fetches rates bidirectionally (e.g., USD->EUR and EUR->USD) to ensure coverage.
     */
    private suspend fun buildRateCache(
        transactionsByRequest: Map<ExchangeRateRequest, List<BlotterEntry>>
    ): Map<ExchangeRateRequest, SortedMap<LocalDate, Double>> {
        val rateCache = mutableMapOf<ExchangeRateRequest, SortedMap<LocalDate, Double>>()

        transactionsByRequest.forEach { (request, entries) ->
            val dateRange = findDateRange(entries)

            // Fetch rates for the primary direction (e.g., USD -> EUR)
            val directRates = fetchRatesForRange(request.from, request.to, dateRange)
            rateCache[request] = directRates

            // Fetch rates for the inverse direction (e.g., EUR -> USD) and store them inverted.
            val inverseRequest = ExchangeRateRequest(from = request.to, to = request.from)
            if (rateCache.containsKey(inverseRequest)) return@forEach // Already processed

            val inverseRates = fetchRatesForRange(request.to, request.from, dateRange)
            rateCache[inverseRequest] = inverseRates
        }
        return rateCache
    }

    /**
     * Finds the closest available exchange rate on or before a given date from the cache.
     * It intelligently handles both direct (e.g., USD->EUR) and inverse (EUR->USD) rates.
     */
    private fun findRate(
        rateCache: Map<ExchangeRateRequest, SortedMap<LocalDate, Double>>,
        from: CurrencyId,
        to: CurrencyId,
        date: LocalDate
    ): Double? {
        // Try the direct rate first (e.g., USD -> EUR)
        val directRequest = ExchangeRateRequest(from, to)
        rateCache[directRequest]?.let { rates ->
            // headMap is efficient for finding all keys <= date. lastKey gets the latest one.
            val rateDate = rates.headMap(date.plus(1, DateTimeUnit.DAY)).keys.lastOrNull()
            if (rateDate != null) return rates[rateDate]
        }

        // Fallback: Try the inverse rate (e.g., EUR -> USD) and calculate 1/rate
        val inverseRequest = ExchangeRateRequest(to, from)
        rateCache[inverseRequest]?.let { rates ->
            val rateDate = rates.headMap(date.plus(1, DateTimeUnit.DAY)).keys.lastOrNull()
            if (rateDate != null) return 1.0 / rates[rateDate]!!
        }

        return null // No rate found in either direction
    }

    /**
     * Fetches all historical rates for a currency pair up to and including the end of a date range.
     * This includes the last known rate *before* the start of the range as a fallback.
     */
    private suspend fun fetchRatesForRange(
        from: CurrencyId,
        to: CurrencyId,
        range: ClosedRange<LocalDate>
    ): SortedMap<LocalDate, Double> {
        // A single, more robust query to get all rates up to the max date.
        val rates = getCurrencyExchangeRatesUpTo(
            fromCurrencyId = from,
            toCurrencyId = to,
            endRateDate = range.endInclusive
        )
        return rates.associateTo(sortedMapOf()) { it.rateDate to it.rate }
    }

    /**
     * Determines the minimum and maximum transaction dates for a list of entries.
     */
    private fun findDateRange(entries: List<BlotterEntry>): ClosedRange<LocalDate> {
        val minDate = entries.minOf { it.transaction.datetime }.toLocalDateTime(TimeZone.UTC).date
        val maxDate = entries.maxOf { it.transaction.datetime }.toLocalDateTime(TimeZone.UTC).date
        return minDate..maxDate
    }

    suspend fun getAccountBalance(toCurrencyId: CurrencyId, accountId: AccountId): Long? {
        val transactions = getTransactionsForAccount(accountId)

        return calculateTotalBalance(toCurrencyId, transactions, accountId)
    }

    suspend fun getBlotterBalance(toCurrencyId: CurrencyId): Long? {
        val transactions = getAllTransactionsExcludeSplits()

        return calculateTotalBalance(toCurrencyId, transactions)
    }

    suspend fun getBlotterBalanceInHomeCurrency(): Long? {
        val homeCurrency = getHomeCurrency() ?: return null
        val transactions = getAllTransactionsExcludeSplits()

        return calculateTotalBalance(homeCurrency.id, transactions)
    }

}