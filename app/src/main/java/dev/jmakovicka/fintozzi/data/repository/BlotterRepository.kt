package dev.jmakovicka.fintozzi.data.repository

import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalEntry
import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalsBreakdown
import dev.jmakovicka.fintozzi.data.totals.HomeTotalSummary
import dev.jmakovicka.fintozzi.data.totals.TotalsCalculatorUtils
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.TotalByCurrency
import dev.jmakovicka.fintozzi.db.dao.TransactionAttributeDetail
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.LocationId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateRange
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import java.util.SortedMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToLong
import kotlin.time.Instant

data class BlotterFilter(
    val period: LocalDateRange? = null,
    val accountId: AccountId? = null,
    val currencyId: CurrencyId? = null,
    val categoryIds: Set<CategoryId>? = null,
)

sealed interface BlotterTotalResult {
    data object Empty : BlotterTotalResult
    data class Value(val amount: Long, val currency: Currency) : BlotterTotalResult
    data object MissingExchangeRate : BlotterTotalResult
}

data class BlotterTransactionDetails(
    val entry: BlotterEntry,
    val splits: List<BlotterEntry>,
    val attributes: List<TransactionAttributeDetail>,
    val locationResolvedAddress: String?,
)

@Singleton
class BlotterRepository @Inject constructor(
    private val blotterDao: BlotterDao
) {
    private data class ExchangeRateRequest(
        val from: CurrencyId,
        val to: CurrencyId
    )

    private data class PreparedBlotterFilter(
        val periodStart: Instant?,
        val periodEndExclusive: Instant?,
        val accountId: AccountId?,
        val currencyId: CurrencyId?,
        val hasCategoryFilter: Boolean,
        val categoryIds: List<CategoryId>,
        val hasPayeeFilter: Boolean,
        val payeeIds: List<PayeeId>,
        val hasProjectFilter: Boolean,
        val projectIds: List<ProjectId>,
        val hasLocationFilter: Boolean,
        val locationIds: List<LocationId>,
        val notePattern: String?,
        val status: TransactionStatus?,
    )

    private fun dateRangeToInstants(range: LocalDateRange?): Pair<Instant?, Instant?> =
        Pair(
            range?.start?.atStartOfDayIn(TimeZone.currentSystemDefault()),
            range?.endInclusive?.plus(1, DateTimeUnit.DAY)
                ?.atStartOfDayIn(TimeZone.currentSystemDefault())
        )

    private fun prepareFilter(
        criteria: BlotterFilterCriteria,
        expandedCategoryIds: Set<CategoryId>,
        today: LocalDate,
    ): PreparedBlotterFilter {
        val (periodStart, periodEndExclusive) = dateRangeToInstants(criteria.period?.toDateRange(today))
        val hasCategoryFilter = expandedCategoryIds.isNotEmpty()
        val hasPayeeFilter = criteria.payeeIds.isNotEmpty()
        val hasProjectFilter = criteria.projectIds.isNotEmpty()
        val hasLocationFilter = criteria.locationIds.isNotEmpty()

        return PreparedBlotterFilter(
            periodStart = periodStart,
            periodEndExclusive = periodEndExclusive,
            accountId = criteria.accountId,
            currencyId = criteria.currencyId,
            hasCategoryFilter = hasCategoryFilter,
            categoryIds = if (hasCategoryFilter) expandedCategoryIds.toList() else SENTINEL_CATEGORY_IDS,
            hasPayeeFilter = hasPayeeFilter,
            payeeIds = if (hasPayeeFilter) criteria.payeeIds.toList() else SENTINEL_PAYEE_IDS,
            hasProjectFilter = hasProjectFilter,
            projectIds = if (hasProjectFilter) criteria.projectIds.toList() else SENTINEL_PROJECT_IDS,
            hasLocationFilter = hasLocationFilter,
            locationIds = if (hasLocationFilter) criteria.locationIds.toList() else SENTINEL_LOCATION_IDS,
            notePattern = BlotterFilterUtils.buildNoteLikePattern(criteria.noteQuery),
            status = criteria.status,
        )
    }

    suspend fun getTransactionsForAccountFiltered(
        blotterFilter: BlotterFilter = BlotterFilter()
    ): List<BlotterEntry> {
        val (periodStartInstant, periodEndInstant) = dateRangeToInstants(blotterFilter.period)

        return blotterDao.getTransactionsForAccountFiltered(
            periodStart = periodStartInstant,
            periodEnd = periodEndInstant,
            accountId = blotterFilter.accountId,
            currencyId = blotterFilter.currencyId,
            categoryIds = blotterFilter.categoryIds
        )
    }

    suspend fun getTransactionsSumByCurrency(
        blotterFilter: BlotterFilter = BlotterFilter()
    ): List<TotalByCurrency> {
        val (periodStartInstant, periodEndInstant) = dateRangeToInstants(blotterFilter.period)

        val sums: List<List<TotalByCurrency>> = coroutineScope {
            val sumFrom = async {
                blotterDao.getTransactionsSumByCurrencyFrom(
                    periodStart = periodStartInstant,
                    periodEnd = periodEndInstant,
                    accountId = blotterFilter.accountId,
                    currencyId = blotterFilter.currencyId,
                    categoryIds = blotterFilter.categoryIds
                )
            }
            val sumTo = async {
                blotterDao.getTransactionsSumByCurrencyTo(
                    periodStart = periodStartInstant,
                    periodEnd = periodEndInstant,
                    accountId = blotterFilter.accountId,
                    currencyId = blotterFilter.currencyId,
                    categoryIds = blotterFilter.categoryIds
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

    suspend fun getAccountBalance(toCurrencyId: CurrencyId, accountId: AccountId): Long? {
        val transactions = blotterDao.getTransactionsForAccount(accountId)

        return calculateTotalBalance(toCurrencyId, transactions, accountId)
    }

    suspend fun getBlotterBalance(toCurrencyId: CurrencyId): Long? {
        val transactions = blotterDao.getAllTransactionsExcludeSplits()

        return calculateTotalBalance(toCurrencyId, transactions)
    }

    suspend fun getFilteredBlotterPage(
        criteria: BlotterFilterCriteria,
        expandedCategoryIds: Set<CategoryId>,
        today: LocalDate,
        limit: Int,
        offset: Int,
    ): List<BlotterEntry> {
        val filter = prepareFilter(criteria, expandedCategoryIds, today)

        return blotterDao.getFilteredBlotterPage(
            periodStart = filter.periodStart,
            periodEndExclusive = filter.periodEndExclusive,
            accountId = filter.accountId,
            currencyId = filter.currencyId,
            hasCategoryFilter = filter.hasCategoryFilter,
            categoryIds = filter.categoryIds,
            hasPayeeFilter = filter.hasPayeeFilter,
            payeeIds = filter.payeeIds,
            hasProjectFilter = filter.hasProjectFilter,
            projectIds = filter.projectIds,
            hasLocationFilter = filter.hasLocationFilter,
            locationIds = filter.locationIds,
            notePattern = filter.notePattern,
            status = filter.status,
            expandSplits = criteria.shouldExpandSplits,
            limit = limit,
            offset = offset,
        )
    }

    suspend fun getFilteredBlotterCount(
        criteria: BlotterFilterCriteria,
        expandedCategoryIds: Set<CategoryId>,
        today: LocalDate,
    ): Int {
        val filter = prepareFilter(criteria, expandedCategoryIds, today)

        return blotterDao.getFilteredBlotterCount(
            periodStart = filter.periodStart,
            periodEndExclusive = filter.periodEndExclusive,
            accountId = filter.accountId,
            currencyId = filter.currencyId,
            hasCategoryFilter = filter.hasCategoryFilter,
            categoryIds = filter.categoryIds,
            hasPayeeFilter = filter.hasPayeeFilter,
            payeeIds = filter.payeeIds,
            hasProjectFilter = filter.hasProjectFilter,
            projectIds = filter.projectIds,
            hasLocationFilter = filter.hasLocationFilter,
            locationIds = filter.locationIds,
            notePattern = filter.notePattern,
            status = filter.status,
            expandSplits = criteria.shouldExpandSplits,
        )
    }

    fun observeGlobalBlotterCount(): Flow<Int> = blotterDao.observeGlobalBlotterCount()

    fun observeTemplates(): Flow<List<BlotterEntry>> = blotterDao.observeTemplates()

    suspend fun getTransactionDetails(transactionId: TransactionId): BlotterTransactionDetails? {
        val rawEntry = blotterDao.getBlotterEntryById(transactionId) ?: return null
        val entry = rawEntry.transaction.parentId?.let { parentId ->
            blotterDao.getBlotterEntryById(parentId)
        } ?: rawEntry

        val splits = if (entry.transaction.isSplitParent) {
            blotterDao.getSplitBlotterEntries(entry.transaction.id)
        } else {
            emptyList()
        }
        val attributes = blotterDao.getAttributesForTransaction(entry.transaction.id)
        val locationResolvedAddress = entry.transaction.locationId?.let { locationId ->
            blotterDao.getLocationResolvedAddress(locationId)
        }

        return BlotterTransactionDetails(
            entry = entry,
            splits = splits,
            attributes = attributes,
            locationResolvedAddress = locationResolvedAddress,
        )
    }

    suspend fun getBlotterBalanceInHomeCurrency(): Long? {
        val homeCurrency = blotterDao.getHomeCurrency() ?: return null
        val transactions = blotterDao.getAllTransactionsExcludeSplits()

        return calculateTotalBalance(homeCurrency.id, transactions)
    }

    suspend fun getFilteredBlotterTotal(
        criteria: BlotterFilterCriteria,
        expandedCategoryIds: Set<CategoryId>,
        accounts: Map<AccountId, Account>,
        currencies: Map<CurrencyId, Currency>,
        today: LocalDate,
    ): BlotterTotalResult {
        val preferredCurrency = when {
            criteria.accountId != null -> accounts[criteria.accountId]?.currencyId?.let { currencies[it] }
            criteria.currencyId != null -> currencies[criteria.currencyId]
            else -> null
        }
        val targetCurrency = preferredCurrency
            ?: TotalsCalculatorUtils.findDefaultCurrency(currencies)
            ?: blotterDao.getHomeCurrency()
            ?: return BlotterTotalResult.Empty

        val transactions = fetchFilteredTransactionsForTotal(
            criteria = criteria,
            expandedCategoryIds = expandedCategoryIds,
            today = today,
        )
        if (transactions.isEmpty()) return BlotterTotalResult.Empty

        val total = calculateTotalBalance(
            targetCurrencyId = targetCurrency.id,
            transactions = transactions,
            accountId = criteria.accountId,
        ) ?: return BlotterTotalResult.MissingExchangeRate
        return BlotterTotalResult.Value(amount = total, currency = targetCurrency)
    }

    suspend fun getFilteredBlotterTotalsBreakdown(
        criteria: BlotterFilterCriteria,
        expandedCategoryIds: Set<CategoryId>,
        accounts: Map<AccountId, Account>,
        currencies: Map<CurrencyId, Currency>,
        today: LocalDate,
    ): CurrencyTotalsBreakdown {
        val fallbackCurrencyId = criteria.accountId?.let { accounts[it]?.currencyId }
            ?: criteria.currencyId
        val homeCurrency = resolveHomeCurrency(
            currencies = currencies,
            fallbackCurrencyId = fallbackCurrencyId,
        ) ?: return CurrencyTotalsBreakdown.EMPTY

        val transactions = fetchFilteredTransactionsForTotal(
            criteria = criteria,
            expandedCategoryIds = expandedCategoryIds,
            today = today,
        )
        if (transactions.isEmpty()) return CurrencyTotalsBreakdown.EMPTY

        val transactionsNeedingConversion = groupTransactionsNeedingConversion(
            targetCurrencyId = homeCurrency.id,
            transactions = transactions,
            accountId = criteria.accountId,
        )

        val rateCache = if (transactionsNeedingConversion.isEmpty()) {
            emptyMap()
        } else {
            buildRateCache(transactionsNeedingConversion)
        }

        return calculateTotalsBreakdown(
            transactions = transactions,
            currencies = currencies,
            homeCurrency = homeCurrency,
            accountId = criteria.accountId,
        ) { from, to, date ->
            findRate(rateCache, from, to, date)
        }
    }

    private suspend fun resolveHomeCurrency(
        currencies: Map<CurrencyId, Currency>,
        fallbackCurrencyId: CurrencyId? = null,
    ): Currency? =
        TotalsCalculatorUtils.findDefaultCurrency(currencies)
            ?: blotterDao.getHomeCurrency()
            ?: TotalsCalculatorUtils.resolveHomeCurrency(
                currencies = currencies,
                fallbackCurrency = fallbackCurrencyId?.let { currencies[it] },
            )

    private suspend fun fetchFilteredTransactionsForTotal(
        criteria: BlotterFilterCriteria,
        expandedCategoryIds: Set<CategoryId>,
        today: LocalDate,
    ): List<BlotterEntry> {
        val filter = prepareFilter(criteria, expandedCategoryIds, today)

        return blotterDao.getFilteredTransactionsForTotal(
            periodStart = filter.periodStart,
            periodEndExclusive = filter.periodEndExclusive,
            accountId = filter.accountId,
            currencyId = filter.currencyId,
            hasCategoryFilter = filter.hasCategoryFilter,
            categoryIds = filter.categoryIds,
            hasPayeeFilter = filter.hasPayeeFilter,
            payeeIds = filter.payeeIds,
            hasProjectFilter = filter.hasProjectFilter,
            projectIds = filter.projectIds,
            hasLocationFilter = filter.hasLocationFilter,
            locationIds = filter.locationIds,
            notePattern = filter.notePattern,
            status = filter.status,
        )
    }

    private fun groupTransactionsNeedingConversion(
        targetCurrencyId: CurrencyId,
        transactions: List<BlotterEntry>,
        accountId: AccountId?,
    ): Map<ExchangeRateRequest, List<BlotterEntry>> = transactions
        .filter { getConvertedAmount(targetCurrencyId, accountId, it) == null }
        .groupBy { entry ->
            val side = requireNotNull(resolveIncludedSide(entry, accountId))
            ExchangeRateRequest(from = side.nativeCurrencyId, to = targetCurrencyId)
        }

    /**
     * Calculates the total balance of a list of transactions in a specified target currency.
     *
     * Minimizes database queries for currency exchange rates by grouping required currency pairs,
     * batch-fetching historical rates up to the max transaction date, and caching them in a SortedMap.
     *
     * @return The total balance in the target currency, or null if any transaction could not be converted.
     */
    private suspend fun calculateTotalBalance(
        targetCurrencyId: CurrencyId,
        transactions: List<BlotterEntry>,
        accountId: AccountId? = null
    ): Long? {
        val transactionsNeedingConversion = groupTransactionsNeedingConversion(
            targetCurrencyId = targetCurrencyId,
            transactions = transactions,
            accountId = accountId,
        )

        if (transactionsNeedingConversion.isEmpty()) {
            return transactions.sumOf { getConvertedAmount(targetCurrencyId, accountId, it)!! }
        }

        val rateCache = buildRateCache(transactionsNeedingConversion)

        val amounts = transactions.mapNotNull { entry ->
            getConvertedAmount(targetCurrencyId, accountId, entry) { from, to, date ->
                findRate(rateCache, from, to, date)
            }
        }

        if (amounts.size != transactions.size) {
            return null
        }

        return amounts.sum()
    }

    private suspend fun buildRateCache(
        transactionsByRequest: Map<ExchangeRateRequest, List<BlotterEntry>>
    ): Map<ExchangeRateRequest, SortedMap<LocalDate, Double>> {
        val rateCache = mutableMapOf<ExchangeRateRequest, SortedMap<LocalDate, Double>>()

        transactionsByRequest.forEach { (request, entries) ->
            val dateRange = findDateRange(entries)

            val directRates = fetchRatesForRange(request.from, request.to, dateRange)
            rateCache[request] = directRates

            val inverseRequest = ExchangeRateRequest(from = request.to, to = request.from)
            if (rateCache.containsKey(inverseRequest)) return@forEach

            val inverseRates = fetchRatesForRange(request.to, request.from, dateRange)
            rateCache[inverseRequest] = inverseRates
        }
        return rateCache
    }

    private fun findRate(
        rateCache: Map<ExchangeRateRequest, SortedMap<LocalDate, Double>>,
        from: CurrencyId,
        to: CurrencyId,
        date: LocalDate
    ): Double? {
        val nextDay = date.plus(1, DateTimeUnit.DAY)
        val directRates = rateCache[ExchangeRateRequest(from, to)]
        val directDate = directRates?.headMap(nextDay)?.keys?.lastOrNull()
        val directRate = directDate?.let { directRates[it] }

        val inverseRates = rateCache[ExchangeRateRequest(to, from)]
        val inverseDate = inverseRates?.headMap(nextDay)?.keys?.lastOrNull()
        val inverseRate = inverseDate?.let { inverseRates[it] }

        return TotalsCalculatorUtils.selectValidRate(
            directRate = directRate,
            directDate = directDate,
            inverseRate = inverseRate,
            inverseDate = inverseDate,
        )
    }

    private suspend fun fetchRatesForRange(
        from: CurrencyId,
        to: CurrencyId,
        range: ClosedRange<LocalDate>
    ): SortedMap<LocalDate, Double> {
        val rates = blotterDao.getCurrencyExchangeRatesUpTo(
            fromCurrencyId = from,
            toCurrencyId = to,
            endRateDate = range.endInclusive
        )
        return rates.associateTo(sortedMapOf()) { it.rateDate to it.rate }
    }

    private fun findDateRange(entries: List<BlotterEntry>): ClosedRange<LocalDate> {
        val minDate = entries.minOf { it.transaction.datetime }.toLocalDateTime(TimeZone.UTC).date
        val maxDate = entries.maxOf { it.transaction.datetime }.toLocalDateTime(TimeZone.UTC).date
        return minDate..maxDate
    }

    private data class IncludedBlotterSide(
        val isFromAccount: Boolean,
        val nativeCurrencyId: CurrencyId,
        val nativeAmount: Long,
    )

    private data class IncludedBlotterEntry(
        val entry: BlotterEntry,
        val side: IncludedBlotterSide,
    )

    internal companion object {
        val SENTINEL_CATEGORY_IDS = listOf(CategoryId(-1))
        val SENTINEL_PAYEE_IDS = listOf(PayeeId(-1))
        val SENTINEL_PROJECT_IDS = listOf(ProjectId(-1))
        val SENTINEL_LOCATION_IDS = listOf(LocationId(-1))

        private fun resolveIncludedSide(
            entry: BlotterEntry,
            accountId: AccountId?,
        ): IncludedBlotterSide? {
            val tx = entry.transaction
            if (accountId == null) {
                // Ignore accounts not included into totals.
                if (tx.toAccountId == null && !entry.fromAccount.isIncludeIntoTotals) {
                    return null
                }

                // Ignore transfers if computing the global balance,
                // except when only one side is included into totals.
                if (tx.toAccountId != null &&
                    entry.fromAccount.isIncludeIntoTotals == entry.toAccount!!.isIncludeIntoTotals
                ) {
                    return null
                }
            }

            val isFromAccount = (accountId == null && entry.fromAccount.isIncludeIntoTotals) ||
                accountId == tx.fromAccountId
            return if (isFromAccount) {
                IncludedBlotterSide(
                    isFromAccount = true,
                    nativeCurrencyId = entry.fromAccount.currencyId,
                    nativeAmount = tx.fromAmount,
                )
            } else {
                requireNotNull(entry.toAccount) { "toAccount should be non-null in $entry" }
                IncludedBlotterSide(
                    isFromAccount = false,
                    nativeCurrencyId = entry.toAccount.currencyId,
                    nativeAmount = tx.toAmount,
                )
            }
        }

        internal fun calculateTotalsBreakdown(
            transactions: List<BlotterEntry>,
            currencies: Map<CurrencyId, Currency>,
            homeCurrency: Currency,
            accountId: AccountId? = null,
            rateGetter: ((fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId, rateDate: LocalDate) -> Double?)? = null,
        ): CurrencyTotalsBreakdown {
            if (transactions.isEmpty()) return CurrencyTotalsBreakdown.EMPTY

            val included = ArrayList<IncludedBlotterEntry>(transactions.size)
            for (entry in transactions) {
                val side = resolveIncludedSide(entry, accountId) ?: continue
                included.add(IncludedBlotterEntry(entry = entry, side = side))
            }

            if (included.isEmpty()) {
                return CurrencyTotalsBreakdown(
                    entries = emptyList(),
                    homeTotal = HomeTotalSummary.Value(amount = 0L, currency = homeCurrency),
                )
            }

            val entries = included
                .groupBy { it.side.nativeCurrencyId }
                .map { (currencyId, group) ->
                    val currency = currencies[currencyId]
                        ?: CurrencyTotalsBreakdown.fallbackCurrency(currencyId)
                    val nativeSum = group.sumOf { it.side.nativeAmount }
                    val isHome = currencyId == homeCurrency.id
                    if (isHome) {
                        CurrencyTotalEntry(
                            currency = currency,
                            amount = nativeSum,
                            itemCount = group.size,
                            isHomeCurrency = true,
                            convertedAmount = nativeSum,
                            exchangeRate = null,
                        )
                    } else {
                        var convertedSum = 0L
                        var allConverted = true
                        for (item in group) {
                            val converted = getConvertedAmount(
                                toCurrencyId = homeCurrency.id,
                                accountId = accountId,
                                entry = item.entry,
                                rateGetter = rateGetter,
                            )
                            if (converted == null) {
                                allConverted = false
                                break
                            }
                            convertedSum += converted
                        }
                        CurrencyTotalEntry(
                            currency = currency,
                            amount = nativeSum,
                            itemCount = group.size,
                            isHomeCurrency = false,
                            convertedAmount = if (allConverted) convertedSum else null,
                            exchangeRate = null,
                        )
                    }
                }

            return CurrencyTotalsBreakdown.fromEntries(entries, homeCurrency)
        }

        private fun getConvertedAmount(
            toCurrencyId: CurrencyId,
            accountId: AccountId?,
            entry: BlotterEntry,
            rateGetter: ((fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId, rateDate: LocalDate) -> Double?)? = null,
        ): Long? {
            val side = resolveIncludedSide(entry, accountId) ?: return 0L
            val transaction = entry.transaction

            // Handle cases where no conversion is needed
            when (toCurrencyId) {
                entry.fromAccount.currencyId -> {
                    return if (side.isFromAccount) transaction.fromAmount else -transaction.fromAmount
                }
                entry.toAccount?.currencyId -> {
                    // Note: A 'toAmount' on the 'from' account is a debit, hence the negation.
                    return if (side.isFromAccount) -transaction.toAmount else transaction.toAmount
                }
                transaction.originalCurrencyId -> {
                    return if (side.isFromAccount) transaction.originalFromAmount else -transaction.originalFromAmount
                }
            }

            // If no direct match, proceed with currency conversion
            return performCurrencyConversion(
                toCurrencyId = toCurrencyId,
                side = side,
                datetime = transaction.datetime,
                rateGetter = rateGetter,
            )
        }

        private fun performCurrencyConversion(
            toCurrencyId: CurrencyId,
            side: IncludedBlotterSide,
            datetime: Instant,
            rateGetter: ((fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId, rateDate: LocalDate) -> Double?)?,
        ): Long? {
            if (rateGetter == null) return null

            val transactionDate = datetime
                .toLocalDateTime(TimeZone.UTC)
                .date

            val exchangeRate = rateGetter(
                side.nativeCurrencyId,
                toCurrencyId,
                transactionDate,
            )

            return exchangeRate?.let { rate ->
                (side.nativeAmount * rate).roundToLong()
            }
        }
    }
}
