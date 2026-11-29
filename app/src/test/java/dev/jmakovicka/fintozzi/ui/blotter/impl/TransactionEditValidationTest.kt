package dev.jmakovicka.fintozzi.ui.blotter.impl

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Payee
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.db.entities.sumOfAmount
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledFrequency
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledMonthlyPattern
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledRecurrence
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class TransactionEditValidationTest {

    private val now = Instant.fromEpochMilliseconds(1_761_222_600_000L)
    private val usd = Currency(id = CurrencyId(1), name = "USD", title = "US Dollar", symbol = "$", isDefault = true)
    private val eur = Currency(id = CurrencyId(2), name = "EUR", title = "Euro", symbol = "€")
    private val checkingUsd = Account(id = AccountId(1), title = "Checking", creationDatetime = now, currencyId = usd.id)
    private val savingsUsd = Account(id = AccountId(2), title = "Savings", creationDatetime = now, currencyId = usd.id)
    private val cardEur = Account(id = AccountId(3), title = "Euro Card", creationDatetime = now, currencyId = eur.id)
    private val groceries = Category(id = CategoryId(10), title = "Groceries", type = CategoryType.EXPENSE)
    private val salary = Category(id = CategoryId(11), title = "Salary", type = CategoryType.INCOME)
    private val attrTax = Attribute(id = AttributeId(100), type = AttributeType.CHECKBOX, title = "Tax deductible")
    private val attrOther = Attribute(id = AttributeId(101), type = AttributeType.TEXT, title = "Unrelated")

    private fun baseState(): TransactionEditUiState = TransactionEditUiState(
        isLoading = false,
        datetime = now,
        fromAccountId = checkingUsd.id,
        accounts = listOf(checkingUsd, savingsUsd, cardEur),
        currencies = listOf(usd, eur),
        categories = listOf(groceries, salary),
        attributes = listOf(attrTax, attrOther),
        categoryAttributes = listOf(CategoryAttribute(groceries.id, attrTax.id)),
    )

    @Test
    fun `regular multi-currency expense shares sign and filters category attributes`() {
        val state = baseState().copy(
            mode = TransactionEditorMode.TRANSACTION,
            status = TransactionStatus.CLEARED,
            payeeId = PayeeId(5),
            categoryId = groceries.id,
            originalCurrencyId = eur.id,
            primaryAmountText = "50.00",
            isExpense = true,
            secondaryAmountText = "54.25",
            note = "  Dinner in Paris ",
            tagIds = setOf(TagId(3), TagId(4)),
            attributeValues = mapOf(
                attrTax.id to "true",
                attrOther.id to "should be dropped",
            ),
            preservedScheduledFields = PreservedScheduledFields(
                recurrence = "DAILY:interval=1",
                notificationOptions = "DEFAULT",
                lastRecurrence = 1_761_200_000_000L,
            ),
        )

        val result = validateTransactionEditState(state) as TransactionValidationResult.Valid
        assertEquals(checkingUsd.id, result.draft.fromAccountId)
        assertNull(result.draft.toAccountId)
        assertEquals(eur.id.value, result.draft.originalCurrencyId?.value)
        assertEquals(Amount(-50_00L), result.draft.originalFromAmount)
        assertEquals(Amount(-54_25L), result.draft.fromAmount)
        assertEquals(Amount.ZERO, result.draft.toAmount)
        assertEquals(setOf(TagId(3), TagId(4)), result.draft.tagIds)
        assertEquals(mapOf(attrTax.id to "true"), result.draft.attributes)
        assertEquals("DAILY:interval=1", result.draft.preservedRecurrence)
        assertEquals("DEFAULT", result.draft.preservedNotificationOptions)
        assertEquals(1_761_200_000_000L, result.draft.preservedLastRecurrence)
    }

    @Test
    fun `same-currency and cross-currency transfers negate fromAmount and keep toAmount positive`() {
        val sameCurrencyState = baseState().copy(
            mode = TransactionEditorMode.TRANSFER,
            fromAccountId = checkingUsd.id,
            toAccountId = savingsUsd.id,
            primaryAmountText = "250.00",
            payeeId = PayeeId(9),
            showPayeeInTransfer = false,
        )
        val sameResult = validateTransactionEditState(sameCurrencyState) as TransactionValidationResult.Valid
        assertEquals(Amount(-250_00L), sameResult.draft.fromAmount)
        assertEquals(Amount(250_00L), sameResult.draft.toAmount)
        assertNull(sameResult.draft.payeeId)
        assertNull(sameResult.draft.originalCurrencyId)

        val crossCurrencyState = baseState().copy(
            mode = TransactionEditorMode.TRANSFER,
            fromAccountId = checkingUsd.id,
            toAccountId = cardEur.id,
            primaryAmountText = "500.00",
            secondaryAmountText = "462.50",
        )
        val crossResult = validateTransactionEditState(crossCurrencyState) as TransactionValidationResult.Valid
        assertEquals(Amount(-500_00L), crossResult.draft.fromAmount)
        assertEquals(Amount(462_50L), crossResult.draft.toAmount)
        assertEquals(cardEur.id.value, crossResult.draft.toAccountId?.value)
    }

    @Test
    fun `transfer rejects missing destination or same source and destination account`() {
        val missingTo = baseState().copy(
            mode = TransactionEditorMode.TRANSFER,
            fromAccountId = checkingUsd.id,
            toAccountId = null,
            primaryAmountText = "10.00",
        )
        val missingResult = validateTransactionEditState(missingTo) as TransactionValidationResult.Invalid
        assertTrue(missingResult.toAccountError)

        val sameAccount = baseState().copy(
            mode = TransactionEditorMode.TRANSFER,
            fromAccountId = checkingUsd.id,
            toAccountId = checkingUsd.id,
            primaryAmountText = "10.00",
        )
        val sameResult = validateTransactionEditState(sameAccount) as TransactionValidationResult.Invalid
        assertTrue(sameResult.sameAccountError)
    }

    @Test
    fun `split transaction validates non-empty splits, zero unsplit amount, and multi-currency sum`() {
        val emptySplits = baseState().copy(
            isSplitMode = true,
            primaryAmountText = "100.00",
            splits = emptyList(),
        )
        val emptyResult = validateTransactionEditState(emptySplits) as TransactionValidationResult.Invalid
        assertTrue(emptyResult.splitsEmptyError)

        val unbalancedSplits = baseState().copy(
            isSplitMode = true,
            primaryAmountText = "100.00",
            splits = listOf(
                SplitItemDraft(localId = -1L, categoryId = groceries.id, fromAmount = Amount(-60_00L)),
            ),
        )
        val unbalancedResult = validateTransactionEditState(unbalancedSplits) as TransactionValidationResult.Invalid
        assertTrue(unbalancedResult.unsplitAmountError)

        val validMultiCurrencySplit = baseState().copy(
            isSplitMode = true,
            originalCurrencyId = eur.id,
            primaryAmountText = "10.00",
            secondaryAmountText = "11.00",
            isExpense = true,
            splits = listOf(
                SplitItemDraft(localId = -1L, categoryId = groceries.id, fromAmount = Amount(-333L)),
                SplitItemDraft(localId = -2L, categoryId = groceries.id, fromAmount = Amount(-333L)),
                SplitItemDraft(localId = -3L, categoryId = groceries.id, fromAmount = Amount(-334L)),
            ),
        )
        val validResult = validateTransactionEditState(validMultiCurrencySplit) as TransactionValidationResult.Valid
        assertEquals(Amount(-11_00L), validResult.draft.fromAmount)
        assertEquals(Amount(-10_00L), validResult.draft.originalFromAmount)
        assertEquals(eur.id.value, validResult.draft.originalCurrencyId?.value)
        assertNull(validResult.draft.categoryId)
        assertTrue(validResult.draft.tagIds.isEmpty())
        assertEquals(Amount(-11_00L), validResult.draft.splits.sumOfAmount { it.fromAmount })
        assertEquals(Amount(-10_00L), validResult.draft.splits.sumOfAmount { it.originalFromAmount })
    }

    @Test
    fun `template requires non-blank template name and preserves edit transaction id`() {
        val invalidTemplate = baseState().copy(
            transactionType = TransactionType.TEMPLATE,
            templateName = "   ",
            primaryAmountText = "25.00",
        )
        val invalidResult = validateTransactionEditState(invalidTemplate) as TransactionValidationResult.Invalid
        assertTrue(invalidResult.templateNameError)

        val validTemplate = invalidTemplate.copy(
            isEditMode = true,
            editingTransactionId = TransactionId(42),
            templateName = "  Rent  ",
        )
        val validResult = validateTransactionEditState(validTemplate) as TransactionValidationResult.Valid
        assertEquals(TransactionId(42), validResult.draft.existingId)
        assertEquals(TransactionType.TEMPLATE, validResult.draft.type)
        assertEquals("  Rent  ", validResult.draft.templateName)
    }

    @Test
    fun `update balance mode saves difference between new balance and current balance`() {
        // 1. Positive balance increase: +100.00 -> +125.50 => diff = +25.50
        val increaseState = baseState().copy(
            isUpdateBalanceMode = true,
            currentBalance = Amount(100_00L),
            primaryAmountText = "125.50",
            isExpense = false,
            categoryId = salary.id,
            note = "Reconcile cash",
        )
        assertEquals(Amount(25_50L), increaseState.balanceDifference)
        val increaseResult = validateTransactionEditState(increaseState) as TransactionValidationResult.Valid
        assertEquals(Amount(25_50L), increaseResult.draft.fromAmount)
        assertEquals(Amount.ZERO, increaseResult.draft.toAmount)
        assertNull(increaseResult.draft.toAccountId)
        assertNull(increaseResult.draft.originalCurrencyId)
        assertEquals(Amount.ZERO, increaseResult.draft.originalFromAmount)
        assertEquals(salary.id.value, increaseResult.draft.categoryId?.value)

        // 2. Positive balance decrease: +100.00 -> +80.00 => diff = -20.00
        val decreaseState = increaseState.copy(
            primaryAmountText = "80.00",
            isExpense = false,
        )
        assertEquals(Amount(-20_00L), decreaseState.balanceDifference)
        val decreaseResult = validateTransactionEditState(decreaseState) as TransactionValidationResult.Valid
        assertEquals(Amount(-20_00L), decreaseResult.draft.fromAmount)

        // 3. Positive balance dropping into negative overdraft: +50.00 -> -20.00 => diff = -70.00
        val overdraftState = baseState().copy(
            isUpdateBalanceMode = true,
            currentBalance = Amount(50_00L),
            primaryAmountText = "20.00",
            isExpense = true,
        )
        assertEquals(Amount(-70_00L), overdraftState.balanceDifference)
        val overdraftResult = validateTransactionEditState(overdraftState) as TransactionValidationResult.Valid
        assertEquals(Amount(-70_00L), overdraftResult.draft.fromAmount)

        // 4. Negative credit card debt paid off to zero (empty input): -150.00 -> 0.00 => diff = +150.00
        val payoffState = baseState().copy(
            isUpdateBalanceMode = true,
            currentBalance = Amount(-150_00L),
            primaryAmountText = "",
            isExpense = true,
        )
        assertEquals(Amount(150_00L), payoffState.balanceDifference)
        val payoffResult = validateTransactionEditState(payoffState) as TransactionValidationResult.Valid
        assertEquals(Amount(150_00L), payoffResult.draft.fromAmount)

        // 5. Invalid amount text reports null difference and primaryAmountError
        val invalidState = baseState().copy(
            isUpdateBalanceMode = true,
            currentBalance = Amount(100_00L),
            primaryAmountText = "12..34",
            isExpense = false,
        )
        assertNull(invalidState.balanceDifference)
        val invalidResult = validateTransactionEditState(invalidState) as TransactionValidationResult.Invalid
        assertTrue(invalidResult.primaryAmountError)
    }

    @Test
    fun `payee and tag fields are hidden when no entities are defined`() {
        val emptyState = baseState()
        assertFalse(emptyState.showPayeeField)
        assertFalse(emptyState.showTagField)
        assertFalse(emptyState.showSplitTagField)

        val payee = Payee(id = PayeeId(1), title = "Market")
        val tag = Tag(id = TagId(1), title = "Home")

        val populatedState = emptyState.copy(
            payees = listOf(payee),
            tags = listOf(tag),
        )
        assertTrue(populatedState.showPayeeField)
        assertTrue(populatedState.showTagField)
        assertTrue(populatedState.showSplitTagField)

        // Split mode hides top-level tags while keeping split-level tags visible
        val splitState = populatedState.copy(isSplitMode = true)
        assertFalse(splitState.showTagField)
        assertTrue(splitState.showSplitTagField)

        // Transfer mode only shows payee when showPayeeInTransfer is enabled and payees exist
        val transferDefault = populatedState.copy(mode = TransactionEditorMode.TRANSFER)
        assertFalse(transferDefault.showPayeeField)
        assertTrue(transferDefault.copy(showPayeeInTransfer = true).showPayeeField)
        assertFalse(emptyState.copy(mode = TransactionEditorMode.TRANSFER, showPayeeInTransfer = true).showPayeeField)
    }

    @Test
    fun `canDeleteTemplate is true only when editing an existing template`() {
        val editingTemplate = baseState().copy(
            isEditMode = true,
            transactionType = TransactionType.TEMPLATE,
            editingTransactionId = TransactionId(42),
        )
        assertTrue(editingTemplate.canDeleteTemplate)

        // New template cannot be deleted yet
        assertFalse(editingTemplate.copy(isEditMode = false).canDeleteTemplate)
        assertFalse(editingTemplate.copy(editingTransactionId = TransactionId(0)).canDeleteTemplate)

        // Regular transactions and transfers do not show the template delete button
        assertFalse(editingTemplate.copy(transactionType = TransactionType.REGULAR).canDeleteTemplate)
        assertFalse(
            editingTemplate.copy(
                transactionType = TransactionType.REGULAR,
                mode = TransactionEditorMode.TRANSFER,
            ).canDeleteTemplate,
        )
    }

    @Test
    fun `scheduled transaction serializes recurrence, resolves notification options, and manages editor flags`() {
        val recurrence = ScheduledRecurrence(
            frequency = ScheduledFrequency.MONTHLY,
            startDate = LocalDate(2026, 5, 1),
            startTime = LocalTime(9, 0),
            interval = 1,
            monthlyPattern = ScheduledMonthlyPattern.EVERY_NTH_DAY,
            monthlyDayOfMonth = 1,
        )

        // One-time scheduled transaction keeps header date/time enabled and clears recurrence on save
        val oneTimeState = baseState().copy(
            transactionType = TransactionType.SCHEDULED,
            primaryAmountText = "120.00",
            scheduledRecurrence = null,
            hasEditedRecurrence = true,
            notifyOnExecution = false,
            preservedScheduledFields = PreservedScheduledFields(
                recurrence = "2026-01-01T09:00:00~DAILY:interval@1#~INDEFINETELY:null",
                notificationOptions = "content://sound;SHORT;BLUE;",
                lastRecurrence = 1_761_200_000_000L,
            ),
        )
        assertTrue(oneTimeState.isScheduled)
        assertTrue(oneTimeState.isDateTimeEnabled)
        val oneTimeResult = validateTransactionEditState(oneTimeState) as TransactionValidationResult.Valid
        assertEquals(TransactionType.SCHEDULED, oneTimeResult.draft.type)
        assertNull(oneTimeResult.draft.preservedRecurrence)
        assertEquals(";OFF;OFF;", oneTimeResult.draft.preservedNotificationOptions)
        assertEquals(1_761_200_000_000L, oneTimeResult.draft.preservedLastRecurrence)

        // Unedited legacy recurrence string is preserved verbatim when scheduledRecurrence is null
        val uneditedLegacyState = oneTimeState.copy(
            hasEditedRecurrence = false,
            notifyOnExecution = true,
        )
        val uneditedResult = validateTransactionEditState(uneditedLegacyState) as TransactionValidationResult.Valid
        assertEquals(
            "2026-01-01T09:00:00~DAILY:interval@1#~INDEFINETELY:null",
            uneditedResult.draft.preservedRecurrence,
        )
        assertEquals("content://sound;SHORT;BLUE;", uneditedResult.draft.preservedNotificationOptions)

        // Recurring scheduled transaction disables header date/time and serializes Financisto wire string
        val recurringState = baseState().copy(
            isEditMode = true,
            editingTransactionId = TransactionId(99),
            transactionType = TransactionType.SCHEDULED,
            primaryAmountText = "850.00",
            scheduledRecurrence = recurrence,
            hasEditedRecurrence = true,
            notifyOnExecution = true,
        )
        assertFalse(recurringState.isDateTimeEnabled)
        assertTrue(recurringState.canDeleteScheduled)
        assertTrue(recurringState.canDeleteInEditor)
        assertFalse(recurringState.canDeleteTemplate)
        val recurringResult = validateTransactionEditState(recurringState) as TransactionValidationResult.Valid
        assertEquals(recurrence.toWireStringOrNull(), recurringResult.draft.preservedRecurrence)
        assertNull(recurringResult.draft.preservedNotificationOptions)
    }

    @Test
    fun `switching from-account to match original currency preserves original currency amount`() {
        val gbp = Currency(id = CurrencyId(3), name = "GBP", title = "British Pound", symbol = "£")
        val cardGbp = Account(id = AccountId(4), title = "GBP Card", creationDatetime = now, currencyId = gbp.id)
        val multiCurrencyState = baseState().copy(
            mode = TransactionEditorMode.TRANSACTION,
            fromAccountId = checkingUsd.id,
            originalCurrencyId = eur.id,
            primaryAmountText = "50.00",
            secondaryAmountText = "54.25",
            rateText = "1.085",
            accounts = listOf(checkingUsd, savingsUsd, cardEur, cardGbp),
            currencies = listOf(usd, eur, gbp),
        )

        // Switching to EUR account collapses to single currency and keeps the EUR amount (50.00), not USD (54.25)
        val collapsed = applyFromAccountSelection(multiCurrencyState, cardEur.id)
        assertEquals(cardEur.id.value, collapsed.fromAccountId?.value)
        assertNull(collapsed.originalCurrencyId)
        assertEquals("50.00", collapsed.primaryAmountText)
        assertEquals("", collapsed.secondaryAmountText)
        assertEquals("", collapsed.rateText)

        // Switching to another foreign currency (GBP) keeps original EUR amount and clears stale USD secondary/rate
        val switchedForeign = applyFromAccountSelection(multiCurrencyState, cardGbp.id)
        assertEquals(cardGbp.id.value, switchedForeign.fromAccountId?.value)
        assertEquals(eur.id.value, switchedForeign.originalCurrencyId?.value)
        assertEquals("50.00", switchedForeign.primaryAmountText)
        assertEquals("", switchedForeign.secondaryAmountText)
        assertEquals("", switchedForeign.rateText)

        // Switching to another account in the same currency (USD) preserves both amounts and rate
        val sameCurrencyAccount = applyFromAccountSelection(multiCurrencyState, savingsUsd.id)
        assertEquals(savingsUsd.id.value, sameCurrencyAccount.fromAccountId?.value)
        assertEquals(eur.id.value, sameCurrencyAccount.originalCurrencyId?.value)
        assertEquals("50.00", sameCurrencyAccount.primaryAmountText)
        assertEquals("54.25", sameCurrencyAccount.secondaryAmountText)
        assertEquals("1.085", sameCurrencyAccount.rateText)
    }

    @Test
    fun `selecting category only changes expense sign when no non-zero amount is entered`() {
        // Blank or zero amount -> category type controls sign
        val emptyIncome = applyCategorySelection(
            baseState().copy(primaryAmountText = "", isExpense = true),
            salary.id,
        )
        assertFalse(emptyIncome.isExpense)

        val zeroExpense = applyCategorySelection(
            baseState().copy(primaryAmountText = "0.00", isExpense = false),
            groceries.id,
        )
        assertTrue(zeroExpense.isExpense)

        // Non-zero refund entered as income -> picking an expense category preserves positive sign
        val refundWithExpenseCategory = applyCategorySelection(
            baseState().copy(primaryAmountText = "25.00", isExpense = false),
            groceries.id,
        )
        assertFalse(refundWithExpenseCategory.isExpense)
        assertEquals(groceries.id.value, refundWithExpenseCategory.categoryId?.value)

        // Non-zero expense -> picking an income category preserves negative sign
        val expenseWithIncomeCategory = applyCategorySelection(
            baseState().copy(primaryAmountText = "25.00", isExpense = true),
            salary.id,
        )
        assertTrue(expenseWithIncomeCategory.isExpense)
        assertEquals(salary.id.value, expenseWithIncomeCategory.categoryId?.value)

        // Multi-currency with only secondary amount entered still preserves sign
        val secondaryOnly = applyCategorySelection(
            baseState().copy(
                originalCurrencyId = eur.id,
                primaryAmountText = "",
                secondaryAmountText = "10.00",
                isExpense = false,
            ),
            groceries.id,
        )
        assertFalse(secondaryOnly.isExpense)
    }

    @Test
    fun `selecting split category only changes expense sign when split amount is empty or zero`() {
        val emptySplitState = baseState().copy(
            splitEditor = SplitEditorDialogState(
                localId = 1L,
                fromAmountText = "",
                isExpense = true,
            ),
        )
        val switchedToIncome = applySplitCategorySelection(emptySplitState, salary.id)
        assertFalse(switchedToIncome.splitEditor!!.isExpense)

        val zeroSplitState = baseState().copy(
            splitEditor = SplitEditorDialogState(
                localId = 1L,
                fromAmountText = "0",
                isExpense = false,
            ),
        )
        val switchedToExpense = applySplitCategorySelection(zeroSplitState, groceries.id)
        assertTrue(switchedToExpense.splitEditor!!.isExpense)

        // Split refund with amount already entered keeps positive sign when choosing an expense category
        val enteredSplitRefund = baseState().copy(
            splitEditor = SplitEditorDialogState(
                localId = 1L,
                fromAmountText = "15.50",
                isExpense = false,
            ),
        )
        val preservedRefund = applySplitCategorySelection(enteredSplitRefund, groceries.id)
        assertFalse(preservedRefund.splitEditor!!.isExpense)
        assertEquals(groceries.id.value, preservedRefund.splitEditor.categoryId?.value)
    }

    @Test
    fun `split transaction with transfer-in split maps source and parent accounts cleanly`() {
        val state = baseState().copy(
            fromAccountId = checkingUsd.id,
            isSplitMode = true,
            isExpense = false,
            primaryAmountText = "150.00",
            splits = listOf(
                SplitItemDraft(
                    localId = -1L,
                    categoryId = salary.id,
                    fromAmount = Amount(100_00L),
                ),
                SplitItemDraft(
                    localId = -2L,
                    isTransfer = true,
                    isIncomingTransfer = true,
                    toAccountId = cardEur.id,
                    fromAmount = Amount(50_00L), // +50.00 USD into parent Checking
                    toAmount = Amount(45_00L), // 45.00 EUR out of source Euro Card
                    note = "Funding top-up",
                ),
            ),
        )

        val result = validateTransactionEditState(state)
        assertTrue(result is TransactionValidationResult.Valid)
        val draft = (result as TransactionValidationResult.Valid).draft
        assertEquals(checkingUsd.id, draft.fromAccountId)
        assertEquals(Amount(150_00L), draft.fromAmount)
        assertEquals(2, draft.splits.size)

        val transferIn = draft.splits[1]
        assertEquals(cardEur.id, transferIn.fromAccountId)
        assertEquals(checkingUsd.id, transferIn.toAccountId)
        assertEquals(Amount(-45_00L), transferIn.fromAmount)
        assertEquals(Amount(50_00L), transferIn.toAmount)
        assertNull(transferIn.categoryId)
        assertEquals("Funding top-up", transferIn.note)
    }

    @Test
    fun `split transaction rejects transfer split whose counterparty matches parent account`() {
        val state = baseState().copy(
            fromAccountId = checkingUsd.id,
            isSplitMode = true,
            isExpense = false,
            primaryAmountText = "50.00",
            splits = listOf(
                SplitItemDraft(
                    localId = -1L,
                    isTransfer = true,
                    isIncomingTransfer = true,
                    toAccountId = checkingUsd.id,
                    fromAmount = Amount(50_00L),
                    toAmount = Amount(50_00L),
                ),
            ),
        )

        val result = validateTransactionEditState(state)
        assertTrue(result is TransactionValidationResult.Invalid)
        assertTrue((result as TransactionValidationResult.Invalid).sameAccountError)
    }
}
