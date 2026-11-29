package dev.jmakovicka.fintozzi.ui.budgets.impl

import dev.jmakovicka.fintozzi.data.budget.BudgetRecurInterval
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurPeriod
import dev.jmakovicka.fintozzi.data.budget.BudgetRecurrence
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class BudgetEditValidationTest {

    private val usd = Currency(
        id = CurrencyId(1),
        name = "USD",
        title = "US Dollar",
        symbol = "$",
        isDefault = true,
    )
    private val eur = Currency(
        id = CurrencyId(2),
        name = "EUR",
        title = "Euro",
        symbol = "€",
        isDefault = false,
    )
    private val checking = Account(
        id = AccountId(10),
        title = "Checking",
        creationDatetime = Instant.fromEpochMilliseconds(0),
        currencyId = eur.id,
        totalAmount = Amount(100_00L),
    )

    private fun baseState(): BudgetEditUiState = BudgetEditUiState(
        isLoading = false,
        title = "Groceries",
        selectedScope = BudgetScope.CurrencyScope(usd.id),
        amountText = "250.50",
        recurrence = BudgetRecurrence(
            interval = BudgetRecurInterval.NO_RECUR,
            startDate = LocalDate(2026, 11, 1),
            period = BudgetRecurPeriod.STOPS_ON_DATE,
            stopsOnDate = LocalDate(2026, 11, 30),
        ),
        currencies = listOf(usd, eur),
        accounts = listOf(checking),
    )

    @Test
    fun validCurrencyScopeSpendingBudget_passesAndProducesPositiveAmount() {
        val result = validateBudgetEditState(baseState())

        assertTrue(result.isValid)
        assertFalse(result.scopeError)
        assertFalse(result.amountError)
        assertFalse(result.recurrenceError)
        assertEquals(Amount(250_50L), result.signedAmount)
        assertEquals(usd.id.value, result.budgetCurrencyId?.value)
        assertNull(result.budgetAccountId)
        assertEquals(usd.id.value, result.effectiveCurrencyId?.value)
    }

    @Test
    fun validAccountScopeSavingBudget_negatesAmountAndResolvesAccountCurrency() {
        val state = baseState().copy(
            selectedScope = BudgetScope.AccountScope(checking.id),
            isSavingBudget = true,
            amountText = "500",
        )
        val result = validateBudgetEditState(state)

        assertTrue(result.isValid)
        assertEquals(Amount(-500_00L), result.signedAmount)
        assertNull(result.budgetCurrencyId)
        assertEquals(checking.id.value, result.budgetAccountId?.value)
        assertEquals(eur.id.value, result.effectiveCurrencyId?.value)
        assertEquals(eur, state.effectiveCurrency)
    }

    @Test
    fun missingScope_setsScopeError() {
        val result = validateBudgetEditState(baseState().copy(selectedScope = null))

        assertFalse(result.isValid)
        assertTrue(result.scopeError)
    }

    @Test
    fun blankAmount_parsesAsZeroAndIsValid() {
        val result = validateBudgetEditState(baseState().copy(amountText = ""))

        assertTrue(result.isValid)
        assertEquals(Amount.ZERO, result.signedAmount)
    }

    @Test
    fun invalidOrNegativeAmount_setsAmountError() {
        val nonNumeric = validateBudgetEditState(baseState().copy(amountText = "abc"))
        assertFalse(nonNumeric.isValid)
        assertTrue(nonNumeric.amountError)

        val negative = validateBudgetEditState(baseState().copy(amountText = "-50"))
        assertFalse(negative.isValid)
        assertTrue(negative.amountError)
    }

    @Test
    fun stopDateBeforeStartDate_setsRecurrenceError() {
        val state = baseState().copy(
            recurrence = BudgetRecurrence(
                interval = BudgetRecurInterval.NO_RECUR,
                startDate = LocalDate(2026, 11, 15),
                period = BudgetRecurPeriod.STOPS_ON_DATE,
                stopsOnDate = LocalDate(2026, 11, 1),
            ),
        )
        val result = validateBudgetEditState(state)

        assertFalse(result.isValid)
        assertTrue(result.recurrenceError)
    }

    @Test
    fun recurringTimesOutOfRange_setsRecurrenceError() {
        val zeroTimes = validateBudgetEditState(
            baseState().copy(
                recurrence = BudgetRecurrence(
                    interval = BudgetRecurInterval.MONTHLY,
                    startDate = LocalDate(2026, 11, 1),
                    period = BudgetRecurPeriod.EXACTLY_TIMES,
                    stopsOnDate = LocalDate(2026, 11, 30),
                    times = 0,
                ),
            ),
        )
        assertFalse(zeroTimes.isValid)
        assertTrue(zeroTimes.recurrenceError)

        val tooManyTimes = validateBudgetEditState(
            baseState().copy(
                recurrence = BudgetRecurrence(
                    interval = BudgetRecurInterval.MONTHLY,
                    startDate = LocalDate(2026, 11, 1),
                    period = BudgetRecurPeriod.EXACTLY_TIMES,
                    stopsOnDate = LocalDate(2026, 11, 30),
                    times = BudgetRecurrence.MAX_GENERATED_PERIODS + 1,
                ),
            ),
        )
        assertFalse(tooManyTimes.isValid)
        assertTrue(tooManyTimes.recurrenceError)
    }

    @Test
    fun showProjectField_hiddenWhenProjectsEmpty_visibleWhenProjectsPresent() {
        assertFalse(baseState().copy(projects = emptyList()).showProjectField)
        assertTrue(
            baseState().copy(
                projects = listOf(Project(id = ProjectId(1), title = "Home")),
            ).showProjectField,
        )
    }
}
