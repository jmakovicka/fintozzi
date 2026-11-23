package dev.jmakovicka.fintozzi.data.reports

import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.blotter.resolveDateRange
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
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
import kotlin.time.Instant

data class ReportTransactionInput(
    val datetime: Instant,
    val convertedAmount: Long?,
    val categoryId: CategoryId?,
    val payeeId: PayeeId?,
    val locationId: LocationId?,
    val projectId: ProjectId?,
)

object ReportCalculator {

    val REPORT_PERIOD_PRESETS: List<PeriodPreset> = listOf(
        PeriodPreset.TODAY,
        PeriodPreset.YESTERDAY,
        PeriodPreset.THIS_WEEK,
        PeriodPreset.LAST_WEEK,
        PeriodPreset.THIS_AND_LAST_WEEK,
        PeriodPreset.THIS_MONTH,
        PeriodPreset.LAST_MONTH,
        PeriodPreset.THIS_AND_LAST_MONTH,
    )

    private class BucketAccumulator(
        val key: String,
        val entityId: Long? = null,
        val periodPreset: PeriodPreset? = null,
        val label: String = "",
        var hasSubCategories: Boolean = false,
    ) {
        var income: Long = 0L
        var expense: Long = 0L
        var transactionCount: Int = 0
        var missingExchangeRate: Boolean = false

        fun add(amount: Long?) {
            transactionCount += 1
            if (amount == null) {
                missingExchangeRate = true
                return
            }
            if (amount > 0L) {
                income += amount
            } else if (amount < 0L) {
                expense += amount
            }
        }

        fun toBarItem(mode: ReportIncomeExpenseMode): ReportBarItem? {
            val (filteredIncome, filteredExpense) = applyMode(income, expense, mode)
            if (filteredIncome == 0L && filteredExpense == 0L && !missingExchangeRate) {
                return null
            }
            return ReportBarItem(
                key = key,
                entityId = entityId,
                periodPreset = periodPreset,
                label = label,
                income = filteredIncome,
                expense = filteredExpense,
                hasSubCategories = hasSubCategories,
                transactionCount = transactionCount,
                missingExchangeRate = missingExchangeRate,
            )
        }
    }

    internal fun applyMode(
        income: Long,
        expense: Long,
        mode: ReportIncomeExpenseMode,
    ): Pair<Long, Long> = when (mode) {
        ReportIncomeExpenseMode.BOTH -> income to expense
        ReportIncomeExpenseMode.EXPENSE -> 0L to expense
        ReportIncomeExpenseMode.INCOME -> income to 0L
        ReportIncomeExpenseMode.SUMMARY -> {
            val net = income + expense
            if (net >= 0L) net to 0L else 0L to net
        }
    }

    fun buildPeriodReport(
        transactions: List<ReportTransactionInput>,
        mode: ReportIncomeExpenseMode,
        currency: Currency?,
        today: LocalDate,
        timeZone: TimeZone,
    ): BarReportData {
        val periodWindows = REPORT_PERIOD_PRESETS.map { preset ->
            val range = preset.resolveDateRange(today)
            val start = range.start.atStartOfDayIn(timeZone)
            val endExclusive = range.endInclusive.plus(1, DateTimeUnit.DAY).atStartOfDayIn(timeZone)
            Triple(preset, start, endExclusive)
        }

        val items = ArrayList<ReportBarItem>(REPORT_PERIOD_PRESETS.size)
        for ((preset, start, endExclusive) in periodWindows) {
            val bucket = BucketAccumulator(
                key = "period:${preset.name}",
                periodPreset = preset,
            )
            for (tx in transactions) {
                if (tx.datetime >= start && tx.datetime < endExclusive) {
                    bucket.add(tx.convertedAmount)
                }
            }
            bucket.toBarItem(mode)?.let(items::add)
        }

        return BarReportData(
            kind = BarReportKind.BY_PERIOD,
            mode = mode,
            currency = currency,
            items = items,
            totalIncome = 0L,
            totalExpense = 0L,
            showTotals = false,
            hasMissingExchangeRates = items.any { it.missingExchangeRate },
        )
    }

