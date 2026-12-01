package dev.jmakovicka.fintozzi.data.repository

import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.blotter.resolveDateRange
import dev.jmakovicka.fintozzi.data.blotter.toInstantBounds
import dev.jmakovicka.fintozzi.data.blotter.toNullableInstantBounds
import dev.jmakovicka.fintozzi.data.preferences.FiscalYearStart
import dev.jmakovicka.fintozzi.data.reports.BarReportData
import dev.jmakovicka.fintozzi.data.reports.BarReportKind
import dev.jmakovicka.fintozzi.data.reports.ReportCalculator
import dev.jmakovicka.fintozzi.data.reports.ReportIncomeExpenseMode
import dev.jmakovicka.fintozzi.data.reports.ReportTransactionInput
import dev.jmakovicka.fintozzi.data.reports.TotalsChartData
import dev.jmakovicka.fintozzi.data.reports.TotalsSeriesSelection
import dev.jmakovicka.fintozzi.data.reports.TotalsTimeRange
import dev.jmakovicka.fintozzi.data.reports.TotalsTimeSeriesCalculator
import dev.jmakovicka.fintozzi.data.totals.HistoricalRateTable
import dev.jmakovicka.fintozzi.data.totals.TotalsCalculatorUtils
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.ReportTransactionRow
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Instant

