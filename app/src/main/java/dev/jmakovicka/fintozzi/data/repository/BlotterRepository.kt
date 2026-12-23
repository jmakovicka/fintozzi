package dev.jmakovicka.fintozzi.data.repository

import androidx.room3.withReadTransaction
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.blotter.toNullableInstantBounds
import dev.jmakovicka.fintozzi.data.preferences.FiscalYearStart
import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalEntry
import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalsBreakdown
import dev.jmakovicka.fintozzi.data.totals.HistoricalRateTable
import dev.jmakovicka.fintozzi.data.totals.HomeTotalSummary
import dev.jmakovicka.fintozzi.data.totals.TotalsCalculatorUtils
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.db.MainDatabase
import dev.jmakovicka.fintozzi.db.dao.BlotterCurrencyTotalSummaryRow
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.BlotterTotalConversionRow
import dev.jmakovicka.fintozzi.db.dao.TotalByCurrency
import dev.jmakovicka.fintozzi.db.dao.TransactionAttributeDetail
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Money
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.db.entities.sumAmounts
import dev.jmakovicka.fintozzi.db.entities.sumOfAmount
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateRange
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Instant

data class BlotterFilter(
    val period: LocalDateRange? = null,
    val accountId: AccountId? = null,
    val currencyId: CurrencyId? = null,
    val categoryIds: Set<CategoryId>? = null,
)

sealed interface BlotterTotalResult {
    data object Empty : BlotterTotalResult
    data class Value(val money: Money) : BlotterTotalResult
    data object MissingExchangeRate : BlotterTotalResult
}

data class BlotterTransactionDetails(
    val entry: BlotterEntry,
    val splits: List<BlotterEntry>,
    val attributes: List<TransactionAttributeDetail>,
)

