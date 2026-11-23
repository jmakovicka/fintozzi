package dev.jmakovicka.fintozzi.data.repository

import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.blotter.resolveDateRange
import dev.jmakovicka.fintozzi.data.reports.BarReportData
import dev.jmakovicka.fintozzi.data.reports.BarReportKind
import dev.jmakovicka.fintozzi.data.reports.ReportCalculator
import dev.jmakovicka.fintozzi.data.reports.ReportIncomeExpenseMode
import dev.jmakovicka.fintozzi.data.reports.ReportTransactionInput
import dev.jmakovicka.fintozzi.data.reports.TotalsChartData
import dev.jmakovicka.fintozzi.data.reports.TotalsSeriesSelection
import dev.jmakovicka.fintozzi.data.reports.TotalsTimeRange
import dev.jmakovicka.fintozzi.data.reports.TotalsTimeSeriesCalculator
import dev.jmakovicka.fintozzi.data.totals.TotalsCalculatorUtils
import dev.jmakovicka.fintozzi.db.dao.BlotterDao
import dev.jmakovicka.fintozzi.db.dao.ReportTransactionRow
import dev.jmakovicka.fintozzi.db.dao.RunningBalanceDao
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Location
import dev.jmakovicka.fintozzi.db.entities.LocationId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import java.util.SortedMap
import javax.inject.Inject
import kotlin.math.roundToLong
import kotlin.time.Instant