@Singleton
class ReportRepository @Inject constructor(
    private val blotterDao: BlotterDao,
    private val runningBalanceDao: RunningBalanceDao,
) {

    suspend fun getBarReport(
        kind: BarReportKind,
        mode: ReportIncomeExpenseMode,
        criteria: BlotterFilterCriteria,
        parentCategoryId: CategoryId?,
        categories: List<Category>,
        currencies: Map<CurrencyId, Currency>,
        payees: Map<PayeeId, Payee>,
        tags: Map<TagId, Tag>,
        today: LocalDate,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        includeTransfers: Boolean = false,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    ): BarReportData {
        val targetCurrency = resolveTargetCurrency(
            criteria = criteria,
            currencies = currencies,
        ) ?: return BarReportData.empty(kind = kind, mode = mode)

        val (periodStart, periodEndExclusive) = resolveQueryWindow(
            kind = kind,
            criteria = criteria,
            today = today,
            timeZone = timeZone,
            firstDayOfWeek = firstDayOfWeek,
            fiscalYearStart = fiscalYearStart,
        )

        val effectiveCategoryIds = when {
            parentCategoryId != null -> {
                val subtree = BlotterFilterUtils.expandCategoryIds(
                    selectedIds = setOf(parentCategoryId),
                    allCategories = categories,
                    includeSubCategories = true,
                )
                if (criteria.categoryIds.isEmpty()) {
                    if (criteria.includeNoCategory) emptySet() else subtree
                } else {
                    val filterExpanded = BlotterFilterUtils.expandCategoryIds(
                        selectedIds = criteria.categoryIds,
                        allCategories = categories,
                        includeSubCategories = criteria.includeSubCategories,
                    )
                    subtree.intersect(filterExpanded)
                }
            }
            criteria.categoryIds.isNotEmpty() -> {
                BlotterFilterUtils.expandCategoryIds(
                    selectedIds = criteria.categoryIds,
                    allCategories = categories,
                    includeSubCategories = criteria.includeSubCategories,
                )
            }
            else -> emptySet()
        }

        val effectiveIncludeNoCategory = parentCategoryId == null && criteria.includeNoCategory
        val hasCategoryFilter = effectiveCategoryIds.isNotEmpty()
        if ((parentCategoryId != null || criteria.hasCategoryFilter) &&
            !hasCategoryFilter &&
            !effectiveIncludeNoCategory
        ) {
            return BarReportData.empty(kind = kind, mode = mode, currency = targetCurrency)
        }

        val hasPayeeFilter = criteria.payeeIds.isNotEmpty()
        val hasTagFilter = criteria.tagIds.isNotEmpty()
        val hasStatusFilter = criteria.statuses.isNotEmpty()

        val rows = blotterDao.getFilteredTransactionsForReport(
            periodStart = periodStart,
            periodEndExclusive = periodEndExclusive,
            accountId = criteria.accountId,
            currencyId = criteria.currencyId,
            hasCategoryFilter = hasCategoryFilter,
            categoryIds = if (hasCategoryFilter) effectiveCategoryIds.toList() else BlotterRepository.SENTINEL_CATEGORY_IDS,
            hasPayeeFilter = hasPayeeFilter,
            payeeIds = if (hasPayeeFilter) criteria.payeeIds.toList() else BlotterRepository.SENTINEL_PAYEE_IDS,
            hasTagFilter = hasTagFilter,
            tagIds = if (hasTagFilter) criteria.tagIds.toList() else BlotterRepository.SENTINEL_TAG_IDS,
            notePattern = BlotterFilterUtils.buildNoteLikePattern(criteria.noteQuery),
            hasStatusFilter = hasStatusFilter,
            statuses = if (hasStatusFilter) criteria.statuses.toList() else BlotterRepository.SENTINEL_STATUSES,
            includeTransfers = includeTransfers,
            includeNoCategory = effectiveIncludeNoCategory,
            includeNoPayee = criteria.includeNoPayee,
        )

        if (rows.isEmpty()) {
            return BarReportData.empty(kind = kind, mode = mode, currency = targetCurrency)
        }

        val rateTable = loadRateTable(rows = rows, targetCurrencyId = targetCurrency.id)
        val inputs = rows.map { row ->
            val converted = convertAmount(
                row = row,
                targetCurrency = targetCurrency,
                currencies = currencies,
                rateTable = rateTable,
            )
            ReportTransactionInput(
                datetime = row.datetime,
                convertedAmount = converted,
                categoryId = row.categoryId,
                payeeId = row.payeeId,
                tagIds = row.tagIds,
            )
        }

        return when (kind) {
            BarReportKind.BY_PERIOD -> ReportCalculator.buildPeriodReport(
                transactions = inputs,
                mode = mode,
                currency = targetCurrency,
                today = today,
                timeZone = timeZone,
                firstDayOfWeek = firstDayOfWeek,
                fiscalYearStart = fiscalYearStart,
            )
            BarReportKind.BY_CATEGORY -> ReportCalculator.buildCategoryReport(
                transactions = inputs,
                categories = categories,
                parentCategoryId = parentCategoryId,
                mode = mode,
                currency = targetCurrency,
            )
            BarReportKind.BY_PAYEE -> ReportCalculator.buildPayeeReport(
                transactions = inputs,
                payees = payees,
                mode = mode,
                currency = targetCurrency,
            )
            BarReportKind.BY_TAG -> ReportCalculator.buildTagReport(
                transactions = inputs,
                tags = tags,
                mode = mode,
                currency = targetCurrency,
            )
        }
    }

    suspend fun getTotalsTimeSeries(
        selection: TotalsSeriesSelection,
        range: TotalsTimeRange,
        accounts: List<Account>,
        currencies: Map<CurrencyId, Currency>,
        exchangeRates: List<CurrencyExchangeRate>,
        today: LocalDate,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): TotalsChartData {
        val endExclusive = today.plus(1, DateTimeUnit.DAY).atStartOfDayIn(timeZone)
        return when (selection) {
            TotalsSeriesSelection.TotalNetWorth -> {
                val runningBalances = runningBalanceDao.getAllOrderedUpTo(endExclusive)
                TotalsTimeSeriesCalculator.buildTotalNetWorthChart(
                    accounts = accounts,
                    runningBalances = runningBalances,
                    currencies = currencies,
                    exchangeRates = exchangeRates,
                    range = range,
                    today = today,
                    timeZone = timeZone,
                )
            }
            is TotalsSeriesSelection.SingleAccount -> {
                val account = accounts.firstOrNull { it.id == selection.accountId }
                    ?: return TotalsChartData.empty(selection = selection, range = range)
                val runningBalances = runningBalanceDao.getForAccountOrderedUpTo(
                    accountId = selection.accountId,
                    endExclusive = endExclusive,
                )
                TotalsTimeSeriesCalculator.buildSingleAccountChart(
                    account = account,
                    runningBalances = runningBalances,
                    currency = currencies[account.currencyId],
                    range = range,
                    today = today,
                    timeZone = timeZone,
                )
            }
        }
    }

    private suspend fun resolveTargetCurrency(
        criteria: BlotterFilterCriteria,
        currencies: Map<CurrencyId, Currency>,
    ): Currency? {
        criteria.currencyId?.let { currencies[it] }?.let { return it }
        return TotalsCalculatorUtils.findDefaultCurrency(currencies)
            ?: blotterDao.getHomeCurrency()
            ?: TotalsCalculatorUtils.resolveHomeCurrency(currencies = currencies)
    }

    private fun resolveQueryWindow(
        kind: BarReportKind,
        criteria: BlotterFilterCriteria,
        today: LocalDate,
        timeZone: TimeZone,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    ): Pair<Instant?, Instant?> {
        if (kind == BarReportKind.BY_PERIOD) {
            val ranges = ReportCalculator.REPORT_PERIOD_PRESETS.map {
                it.resolveDateRange(
                    today = today,
                    firstDayOfWeek = firstDayOfWeek,
                    fiscalYearStart = fiscalYearStart,
                )
            }
            val minStart = ranges.minOf { it.start }
            val maxEnd = ranges.maxOf { it.endInclusive }
            return (minStart..maxEnd).toInstantBounds(timeZone)
        }
        return criteria.period
            ?.toDateRange(
                today = today,
                firstDayOfWeek = firstDayOfWeek,
                fiscalYearStart = fiscalYearStart,
            )
            .toNullableInstantBounds(timeZone)
    }

    private suspend fun loadRateTable(
        rows: List<ReportTransactionRow>,
        targetCurrencyId: CurrencyId,
    ): HistoricalRateTable {
        val maxDateByPair = rows
            .filter { row ->
                row.fromAccountCurrencyId != targetCurrencyId &&
                    row.originalCurrencyId != targetCurrencyId
            }
            .groupBy { it.fromAccountCurrencyId to targetCurrencyId }
            .mapValues { (_, groupRows) ->
                groupRows.maxOf { it.datetime }.toLocalDateTime(TimeZone.UTC).date
            }

        val homeCurrencyId = blotterDao.getHomeCurrency()?.id
        return HistoricalRateTable.loadForPairs(
            maxDateByPair = maxDateByPair,
            viaCurrencyId = homeCurrencyId,
            fetchRatesUpTo = blotterDao::getCurrencyExchangeRatesUpTo,
        )
    }

    private fun convertAmount(
        row: ReportTransactionRow,
        targetCurrency: Currency,
        currencies: Map<CurrencyId, Currency>,
        rateTable: HistoricalRateTable,
    ): Amount? {
        if (row.fromAccountCurrencyId == targetCurrency.id) return row.fromAmount
        if (row.originalCurrencyId == targetCurrency.id) return row.originalFromAmount

        val txDate = row.datetime.toLocalDateTime(TimeZone.UTC).date
        val rate = rateTable.findRate(
            fromCurrencyId = row.fromAccountCurrencyId,
            toCurrencyId = targetCurrency.id,
            date = txDate,
        ) ?: return null

        return ExchangeRateMath.convertAmount(
            fromAmount = row.fromAmount,
            rate = rate,
            fromCurrency = currencies[row.fromAccountCurrencyId],
            toCurrency = targetCurrency,
        )
    }
}
