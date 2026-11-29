package dev.jmakovicka.fintozzi.data.budget

import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalsBreakdown
import dev.jmakovicka.fintozzi.data.totals.HomeTotalSummary
import dev.jmakovicka.fintozzi.db.dao.BudgetTransactionSlice
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.BudgetId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class BudgetCalculatorTest {

    private val utc = TimeZone.UTC
    private val usd = Currency(id = CurrencyId(1), name = "USD", title = "US Dollar", symbol = "$", isDefault = true)
    private val eur = Currency(id = CurrencyId(2), name = "EUR", title = "Euro", symbol = "€")
    private val created = Instant.parse("2026-01-01T00:00:00Z")

    private val checkingUsd = Account(id = AccountId(1), title = "Checking", creationDatetime = created, currencyId = usd.id)
    private val savingsUsd = Account(id = AccountId(2), title = "Savings", creationDatetime = created, currencyId = usd.id)
    private val euroCard = Account(id = AccountId(3), title = "Euro Card", creationDatetime = created, currencyId = eur.id)

    private val food = Category(id = CategoryId(10), title = "Food", type = CategoryType.EXPENSE)
    private val groceries = Category(id = CategoryId(11), title = "Groceries", parentId = food.id, type = CategoryType.EXPENSE)
    private val transport = Category(id = CategoryId(12), title = "Transport", type = CategoryType.EXPENSE)

    private val projTrip = Project(id = ProjectId(20), title = "Trip")
    private val projHome = Project(id = ProjectId(21), title = "Home")

    private val accounts = listOf(checkingUsd, savingsUsd, euroCard)
    private val currencies = listOf(usd, eur)
    private val categories = listOf(food, groceries, transport)
    private val projects = listOf(projTrip, projHome)

    private val novStart = Instant.parse("2026-11-01T00:00:00Z")
    private val novEnd = Instant.parse("2026-11-30T23:59:59.999Z")

    @Test
    fun `spending budget respects includeSubcategories and includeCredit`() {
        val transactions = listOf(
            // Subcategory expense
            BudgetTransactionSlice(
                id = TransactionId(1),
                fromAccountId = checkingUsd.id,
                toAccountId = null,
                categoryId = groceries.id,
                projectId = null,
                fromAmount = Amount(-120_00L),
                toAmount = Amount.ZERO,
                datetime = Instant.parse("2026-11-05T12:00:00Z"),
            ),
            // Refund in Food parent category
            BudgetTransactionSlice(
                id = TransactionId(2),
                fromAccountId = checkingUsd.id,
                toAccountId = null,
                categoryId = food.id,
                projectId = null,
                fromAmount = Amount(20_00L),
                toAmount = Amount.ZERO,
                datetime = Instant.parse("2026-11-06T12:00:00Z"),
            ),
            // Different currency (ignored)
            BudgetTransactionSlice(
                id = TransactionId(3),
                fromAccountId = euroCard.id,
                toAccountId = null,
                categoryId = groceries.id,
                projectId = null,
                fromAmount = Amount(-50_00L),
                toAmount = Amount.ZERO,
                datetime = Instant.parse("2026-11-07T12:00:00Z"),
            ),
            // Outside period (ignored)
            BudgetTransactionSlice(
                id = TransactionId(4),
                fromAccountId = checkingUsd.id,
                toAccountId = null,
                categoryId = groceries.id,
                projectId = null,
                fromAmount = Amount(-90_00L),
                toAmount = Amount.ZERO,
                datetime = Instant.parse("2026-10-31T23:59:59Z"),
            ),
        )

        val withSubAndCredit = BudgetWithRelations(
            budget = Budget(
                id = BudgetId(1),
                title = "Food",
                amount = Amount(300_00L),
                includeSubcategories = true,
                includeCredit = true,
                startDate = novStart,
                endDate = novEnd,
                budgetCurrencyId = usd.id,
            ),
            categoryIds = setOf(food.id),
            projectIds = emptySet(),
        )

        val computed = BudgetCalculator.computeBudgets(
            budgets = listOf(withSubAndCredit),
            transactions = transactions,
            accounts = accounts,
            currencies = currencies,
            categories = categories,
            projects = projects,
            period = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
            sortOrder = BudgetSortOrder.DATE,
            today = LocalDate(2026, 11, 15),
            timeZone = utc,
        ).single()

        // -120 + 20 = -100 spent, 300 + (-100) = +200 remaining
        assertEquals(Amount(-100_00L), computed.spent)
        assertEquals(Amount(200_00L), computed.balance)
        assertFalse(computed.isOverBudget)
        assertEquals(200f / 300f, computed.progress, 0.001f)

        // Disable includeCredit: ignores +20 refund -> -120 spent, +180 remaining
        val noCredit = withSubAndCredit.copy(
            budget = withSubAndCredit.budget.copy(includeCredit = false),
        )
        val computedNoCredit = BudgetCalculator.computeBudgets(
            budgets = listOf(noCredit),
            transactions = transactions,
            accounts = accounts,
            currencies = currencies,
            categories = categories,
            projects = projects,
            period = null,
            sortOrder = BudgetSortOrder.DATE,
            today = LocalDate(2026, 11, 15),
            timeZone = utc,
        ).single()
        assertEquals(Amount(-120_00L), computedNoCredit.spent)
        assertEquals(Amount(180_00L), computedNoCredit.balance)

        // Disable includeSubcategories: ignores groceries (-120), keeps Food (+20)
        val noSub = withSubAndCredit.copy(
            budget = withSubAndCredit.budget.copy(includeSubcategories = false),
        )
        val computedNoSub = BudgetCalculator.computeBudgets(
            budgets = listOf(noSub),
            transactions = transactions,
            accounts = accounts,
            currencies = currencies,
            categories = categories,
            projects = projects,
            period = null,
            sortOrder = BudgetSortOrder.DATE,
            today = LocalDate(2026, 11, 15),
            timeZone = utc,
        ).single()
        assertEquals(Amount(20_00L), computedNoSub.spent)
        assertEquals(Amount(320_00L), computedNoSub.balance)
    }

    @Test
    fun `expanded flag switches category and project combination from AND to OR`() {
        val transactions = listOf(
            // Matches category only
            BudgetTransactionSlice(
                id = TransactionId(1),
                fromAccountId = checkingUsd.id,
                toAccountId = null,
                categoryId = groceries.id,
                projectId = projHome.id,
                fromAmount = Amount(-30_00L),
                toAmount = Amount.ZERO,
                datetime = Instant.parse("2026-11-10T10:00:00Z"),
            ),
            // Matches project only
            BudgetTransactionSlice(
                id = TransactionId(2),
                fromAccountId = checkingUsd.id,
                toAccountId = null,
                categoryId = transport.id,
                projectId = projTrip.id,
                fromAmount = Amount(-40_00L),
                toAmount = Amount.ZERO,
                datetime = Instant.parse("2026-11-11T10:00:00Z"),
            ),
            // Matches both
            BudgetTransactionSlice(
                id = TransactionId(3),
                fromAccountId = checkingUsd.id,
                toAccountId = null,
                categoryId = groceries.id,
                projectId = projTrip.id,
                fromAmount = Amount(-50_00L),
                toAmount = Amount.ZERO,
                datetime = Instant.parse("2026-11-12T10:00:00Z"),
            ),
        )

        val strictAnd = BudgetWithRelations(
            budget = Budget(
                id = BudgetId(1),
                title = "Trip Food",
                amount = Amount(100_00L),
                expanded = false,
                startDate = novStart,
                endDate = novEnd,
                budgetCurrencyId = usd.id,
            ),
            categoryIds = setOf(groceries.id),
            projectIds = setOf(projTrip.id),
        )
        val easedOr = strictAnd.copy(budget = strictAnd.budget.copy(id = BudgetId(2), expanded = true))

        val results = BudgetCalculator.computeBudgets(
            budgets = listOf(strictAnd, easedOr),
            transactions = transactions,
            accounts = accounts,
            currencies = currencies,
            categories = categories,
            projects = projects,
            period = null,
            sortOrder = BudgetSortOrder.DATE,
            today = LocalDate(2026, 11, 15),
            timeZone = utc,
        ).associateBy { it.budget.id }

        assertEquals(Amount(-50_00L), results.getValue(BudgetId(1)).spent)
        assertEquals(Amount(-120_00L), results.getValue(BudgetId(2)).spent)
        assertTrue(results.getValue(BudgetId(2)).isOverBudget)
    }

    @Test
    fun `saving budget targeting account counts incoming transfers toward goal`() {
        val transferToSavings = BudgetTransactionSlice(
            id = TransactionId(1),
            fromAccountId = checkingUsd.id,
            toAccountId = savingsUsd.id,
            categoryId = null,
            projectId = null,
            fromAmount = Amount(-350_00L),
            toAmount = Amount(350_00L),
            datetime = Instant.parse("2026-11-10T10:00:00Z"),
        )
        val savingBudget = BudgetWithRelations(
            budget = Budget(
                id = BudgetId(1),
                title = "Save to Savings",
                amount = Amount(-500_00L),
                includeCredit = true,
                startDate = novStart,
                endDate = novEnd,
                budgetAccountId = savingsUsd.id,
            ),
            categoryIds = emptySet(),
            projectIds = emptySet(),
        )

        val computed = BudgetCalculator.computeBudgets(
            budgets = listOf(savingBudget),
            transactions = listOf(transferToSavings),
            accounts = accounts,
            currencies = currencies,
            categories = categories,
            projects = projects,
            period = null,
            sortOrder = BudgetSortOrder.DATE,
            today = LocalDate(2026, 11, 15),
            timeZone = utc,
        ).single()

        assertTrue(computed.isSaving)
        assertEquals(Amount(350_00L), computed.spent)
        assertEquals(Amount(-150_00L), computed.balance)
        assertEquals(0.7f, computed.progress, 0.001f)
        assertFalse(computed.isGoalReached)
    }

    @Test
    fun `totals breakdown converts multi-currency budget balances and reports missing rates`() {
        val usdBudget = BudgetWithRelations(
            budget = Budget(
                id = BudgetId(1),
                title = "USD Food",
                amount = Amount(200_00L),
                startDate = novStart,
                endDate = novEnd,
                budgetCurrencyId = usd.id,
            ),
            categoryIds = emptySet(),
            projectIds = emptySet(),
        )
        val eurBudget = BudgetWithRelations(
            budget = Budget(
                id = BudgetId(2),
                title = "EUR Trip",
                amount = Amount(100_00L),
                startDate = novStart,
                endDate = novEnd,
                budgetCurrencyId = eur.id,
            ),
            categoryIds = emptySet(),
            projectIds = emptySet(),
        )

        val computed = BudgetCalculator.computeBudgets(
            budgets = listOf(usdBudget, eurBudget),
            transactions = emptyList(),
            accounts = accounts,
            currencies = currencies,
            categories = categories,
            projects = projects,
            period = null,
            sortOrder = BudgetSortOrder.NAME,
            today = LocalDate(2026, 11, 15),
            timeZone = utc,
        )

        val currenciesById = currencies.associateBy { it.id }

        // With exchange rate 1 EUR = 1.10 USD -> 200 + 110 = 310 USD
        val withRate = BudgetCalculator.calculateTotalsBreakdown(
            computedBudgets = computed,
            currencies = currenciesById,
            exchangeRates = listOf(
                CurrencyExchangeRate(
                    fromCurrencyId = eur.id,
                    toCurrencyId = usd.id,
                    rateDate = LocalDate(2026, 11, 1),
                    rate = 1.1,
                ),
            ),
        )
        val homeValue = withRate.homeTotal as HomeTotalSummary.Value
        assertEquals(Amount(310_00L), homeValue.amount)
        assertEquals(usd.id, homeValue.currency.id)
        assertEquals(2, withRate.entries.size)

        // Without exchange rate -> MissingExchangeRates
        val withoutRate = BudgetCalculator.calculateTotalsBreakdown(
            computedBudgets = computed,
            currencies = currenciesById,
            exchangeRates = emptyList(),
        )
        val missing = withoutRate.homeTotal as HomeTotalSummary.MissingExchangeRates
        assertEquals(listOf(eur), missing.missingCurrencies)
    }

    @Test
    fun `blotter totals breakdown aggregates matched transactions by currency and converts to home currency`() {
        val novMid = Instant.parse("2026-11-15T12:00:00Z")
        val unscopedBudget = BudgetWithRelations(
            budget = Budget(
                id = BudgetId(10),
                title = "All Groceries",
                amount = Amount(500_00L),
                startDate = novStart,
                endDate = novEnd,
            ),
            categoryIds = setOf(groceries.id),
            projectIds = emptySet(),
        )
        val txs = listOf(
            BudgetTransactionSlice(
                id = TransactionId(1),
                fromAccountId = checkingUsd.id,
                toAccountId = null,
                categoryId = groceries.id,
                projectId = null,
                fromAmount = Amount(-40_00L),
                toAmount = Amount.ZERO,
                datetime = novMid,
            ),
            BudgetTransactionSlice(
                id = TransactionId(2),
                fromAccountId = euroCard.id,
                toAccountId = null,
                categoryId = groceries.id,
                projectId = null,
                fromAmount = Amount(-30_00L),
                toAmount = Amount.ZERO,
                datetime = novMid,
            ),
            BudgetTransactionSlice(
                id = TransactionId(3),
                fromAccountId = euroCard.id,
                toAccountId = null,
                categoryId = groceries.id,
                projectId = null,
                fromAmount = Amount(-20_00L),
                toAmount = Amount.ZERO,
                datetime = novMid,
            ),
        )
        val accountsById = accounts.associateBy { it.id }
        val currenciesById = currencies.associateBy { it.id }

        val breakdown = BudgetCalculator.calculateBlotterTotalsBreakdown(
            item = unscopedBudget,
            transactions = txs,
            accountsById = accountsById,
            currencies = currenciesById,
            allCategories = categories,
            exchangeRates = listOf(
                CurrencyExchangeRate(
                    fromCurrencyId = eur.id,
                    toCurrencyId = usd.id,
                    rateDate = LocalDate(2026, 11, 1),
                    rate = 1.1,
                ),
            ),
        )

        assertEquals(2, breakdown.entries.size)
        val usdEntry = breakdown.entries.single { it.currency.id == usd.id }
        assertEquals(Amount(-40_00L), usdEntry.amount)
        assertEquals(1, usdEntry.itemCount)
        assertEquals(Amount(-40_00L), usdEntry.convertedAmount)

        val eurEntry = breakdown.entries.single { it.currency.id == eur.id }
        assertEquals(Amount(-50_00L), eurEntry.amount)
        assertEquals(2, eurEntry.itemCount)
        assertEquals(Amount(-55_00L), eurEntry.convertedAmount)

        val homeTotal = breakdown.homeTotal as HomeTotalSummary.Value
        assertEquals(Amount(-95_00L), homeTotal.amount)
        assertEquals(usd.id, homeTotal.currency.id)

        // Without exchange rate -> MissingExchangeRates
        val missingRateBreakdown = BudgetCalculator.calculateBlotterTotalsBreakdown(
            item = unscopedBudget,
            transactions = txs,
            accountsById = accountsById,
            currencies = currenciesById,
            allCategories = categories,
            exchangeRates = emptyList(),
        )
        val missing = missingRateBreakdown.homeTotal as HomeTotalSummary.MissingExchangeRates
        assertEquals(listOf(eur), missing.missingCurrencies)

        // Empty matches -> EMPTY breakdown
        val emptyBreakdown = BudgetCalculator.calculateBlotterTotalsBreakdown(
            item = unscopedBudget,
            transactions = emptyList(),
            accountsById = accountsById,
            currencies = currenciesById,
            allCategories = categories,
            exchangeRates = emptyList(),
        )
        assertEquals(CurrencyTotalsBreakdown.EMPTY, emptyBreakdown)
    }

    @Test
    fun `computeBudgets disambiguates duplicate subcategory titles`() {
        val living = Category(id = CategoryId(100), title = "Living", type = CategoryType.EXPENSE)
        val livingTravel = Category(
            id = CategoryId(101),
            title = "Travel",
            parentId = living.id,
            type = CategoryType.EXPENSE,
        )
        val funRoot = Category(id = CategoryId(102), title = "Fun", type = CategoryType.EXPENSE)
        val funTravel = Category(
            id = CategoryId(103),
            title = "Travel",
            parentId = funRoot.id,
            type = CategoryType.EXPENSE,
        )
        val budget = BudgetWithRelations(
            budget = Budget(
                id = BudgetId(99),
                title = "Commute",
                budgetCurrencyId = usd.id,
                currencyId = usd.id,
                amount = Amount(200_00L),
                startDate = novStart,
                endDate = novEnd,
            ),
            categoryIds = setOf(livingTravel.id, groceries.id),
            projectIds = emptySet(),
        )

        val computed = BudgetCalculator.computeBudgets(
            budgets = listOf(budget),
            transactions = emptyList(),
            accounts = accounts,
            currencies = currencies,
            categories = categories + listOf(living, livingTravel, funRoot, funTravel),
            projects = projects,
            period = null,
            sortOrder = BudgetSortOrder.NAME,
            today = LocalDate(2026, 11, 15),
        )

        assertEquals(listOf("Groceries", "Living › Travel"), computed.single().categoryTitles)
    }
}