@Singleton
class BlotterRepository @Inject constructor(
    private val database: MainDatabase,
    private val blotterDao: BlotterDao,
) {
    private data class PreparedBlotterFilter(
        val periodStart: Instant?,
        val periodEndExclusive: Instant?,
        val accountId: AccountId?,
        val currencyId: CurrencyId?,
        val hasCategoryFilter: Boolean,
        val categoryIds: List<CategoryId>,
        val includeNoCategory: Boolean,
        val hasPayeeFilter: Boolean,
        val payeeIds: List<PayeeId>,
        val includeNoPayee: Boolean,
        val hasTagFilter: Boolean,
        val tagIds: List<TagId>,
        val notePattern: String?,
        val hasStatusFilter: Boolean,
        val statuses: List<TransactionStatus>,
        val searchPattern: String?,
        val searchAmountMin: Long?,
        val searchAmountMax: Long?,
    )

    private fun prepareFilter(
        criteria: BlotterFilterCriteria,
        expandedCategoryIds: Set<CategoryId>,
        today: LocalDate,
        searchQuery: String? = null,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    ): PreparedBlotterFilter {
        val (periodStart, periodEndExclusive) = criteria.period
            ?.toDateRange(
                today = today,
                firstDayOfWeek = firstDayOfWeek,
                fiscalYearStart = fiscalYearStart,
            )
            .toNullableInstantBounds()
        val hasCategoryFilter = expandedCategoryIds.isNotEmpty()
        val hasPayeeFilter = criteria.payeeIds.isNotEmpty()
        val hasTagFilter = criteria.tagIds.isNotEmpty()
        val hasStatusFilter = criteria.statuses.isNotEmpty()
        val searchAmountRange = BlotterFilterUtils.parseSearchAmountRange(searchQuery)

        return PreparedBlotterFilter(
            periodStart = periodStart,
            periodEndExclusive = periodEndExclusive,
            accountId = criteria.accountId,
            currencyId = criteria.currencyId,
            hasCategoryFilter = hasCategoryFilter,
            categoryIds = if (hasCategoryFilter) expandedCategoryIds.toList() else SENTINEL_CATEGORY_IDS,
            includeNoCategory = criteria.includeNoCategory,
            hasPayeeFilter = hasPayeeFilter,
            payeeIds = if (hasPayeeFilter) criteria.payeeIds.toList() else SENTINEL_PAYEE_IDS,
            includeNoPayee = criteria.includeNoPayee,
            hasTagFilter = hasTagFilter,
            tagIds = if (hasTagFilter) criteria.tagIds.toList() else SENTINEL_TAG_IDS,
            notePattern = BlotterFilterUtils.buildNoteLikePattern(criteria.noteQuery),
            hasStatusFilter = hasStatusFilter,
            statuses = if (hasStatusFilter) criteria.statuses.toList() else SENTINEL_STATUSES,
            searchPattern = BlotterFilterUtils.buildSearchLikePattern(searchQuery),
            searchAmountMin = searchAmountRange?.minScaled,
            searchAmountMax = searchAmountRange?.maxScaled,
        )
    }

    suspend fun getTransactionsSumByCurrency(
        blotterFilter: BlotterFilter = BlotterFilter()
    ): List<TotalByCurrency> {
        val (periodStartInstant, periodEndInstant) = blotterFilter.period.toNullableInstantBounds()

        val sums: List<TotalByCurrency> = database.withReadTransaction {
            val sumFrom = blotterDao.getTransactionsSumByCurrencyFrom(
                periodStart = periodStartInstant,
                periodEnd = periodEndInstant,
                accountId = blotterFilter.accountId,
                currencyId = blotterFilter.currencyId,
                categoryIds = blotterFilter.categoryIds,
            )
            val sumTo = blotterDao.getTransactionsSumByCurrencyTo(
                periodStart = periodStartInstant,
                periodEnd = periodEndInstant,
                accountId = blotterFilter.accountId,
                currencyId = blotterFilter.currencyId,
                categoryIds = blotterFilter.categoryIds,
            )
            sumFrom + sumTo
        }

        return sums
            .groupBy { it.currencyId }
            .map { (currId, transactions) ->
                TotalByCurrency(currId, transactions.sumOfAmount { it.total })
            }
    }

    suspend fun getAccountBalance(toCurrencyId: CurrencyId, accountId: AccountId): Amount? =
        database.withReadTransaction {
            val transactions = blotterDao.getTransactionsForAccount(accountId)
            calculateTotalBalance(toCurrencyId, transactions, accountId)
        }

    suspend fun getBlotterBalance(toCurrencyId: CurrencyId): Amount? =
        database.withReadTransaction {
            val transactions = blotterDao.getAllTransactionsExcludeSplits()
            calculateTotalBalance(toCurrencyId, transactions)
        }

    suspend fun getBlotterEntriesByIds(ids: Collection<TransactionId>): List<BlotterEntry> {
        val distinctIds = ids.distinct()
        if (distinctIds.isEmpty()) return emptyList()
        return distinctIds.chunked(SQLITE_BIND_CHUNK_SIZE).flatMap { chunk ->
            blotterDao.getBlotterEntriesByIds(chunk)
        }
    }

    suspend fun getFilteredBlotterPage(
        criteria: BlotterFilterCriteria,
        expandedCategoryIds: Set<CategoryId>,
        today: LocalDate,
        limit: Int,
        offset: Int,
        searchQuery: String? = null,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    ): List<BlotterEntry> {
        val filter = prepareFilter(
            criteria = criteria,
            expandedCategoryIds = expandedCategoryIds,
            today = today,
            searchQuery = searchQuery,
            firstDayOfWeek = firstDayOfWeek,
            fiscalYearStart = fiscalYearStart,
        )

        return when {
            criteria.reportsOnly && criteria.isSortAscending -> blotterDao.getReportBlotterPageAsc(
                periodStart = filter.periodStart,
                periodEndExclusive = filter.periodEndExclusive,
                accountId = filter.accountId,
                currencyId = filter.currencyId,
                hasCategoryFilter = filter.hasCategoryFilter,
                categoryIds = filter.categoryIds,
                hasPayeeFilter = filter.hasPayeeFilter,
                payeeIds = filter.payeeIds,
                hasTagFilter = filter.hasTagFilter,
                tagIds = filter.tagIds,
                notePattern = filter.notePattern,
                hasStatusFilter = filter.hasStatusFilter,
                statuses = filter.statuses,
                expandSplits = criteria.shouldExpandSplits,
                limit = limit,
                offset = offset,
                searchPattern = filter.searchPattern,
                searchAmountMin = filter.searchAmountMin,
                searchAmountMax = filter.searchAmountMax,
                reportsOnly = true,
                includeNoCategory = filter.includeNoCategory,
                includeNoPayee = filter.includeNoPayee,
            )
            criteria.reportsOnly -> blotterDao.getReportBlotterPage(
                periodStart = filter.periodStart,
                periodEndExclusive = filter.periodEndExclusive,
                accountId = filter.accountId,
                currencyId = filter.currencyId,
                hasCategoryFilter = filter.hasCategoryFilter,
                categoryIds = filter.categoryIds,
                hasPayeeFilter = filter.hasPayeeFilter,
                payeeIds = filter.payeeIds,
                hasTagFilter = filter.hasTagFilter,
                tagIds = filter.tagIds,
                notePattern = filter.notePattern,
                hasStatusFilter = filter.hasStatusFilter,
                statuses = filter.statuses,
                expandSplits = criteria.shouldExpandSplits,
                limit = limit,
                offset = offset,
                searchPattern = filter.searchPattern,
                searchAmountMin = filter.searchAmountMin,
                searchAmountMax = filter.searchAmountMax,
                reportsOnly = true,
                includeNoCategory = filter.includeNoCategory,
                includeNoPayee = filter.includeNoPayee,
            )
            criteria.isSortAscending -> blotterDao.getFilteredBlotterPageAsc(
                periodStart = filter.periodStart,
                periodEndExclusive = filter.periodEndExclusive,
                accountId = filter.accountId,
                currencyId = filter.currencyId,
                hasCategoryFilter = filter.hasCategoryFilter,
                categoryIds = filter.categoryIds,
                hasPayeeFilter = filter.hasPayeeFilter,
                payeeIds = filter.payeeIds,
                hasTagFilter = filter.hasTagFilter,
                tagIds = filter.tagIds,
                notePattern = filter.notePattern,
                hasStatusFilter = filter.hasStatusFilter,
                statuses = filter.statuses,
                expandSplits = criteria.shouldExpandSplits,
                limit = limit,
                offset = offset,
                searchPattern = filter.searchPattern,
                searchAmountMin = filter.searchAmountMin,
                searchAmountMax = filter.searchAmountMax,
                reportsOnly = false,
                includeNoCategory = filter.includeNoCategory,
                includeNoPayee = filter.includeNoPayee,
            )
            else -> blotterDao.getFilteredBlotterPage(
                periodStart = filter.periodStart,
                periodEndExclusive = filter.periodEndExclusive,
                accountId = filter.accountId,
                currencyId = filter.currencyId,
                hasCategoryFilter = filter.hasCategoryFilter,
                categoryIds = filter.categoryIds,
                hasPayeeFilter = filter.hasPayeeFilter,
                payeeIds = filter.payeeIds,
                hasTagFilter = filter.hasTagFilter,
                tagIds = filter.tagIds,
                notePattern = filter.notePattern,
                hasStatusFilter = filter.hasStatusFilter,
                statuses = filter.statuses,
                expandSplits = criteria.shouldExpandSplits,
                limit = limit,
                offset = offset,
                searchPattern = filter.searchPattern,
                searchAmountMin = filter.searchAmountMin,
                searchAmountMax = filter.searchAmountMax,
                reportsOnly = false,
                includeNoCategory = filter.includeNoCategory,
                includeNoPayee = filter.includeNoPayee,
            )
        }
    }

    suspend fun getFilteredBlotterCount(
        criteria: BlotterFilterCriteria,
        expandedCategoryIds: Set<CategoryId>,
        today: LocalDate,
        searchQuery: String? = null,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
        minDatetimeInclusive: Instant? = null,
        maxDatetimeExclusive: Instant? = null,
    ): Int {
        val filter = prepareFilter(
            criteria = criteria,
            expandedCategoryIds = expandedCategoryIds,
            today = today,
            searchQuery = searchQuery,
            firstDayOfWeek = firstDayOfWeek,
            fiscalYearStart = fiscalYearStart,
        )

        return blotterDao.getFilteredBlotterCount(
            periodStart = filter.periodStart,
            periodEndExclusive = filter.periodEndExclusive,
            accountId = filter.accountId,
            currencyId = filter.currencyId,
            hasCategoryFilter = filter.hasCategoryFilter,
            categoryIds = filter.categoryIds,
            hasPayeeFilter = filter.hasPayeeFilter,
            payeeIds = filter.payeeIds,
            hasTagFilter = filter.hasTagFilter,
            tagIds = filter.tagIds,
            notePattern = filter.notePattern,
            hasStatusFilter = filter.hasStatusFilter,
            statuses = filter.statuses,
            expandSplits = criteria.shouldExpandSplits,
            searchPattern = filter.searchPattern,
            searchAmountMin = filter.searchAmountMin,
            searchAmountMax = filter.searchAmountMax,
            reportsOnly = criteria.reportsOnly,
            includeNoCategory = filter.includeNoCategory,
            includeNoPayee = filter.includeNoPayee,
            minDatetimeInclusive = minDatetimeInclusive,
            maxDatetimeExclusive = maxDatetimeExclusive,
        )
    }

    suspend fun getFilteredBlotterTransactionIds(
        criteria: BlotterFilterCriteria,
        expandedCategoryIds: Set<CategoryId>,
        today: LocalDate,
        searchQuery: String? = null,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    ): List<TransactionId> {
        val filter = prepareFilter(
            criteria = criteria,
            expandedCategoryIds = expandedCategoryIds,
            today = today,
            searchQuery = searchQuery,
            firstDayOfWeek = firstDayOfWeek,
            fiscalYearStart = fiscalYearStart,
        )

        return blotterDao.getFilteredBlotterTransactionIds(
            periodStart = filter.periodStart,
            periodEndExclusive = filter.periodEndExclusive,
            accountId = filter.accountId,
            currencyId = filter.currencyId,
            hasCategoryFilter = filter.hasCategoryFilter,
            categoryIds = filter.categoryIds,
            hasPayeeFilter = filter.hasPayeeFilter,
            payeeIds = filter.payeeIds,
            hasTagFilter = filter.hasTagFilter,
            tagIds = filter.tagIds,
            notePattern = filter.notePattern,
            hasStatusFilter = filter.hasStatusFilter,
            statuses = filter.statuses,
            expandSplits = criteria.shouldExpandSplits,
            searchPattern = filter.searchPattern,
            searchAmountMin = filter.searchAmountMin,
            searchAmountMax = filter.searchAmountMax,
            reportsOnly = criteria.reportsOnly,
            includeNoCategory = filter.includeNoCategory,
            includeNoPayee = filter.includeNoPayee,
        )
    }

    fun observeGlobalBlotterCount(): Flow<Int> = blotterDao.observeGlobalBlotterCount()

    fun observeTemplates(): Flow<List<BlotterEntry>> = blotterDao.observeTemplates()

    fun observeScheduledTransactions(): Flow<List<BlotterEntry>> =
        blotterDao.observeTemplates(type = TransactionType.SCHEDULED)

    fun observeRegularTransactionsInRange(
        startInclusive: Instant,
        endInclusive: Instant,
    ): Flow<List<BlotterEntry>> = blotterDao.observeRegularTransactionsInRange(
        startInclusive = startInclusive,
        endInclusive = endInclusive,
    )

    suspend fun calculateEntriesTotalsBreakdown(
        entries: List<BlotterEntry>,
        currencies: Map<CurrencyId, Currency>,
    ): CurrencyTotalsBreakdown = database.withReadTransaction {
        val homeCurrency = resolveHomeCurrency(currencies = currencies)
            ?: return@withReadTransaction CurrencyTotalsBreakdown.EMPTY
        if (entries.isEmpty()) {
            return@withReadTransaction CurrencyTotalsBreakdown(
                entries = emptyList(),
                homeTotal = HomeTotalSummary.Value(Money.zero(homeCurrency)),
            )
        }

        calculateBreakdownWithRates(
            transactions = entries,
            currencies = currencies,
            homeCurrency = homeCurrency,
            accountId = null,
        )
    }

    suspend fun getTransactionDetails(transactionId: TransactionId): BlotterTransactionDetails? =
        database.withReadTransaction {
            val rawEntry = blotterDao.getBlotterEntryById(transactionId)
                ?: return@withReadTransaction null
            val entry = rawEntry.transaction.parentId?.let { parentId ->
                blotterDao.getBlotterEntryById(parentId)
            } ?: rawEntry

            val splits = if (entry.transaction.isSplitParent) {
                blotterDao.getSplitBlotterEntries(entry.transaction.id)
            } else {
                emptyList()
            }
            val attributes = blotterDao.getAttributesForTransaction(entry.transaction.id)

            BlotterTransactionDetails(
                entry = entry,
                splits = splits,
                attributes = attributes,
            )
        }

    suspend fun getBlotterBalanceInHomeCurrency(): Amount? =
        database.withReadTransaction {
            val homeCurrency = blotterDao.getHomeCurrency() ?: return@withReadTransaction null
            val transactions = blotterDao.getAllTransactionsExcludeSplits()
            calculateTotalBalance(homeCurrency.id, transactions)
        }

    suspend fun getFilteredBlotterTotal(
        criteria: BlotterFilterCriteria,
        expandedCategoryIds: Set<CategoryId>,
        accounts: Map<AccountId, Account>,
        currencies: Map<CurrencyId, Currency>,
        today: LocalDate,
        searchQuery: String? = null,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    ): BlotterTotalResult = database.withReadTransaction {
        val preferredCurrency = when {
            criteria.accountId != null -> accounts[criteria.accountId]?.currencyId?.let { currencies[it] }
            criteria.currencyId != null -> currencies[criteria.currencyId]
            else -> null
        }
        val targetCurrency = preferredCurrency
            ?: TotalsCalculatorUtils.findDefaultCurrency(currencies)
            ?: blotterDao.getHomeCurrency()
            ?: return@withReadTransaction BlotterTotalResult.Empty

        val filter = prepareFilter(
            criteria = criteria,
            expandedCategoryIds = expandedCategoryIds,
            today = today,
            searchQuery = searchQuery,
            firstDayOfWeek = firstDayOfWeek,
            fiscalYearStart = fiscalYearStart,
        )
        val summary = blotterDao.getFilteredBlotterTotalSummary(
            targetCurrencyId = targetCurrency.id,
            periodStart = filter.periodStart,
            periodEndExclusive = filter.periodEndExclusive,
            accountId = filter.accountId,
            currencyId = filter.currencyId,
            hasCategoryFilter = filter.hasCategoryFilter,
            categoryIds = filter.categoryIds,
            hasPayeeFilter = filter.hasPayeeFilter,
            payeeIds = filter.payeeIds,
            hasTagFilter = filter.hasTagFilter,
            tagIds = filter.tagIds,
            notePattern = filter.notePattern,
            hasStatusFilter = filter.hasStatusFilter,
            statuses = filter.statuses,
            searchPattern = filter.searchPattern,
            searchAmountMin = filter.searchAmountMin,
            searchAmountMax = filter.searchAmountMax,
            reportsOnly = criteria.reportsOnly,
            includeNoCategory = filter.includeNoCategory,
            includeNoPayee = filter.includeNoPayee,
        )
        if (summary.rowCount == 0) return@withReadTransaction BlotterTotalResult.Empty
        if (summary.needsConversionCount == 0) {
            return@withReadTransaction BlotterTotalResult.Value(Money(summary.directSum, targetCurrency))
        }

        val conversionRows = fetchConversionRows(
            filter = filter,
            reportsOnly = criteria.reportsOnly,
            targetCurrencyId = targetCurrency.id,
        )
        val rowsByPair = conversionRows.groupBy { it.nativeCurrencyId to targetCurrency.id }
        val rateTable = loadRateTableForConversionRows(rowsByPair, currencies)
        val convertedSum = convertRowsSum(
            rows = conversionRows,
            targetCurrencyId = targetCurrency.id,
            currencies = currencies,
            rateGetter = rateTable::findRate,
        ) ?: return@withReadTransaction BlotterTotalResult.MissingExchangeRate

        BlotterTotalResult.Value(
            Money(summary.directSum + convertedSum, targetCurrency),
        )
    }

    suspend fun getFilteredBlotterTotalsBreakdown(
        criteria: BlotterFilterCriteria,
        expandedCategoryIds: Set<CategoryId>,
        accounts: Map<AccountId, Account>,
        currencies: Map<CurrencyId, Currency>,
        today: LocalDate,
        searchQuery: String? = null,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    ): CurrencyTotalsBreakdown = database.withReadTransaction {
        val fallbackCurrencyId = criteria.accountId?.let { accounts[it]?.currencyId }
            ?: criteria.currencyId
        val homeCurrency = resolveHomeCurrency(
            currencies = currencies,
            fallbackCurrencyId = fallbackCurrencyId,
        ) ?: return@withReadTransaction CurrencyTotalsBreakdown.EMPTY

        val filter = prepareFilter(
            criteria = criteria,
            expandedCategoryIds = expandedCategoryIds,
            today = today,
            searchQuery = searchQuery,
            firstDayOfWeek = firstDayOfWeek,
            fiscalYearStart = fiscalYearStart,
        )
        val summaries = blotterDao.getFilteredBlotterCurrencyTotalSummaries(
            targetCurrencyId = homeCurrency.id,
            periodStart = filter.periodStart,
            periodEndExclusive = filter.periodEndExclusive,
            accountId = filter.accountId,
            currencyId = filter.currencyId,
            hasCategoryFilter = filter.hasCategoryFilter,
            categoryIds = filter.categoryIds,
            hasPayeeFilter = filter.hasPayeeFilter,
            payeeIds = filter.payeeIds,
            hasTagFilter = filter.hasTagFilter,
            tagIds = filter.tagIds,
            notePattern = filter.notePattern,
            hasStatusFilter = filter.hasStatusFilter,
            statuses = filter.statuses,
            searchPattern = filter.searchPattern,
            searchAmountMin = filter.searchAmountMin,
            searchAmountMax = filter.searchAmountMax,
            reportsOnly = criteria.reportsOnly,
            includeNoCategory = filter.includeNoCategory,
            includeNoPayee = filter.includeNoPayee,
        )
        if (summaries.isEmpty()) return@withReadTransaction CurrencyTotalsBreakdown.EMPTY

        val includedSummaries = summaries.filter { it.nativeCurrencyId != null }
        if (includedSummaries.isEmpty()) {
            return@withReadTransaction CurrencyTotalsBreakdown(
                entries = emptyList(),
                homeTotal = HomeTotalSummary.Value(Money.zero(homeCurrency)),
            )
        }

        val conversionRowsByCurrency = if (includedSummaries.any { it.needsConversionCount > 0 }) {
            fetchConversionRows(
                filter = filter,
                reportsOnly = criteria.reportsOnly,
                targetCurrencyId = homeCurrency.id,
            ).groupBy { it.nativeCurrencyId }
        } else {
            emptyMap()
        }

        val rateTable = if (conversionRowsByCurrency.isNotEmpty()) {
            loadRateTableForConversionRows(
                rowsByPair = conversionRowsByCurrency.mapKeys { (currencyId, _) ->
                    currencyId to homeCurrency.id
                },
                currencies = currencies,
            )
        } else {
            HistoricalRateTable.EMPTY
        }

        assembleTotalsBreakdown(
            summaries = includedSummaries,
            conversionRowsByCurrency = conversionRowsByCurrency,
            currencies = currencies,
            homeCurrency = homeCurrency,
            rateGetter = rateTable::findRate,
        )
    }

    private suspend fun calculateBreakdownWithRates(
        transactions: List<BlotterEntry>,
        currencies: Map<CurrencyId, Currency>,
        homeCurrency: Currency,
        accountId: AccountId?,
        reportsOnly: Boolean = false,
    ): CurrencyTotalsBreakdown {
        val transactionsNeedingConversion = groupTransactionsNeedingConversion(
            targetCurrencyId = homeCurrency.id,
            transactions = transactions,
            accountId = accountId,
            reportsOnly = reportsOnly,
        )
        val rateTable = loadRateTable(transactionsNeedingConversion)

        return calculateTotalsBreakdown(
            transactions = transactions,
            currencies = currencies,
            homeCurrency = homeCurrency,
            accountId = accountId,
            reportsOnly = reportsOnly,
        ) { from, to, date ->
            rateTable.findRate(from, to, date)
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

    private suspend fun fetchConversionRows(
        filter: PreparedBlotterFilter,
        reportsOnly: Boolean,
        targetCurrencyId: CurrencyId,
    ): List<BlotterTotalConversionRow> = blotterDao.getFilteredBlotterConversionRows(
        targetCurrencyId = targetCurrencyId,
        periodStart = filter.periodStart,
        periodEndExclusive = filter.periodEndExclusive,
        accountId = filter.accountId,
        currencyId = filter.currencyId,
        hasCategoryFilter = filter.hasCategoryFilter,
        categoryIds = filter.categoryIds,
        hasPayeeFilter = filter.hasPayeeFilter,
        payeeIds = filter.payeeIds,
        hasTagFilter = filter.hasTagFilter,
        tagIds = filter.tagIds,
        notePattern = filter.notePattern,
        hasStatusFilter = filter.hasStatusFilter,
        statuses = filter.statuses,
        searchPattern = filter.searchPattern,
        searchAmountMin = filter.searchAmountMin,
        searchAmountMax = filter.searchAmountMax,
        reportsOnly = reportsOnly,
        includeNoCategory = filter.includeNoCategory,
        includeNoPayee = filter.includeNoPayee,
    )

    private suspend fun loadRateTableForConversionRows(
        rowsByPair: Map<Pair<CurrencyId, CurrencyId>, List<BlotterTotalConversionRow>>,
        currencies: Map<CurrencyId, Currency>,
    ): HistoricalRateTable {
        if (rowsByPair.isEmpty()) return HistoricalRateTable.EMPTY
        val maxDateByPair = rowsByPair.mapValues { (_, rows) ->
            rows.maxOf { it.datetime }.toLocalDateTime(TimeZone.UTC).date
        }
        val homeCurrencyId = TotalsCalculatorUtils.findDefaultCurrency(currencies)?.id
            ?: blotterDao.getHomeCurrency()?.id
        return HistoricalRateTable.loadForPairs(
            maxDateByPair = maxDateByPair,
            viaCurrencyId = homeCurrencyId,
            fetchRatesUpTo = blotterDao::getCurrencyExchangeRatesUpTo,
        )
    }

    private fun groupTransactionsNeedingConversion(
        targetCurrencyId: CurrencyId,
        transactions: List<BlotterEntry>,
        accountId: AccountId?,
        reportsOnly: Boolean = false,
    ): Map<Pair<CurrencyId, CurrencyId>, List<BlotterEntry>> = transactions
        .filter { getConvertedAmount(targetCurrencyId, accountId, it, reportsOnly = reportsOnly) == null }
        .groupBy { entry ->
            val side = requireNotNull(resolveIncludedSide(entry, accountId, reportsOnly = reportsOnly))
            side.nativeCurrencyId to targetCurrencyId
        }

    /**
     * Calculates the total balance of a list of transactions in a specified target currency.
     *
     * Minimizes database queries for currency exchange rates by grouping required currency pairs
     * and batch-fetching historical rates into a [HistoricalRateTable].
     *
     * @return The total balance in the target currency, or null if any transaction could not be converted.
     */
    private suspend fun calculateTotalBalance(
        targetCurrencyId: CurrencyId,
        transactions: List<BlotterEntry>,
        accountId: AccountId? = null,
        currencies: Map<CurrencyId, Currency>? = null,
        reportsOnly: Boolean = false,
    ): Amount? {
        val transactionsNeedingConversion = groupTransactionsNeedingConversion(
            targetCurrencyId = targetCurrencyId,
            transactions = transactions,
            accountId = accountId,
            reportsOnly = reportsOnly,
        )

        if (transactionsNeedingConversion.isEmpty()) {
            return transactions.sumOfAmount {
                getConvertedAmount(targetCurrencyId, accountId, it, reportsOnly = reportsOnly)!!
            }
        }

        val resolvedCurrencies = currencies
            ?: blotterDao.getAllCurrencies().associateBy { it.id }
        val rateTable = loadRateTable(transactionsNeedingConversion)

        val amounts = transactions.mapNotNull { entry ->
            getConvertedAmount(
                toCurrencyId = targetCurrencyId,
                accountId = accountId,
                entry = entry,
                currencies = resolvedCurrencies,
                reportsOnly = reportsOnly,
            ) { from, to, date ->
                rateTable.findRate(from, to, date)
            }
        }

        if (amounts.size != transactions.size) {
            return null
        }

        return amounts.sumAmounts()
    }

    private suspend fun loadRateTable(
        transactionsByPair: Map<Pair<CurrencyId, CurrencyId>, List<BlotterEntry>>,
    ): HistoricalRateTable {
        if (transactionsByPair.isEmpty()) return HistoricalRateTable.EMPTY
        val maxDateByPair = transactionsByPair.mapValues { (_, entries) ->
            entries.maxOf { it.transaction.datetime }.toLocalDateTime(TimeZone.UTC).date
        }
        val homeCurrencyId = blotterDao.getHomeCurrency()?.id
        return HistoricalRateTable.loadForPairs(
            maxDateByPair = maxDateByPair,
            viaCurrencyId = homeCurrencyId,
            fetchRatesUpTo = blotterDao::getCurrencyExchangeRatesUpTo,
        )
    }

    private data class IncludedBlotterSide(
        val isFromAccount: Boolean,
        val nativeCurrencyId: CurrencyId,
        val nativeAmount: Amount,
    )

    private data class IncludedBlotterEntry(
        val entry: BlotterEntry,
        val side: IncludedBlotterSide,
    )

    internal companion object {
        private const val SQLITE_BIND_CHUNK_SIZE = 500
        val SENTINEL_CATEGORY_IDS = listOf(CategoryId(-1))
        val SENTINEL_PAYEE_IDS = listOf(PayeeId(-1))
        val SENTINEL_TAG_IDS = listOf(TagId(-1))
        val SENTINEL_STATUSES = listOf(TransactionStatus.UNRECONCILED)

        private fun resolveIncludedSide(
            entry: BlotterEntry,
            accountId: AccountId?,
            reportsOnly: Boolean = false,
        ): IncludedBlotterSide? {
            val tx = entry.transaction
            if (reportsOnly) {
                if (!entry.fromAccount.isIncludeIntoReports) {
                    return null
                }
                if (tx.toAccountId != null && entry.toAccount!!.isIncludeIntoReports) {
                    return null
                }
                return IncludedBlotterSide(
                    isFromAccount = true,
                    nativeCurrencyId = entry.fromAccount.currencyId,
                    nativeAmount = tx.fromAmount,
                )
            }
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
            reportsOnly: Boolean = false,
            rateGetter: ((fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId, rateDate: LocalDate) -> Double?)? = null,
        ): CurrencyTotalsBreakdown {
            if (transactions.isEmpty()) return CurrencyTotalsBreakdown.EMPTY

            val included = ArrayList<IncludedBlotterEntry>(transactions.size)
            for (entry in transactions) {
                val side = resolveIncludedSide(entry, accountId, reportsOnly = reportsOnly) ?: continue
                included.add(IncludedBlotterEntry(entry = entry, side = side))
            }

            if (included.isEmpty()) {
                return CurrencyTotalsBreakdown(
                    entries = emptyList(),
                    homeTotal = HomeTotalSummary.Value(Money.zero(homeCurrency)),
                )
            }

            val entries = included
                .groupBy { it.side.nativeCurrencyId }
                .map { (currencyId, group) ->
                    val currency = currencies[currencyId]
                        ?: CurrencyTotalsBreakdown.fallbackCurrency(currencyId)
                    val nativeTotal = Money(group.sumOfAmount { it.side.nativeAmount }, currency)
                    val isHome = currencyId == homeCurrency.id
                    if (isHome) {
                        CurrencyTotalEntry(
                            total = nativeTotal,
                            itemCount = group.size,
                            isHomeCurrency = true,
                            convertedTotal = Money(nativeTotal.amount, homeCurrency),
                            exchangeRate = null,
                        )
                    } else {
                        var convertedSum = Amount.ZERO
                        var allConverted = true
                        for (item in group) {
                            val converted = getConvertedAmount(
                                toCurrencyId = homeCurrency.id,
                                accountId = accountId,
                                entry = item.entry,
                                currencies = currencies,
                                reportsOnly = reportsOnly,
                                rateGetter = rateGetter,
                            )
                            if (converted == null) {
                                allConverted = false
                                break
                            }
                            convertedSum += converted
                        }
                        CurrencyTotalEntry(
                            total = nativeTotal,
                            itemCount = group.size,
                            isHomeCurrency = false,
                            convertedTotal = if (allConverted) Money(convertedSum, homeCurrency) else null,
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
            currencies: Map<CurrencyId, Currency> = emptyMap(),
            reportsOnly: Boolean = false,
            rateGetter: ((fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId, rateDate: LocalDate) -> Double?)? = null,
        ): Amount? {
            val side = resolveIncludedSide(entry, accountId, reportsOnly = reportsOnly) ?: return Amount.ZERO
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
                currencies = currencies,
                rateGetter = rateGetter,
            )
        }

        internal fun convertRowsSum(
            rows: List<BlotterTotalConversionRow>,
            targetCurrencyId: CurrencyId,
            currencies: Map<CurrencyId, Currency>,
            rateGetter: (fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId, rateDate: LocalDate) -> Double?,
        ): Amount? {
            var total = Amount.ZERO
            for (row in rows) {
                val transactionDate = row.datetime.toLocalDateTime(TimeZone.UTC).date
                val rate = rateGetter(row.nativeCurrencyId, targetCurrencyId, transactionDate)
                    ?: return null
                total += ExchangeRateMath.convertAmount(
                    fromAmount = row.nativeAmount,
                    rate = rate,
                    fromCurrency = currencies[row.nativeCurrencyId],
                    toCurrency = currencies[targetCurrencyId],
                )
            }
            return total
        }

        internal fun assembleTotalsBreakdown(
            summaries: List<BlotterCurrencyTotalSummaryRow>,
            conversionRowsByCurrency: Map<CurrencyId, List<BlotterTotalConversionRow>>,
            currencies: Map<CurrencyId, Currency>,
            homeCurrency: Currency,
            rateGetter: (fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId, rateDate: LocalDate) -> Double?,
        ): CurrencyTotalsBreakdown {
            val entries = summaries.mapNotNull { summary ->
                val currencyId = summary.nativeCurrencyId ?: return@mapNotNull null
                val currency = currencies[currencyId]
                    ?: CurrencyTotalsBreakdown.fallbackCurrency(currencyId)
                val nativeTotal = Money(summary.nativeSum, currency)
                val isHome = currencyId == homeCurrency.id
                if (isHome) {
                    CurrencyTotalEntry(
                        total = nativeTotal,
                        itemCount = summary.itemCount,
                        isHomeCurrency = true,
                        convertedTotal = Money(summary.nativeSum, homeCurrency),
                        exchangeRate = null,
                    )
                } else {
                    val convertedAmount = if (summary.needsConversionCount == 0) {
                        summary.directConvertedSum
                    } else {
                        val rows = conversionRowsByCurrency[currencyId].orEmpty()
                        convertRowsSum(
                            rows = rows,
                            targetCurrencyId = homeCurrency.id,
                            currencies = currencies,
                            rateGetter = rateGetter,
                        )?.let { summary.directConvertedSum + it }
                    }
                    CurrencyTotalEntry(
                        total = nativeTotal,
                        itemCount = summary.itemCount,
                        isHomeCurrency = false,
                        convertedTotal = convertedAmount?.let { Money(it, homeCurrency) },
                        exchangeRate = null,
                    )
                }
            }
            return CurrencyTotalsBreakdown.fromEntries(entries, homeCurrency)
        }

        private fun performCurrencyConversion(
            toCurrencyId: CurrencyId,
            side: IncludedBlotterSide,
            datetime: Instant,
            currencies: Map<CurrencyId, Currency>,
            rateGetter: ((fromCurrencyId: CurrencyId, toCurrencyId: CurrencyId, rateDate: LocalDate) -> Double?)?,
        ): Amount? {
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
                ExchangeRateMath.convertAmount(
                    fromAmount = side.nativeAmount,
                    rate = rate,
                    fromCurrency = currencies[side.nativeCurrencyId],
                    toCurrency = currencies[toCurrencyId],
                )
            }
        }
    }
}
