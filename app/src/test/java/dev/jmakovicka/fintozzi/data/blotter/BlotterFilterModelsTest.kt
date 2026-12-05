package dev.jmakovicka.fintozzi.data.blotter

import dev.jmakovicka.fintozzi.data.preferences.FiscalYearStart
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BlotterFilterModelsTest {

    // Wednesday, 2026-03-04 (leap-year non-leap February boundary check too)
    private val refWednesday = LocalDate(2026, 3, 4)

    @Test
    fun `period presets resolve expected inclusive date ranges`() {
        assertEquals(
            LocalDate(2026, 3, 4)..LocalDate(2026, 3, 4),
            PeriodPreset.TODAY.resolveDateRange(refWednesday),
        )
        assertEquals(
            LocalDate(2026, 3, 3)..LocalDate(2026, 3, 3),
            PeriodPreset.YESTERDAY.resolveDateRange(refWednesday),
        )
        assertEquals(
            LocalDate(2026, 3, 2)..LocalDate(2026, 3, 8),
            PeriodPreset.THIS_WEEK.resolveDateRange(refWednesday),
        )
        assertEquals(
            LocalDate(2026, 2, 23)..LocalDate(2026, 3, 1),
            PeriodPreset.LAST_WEEK.resolveDateRange(refWednesday),
        )
        assertEquals(
            LocalDate(2026, 2, 23)..LocalDate(2026, 3, 8),
            PeriodPreset.THIS_AND_LAST_WEEK.resolveDateRange(refWednesday),
        )
        assertEquals(
            LocalDate(2026, 3, 1)..LocalDate(2026, 3, 31),
            PeriodPreset.THIS_MONTH.resolveDateRange(refWednesday),
        )
        assertEquals(
            LocalDate(2026, 2, 1)..LocalDate(2026, 2, 28),
            PeriodPreset.LAST_MONTH.resolveDateRange(refWednesday),
        )
        assertEquals(
            LocalDate(2026, 2, 1)..LocalDate(2026, 3, 31),
            PeriodPreset.THIS_AND_LAST_MONTH.resolveDateRange(refWednesday),
        )
        assertEquals(
            LocalDate(2026, 1, 1)..LocalDate(2026, 12, 31),
            PeriodPreset.THIS_YEAR.resolveDateRange(refWednesday),
        )
        assertEquals(
            LocalDate(2025, 1, 1)..LocalDate(2025, 12, 31),
            PeriodPreset.LAST_YEAR.resolveDateRange(refWednesday),
        )
        assertEquals(
            LocalDate(2025, 1, 1)..LocalDate(2026, 12, 31),
            PeriodPreset.THIS_AND_LAST_YEAR.resolveDateRange(refWednesday),
        )

        // Leap year boundary check (2024 is leap year)
        val leapYearDay = LocalDate(2024, 2, 29)
        assertEquals(
            LocalDate(2024, 1, 1)..LocalDate(2024, 12, 31),
            PeriodPreset.THIS_YEAR.resolveDateRange(leapYearDay),
        )
        assertEquals(
            LocalDate(2023, 1, 1)..LocalDate(2023, 12, 31),
            PeriodPreset.LAST_YEAR.resolveDateRange(leapYearDay),
        )
        assertEquals(
            LocalDate(2023, 1, 1)..LocalDate(2024, 12, 31),
            PeriodPreset.THIS_AND_LAST_YEAR.resolveDateRange(leapYearDay),
        )
    }

    @Test
    fun `this week handles Sunday as end of ISO week`() {
        val sunday = LocalDate(2026, 3, 8)
        assertEquals(
            LocalDate(2026, 3, 2)..LocalDate(2026, 3, 8),
            PeriodPreset.THIS_WEEK.resolveDateRange(sunday, firstDayOfWeek = DayOfWeek.MONDAY),
        )
    }

    @Test
    fun `week presets respect Sunday first day of week`() {
        // Wednesday 2026-03-04: Sun-Sat week is Mar 1 .. Mar 7
        assertEquals(
            LocalDate(2026, 3, 1)..LocalDate(2026, 3, 7),
            PeriodPreset.THIS_WEEK.resolveDateRange(refWednesday, firstDayOfWeek = DayOfWeek.SUNDAY),
        )
        assertEquals(
            LocalDate(2026, 2, 22)..LocalDate(2026, 2, 28),
            PeriodPreset.LAST_WEEK.resolveDateRange(refWednesday, firstDayOfWeek = DayOfWeek.SUNDAY),
        )
        assertEquals(
            LocalDate(2026, 2, 22)..LocalDate(2026, 3, 7),
            PeriodPreset.THIS_AND_LAST_WEEK.resolveDateRange(refWednesday, firstDayOfWeek = DayOfWeek.SUNDAY),
        )

        // Boundary day: Sunday 2026-03-08 starts a new week when Sunday is first day of week
        val sunday = LocalDate(2026, 3, 8)
        assertEquals(
            LocalDate(2026, 3, 8)..LocalDate(2026, 3, 14),
            PeriodPreset.THIS_WEEK.resolveDateRange(sunday, firstDayOfWeek = DayOfWeek.SUNDAY),
        )
        // Boundary day: Saturday 2026-03-07 ends the week
        val saturday = LocalDate(2026, 3, 7)
        assertEquals(
            LocalDate(2026, 3, 1)..LocalDate(2026, 3, 7),
            PeriodPreset.THIS_WEEK.resolveDateRange(saturday, firstDayOfWeek = DayOfWeek.SUNDAY),
        )
    }

    @Test
    fun `startOfWeek supports non-Monday non-Sunday locale start days`() {
        // Wednesday 2026-03-04 with Saturday start -> Saturday 2026-02-28
        assertEquals(
            LocalDate(2026, 2, 28),
            refWednesday.startOfWeek(DayOfWeek.SATURDAY),
        )
        // Saturday 2026-03-07 with Saturday start -> Saturday 2026-03-07
        assertEquals(
            LocalDate(2026, 3, 7),
            LocalDate(2026, 3, 7).startOfWeek(DayOfWeek.SATURDAY),
        )
    }

    @Test
    fun `fiscal year presets resolve correctly before, on, and after start date`() {
        val aprilFirst = FiscalYearStart(month = 4, day = 1)

        // Day before April 1 -> still in FY 2025-2026
        val march31 = LocalDate(2026, 3, 31)
        assertEquals(
            LocalDate(2025, 4, 1)..LocalDate(2026, 3, 31),
            PeriodPreset.THIS_FISCAL_YEAR.resolveDateRange(march31, fiscalYearStart = aprilFirst),
        )
        assertEquals(
            LocalDate(2024, 4, 1)..LocalDate(2025, 3, 31),
            PeriodPreset.LAST_FISCAL_YEAR.resolveDateRange(march31, fiscalYearStart = aprilFirst),
        )
        assertEquals(
            LocalDate(2024, 4, 1)..LocalDate(2026, 3, 31),
            PeriodPreset.THIS_AND_LAST_FISCAL_YEAR.resolveDateRange(march31, fiscalYearStart = aprilFirst),
        )

        // Exact start day April 1 -> enters FY 2026-2027
        val april1 = LocalDate(2026, 4, 1)
        assertEquals(
            LocalDate(2026, 4, 1)..LocalDate(2027, 3, 31),
            PeriodPreset.THIS_FISCAL_YEAR.resolveDateRange(april1, fiscalYearStart = aprilFirst),
        )
        assertEquals(
            LocalDate(2025, 4, 1)..LocalDate(2026, 3, 31),
            PeriodPreset.LAST_FISCAL_YEAR.resolveDateRange(april1, fiscalYearStart = aprilFirst),
        )
        assertEquals(
            LocalDate(2025, 4, 1)..LocalDate(2027, 3, 31),
            PeriodPreset.THIS_AND_LAST_FISCAL_YEAR.resolveDateRange(april1, fiscalYearStart = aprilFirst),
        )

        // January 1 fiscal year matches calendar year
        val janFirst = FiscalYearStart(month = 1, day = 1)
        assertEquals(
            LocalDate(2026, 1, 1)..LocalDate(2026, 12, 31),
            PeriodPreset.THIS_FISCAL_YEAR.resolveDateRange(april1, fiscalYearStart = janFirst),
        )
        assertEquals(
            LocalDate(2025, 1, 1)..LocalDate(2025, 12, 31),
            PeriodPreset.LAST_FISCAL_YEAR.resolveDateRange(april1, fiscalYearStart = janFirst),
        )
    }

    @Test
    fun `custom period normalizes reversed start and end dates`() {
        val reversed = BlotterPeriod.Custom(
            startDate = LocalDate(2026, 5, 20),
            endDate = LocalDate(2026, 5, 10),
        )
        assertEquals(
            LocalDate(2026, 5, 10)..LocalDate(2026, 5, 20),
            reversed.toDateRange(refWednesday),
        )
    }

    @Test
    fun `buildNoteLikePattern escapes wildcards and joins tokens with percent`() {
        assertNull(BlotterFilterUtils.buildNoteLikePattern(null))
        assertNull(BlotterFilterUtils.buildNoteLikePattern("   "))
        assertEquals("%coffee%", BlotterFilterUtils.buildNoteLikePattern("Coffee"))
        assertEquals("%morning%espresso%", BlotterFilterUtils.buildNoteLikePattern("  Morning   Espresso "))
        assertEquals(
            "%50\\%\\_off\\\\deal%",
            BlotterFilterUtils.buildNoteLikePattern("50%_off\\deal"),
        )
    }

    @Test
    fun `buildSearchLikePattern normalizes whitespace case and like wildcards`() {
        assertNull(BlotterFilterUtils.buildSearchLikePattern(null))
        assertNull(BlotterFilterUtils.buildSearchLikePattern("  \t "))
        assertEquals("%groceries%fresh%", BlotterFilterUtils.buildSearchLikePattern("  Groceries   Fresh "))
        assertEquals("%100\\%\\_cash%", BlotterFilterUtils.buildSearchLikePattern("100%_cash"))
    }

    @Test
    fun `parseSearchAmountRange parses exact, comparison, and range expressions at 3-decimal scale`() {
        // Exact values (dot and comma decimal separators, trailing zeros, zero)
        assertEquals(AmountSearchRange(123_450L, 123_450L), BlotterFilterUtils.parseSearchAmountRange("123.45"))
        assertEquals(AmountSearchRange(123_450L, 123_450L), BlotterFilterUtils.parseSearchAmountRange("  123,45 "))
        assertEquals(AmountSearchRange(100_000L, 100_000L), BlotterFilterUtils.parseSearchAmountRange("100"))
        assertEquals(AmountSearchRange(12_500L, 12_500L), BlotterFilterUtils.parseSearchAmountRange("12.5000"))
        assertEquals(AmountSearchRange(1_235L, 1_235L), BlotterFilterUtils.parseSearchAmountRange("1.235"))
        assertEquals(AmountSearchRange(0L, 0L), BlotterFilterUtils.parseSearchAmountRange("0"))

        // Greater-than / greater-or-equal
        assertEquals(AmountSearchRange(100_001L, null), BlotterFilterUtils.parseSearchAmountRange(">100"))
        assertEquals(AmountSearchRange(100_001L, null), BlotterFilterUtils.parseSearchAmountRange("> 100.00"))
        assertEquals(AmountSearchRange(100_000L, null), BlotterFilterUtils.parseSearchAmountRange(">=100"))
        assertEquals(AmountSearchRange(12_346L, null), BlotterFilterUtils.parseSearchAmountRange(">12.3456"))

        // Less-than / less-or-equal (excludes 0 unless <=0)
        assertEquals(AmountSearchRange(1L, 99_999L), BlotterFilterUtils.parseSearchAmountRange("<100"))
        assertEquals(AmountSearchRange(1L, 100_000L), BlotterFilterUtils.parseSearchAmountRange("<= 100"))
        assertEquals(AmountSearchRange(1L, 12_345L), BlotterFilterUtils.parseSearchAmountRange("<12.3456"))
        assertEquals(AmountSearchRange(0L, 0L), BlotterFilterUtils.parseSearchAmountRange("<=0"))
        assertNull(BlotterFilterUtils.parseSearchAmountRange("<0"))

        // Inclusive range (including reversed bounds and whitespace)
        assertEquals(AmountSearchRange(100_000L, 900_000L), BlotterFilterUtils.parseSearchAmountRange("100~900"))
        assertEquals(AmountSearchRange(100_000L, 900_000L), BlotterFilterUtils.parseSearchAmountRange("900 ~ 100"))
        assertEquals(AmountSearchRange(12_500L, 25_750L), BlotterFilterUtils.parseSearchAmountRange("12,5~25.75"))
        assertEquals(AmountSearchRange(0L, 10_000L), BlotterFilterUtils.parseSearchAmountRange("0~10"))

        // Non-amount or invalid inputs fall back to text search only
        assertNull(BlotterFilterUtils.parseSearchAmountRange(null))
        assertNull(BlotterFilterUtils.parseSearchAmountRange("   "))
        assertNull(BlotterFilterUtils.parseSearchAmountRange("groceries"))
        assertNull(BlotterFilterUtils.parseSearchAmountRange("50%"))
        assertNull(BlotterFilterUtils.parseSearchAmountRange("100 groceries"))
        assertNull(BlotterFilterUtils.parseSearchAmountRange("<100~900"))
        assertNull(BlotterFilterUtils.parseSearchAmountRange("12.3456"))
        assertNull(BlotterFilterUtils.parseSearchAmountRange("999999999999999999999"))
    }

    @Test
    fun `expandCategoryIds includes all nested descendants and handles cycles`() {
        val categories = listOf(
            Category(id = CategoryId(1), title = "Food", parentId = null),
            Category(id = CategoryId(2), title = "Groceries", parentId = CategoryId(1)),
            Category(id = CategoryId(3), title = "Organic", parentId = CategoryId(2)),
            Category(id = CategoryId(4), title = "Transport", parentId = null),
            Category(id = CategoryId(5), title = "CycleA", parentId = CategoryId(6)),
            Category(id = CategoryId(6), title = "CycleB", parentId = CategoryId(5)),
        )

        assertEquals(
            setOf(CategoryId(1), CategoryId(2), CategoryId(3)),
            BlotterFilterUtils.expandCategoryIds(setOf(CategoryId(1)), categories),
        )
        assertEquals(
            setOf(CategoryId(1)),
            BlotterFilterUtils.expandCategoryIds(
                selectedIds = setOf(CategoryId(1)),
                allCategories = categories,
                includeSubCategories = false,
            ),
        )
        assertEquals(
            setOf(CategoryId(2), CategoryId(3), CategoryId(4)),
            BlotterFilterUtils.expandCategoryIds(setOf(CategoryId(2), CategoryId(4)), categories),
        )
        assertEquals(
            setOf(CategoryId(5), CategoryId(6)),
            BlotterFilterUtils.expandCategoryIds(setOf(CategoryId(5)), categories),
        )
    }

    @Test
    fun `flattenCategoryTree orders parents before indented children`() {
        val categories = listOf(
            Category(id = CategoryId(3), title = "Supermarket", parentId = CategoryId(1), type = CategoryType.EXPENSE),
            Category(id = CategoryId(2), title = "Salary", parentId = null, type = CategoryType.INCOME),
            Category(id = CategoryId(1), title = "Food", parentId = null, type = CategoryType.EXPENSE),
            Category(id = CategoryId(4), title = "Bakery", parentId = CategoryId(1), type = CategoryType.EXPENSE),
        )

        val flattened = BlotterFilterUtils.flattenCategoryTree(categories)
        assertEquals(
            listOf(
                "Food" to 0,
                "Bakery" to 1,
                "Supermarket" to 1,
                "Salary" to 0,
            ),
            flattened.map { it.category.title to it.depth },
        )
        assertEquals(
            listOf("Food", "Bakery", "Supermarket", "Salary"),
            flattened.map { it.displayTitle },
        )
    }

    @Test
    fun `flattenCategoryTree populates disambiguated displayTitle for duplicate subcategories`() {
        val categories = listOf(
            Category(id = CategoryId(1), title = "Living", parentId = null, type = CategoryType.EXPENSE),
            Category(id = CategoryId(2), title = "Travel", parentId = CategoryId(1), type = CategoryType.EXPENSE),
            Category(id = CategoryId(3), title = "Fun", parentId = null, type = CategoryType.EXPENSE),
            Category(id = CategoryId(4), title = "Travel", parentId = CategoryId(3), type = CategoryType.EXPENSE),
        )

        val flattened = BlotterFilterUtils.flattenCategoryTree(categories)
        assertEquals(
            mapOf(
                CategoryId(1) to "Living",
                CategoryId(2) to "Living › Travel",
                CategoryId(3) to "Fun",
                CategoryId(4) to "Fun › Travel",
            ),
            flattened.associate { it.category.id to it.displayTitle },
        )
    }

    @Test
    fun `filter criteria tracks active count and split expansion`() {
        assertFalse(BlotterFilterCriteria.EMPTY.isActive)
        assertEquals(0, BlotterFilterCriteria.EMPTY.activeCount)
        assertFalse(BlotterFilterCriteria.EMPTY.shouldExpandSplits)

        val accountAndStatus = BlotterFilterCriteria(
            accountId = AccountId(1),
            statuses = setOf(TransactionStatus.CLEARED, TransactionStatus.PENDING),
            noteQuery = "   ",
        )
        assertTrue(accountAndStatus.isActive)
        assertEquals(2, accountAndStatus.activeCount)
        assertFalse(accountAndStatus.shouldExpandSplits)

        val full = BlotterFilterCriteria(
            period = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
            accountId = AccountId(1),
            currencyId = CurrencyId(1),
            categoryIds = setOf(CategoryId(2)),
            includeSubCategories = false,
            includeNoCategory = true,
            payeeIds = setOf(PayeeId(3)),
            includeNoPayee = true,
            tagIds = setOf(TagId(4)),
            noteQuery = "trip",
            statuses = setOf(TransactionStatus.RECONCILED, TransactionStatus.CLEARED),
        )
        assertEquals(8, full.activeCount)
        assertTrue(full.hasCategoryFilter)
        assertTrue(full.hasPayeeFilter)
        assertTrue(full.shouldExpandSplits)
        assertEquals(full, SerializedBlotterFilter.from(full).toFilterCriteria())

        val noCategoryOnly = BlotterFilterCriteria(includeNoCategory = true)
        assertTrue(noCategoryOnly.isActive)
        assertTrue(noCategoryOnly.hasCategoryFilter)
        assertEquals(1, noCategoryOnly.activeCount)
        assertTrue(noCategoryOnly.shouldExpandSplits)
        assertEquals(noCategoryOnly, SerializedBlotterFilter.from(noCategoryOnly).toFilterCriteria())

        val noPayeeOnly = BlotterFilterCriteria(includeNoPayee = true)
        assertTrue(noPayeeOnly.isActive)
        assertTrue(noPayeeOnly.hasPayeeFilter)
        assertEquals(1, noPayeeOnly.activeCount)
        assertFalse(noPayeeOnly.shouldExpandSplits)
        assertEquals(noPayeeOnly, SerializedBlotterFilter.from(noPayeeOnly).toFilterCriteria())

        val reportDrillDown = BlotterFilterCriteria(
            categoryIds = setOf(CategoryId(2)),
            reportsOnly = true,
        )
        assertEquals(1, reportDrillDown.activeCount)
        assertEquals(reportDrillDown, SerializedBlotterFilter.from(reportDrillDown).toFilterCriteria())

        val olderFirstOnly = BlotterFilterCriteria(
            sortOrder = BlotterSortOrder.OLDER_TO_NEWER,
        )
        assertFalse(olderFirstOnly.isActive)
        assertEquals(0, olderFirstOnly.activeCount)
        assertTrue(olderFirstOnly.isSortAscending)
        assertEquals(olderFirstOnly, SerializedBlotterFilter.from(olderFirstOnly).toFilterCriteria())

        val filteredAndSorted = full.copy(sortOrder = BlotterSortOrder.OLDER_TO_NEWER)
        assertEquals(8, filteredAndSorted.activeCount)
        assertTrue(filteredAndSorted.isSortAscending)
        assertEquals(filteredAndSorted, SerializedBlotterFilter.from(filteredAndSorted).toFilterCriteria())
    }
}