class ReportRepository @Inject constructor(
    private val blotterDao: BlotterDao,
    private val runningBalanceDao: RunningBalanceDao,
) {
    private data class ExchangeRatePair(
        val from: CurrencyId,
        val to: CurrencyId,
    )

    suspend fun getBarReport(
        kind: BarReportKind,
        mode: ReportIncomeExpenseMode,
        criteria: BlotterFilterCriteria,
        parentCategoryId: CategoryId?,
        categories: List<Category>,
        currencies: Map<CurrencyId, Currency>,
        payees: Map<PayeeId, Payee>,
        locations: Map<LocationId, Location>,
        projects: Map<ProjectId, Project>,
        today: LocalDate,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        includeTransfers: Boolean = false,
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
        )

        val effectiveCategoryIds = when {
            parentCategoryId != null -> {
                val subtree = BlotterFilterUtils.expandCategoryIds(setOf(parentCategoryId), categories)
                if (criteria.categoryIds.isEmpty()) {
                    subtree
                } else {
                    val filterExpanded = BlotterFilterUtils.expandCategoryIds(criteria.categoryIds, categories)
                    subtree.intersect(filterExpanded)
                }
            }
            criteria.categoryIds.isNotEmpty() -> {
                BlotterFilterUtils.expandCategoryIds(criteria.categoryIds, categories)
            }
            else -> emptySet()
        }

        val hasCategoryFilter = parentCategoryId != null || criteria.categoryIds.isNotEmpty()
        if (hasCategoryFilter && effectiveCategoryIds.isEmpty()) {
            return BarReportData.empty(kind = kind, mode = mode, currency = targetCurrency)
        }

        val hasPayeeFilter = criteria.payeeIds.isNotEmpty()
        val hasProjectFilter = criteria.projectIds.isNotEmpty()
        val hasLocationFilter = criteria.locationIds.isNotEmpty()

        val rows = blotterDao.getFilteredTransactionsForReport(
            periodStart = periodStart,
            periodEndExclusive = periodEndExclusive,
            accountId = criteria.accountId,
            currencyId = criteria.currencyId,
            hasCategoryFilter = hasCategoryFilter,
            categoryIds = if (hasCategoryFilter) effectiveCategoryIds.toList() else BlotterRepository.SENTINEL_CATEGORY_IDS,
            hasPayeeFilter = hasPayeeFilter,
            payeeIds = if (hasPayeeFilter) criteria.payeeIds.toList() else BlotterRepository.SENTINEL_PAYEE_IDS,
            hasProjectFilter = hasProjectFilter,
            projectIds = if (hasProjectFilter) criteria.projectIds.toList() else BlotterRepository.SENTINEL_PROJECT_IDS,
            hasLocationFilter = hasLocationFilter,
            locationIds = if (hasLocationFilter) criteria.locationIds.toList() else BlotterRepository.SENTINEL_LOCATION_IDS,
            notePattern = BlotterFilterUtils.buildNoteLikePattern(criteria.noteQuery),
            status = criteria.status,
            includeTransfers = includeTransfers,
        )

        if (rows.isEmpty()) {
            return BarReportData.empty(kind = kind, mode = mode, currency = targetCurrency)
        }

        val rateCache = buildRateCache(rows = rows, targetCurrencyId = targetCurrency.id)
        val inputs = rows.map { row ->
            val converted = convertAmount(
                row = row,
                targetCurrencyId = targetCurrency.id,
                rateCache = rateCache,
            )
            ReportTransactionInput(
                datetime = row.datetime,
                convertedAmount = converted,
                categoryId = row.categoryId,
                payeeId = row.payeeId,
                locationId = row.locationId,
                projectId = row.projectId,
            )
        }

        return when (kind) {
            BarReportKind.BY_PERIOD -> ReportCalculator.buildPeriodReport(
                transactions = inputs,
                mode = mode,
                currency = targetCurrency,
                today = today,
                timeZone = timeZone,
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
            BarReportKind.BY_LOCATION -> ReportCalculator.buildLocationReport(
                transactions = inputs,
                locations = locations,
                mode = mode,
                currency = targetCurrency,
            )
            BarReportKind.BY_PROJECT -> ReportCalculator.buildProjectReport(
                transactions = inputs,
                projects = projects,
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
    ): Pair<Instant?, Instant?> {
        if (kind == BarReportKind.BY_PERIOD) {
            val ranges = ReportCalculator.REPORT_PERIOD_PRESETS.map { it.resolveDateRange(today) }
            val minStart = ranges.minOf { it.start }
            val maxEnd = ranges.maxOf { it.endInclusive }
            return minStart.atStartOfDayIn(timeZone) to
                maxEnd.plus(1, DateTimeUnit.DAY).atStartOfDayIn(timeZone)
        }
        val range = criteria.period?.toDateRange(today) ?: return null to null
        return range.start.atStartOfDayIn(timeZone) to
            range.endInclusive.plus(1, DateTimeUnit.DAY).atStartOfDayIn(timeZone)
    }

    private suspend fun buildRateCache(
        rows: List<ReportTransactionRow>,
        targetCurrencyId: CurrencyId,
    ): Map<ExchangeRatePair, SortedMap<LocalDate, Double>> {
        val needingConversion = rows
            .filter { row ->
                row.fromAccountCurrencyId != targetCurrencyId &&
                    row.originalCurrencyId != targetCurrencyId
            }
            .groupBy { ExchangeRatePair(from = it.fromAccountCurrencyId, to = targetCurrencyId) }

        if (needingConversion.isEmpty()) return emptyMap()

        val rateCache = HashMap<ExchangeRatePair, SortedMap<LocalDate, Double>>()
        for ((pair, groupRows) in needingConversion) {
            val maxDate = groupRows.maxOf { it.datetime }.toLocalDateTime(TimeZone.UTC).date
            val directRates = blotterDao.getCurrencyExchangeRatesUpTo(
                fromCurrencyId = pair.from,
                toCurrencyId = pair.to,
                endRateDate = maxDate,
            ).associateTo(sortedMapOf()) { it.rateDate to it.rate }
            rateCache[pair] = directRates

            val inversePair = ExchangeRatePair(from = pair.to, to = pair.from)
            if (!rateCache.containsKey(inversePair)) {
                val inverseRates = blotterDao.getCurrencyExchangeRatesUpTo(
                    fromCurrencyId = inversePair.from,
                    toCurrencyId = inversePair.to,
                    endRateDate = maxDate,
                ).associateTo(sortedMapOf()) { it.rateDate to it.rate }
                rateCache[inversePair] = inverseRates
            }
        }
        return rateCache
    }

    private fun convertAmount(
        row: ReportTransactionRow,
        targetCurrencyId: CurrencyId,
        rateCache: Map<ExchangeRatePair, SortedMap<LocalDate, Double>>,
    ): Long? {
        if (row.fromAccountCurrencyId == targetCurrencyId) return row.fromAmount
        if (row.originalCurrencyId == targetCurrencyId) return row.originalFromAmount

        val txDate = row.datetime.toLocalDateTime(TimeZone.UTC).date
        val nextDay = txDate.plus(1, DateTimeUnit.DAY)

        val directRates = rateCache[ExchangeRatePair(row.fromAccountCurrencyId, targetCurrencyId)]
        val directDate = directRates?.headMap(nextDay)?.keys?.lastOrNull()
        val directRate = directDate?.let { directRates[it] }

        val inverseRates = rateCache[ExchangeRatePair(targetCurrencyId, row.fromAccountCurrencyId)]
        val inverseDate = inverseRates?.headMap(nextDay)?.keys?.lastOrNull()
        val inverseRate = inverseDate?.let { inverseRates[it] }

        val rate = TotalsCalculatorUtils.selectValidRate(
            directRate = directRate,
            directDate = directDate,
            inverseRate = inverseRate,
            inverseDate = inverseDate,
        ) ?: return null

        return (row.fromAmount * rate).roundToLong()
    }
}