    fun buildCategoryReport(
        transactions: List<ReportTransactionInput>,
        categories: List<Category>,
        parentCategoryId: CategoryId?,
        mode: ReportIncomeExpenseMode,
        currency: Currency?,
    ): BarReportData {
        val categoryById = categories.associateBy { it.id }

        fun findAncestorChain(categoryId: CategoryId): List<Category> {
            val chain = ArrayList<Category>()
            val visited = HashSet<CategoryId>()
            var current = categoryById[categoryId]
            while (current != null && visited.add(current.id)) {
                chain.add(current)
                val parentId = current.parentId
                current = if (parentId != null && parentId != current.id) {
                    categoryById[parentId]
                } else {
                    null
                }
            }
            // Returns [root, ..., leaf]
            chain.reverse()
            return chain
        }

        val buckets = LinkedHashMap<CategoryId, BucketAccumulator>()
        val childCategoriesWithTx = HashMap<CategoryId, MutableSet<CategoryId>>()

        for (tx in transactions) {
            val catId = tx.categoryId ?: continue
            if (catId.value <= 0L) continue
            val chain = findAncestorChain(catId)
            if (chain.isEmpty()) continue

            val bucketCategory: Category
            val directChildOfBucket: Category?

            if (parentCategoryId == null) {
                bucketCategory = chain.first()
                directChildOfBucket = chain.getOrNull(1)
            } else {
                val parentIndex = chain.indexOfFirst { it.id == parentCategoryId }
                if (parentIndex < 0) continue
                val directChild = chain.getOrNull(parentIndex + 1)
                if (directChild != null) {
                    bucketCategory = directChild
                    directChildOfBucket = chain.getOrNull(parentIndex + 2)
                } else {
                    // Transaction is assigned directly to parentCategoryId itself.
                    bucketCategory = chain[parentIndex]
                    directChildOfBucket = null
                }
            }

            if (directChildOfBucket != null) {
                childCategoriesWithTx
                    .getOrPut(bucketCategory.id) { HashSet() }
                    .add(directChildOfBucket.id)
            }

            val bucket = buckets.getOrPut(bucketCategory.id) {
                BucketAccumulator(
                    key = "category:${bucketCategory.id.value}",
                    entityId = bucketCategory.id.value,
                    label = bucketCategory.title,
                )
            }
            bucket.add(tx.convertedAmount)
        }

        for ((catId, bucket) in buckets) {
            // Only offer sub-category drill-down if at least one child category has matching transactions.
            bucket.hasSubCategories = !childCategoriesWithTx[catId].isNullOrEmpty() &&
                catId != parentCategoryId
        }

        return finalizeRankedReport(
            kind = BarReportKind.BY_CATEGORY,
            mode = mode,
            currency = currency,
            buckets = buckets.values,
        )
    }

    fun buildPayeeReport(
        transactions: List<ReportTransactionInput>,
        payees: Map<PayeeId, Payee>,
        mode: ReportIncomeExpenseMode,
        currency: Currency?,
    ): BarReportData {
        val buckets = LinkedHashMap<PayeeId, BucketAccumulator>()
        for (tx in transactions) {
            val payeeId = tx.payeeId ?: continue
            if (payeeId.value <= 0L) continue
            val title = payees[payeeId]?.title?.trim()?.takeIf(String::isNotEmpty) ?: continue
            val bucket = buckets.getOrPut(payeeId) {
                BucketAccumulator(
                    key = "payee:${payeeId.value}",
                    entityId = payeeId.value,
                    label = title,
                )
            }
            bucket.add(tx.convertedAmount)
        }
        return finalizeRankedReport(
            kind = BarReportKind.BY_PAYEE,
            mode = mode,
            currency = currency,
            buckets = buckets.values,
        )
    }

    fun buildLocationReport(
        transactions: List<ReportTransactionInput>,
        locations: Map<LocationId, Location>,
        mode: ReportIncomeExpenseMode,
        currency: Currency?,
    ): BarReportData {
        val buckets = LinkedHashMap<LocationId, BucketAccumulator>()
        for (tx in transactions) {
            val locationId = tx.locationId ?: continue
            if (locationId.value <= 0L) continue
            val name = locations[locationId]?.name?.trim()?.takeIf(String::isNotEmpty) ?: continue
            val bucket = buckets.getOrPut(locationId) {
                BucketAccumulator(
                    key = "location:${locationId.value}",
                    entityId = locationId.value,
                    label = name,
                )
            }
            bucket.add(tx.convertedAmount)
        }
        return finalizeRankedReport(
            kind = BarReportKind.BY_LOCATION,
            mode = mode,
            currency = currency,
            buckets = buckets.values,
        )
    }

    fun buildProjectReport(
        transactions: List<ReportTransactionInput>,
        projects: Map<ProjectId, Project>,
        mode: ReportIncomeExpenseMode,
        currency: Currency?,
    ): BarReportData {
        val buckets = LinkedHashMap<ProjectId, BucketAccumulator>()
        for (tx in transactions) {
            val projectId = tx.projectId ?: continue
            if (projectId.value <= 0L) continue
            val title = projects[projectId]?.title?.trim()?.takeIf(String::isNotEmpty) ?: continue
            val bucket = buckets.getOrPut(projectId) {
                BucketAccumulator(
                    key = "project:${projectId.value}",
                    entityId = projectId.value,
                    label = title,
                )
            }
            bucket.add(tx.convertedAmount)
        }
        return finalizeRankedReport(
            kind = BarReportKind.BY_PROJECT,
            mode = mode,
            currency = currency,
            buckets = buckets.values,
        )
    }

    private fun finalizeRankedReport(
        kind: BarReportKind,
        mode: ReportIncomeExpenseMode,
        currency: Currency?,
        buckets: Collection<BucketAccumulator>,
    ): BarReportData {
        val items = buckets.mapNotNull { it.toBarItem(mode) }
            .sortedWith(
                compareByDescending<ReportBarItem> { it.maxMagnitude }
                    .thenBy { it.label.lowercase() }
                    .thenBy { it.key },
            )

        var totalIncome = 0L
        var totalExpense = 0L
        var hasMissingRates = false
        for (item in items) {
            totalIncome += item.income
            totalExpense += item.expense
            if (item.missingExchangeRate) hasMissingRates = true
        }

        return BarReportData(
            kind = kind,
            mode = mode,
            currency = currency,
            items = items,
            totalIncome = totalIncome,
            totalExpense = totalExpense,
            showTotals = true,
            hasMissingExchangeRates = hasMissingRates,
        )
    }
}
