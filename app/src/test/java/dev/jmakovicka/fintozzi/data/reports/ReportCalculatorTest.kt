package dev.jmakovicka.fintozzi.data.reports

import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.preferences.FiscalYearStart
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.reports.impl.buildDrillDownFilter
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReportCalculatorTest {

    private val utc = TimeZone.UTC
    private val eur = Currency(
        id = CurrencyId(1L),
        name = "EUR",
        title = "Euro",
        symbol = "€",
        isDefault = true,
    )

    private fun tx(
        date: LocalDate,
        amount: Long?,
        categoryId: Long? = null,
        payeeId: Long? = null,
        tagIds: Set<Long> = emptySet(),
    ) = ReportTransactionInput(
        datetime = date.atTime(12, 0).toInstant(utc),
        convertedAmount = amount?.let(::Amount),
        categoryId = categoryId?.let(::CategoryId),
        payeeId = payeeId?.let(::PayeeId),
        tagIds = tagIds.mapTo(LinkedHashSet(), ::TagId),
    )

    @Test
    fun `buildPeriodReport buckets overlapping presets in canonical order without totals`() {
        // Wednesday 2026-04-15:
        // THIS_WEEK = Mon 2026-04-13 .. Sun 2026-04-19
        // LAST_WEEK = Mon 2026-04-06 .. Sun 2026-04-12
        // THIS_MONTH = 2026-04-01 .. 2026-04-30
        // LAST_MONTH = 2026-03-01 .. 2026-03-31
        val today = LocalDate(2026, 4, 15)
        val transactions = listOf(
            tx(LocalDate(2026, 4, 15), -1_000L), // Today
            tx(LocalDate(2026, 4, 14), 5_000L),  // Yesterday
            tx(LocalDate(2026, 4, 8), -2_500L),  // Last week
            tx(LocalDate(2026, 3, 20), -4_000L), // Last month
            tx(LocalDate(2026, 2, 10), -1_500L), // Earlier this year
            tx(LocalDate(2025, 8, 5), -6_000L),  // Last year
            tx(LocalDate(2024, 2, 10), -9_999L), // Outside all presets
        )

        val report = ReportCalculator.buildPeriodReport(
            transactions = transactions,
            mode = ReportIncomeExpenseMode.BOTH,
            currency = eur,
            today = today,
            timeZone = utc,
        )

        assertEquals(BarReportKind.BY_PERIOD, report.kind)
        assertFalse(report.showTotals)
        assertEquals(Amount.ZERO, report.totalIncome)
        assertEquals(Amount.ZERO, report.totalExpense)
        assertEquals(
            listOf(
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
            ),
            report.items.map { it.periodPreset },
        )

        val byPreset = report.items.associateBy { it.periodPreset }
        assertEquals(Amount(-1_000L), byPreset[PeriodPreset.TODAY]?.expense)
        assertEquals(Amount(5_000L), byPreset[PeriodPreset.YESTERDAY]?.income)
        assertEquals(Amount(5_000L), byPreset[PeriodPreset.THIS_WEEK]?.income)
        assertEquals(Amount(-1_000L), byPreset[PeriodPreset.THIS_WEEK]?.expense)
        assertEquals(Amount(-2_500L), byPreset[PeriodPreset.LAST_WEEK]?.expense)
        assertEquals(Amount(5_000L), byPreset[PeriodPreset.THIS_AND_LAST_WEEK]?.income)
        assertEquals(Amount(-3_500L), byPreset[PeriodPreset.THIS_AND_LAST_WEEK]?.expense)
        assertEquals(Amount(-3_500L), byPreset[PeriodPreset.THIS_MONTH]?.expense)
        assertEquals(Amount(-4_000L), byPreset[PeriodPreset.LAST_MONTH]?.expense)
        assertEquals(Amount(-7_500L), byPreset[PeriodPreset.THIS_AND_LAST_MONTH]?.expense)
        assertEquals(4, byPreset[PeriodPreset.THIS_AND_LAST_MONTH]?.transactionCount)
        assertEquals(Amount(5_000L), byPreset[PeriodPreset.THIS_YEAR]?.income)
        assertEquals(Amount(-9_000L), byPreset[PeriodPreset.THIS_YEAR]?.expense)
        assertEquals(5, byPreset[PeriodPreset.THIS_YEAR]?.transactionCount)
        assertEquals(Amount(-6_000L), byPreset[PeriodPreset.LAST_YEAR]?.expense)
        assertEquals(1, byPreset[PeriodPreset.LAST_YEAR]?.transactionCount)
        assertEquals(Amount(5_000L), byPreset[PeriodPreset.THIS_AND_LAST_YEAR]?.income)
        assertEquals(Amount(-15_000L), byPreset[PeriodPreset.THIS_AND_LAST_YEAR]?.expense)
        assertEquals(6, byPreset[PeriodPreset.THIS_AND_LAST_YEAR]?.transactionCount)
        // Default fiscal year starts April 1:
        // THIS_FISCAL_YEAR = 2026-04-01..2027-03-31 (Apr 15, Apr 14, Apr 8)
        // LAST_FISCAL_YEAR = 2025-04-01..2026-03-31 (Mar 20, Feb 10, Aug 5)
        assertEquals(Amount(5_000L), byPreset[PeriodPreset.THIS_FISCAL_YEAR]?.income)
        assertEquals(Amount(-3_500L), byPreset[PeriodPreset.THIS_FISCAL_YEAR]?.expense)
        assertEquals(3, byPreset[PeriodPreset.THIS_FISCAL_YEAR]?.transactionCount)
        assertEquals(Amount(-11_500L), byPreset[PeriodPreset.LAST_FISCAL_YEAR]?.expense)
        assertEquals(3, byPreset[PeriodPreset.LAST_FISCAL_YEAR]?.transactionCount)
        assertEquals(Amount(5_000L), byPreset[PeriodPreset.THIS_AND_LAST_FISCAL_YEAR]?.income)
        assertEquals(Amount(-15_000L), byPreset[PeriodPreset.THIS_AND_LAST_FISCAL_YEAR]?.expense)
        assertEquals(6, byPreset[PeriodPreset.THIS_AND_LAST_FISCAL_YEAR]?.transactionCount)
    }

    @Test
    fun `buildPeriodReport respects custom fiscal year start`() {
        // Fiscal year starting October 1, today = 2026-04-15:
        // THIS_FISCAL_YEAR = 2025-10-01..2026-09-30
        // LAST_FISCAL_YEAR = 2024-10-01..2025-09-30
        val today = LocalDate(2026, 4, 15)
        val transactions = listOf(
            tx(LocalDate(2025, 11, 10), -1_500L), // In FY 2025-2026 (Oct start)
            tx(LocalDate(2025, 8, 5), -2_500L),   // In FY 2024-2025 (Oct start)
        )

        val report = ReportCalculator.buildPeriodReport(
            transactions = transactions,
            mode = ReportIncomeExpenseMode.BOTH,
            currency = eur,
            today = today,
            timeZone = utc,
            fiscalYearStart = FiscalYearStart(month = 10, day = 1),
        ).items.associateBy { it.periodPreset }

        assertEquals(Amount(-1_500L), report[PeriodPreset.THIS_FISCAL_YEAR]?.expense)
        assertEquals(Amount(-2_500L), report[PeriodPreset.LAST_FISCAL_YEAR]?.expense)
        assertEquals(Amount(-4_000L), report[PeriodPreset.THIS_AND_LAST_FISCAL_YEAR]?.expense)
    }

    @Test
    fun `buildPeriodReport respects configured first day of week`() {
        // Sunday 2026-04-12:
        // With Monday start: THIS_WEEK = Apr 6..Apr 12, LAST_WEEK = Mar 30..Apr 5
        // With Sunday start: THIS_WEEK = Apr 12..Apr 18, LAST_WEEK = Apr 5..Apr 11
        val sunday = LocalDate(2026, 4, 12)
        val transactions = listOf(
            tx(LocalDate(2026, 4, 12), -1_000L), // Sunday
            tx(LocalDate(2026, 4, 10), -2_000L), // Friday
        )

        val mondayReport = ReportCalculator.buildPeriodReport(
            transactions = transactions,
            mode = ReportIncomeExpenseMode.BOTH,
            currency = eur,
            today = sunday,
            timeZone = utc,
            firstDayOfWeek = DayOfWeek.MONDAY,
        ).items.associateBy { it.periodPreset }

        assertEquals(Amount(-3_000L), mondayReport[PeriodPreset.THIS_WEEK]?.expense)
        assertEquals(null, mondayReport[PeriodPreset.LAST_WEEK])

        val sundayReport = ReportCalculator.buildPeriodReport(
            transactions = transactions,
            mode = ReportIncomeExpenseMode.BOTH,
            currency = eur,
            today = sunday,
            timeZone = utc,
            firstDayOfWeek = DayOfWeek.SUNDAY,
        ).items.associateBy { it.periodPreset }

        assertEquals(Amount(-1_000L), sundayReport[PeriodPreset.THIS_WEEK]?.expense)
        assertEquals(Amount(-2_000L), sundayReport[PeriodPreset.LAST_WEEK]?.expense)
    }

    @Test
    fun `buildPeriodReport omits empty periods and filters by mode`() {
        val today = LocalDate(2026, 4, 15)
        val transactions = listOf(
            tx(LocalDate(2026, 4, 15), 2_000L), // Income only today
        )

        val expenseReport = ReportCalculator.buildPeriodReport(
            transactions = transactions,
            mode = ReportIncomeExpenseMode.EXPENSE,
            currency = eur,
            today = today,
            timeZone = utc,
        )
        assertTrue(expenseReport.items.isEmpty())

        val incomeReport = ReportCalculator.buildPeriodReport(
            transactions = transactions,
            mode = ReportIncomeExpenseMode.INCOME,
            currency = eur,
            today = today,
            timeZone = utc,
        )
        assertEquals(
            listOf(
                PeriodPreset.TODAY,
                PeriodPreset.THIS_WEEK,
                PeriodPreset.THIS_AND_LAST_WEEK,
                PeriodPreset.THIS_MONTH,
                PeriodPreset.THIS_AND_LAST_MONTH,
                PeriodPreset.THIS_YEAR,
                PeriodPreset.THIS_AND_LAST_YEAR,
                PeriodPreset.THIS_FISCAL_YEAR,
                PeriodPreset.THIS_AND_LAST_FISCAL_YEAR,
            ),
            incomeReport.items.map { it.periodPreset },
        )
    }

    @Test
    fun `buildCategoryReport rolls up descendants to root and supports multi-level drill-down`() {
        val food = Category(id = CategoryId(1L), title = "Food", parentId = null)
        val groceries = Category(id = CategoryId(2L), title = "Groceries", parentId = CategoryId(1L))
        val organic = Category(id = CategoryId(3L), title = "Organic", parentId = CategoryId(2L))
        val dining = Category(id = CategoryId(4L), title = "Dining", parentId = CategoryId(1L))
        val salary = Category(id = CategoryId(5L), title = "Salary", parentId = null)
        val categories = listOf(food, groceries, organic, dining, salary)

        val date = LocalDate(2026, 4, 10)
        val transactions = listOf(
            tx(date, -500L, categoryId = 1L),   // Direct on Food
            tx(date, -1_200L, categoryId = 2L), // Groceries
            tx(date, -800L, categoryId = 3L),   // Organic (grandchild)
            tx(date, -1_500L, categoryId = 4L), // Dining
            tx(date, 5_000L, categoryId = 5L),  // Salary (no subcategories)
            tx(date, -900L, categoryId = 0L),   // Uncategorized -> skipped
            tx(date, -400L, categoryId = null), // Null category -> skipped
        )

        val topLevel = ReportCalculator.buildCategoryReport(
            transactions = transactions,
            categories = categories,
            parentCategoryId = null,
            mode = ReportIncomeExpenseMode.BOTH,
            currency = eur,
        )

        assertTrue(topLevel.showTotals)
        assertEquals(Amount(5_000L), topLevel.totalIncome)
        assertEquals(Amount(-4_000L), topLevel.totalExpense)
        assertEquals(Amount(1_000L), topLevel.totalNet)
        assertEquals(listOf("Salary", "Food"), topLevel.items.map { it.label })
        assertFalse(topLevel.items[0].hasSubCategories)
        assertTrue(topLevel.items[1].hasSubCategories)
        assertEquals(4, topLevel.items[1].transactionCount)

        // Drill into Food: expects Groceries (-2000, hasSubCategories = true), Dining (-1500, false), Food (-500, false)
        val subLevel = ReportCalculator.buildCategoryReport(
            transactions = transactions,
            categories = categories,
            parentCategoryId = CategoryId(1L),
            mode = ReportIncomeExpenseMode.EXPENSE,
            currency = eur,
        )

        assertEquals(listOf("Groceries", "Dining", "Food"), subLevel.items.map { it.label })
        assertEquals(listOf(Amount(-2_000L), Amount(-1_500L), Amount(-500L)), subLevel.items.map { it.expense })
        assertEquals(listOf(true, false, false), subLevel.items.map { it.hasSubCategories })
        assertEquals(Amount(-4_000L), subLevel.totalExpense)
    }

    @Test
    fun `buildPayeeReport groups, skips unassigned, sorts descending, and applies SUMMARY mode`() {
        val payees = mapOf(
            PayeeId(1L) to Payee(id = PayeeId(1L), title = "Supermarket"),
            PayeeId(2L) to Payee(id = PayeeId(2L), title = "Employer"),
            PayeeId(3L) to Payee(id = PayeeId(3L), title = "Zero Net Co"),
            PayeeId(4L) to Payee(id = PayeeId(4L), title = "   "),
        )
        val date = LocalDate(2026, 4, 10)
        val transactions = listOf(
            tx(date, -3_000L, payeeId = 1L),
            tx(date, 500L, payeeId = 1L),       // Net -2_500
            tx(date, 4_000L, payeeId = 2L),     // Net +4_000
            tx(date, 1_000L, payeeId = 3L),
            tx(date, -1_000L, payeeId = 3L),    // Net 0 -> dropped in SUMMARY
            tx(date, -700L, payeeId = 4L),      // Blank title -> skipped
            tx(date, -700L, payeeId = null),    // Null -> skipped
        )

        val summary = ReportCalculator.buildPayeeReport(
            transactions = transactions,
            payees = payees,
            mode = ReportIncomeExpenseMode.SUMMARY,
            currency = eur,
        )

        assertEquals(listOf("Employer", "Supermarket"), summary.items.map { it.label })
        assertEquals(Amount(4_000L), summary.items[0].income)
        assertEquals(Amount.ZERO, summary.items[0].expense)
        assertEquals(Amount.ZERO, summary.items[1].income)
        assertEquals(Amount(-2_500L), summary.items[1].expense)
        assertEquals(Amount(1_500L), summary.totalNet)
    }

    @Test
    fun `buildTagReport aggregates multi-tag transactions without double-counting report totals`() {
        val tags = mapOf(
            TagId(100L) to Tag(id = TagId(100L), title = "Vacation", color = 0xFF039BE5.toInt()),
            TagId(200L) to Tag(id = TagId(200L), title = "Renovation", color = 0xFF43A047.toInt()),
        )
        val date = LocalDate(2026, 4, 10)
        val transactions = listOf(
            tx(date, -1_500L, tagIds = setOf(100L)),
            tx(date, null, tagIds = setOf(100L)),            // Missing exchange rate
            tx(date, -5_000L, tagIds = setOf(100L, 200L)),   // Tagged with both Vacation & Renovation
        )

        val tagReport = ReportCalculator.buildTagReport(
            transactions = transactions,
            tags = tags,
            mode = ReportIncomeExpenseMode.EXPENSE,
            currency = eur,
        )
        assertTrue(tagReport.hasMissingExchangeRates)
        assertEquals(listOf("Vacation", "Renovation"), tagReport.items.map { it.label })
        assertEquals(Amount(-6_500L), tagReport.items[0].expense)
        assertEquals(0xFF039BE5.toInt(), tagReport.items[0].color)
        assertTrue(tagReport.items[0].missingExchangeRate)
        assertEquals(Amount(-5_000L), tagReport.items[1].expense)
        assertEquals(0xFF43A047.toInt(), tagReport.items[1].color)
        // Overall total must count the shared -5_000L transaction only once (-1_500L + -5_000L = -6_500L)
        assertEquals(Amount(-6_500L), tagReport.totalExpense)
    }

    @Test
    fun `ReportFilterCodec round-trips preset, custom period, entities, note, status, and mode`() {
        val presetState = SavedReportFilterState(
            filter = BlotterFilterCriteria(
                period = BlotterPeriod.Preset(PeriodPreset.LAST_MONTH),
                accountId = AccountId(3L),
                currencyId = CurrencyId(1L),
                categoryIds = setOf(CategoryId(10L), CategoryId(20L)),
                includeSubCategories = false,
                includeNoCategory = true,
                payeeIds = setOf(PayeeId(5L)),
                includeNoPayee = true,
                tagIds = setOf(TagId(8L)),
                noteQuery = "coffee",
                statuses = setOf(TransactionStatus.CLEARED, TransactionStatus.RECONCILED),
            ),
            mode = ReportIncomeExpenseMode.EXPENSE,
        )
        assertEquals(presetState, ReportFilterCodec.decode(ReportFilterCodec.encode(presetState)))

        val customState = SavedReportFilterState(
            filter = BlotterFilterCriteria(
                period = BlotterPeriod.Custom(
                    startDate = LocalDate(2026, 1, 1),
                    endDate = LocalDate(2026, 1, 31),
                ),
            ),
            mode = ReportIncomeExpenseMode.SUMMARY,
        )
        assertEquals(customState, ReportFilterCodec.decode(ReportFilterCodec.encode(customState)))

        assertEquals(SavedReportFilterState(), ReportFilterCodec.decode(null))
        assertEquals(SavedReportFilterState(), ReportFilterCodec.decode("{invalid json"))
    }

    @Test
    fun `buildDrillDownFilter preserves base filter while scoping to tapped item`() {
        val base = BlotterFilterCriteria(
            accountId = AccountId(7L),
            currencyId = CurrencyId(1L),
        )

        val periodFilter = buildDrillDownFilter(
            kind = BarReportKind.BY_PERIOD,
            baseFilter = base,
            item = ReportBarItem(
                key = "period:THIS_MONTH",
                periodPreset = PeriodPreset.THIS_MONTH,
                income = Amount.ZERO,
                expense = Amount(-1_000L),
                transactionCount = 2,
            ),
        )
        assertEquals(BlotterPeriod.Preset(PeriodPreset.THIS_MONTH), periodFilter.period)
        assertEquals(7L, periodFilter.accountId?.value)

        val categoryFilter = buildDrillDownFilter(
            kind = BarReportKind.BY_CATEGORY,
            baseFilter = base.copy(includeNoCategory = true),
            item = ReportBarItem(
                key = "category:42",
                entityId = 42L,
                label = "Groceries",
                income = Amount.ZERO,
                expense = Amount(-1_000L),
                transactionCount = 2,
            ),
        )
        assertEquals(setOf(CategoryId(42L)), categoryFilter.categoryIds)
        assertFalse(categoryFilter.includeNoCategory)
        assertEquals(7L, categoryFilter.accountId?.value)

        val payeeFilter = buildDrillDownFilter(
            kind = BarReportKind.BY_PAYEE,
            baseFilter = base.copy(includeNoPayee = true),
            item = ReportBarItem(
                key = "payee:55",
                entityId = 55L,
                label = "Fresh Market",
                income = Amount.ZERO,
                expense = Amount(-1_500L),
                transactionCount = 1,
            ),
        )
        assertEquals(setOf(PayeeId(55L)), payeeFilter.payeeIds)
        assertFalse(payeeFilter.includeNoPayee)
        assertEquals(7L, payeeFilter.accountId?.value)

        val tagFilter = buildDrillDownFilter(
            kind = BarReportKind.BY_TAG,
            baseFilter = base,
            item = ReportBarItem(
                key = "tag:99",
                entityId = 99L,
                label = "Vacation",
                income = Amount.ZERO,
                expense = Amount(-2_000L),
                transactionCount = 1,
            ),
        )
        assertEquals(setOf(TagId(99L)), tagFilter.tagIds)
        assertEquals(7L, tagFilter.accountId?.value)
    }
}
