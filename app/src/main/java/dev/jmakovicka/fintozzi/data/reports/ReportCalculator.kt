package dev.jmakovicka.fintozzi.data.reports

import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.blotter.resolveDateRange
import dev.jmakovicka.fintozzi.data.preferences.FiscalYearStart
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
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
import kotlin.time.Instant

data class ReportTransactionInput(
    val datetime: Instant,
    val convertedAmount: Amount?,
    val categoryId: CategoryId?,
    val payeeId: PayeeId?,
    val tagIds: Set<TagId> = emptySet(),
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
        PeriodPreset.THIS_YEAR,
        PeriodPreset.LAST_YEAR,
        PeriodPreset.THIS_AND_LAST_YEAR,
        PeriodPreset.THIS_FISCAL_YEAR,
        PeriodPreset.LAST_FISCAL_YEAR,
        PeriodPreset.THIS_AND_LAST_FISCAL_YEAR,
    )

    private class BucketAccumulator(
        val key: String,
        val entityId: Long? = null,
        val periodPreset: PeriodPreset? = null,
        val label: String = "",
        val color: Int? = null,
        var hasSubCategories: Boolean = false,
    ) {
        var income: Amount = Amount.ZERO
        var expense: Amount = Amount.ZERO
        var transactionCount: Int = 0
        var missingExchangeRate: Boolean = false

        fun add(amount: Amount?) {
            transactionCount += 1
            if (amount == null) {
                missingExchangeRate = true
                return
            }
            if (amount.isPositive) {
                income += amount
            } else if (amount.isNegative) {
                expense += amount
            }
        }

        fun toBarItem(mode: ReportIncomeExpenseMode): ReportBarItem? {
            val (filteredIncome, filteredExpense) = applyMode(income, expense, mode)
            if (filteredIncome.isZero && filteredExpense.isZero && !missingExchangeRate) {
                return null
            }
            return ReportBarItem(
                key = key,
                entityId = entityId,
                periodPreset = periodPreset,
                label = label,
                color = color,
                income = filteredIncome,
                expense = filteredExpense,
                hasSubCategories = hasSubCategories,
                transactionCount = transactionCount,
                missingExchangeRate = missingExchangeRate,
            )
        }
    }

    internal fun applyMode(
        income: Amount,
        expense: Amount,
        mode: ReportIncomeExpenseMode,
    ): Pair<Amount, Amount> = when (mode) {
        ReportIncomeExpenseMode.BOTH -> income to expense
        ReportIncomeExpenseMode.EXPENSE -> Amount.ZERO to expense
        ReportIncomeExpenseMode.INCOME -> income to Amount.ZERO
        ReportIncomeExpenseMode.SUMMARY -> {
            val net = income + expense
            if (!net.isNegative) net to Amount.ZERO else Amount.ZERO to net
        }
    }

    fun buildPeriodReport(
        transactions: List<ReportTransactionInput>,
        mode: ReportIncomeExpenseMode,
        currency: Currency?,
        today: LocalDate,
        timeZone: TimeZone,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    ): BarReportData {
        val periodWindows = REPORT_PERIOD_PRESETS.map { preset ->
            val range = preset.resolveDateRange(
                today = today,
                firstDayOfWeek = firstDayOfWeek,
                fiscalYearStart = fiscalYearStart,
            )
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
            totalIncome = Amount.ZERO,
            totalExpense = Amount.ZERO,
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
    ): BarReportData = buildEntityReport(
        kind = BarReportKind.BY_PAYEE,
        keyPrefix = "payee",
        transactions = transactions,
        mode = mode,
        currency = currency,
        idSelector = { it.payeeId },
        rawId = { it.value },
        labelSelector = { payees[it]?.title },
    )

    /**
     * Builds a tag bar report. A transaction with multiple tags contributes to each tag's bar,
     * while the report-level [BarReportData.totalIncome] / [BarReportData.totalExpense] are
     * deduplicated across unique transactions belonging to at least one displayed tag bar.
     */
    fun buildTagReport(
        transactions: List<ReportTransactionInput>,
        tags: Map<TagId, Tag>,
        mode: ReportIncomeExpenseMode,
        currency: Currency?,
    ): BarReportData {
        val buckets = LinkedHashMap<TagId, BucketAccumulator>()
        val txTagsForTotals = ArrayList<Pair<ReportTransactionInput, List<TagId>>>()

        for (tx in transactions) {
            val validTagIds = tx.tagIds.filter { id ->
                id.value > 0L && !tags[id]?.title?.trim().isNullOrEmpty()
            }
            if (validTagIds.isEmpty()) continue

            for (tagId in validTagIds) {
                val tag = tags[tagId] ?: continue
                val label = tag.title?.trim()?.takeIf(String::isNotEmpty) ?: continue
                val bucket = buckets.getOrPut(tagId) {
                    BucketAccumulator(
                        key = "tag:${tagId.value}",
                        entityId = tagId.value,
                        label = label,
                        color = tag.color,
                    )
                }
                bucket.add(tx.convertedAmount)
            }
            txTagsForTotals.add(tx to validTagIds)
        }

        val items = buckets.values.mapNotNull { it.toBarItem(mode) }
            .sortedWith(
                compareByDescending<ReportBarItem> { it.maxMagnitude }
                    .thenBy { it.label.lowercase() }
                    .thenBy { it.key },
            )
        val displayedTagIds = items.mapNotNull { it.entityId?.let(::TagId) }.toHashSet()

        val uniqueTotals = BucketAccumulator(key = "totals")
        for ((tx, txTags) in txTagsForTotals) {
            if (txTags.any { it in displayedTagIds }) {
                uniqueTotals.add(tx.convertedAmount)
            }
        }
        val (totalIncome, totalExpense) = applyMode(uniqueTotals.income, uniqueTotals.expense, mode)

        return BarReportData(
            kind = BarReportKind.BY_TAG,
            mode = mode,
            currency = currency,
            items = items,
            totalIncome = totalIncome,
            totalExpense = totalExpense,
            showTotals = true,
            hasMissingExchangeRates = items.any { it.missingExchangeRate },
        )
    }

    private inline fun <ID> buildEntityReport(
        kind: BarReportKind,
        keyPrefix: String,
        transactions: List<ReportTransactionInput>,
        mode: ReportIncomeExpenseMode,
        currency: Currency?,
        idSelector: (ReportTransactionInput) -> ID?,
        rawId: (ID) -> Long,
        labelSelector: (ID) -> String?,
    ): BarReportData {
        val buckets = LinkedHashMap<ID, BucketAccumulator>()
        for (tx in transactions) {
            val id = idSelector(tx) ?: continue
            val numericId = rawId(id)
            if (numericId <= 0L) continue
            val label = labelSelector(id)?.trim()?.takeIf(String::isNotEmpty) ?: continue
            val bucket = buckets.getOrPut(id) {
                BucketAccumulator(
                    key = "$keyPrefix:$numericId",
                    entityId = numericId,
                    label = label,
                )
            }
            bucket.add(tx.convertedAmount)
        }
        return finalizeRankedReport(
            kind = kind,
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

        var totalIncome = Amount.ZERO
        var totalExpense = Amount.ZERO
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
