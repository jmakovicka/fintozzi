package dev.jmakovicka.fintozzi.data.reports

import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterCriteria
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Location
import dev.jmakovicka.fintozzi.db.entities.LocationId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.ui.reports.impl.buildDrillDownFilter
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
        locationId: Long? = null,
        projectId: Long? = null,
    ) = ReportTransactionInput(
        datetime = date.atTime(12, 0).toInstant(utc),
        convertedAmount = amount,
        categoryId = categoryId?.let(::CategoryId),
        payeeId = payeeId?.let(::PayeeId),
        locationId = locationId?.let(::LocationId),
        projectId = projectId?.let(::ProjectId),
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
            tx(LocalDate(2026, 2, 10), -9_999L), // Outside all 8 presets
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
        assertEquals(0L, report.totalIncome)
        assertEquals(0L, report.totalExpense)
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
            ),
            report.items.map { it.periodPreset },
        )

        val byPreset = report.items.associateBy { it.periodPreset }
        assertEquals(-1_000L, byPreset[PeriodPreset.TODAY]?.expense)
        assertEquals(5_000L, byPreset[PeriodPreset.YESTERDAY]?.income)
        assertEquals(5_000L, byPreset[PeriodPreset.THIS_WEEK]?.income)
        assertEquals(-1_000L, byPreset[PeriodPreset.THIS_WEEK]?.expense)
        assertEquals(-2_500L, byPreset[PeriodPreset.LAST_WEEK]?.expense)
        assertEquals(5_000L, byPreset[PeriodPreset.THIS_AND_LAST_WEEK]?.income)
        assertEquals(-3_500L, byPreset[PeriodPreset.THIS_AND_LAST_WEEK]?.expense)
        assertEquals(-3_500L, byPreset[PeriodPreset.THIS_MONTH]?.expense)
        assertEquals(-4_000L, byPreset[PeriodPreset.LAST_MONTH]?.expense)
        assertEquals(-7_500L, byPreset[PeriodPreset.THIS_AND_LAST_MONTH]?.expense)
        assertEquals(4, byPreset[PeriodPreset.THIS_AND_LAST_MONTH]?.transactionCount)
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
        assertEquals(5_000L, topLevel.totalIncome)
        assertEquals(-4_000L, topLevel.totalExpense)
        assertEquals(1_000L, topLevel.totalNet)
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
        assertEquals(listOf(-2_000L, -1_500L, -500L), subLevel.items.map { it.expense })
        assertEquals(listOf(true, false, false), subLevel.items.map { it.hasSubCategories })
        assertEquals(-4_000L, subLevel.totalExpense)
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
        assertEquals(4_000L, summary.items[0].income)
        assertEquals(0L, summary.items[0].expense)
        assertEquals(0L, summary.items[1].income)
        assertEquals(-2_500L, summary.items[1].expense)
        assertEquals(1_500L, summary.totalNet)
    }

    @Test
    fun `buildLocationReport and buildProjectReport aggregate and propagate missing rates`() {
        val locations = mapOf(
            LocationId(10L) to Location(id = LocationId(10L), name = "Prague"),
            LocationId(20L) to Location(id = LocationId(20L), name = "Vienna"),
        )
        val projects = mapOf(
            ProjectId(100L) to Project(id = ProjectId(100L), title = "Vacation"),
            ProjectId(200L) to Project(id = ProjectId(200L), title = "Renovation"),
        )
        val date = LocalDate(2026, 4, 10)
        val transactions = listOf(
            tx(date, -1_500L, locationId = 10L, projectId = 100L),
            tx(date, null, locationId = 20L, projectId = 100L), // Missing exchange rate
            tx(date, -5_000L, locationId = 10L, projectId = 200L),
        )

        val locReport = ReportCalculator.buildLocationReport(
            transactions = transactions,
            locations = locations,
            mode = ReportIncomeExpenseMode.BOTH,
            currency = eur,
        )
        assertTrue(locReport.hasMissingExchangeRates)
        assertEquals(listOf("Prague", "Vienna"), locReport.items.map { it.label })
        assertFalse(locReport.items[0].missingExchangeRate)
        assertTrue(locReport.items[1].missingExchangeRate)
        assertEquals(-6_500L, locReport.items[0].expense)

        val projReport = ReportCalculator.buildProjectReport(
            transactions = transactions,
            projects = projects,
            mode = ReportIncomeExpenseMode.EXPENSE,
            currency = eur,
        )
        assertTrue(projReport.hasMissingExchangeRates)
        assertEquals(listOf("Renovation", "Vacation"), projReport.items.map { it.label })
        assertEquals(-5_000L, projReport.items[0].expense)
        assertEquals(-1_500L, projReport.items[1].expense)
        assertTrue(projReport.items[1].missingExchangeRate)
    }

    @Test
    fun `ReportFilterCodec round-trips preset, custom period, entities, note, status, and mode`() {
        val presetState = SavedReportFilterState(
            filter = BlotterFilterCriteria(
                period = BlotterPeriod.Preset(PeriodPreset.LAST_MONTH),
                accountId = AccountId(3L),
                currencyId = CurrencyId(1L),
                categoryIds = setOf(CategoryId(10L), CategoryId(20L)),
                payeeIds = setOf(PayeeId(5L)),
                projectIds = setOf(ProjectId(8L)),
                locationIds = setOf(LocationId(9L)),
                noteQuery = "coffee",
                status = TransactionStatus.CLEARED,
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
                income = 0L,
                expense = -1_000L,
                transactionCount = 2,
            ),
        )
        assertEquals(BlotterPeriod.Preset(PeriodPreset.THIS_MONTH), periodFilter.period)
        assertEquals(7L, periodFilter.accountId?.value)

        val categoryFilter = buildDrillDownFilter(
            kind = BarReportKind.BY_CATEGORY,
            baseFilter = base,
            item = ReportBarItem(
                key = "category:42",
                entityId = 42L,
                label = "Groceries",
                income = 0L,
                expense = -1_000L,
                transactionCount = 2,
            ),
        )
        assertEquals(setOf(CategoryId(42L)), categoryFilter.categoryIds)
        assertEquals(7L, categoryFilter.accountId?.value)
    }
}
