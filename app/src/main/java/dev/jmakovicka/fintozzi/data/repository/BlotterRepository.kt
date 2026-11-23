package dev.jmakovicka.fintozzi.data.repository

import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalEntry
import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalsBreakdown
import dev.jmakovicka.fintozzi.data.totals.HomeTotalSummary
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

    private fun dateRangeToInstants(range: LocalDateRange?): Pair<Instant?, Instant?> =
        Pair(
            range?.start?.atStartOfDayIn(TimeZone.currentSystemDefault()),
            range?.endInclusive?.plus(1, DateTimeUnit.DAY)
                ?.atStartOfDayIn(TimeZone.currentSystemDefault())
        )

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
        val (periodStart, periodEndExclusive) = dateRangeToInstants(criteria.period?.toDateRange(today))
        val hasCategoryFilter = expandedCategoryIds.isNotEmpty()
        val hasPayeeFilter = criteria.payeeIds.isNotEmpty()
        val hasProjectFilter = criteria.projectIds.isNotEmpty()
        val hasLocationFilter = criteria.locationIds.isNotEmpty()

        return blotterDao.getFilteredBlotterPage(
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
            expandSplits = criteria.shouldExpandSplits,
            limit = limit,
            offset = offset,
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
        val targetCurrency = when {
            criteria.accountId != null -> accounts[criteria.accountId]?.currencyId?.let { currencies[it] }
                ?: currencies.values.firstOrNull { it.isDefault }
                ?: blotterDao.getHomeCurrency()
            criteria.currencyId != null -> currencies[criteria.currencyId]
                ?: currencies.values.firstOrNull { it.isDefault }
                ?: blotterDao.getHomeCurrency()
            else -> currencies.values.firstOrNull { it.isDefault }
                ?: blotterDao.getHomeCurrency()
        } ?: return BlotterTotalResult.Empty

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
    ): Currency? {
        val defaultCurrency = currencies.values
            .filter { it.isDefault }
            .minWithOrNull(compareBy<Currency> { it.sortOrder }.thenBy { it.id.value })
        if (defaultCurrency != null) return defaultCurrency

        blotterDao.getHomeCurrency()?.let { return it }

        if (fallbackCurrencyId != null) {
            currencies[fallbackCurrencyId]?.let { return it }
        }

        return currencies.values
            .minWithOrNull(compareBy<Currency> { it.sortOrder }.thenBy { it.id.value })
    }

    private suspend fun fetchFilteredTransactionsForTotal(
        criteria: BlotterFilterCriteria,
        expandedCategoryIds: Set<CategoryId>,
        today: LocalDate,
    ): List<BlotterEntry> {
        val (periodStart, periodEndExclusive) = dateRangeToInstants(criteria.period?.toDateRange(today))
        val hasCategoryFilter = expandedCategoryIds.isNotEmpty()
        val hasPayeeFilter = criteria.payeeIds.isNotEmpty()
        val hasProjectFilter = criteria.projectIds.isNotEmpty()
        val hasLocationFilter = criteria.locationIds.isNotEmpty()

        return blotterDao.getFilteredTransactionsForTotal(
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

    private fun groupTransactionsNeedingConversion(
        targetCurrencyId: CurrencyId,
        transactions: List<BlotterEntry>,
        accountId: AccountId?,
    ): Map<ExchangeRateRequest, List<BlotterEntry>> = transactions
        .filter { getConvertedAmount(targetCurrencyId, accountId, it) == null }
        .groupBy { entry ->
            val isFromAccount = (accountId == null && entry.fromAccount.isIncludeIntoTotals) ||
                accountId == entry.transaction.fromAccountId
            val sourceCurrencyId = if (isFromAccount) {
                entry.fromAccount.currencyId
            } else {
                entry.toAccount?.currencyId ?: entry.fromAccount.currencyId
            }
            ExchangeRateRequest(from = sourceCurrencyId, to = targetCurrencyId)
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
        val directRate = directDate?.let { directRates[it] }?.takeIf { it.isFinite() && it > 0.0 }

        val inverseRates = rateCache[ExchangeRateRequest(to, from)]
        val inverseDate = inverseRates?.headMap(nextDay)?.keys?.lastOrNull()
        val inverseRate = inverseDate?.let { inverseRates[it] }?.takeIf { it.isFinite() && it > 0.0 }

        return when {
            directRate != null && inverseRate != null -> {
                if (directDate >= inverseDate) directRate else 1.0 / inverseRate
            }
            directRate != null -> directRate
            inverseRate != null -> 1.0 / inverseRate
            else -> null
        }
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

    private data class IncludedBlotterEntry(
        val entry: BlotterEntry,
        val nativeCurrencyId: CurrencyId,
        val nativeAmount: Long,
    )

    internal companion object {
        val SENTINEL_CATEGORY_IDS = listOf(CategoryId(-1))
        val SENTINEL_PAYEE_IDS = listOf(PayeeId(-1))
        val SENTINEL_PROJECT_IDS = listOf(ProjectId(-1))
        val SENTINEL_LOCATION_IDS = listOf(LocationId(-1))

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
                val tx = entry.transaction
                if (accountId == null) {
                    if (tx.toAccountId == null && !entry.fromAccount.isIncludeIntoTotals) continue
                    if (tx.toAccountId != null &&
                        entry.fromAccount.isIncludeIntoTotals == entry.toAccount!!.isIncludeIntoTotals
                    ) {
                        continue
                    }
                }
                val isFromAccount = (accountId == null && entry.fromAccount.isIncludeIntoTotals) ||
                    accountId == tx.fromAccountId
                val nativeCurrencyId = if (isFromAccount) {
                    entry.fromAccount.currencyId
                } else {
                    requireNotNull(entry.toAccount) { "toAccount should be non-null in $entry" }
                    entry.toAccount.currencyId
                }
                val nativeAmount = if (isFromAccount) tx.fromAmount else tx.toAmount
                included.add(
                    IncludedBlotterEntry(
                        entry = entry,
                        nativeCurrencyId = nativeCurrencyId,
                        nativeAmount = nativeAmount,
                    ),
                )
            }

            if (included.isEmpty()) {
                return CurrencyTotalsBreakdown(
                    entries = emptyList(),
                    homeTotal = HomeTotalSummary.Value(amount = 0L, currency = homeCurrency),
                )
            }

            val entries = included
                .groupBy { it.nativeCurrencyId }
                .map { (currencyId, group) ->
                    val currency = currencies[currencyId]
                        ?: CurrencyTotalsBreakdown.fallbackCurrency(currencyId)
                    val nativeSum = group.sumOf { it.nativeAmount }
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
                .sortedWith(CurrencyTotalsBreakdown.ENTRY_COMPARATOR)

            val missingCurrencies = entries
                .filter { !it.isHomeCurrency && it.convertedAmount == null }
                .map { it.currency }

            val homeTotal = if (missingCurrencies.isNotEmpty()) {
                HomeTotalSummary.MissingExchangeRates(
                    homeCurrency = homeCurrency,
                    missingCurrencies = missingCurrencies,
                )
            } else {
                HomeTotalSummary.Value(
                    amount = entries.sumOf { it.convertedAmount ?: 0L },
                    currency = homeCurrency,
                )
            }

            return CurrencyTotalsBreakdown(
                entries = entries,
                homeTotal = homeTotal,
            )
        }

        private fun getConvertedAmount(
            toCurrencyId: CurrencyId,
            accountId: AccountId?,
            entry: BlotterEntry,
            rateGetter: ((fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId, rateDate: LocalDate) -> Double?)? = null,
        ): Long? {
            val transaction = entry.transaction

            if (accountId == null) {
                // Ignore accounts not included into totals.
                if (transaction.toAccountId == null && !entry.fromAccount.isIncludeIntoTotals) {
                    return 0L
                }

                // Ignore transfers if computing the global balance.
                // Except if only one side is included into totals.
                if (transaction.toAccountId != null &&
                    entry.fromAccount.isIncludeIntoTotals == entry.toAccount!!.isIncludeIntoTotals
                ) {
                    return 0L
                }
            }

            val isFromAccount = (accountId == null && entry.fromAccount.isIncludeIntoTotals) ||
                accountId == transaction.fromAccountId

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
                rateGetter = rateGetter,
            )
        }

        private fun performCurrencyConversion(
            toCurrencyId: CurrencyId,
            accountId: AccountId?,
            entry: BlotterEntry,
            rateGetter: ((fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId, rateDate: LocalDate) -> Double?)?,
        ): Long? {
            // If rateGetter is not provided, we cannot proceed.
            if (rateGetter == null) return null

            val transaction = entry.transaction

            // Determine the source currency and amount based on the account.
            val sourceCurrencyId: CurrencyId
            val sourceAmount: Long
            if ((accountId == null && entry.fromAccount.isIncludeIntoTotals) ||
                accountId == transaction.fromAccountId
            ) {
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
                transactionDate,
            )

            // Calculate and return the converted amount.
            return exchangeRate?.let { rate ->
                (sourceAmount * rate).roundToLong()
            }
        }
    }
}
