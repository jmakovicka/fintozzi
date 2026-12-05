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
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledUntil
import dev.jmakovicka.fintozzi.data.transaction.ExchangeRateMath
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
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
            deleteAfterExpired = true,
        )
        assertFalse(recurringState.isDateTimeEnabled)
        assertFalse(recurringState.canDeleteAfterExpired)
        assertTrue(recurringState.canDeleteScheduled)
        assertTrue(recurringState.canDeleteInEditor)
        assertFalse(recurringState.canDeleteTemplate)
        val recurringResult = validateTransactionEditState(recurringState) as TransactionValidationResult.Valid
        assertEquals(recurrence.toWireStringOrNull(), recurringResult.draft.preservedRecurrence)
        assertNull(recurringResult.draft.preservedNotificationOptions)
        assertFalse(recurringResult.draft.deleteAfterExpired)

        // One-time and finite recurring schedules allow and persist deleteAfterExpired
        val oneTimeDeleteState = oneTimeState.copy(deleteAfterExpired = true)
        assertTrue(oneTimeDeleteState.canDeleteAfterExpired)
        val oneTimeDeleteResult =
            validateTransactionEditState(oneTimeDeleteState) as TransactionValidationResult.Valid
        assertTrue(oneTimeDeleteResult.draft.deleteAfterExpired)

        val finiteRecurringState = recurringState.copy(
            scheduledRecurrence = recurrence.copy(
                until = ScheduledUntil.EXACTLY_TIMES,
                exactCount = 6,
            ),
            deleteAfterExpired = true,
        )
        assertTrue(finiteRecurringState.canDeleteAfterExpired)
        val finiteRecurringResult =
            validateTransactionEditState(finiteRecurringState) as TransactionValidationResult.Valid
        assertTrue(finiteRecurringResult.draft.deleteAfterExpired)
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

    @Test
    fun `editing expense transaction converts to transfer and preserves foreign currency amount on matching destination`() {
        val editingExpense = baseState().copy(
            isEditMode = true,
            editingTransactionId = TransactionId(42),
            mode = TransactionEditorMode.TRANSACTION,
            fromAccountId = checkingUsd.id,
            originalCurrencyId = eur.id,
            primaryAmountText = "90.00",
            secondaryAmountText = "100.00",
            rateText = "1.111111",
            isExpense = true,
            categoryId = groceries.id,
            payeeId = PayeeId(7),
            note = "Cash withdrawal",
            tagIds = setOf(TagId(1)),
            attributeValues = mapOf(attrTax.id to "true"),
        )

        val asTransfer = applyModeSelection(editingExpense, TransactionEditorMode.TRANSFER)
        assertEquals(TransactionEditorMode.TRANSFER, asTransfer.mode)
        assertEquals(checkingUsd.id.value, asTransfer.fromAccountId?.value)
        assertNull(asTransfer.toAccountId)
        assertNull(asTransfer.originalCurrencyId)
        assertEquals("100.00", asTransfer.primaryAmountText)
        assertEquals("", asTransfer.secondaryAmountText)
        assertEquals(groceries.id.value, asTransfer.categoryId?.value)
        assertEquals("Cash withdrawal", asTransfer.note)
        assertEquals(setOf(TagId(1)), asTransfer.tagIds)
        assertEquals(mapOf(attrTax.id to "true"), asTransfer.attributeValues)

        // Selecting a EUR destination account applies the preserved 90.00 EUR original amount and rate
        val withEurDest = applyToAccountSelection(asTransfer, cardEur.id)
        assertEquals(cardEur.id.value, withEurDest.toAccountId?.value)
        assertEquals("100.00", withEurDest.primaryAmountText)
        assertEquals("90.00", withEurDest.secondaryAmountText)
        assertEquals("0.9", withEurDest.rateText)

        val valid = validateTransactionEditState(withEurDest) as TransactionValidationResult.Valid
        assertEquals(TransactionId(42), valid.draft.existingId)
        assertEquals(checkingUsd.id, valid.draft.fromAccountId)
        assertEquals(cardEur.id.value, valid.draft.toAccountId?.value)
        assertEquals(Amount(-100_00L), valid.draft.fromAmount)
        assertEquals(Amount(90_00L), valid.draft.toAmount)
        assertNull(valid.draft.originalCurrencyId)
        assertNull(valid.draft.payeeId) // default showPayeeInTransfer=false drops payee on save
        assertEquals(groceries.id.value, valid.draft.categoryId?.value)
        assertEquals(mapOf(attrTax.id to "true"), valid.draft.attributes)
    }

    @Test
    fun `editing income transaction converts to incoming transfer and restores cleanly if toggled back`() {
        val editingIncome = baseState().copy(
            isEditMode = true,
            editingTransactionId = TransactionId(55),
            mode = TransactionEditorMode.TRANSACTION,
            fromAccountId = checkingUsd.id,
            originalCurrencyId = eur.id,
            primaryAmountText = "90.00",
            secondaryAmountText = "100.00",
            rateText = "1.111111",
            isExpense = false,
        )

        val asTransfer = applyModeSelection(editingIncome, TransactionEditorMode.TRANSFER)
        assertEquals(TransactionEditorMode.TRANSFER, asTransfer.mode)
        assertNull(asTransfer.fromAccountId)
        assertEquals(checkingUsd.id.value, asTransfer.toAccountId?.value)
        assertEquals("100.00", asTransfer.primaryAmountText)
        assertEquals(usd, asTransfer.primaryCurrency)

        // Toggling back before picking source account restores the multi-currency income losslessly
        val toggledBack = applyModeSelection(asTransfer, TransactionEditorMode.TRANSACTION)
        assertEquals(TransactionEditorMode.TRANSACTION, toggledBack.mode)
        assertEquals(checkingUsd.id.value, toggledBack.fromAccountId?.value)
        assertNull(toggledBack.toAccountId)
        assertFalse(toggledBack.isExpense)
        assertEquals(eur.id.value, toggledBack.originalCurrencyId?.value)
        assertEquals("90.00", toggledBack.primaryAmountText)
        assertEquals("100.00", toggledBack.secondaryAmountText)

        // Selecting a EUR source account populates primary (90.00 EUR) and moves 100.00 USD to secondary
        val withEurSource = applyFromAccountSelection(asTransfer, cardEur.id)
        assertEquals(cardEur.id.value, withEurSource.fromAccountId?.value)
        assertEquals(checkingUsd.id.value, withEurSource.toAccountId?.value)
        assertEquals("90.00", withEurSource.primaryAmountText)
        assertEquals("100.00", withEurSource.secondaryAmountText)
        assertEquals(100.0 / 90.0, ExchangeRateMath.parseRate(withEurSource.rateText)!!, 1e-4)

        val valid = validateTransactionEditState(withEurSource) as TransactionValidationResult.Valid
        assertEquals(cardEur.id, valid.draft.fromAccountId)
        assertEquals(checkingUsd.id.value, valid.draft.toAccountId?.value)
        assertEquals(Amount(-90_00L), valid.draft.fromAmount)
        assertEquals(Amount(100_00L), valid.draft.toAmount)

        // Selecting a same-currency source account (USD) keeps single-currency transfer Savings -> Checking
        val withUsdSource = applyFromAccountSelection(asTransfer, savingsUsd.id)
        assertEquals(savingsUsd.id.value, withUsdSource.fromAccountId?.value)
        assertEquals(checkingUsd.id.value, withUsdSource.toAccountId?.value)
        assertEquals("100.00", withUsdSource.primaryAmountText)
        assertEquals("", withUsdSource.secondaryAmountText)
        assertFalse(withUsdSource.isMultiCurrency)
    }

    @Test
    fun `editing multi-currency transfer converts to transaction staying on active blotter account and round-trips`() {
        val editingTransfer = baseState().copy(
            isEditMode = true,
            editingTransactionId = TransactionId(77),
            mode = TransactionEditorMode.TRANSFER,
            fromAccountId = checkingUsd.id,
            toAccountId = cardEur.id,
            primaryAmountText = "100.00",
            secondaryAmountText = "90.00",
            rateText = "0.9",
        )

        // 1. From global blotter (contextAccountId = null): expense on Checking (USD), original EUR 90.00
        val fromSideTx = applyModeSelection(editingTransfer, TransactionEditorMode.TRANSACTION)
        assertEquals(TransactionEditorMode.TRANSACTION, fromSideTx.mode)
        assertEquals(checkingUsd.id.value, fromSideTx.fromAccountId?.value)
        assertNull(fromSideTx.toAccountId)
        assertTrue(fromSideTx.isExpense)
        assertEquals(eur.id.value, fromSideTx.originalCurrencyId?.value)
        assertEquals("90.00", fromSideTx.primaryAmountText)
        assertEquals("100.00", fromSideTx.secondaryAmountText)
        assertEquals(100.0 / 90.0, ExchangeRateMath.parseRate(fromSideTx.rateText)!!, 1e-4)

        val fromValid = validateTransactionEditState(fromSideTx) as TransactionValidationResult.Valid
        assertEquals(TransactionId(77), fromValid.draft.existingId)
        assertEquals(checkingUsd.id, fromValid.draft.fromAccountId)
        assertNull(fromValid.draft.toAccountId)
        assertEquals(Amount(-100_00L), fromValid.draft.fromAmount)
        assertEquals(eur.id.value, fromValid.draft.originalCurrencyId?.value)
        assertEquals(Amount(-90_00L), fromValid.draft.originalFromAmount)

        // Toggling back to Transfer restores Euro Card and exact amounts
        val roundTripped = applyModeSelection(fromSideTx, TransactionEditorMode.TRANSFER)
        assertEquals(TransactionEditorMode.TRANSFER, roundTripped.mode)
        assertEquals(checkingUsd.id.value, roundTripped.fromAccountId?.value)
        assertEquals(cardEur.id.value, roundTripped.toAccountId?.value)
        assertEquals("100.00", roundTripped.primaryAmountText)
        assertEquals("90.00", roundTripped.secondaryAmountText)
        assertEquals("0.9", roundTripped.rateText)

        // 2. From destination account blotter (contextAccountId = cardEur): income on Euro Card (EUR), original USD 100.00
        val toSideTx = applyModeSelection(
            state = editingTransfer,
            targetMode = TransactionEditorMode.TRANSACTION,
            contextAccountId = cardEur.id,
        )
        assertEquals(TransactionEditorMode.TRANSACTION, toSideTx.mode)
        assertEquals(cardEur.id.value, toSideTx.fromAccountId?.value)
        assertNull(toSideTx.toAccountId)
        assertFalse(toSideTx.isExpense)
        assertEquals(usd.id.value, toSideTx.originalCurrencyId?.value)
        assertEquals("100.00", toSideTx.primaryAmountText)
        assertEquals("90.00", toSideTx.secondaryAmountText)
        assertEquals("0.9", toSideTx.rateText)

        val toValid = validateTransactionEditState(toSideTx) as TransactionValidationResult.Valid
        assertEquals(cardEur.id, toValid.draft.fromAccountId)
        assertNull(toValid.draft.toAccountId)
        assertEquals(Amount(90_00L), toValid.draft.fromAmount)
        assertEquals(usd.id.value, toValid.draft.originalCurrencyId?.value)
        assertEquals(Amount(100_00L), toValid.draft.originalFromAmount)

        // Toggling back to Transfer from destination-side income restores Checking -> Euro Card
        val toRoundTripped = applyModeSelection(toSideTx, TransactionEditorMode.TRANSFER)
        assertEquals(TransactionEditorMode.TRANSFER, toRoundTripped.mode)
        assertEquals(checkingUsd.id.value, toRoundTripped.fromAccountId?.value)
        assertEquals(cardEur.id.value, toRoundTripped.toAccountId?.value)
        assertEquals("100.00", toRoundTripped.primaryAmountText)
        assertEquals("90.00", toRoundTripped.secondaryAmountText)
        assertEquals("0.9", toRoundTripped.rateText)
    }

    @Test
    fun `update balance mode ignores mode switches`() {
        val updateBalance = baseState().copy(
            isUpdateBalanceMode = true,
            mode = TransactionEditorMode.TRANSACTION,
        )
        assertEquals(updateBalance, applyModeSelection(updateBalance, TransactionEditorMode.TRANSFER))
    }

    @Test
    fun `changing transfer account to a different foreign currency clears stale secondary amount and rate`() {
        val czk = Currency(id = CurrencyId(3), name = "CZK", title = "Czech Koruna", symbol = "Kč")
        val walletCzk = Account(id = AccountId(4), title = "CZK Wallet", creationDatetime = now, currencyId = czk.id)
        val transferState = baseState().copy(
            mode = TransactionEditorMode.TRANSFER,
            accounts = listOf(checkingUsd, savingsUsd, cardEur, walletCzk),
            currencies = listOf(usd, eur, czk),
            fromAccountId = checkingUsd.id,
            toAccountId = cardEur.id,
            primaryAmountText = "100.00",
            secondaryAmountText = "90.00",
            rateText = "0.9",
        )

        val changedTo = applyToAccountSelection(transferState, walletCzk.id)
        assertEquals(walletCzk.id, changedTo.toAccountId)
        assertEquals("100.00", changedTo.primaryAmountText)
        assertEquals("", changedTo.secondaryAmountText)
        assertEquals("", changedTo.rateText)

        val changedFrom = applyFromAccountSelection(transferState, walletCzk.id)
        assertEquals(walletCzk.id, changedFrom.fromAccountId)
        assertEquals("100.00", changedFrom.primaryAmountText)
        assertEquals("", changedFrom.secondaryAmountText)
        assertEquals("", changedFrom.rateText)

        // Switching to a different account with the same currency keeps amounts and rate
        val sameCurrencyFrom = applyFromAccountSelection(transferState, savingsUsd.id)
        assertEquals(savingsUsd.id, sameCurrencyFrom.fromAccountId)
        assertEquals("90.00", sameCurrencyFrom.secondaryAmountText)
        assertEquals("0.9", sameCurrencyFrom.rateText)
    }

    @Test
    fun `resolveRateDownloadDate uses transaction date for regular and scheduled entries and today for templates`() {
        val txInstant = Instant.parse("2025-03-15T10:00:00Z")
        val fallbackNow = Instant.parse("2026-04-02T12:00:00Z")

        assertEquals(
            LocalDate(2025, 3, 15),
            resolveRateDownloadDate(
                transactionType = TransactionType.REGULAR,
                datetime = txInstant,
                timeZone = TimeZone.UTC,
                now = fallbackNow,
            ),
        )
        assertEquals(
            LocalDate(2025, 3, 15),
            resolveRateDownloadDate(
                transactionType = TransactionType.SCHEDULED,
                datetime = txInstant,
                timeZone = TimeZone.UTC,
                now = fallbackNow,
            ),
        )
        assertEquals(
            LocalDate(2026, 4, 2),
            resolveRateDownloadDate(
                transactionType = TransactionType.TEMPLATE,
                datetime = txInstant,
                timeZone = TimeZone.UTC,
                now = fallbackNow,
            ),
        )
        assertEquals(
            LocalDate(2026, 4, 2),
            resolveRateDownloadDate(
                transactionType = TransactionType.REGULAR,
                datetime = Instant.fromEpochMilliseconds(0L),
                timeZone = TimeZone.UTC,
                now = fallbackNow,
            ),
        )
    }

    @Test
    fun `applyDownloadedRateToMain updates rate and recalculates amounts while ignoring stale pairs`() {
        val transferWithPrimary = baseState().copy(
            mode = TransactionEditorMode.TRANSFER,
            fromAccountId = checkingUsd.id,
            toAccountId = cardEur.id,
            primaryAmountText = "100.00",
            secondaryAmountText = "90.00",
            rateText = "0.9",
            secondaryAmountError = true,
            isDownloadingRate = true,
            rateDownloadError = "previous error",
            conversionTransferHint = TransferConversionHint(foreignCurrencyId = eur.id, foreignAmountText = "90.00"),
        )

        val updated = applyDownloadedRateToMain(
            state = transferWithPrimary,
            expectedFromCurrencyId = usd.id,
            expectedToCurrencyId = eur.id,
            rate = 0.85,
        )
        assertEquals("0.85", updated.rateText)
        assertEquals("100.00", updated.primaryAmountText)
        assertEquals("85.00", updated.secondaryAmountText)
        assertFalse(updated.secondaryAmountError)
        assertFalse(updated.isDownloadingRate)
        assertNull(updated.rateDownloadError)
        assertNull(updated.conversionTransferHint)

        // When primary is blank and secondary is entered, recomputes primary using inverse rate
        val transferWithSecondaryOnly = transferWithPrimary.copy(
            primaryAmountText = "",
            secondaryAmountText = "85.00",
            primaryAmountError = true,
        )
        val inverseUpdated = applyDownloadedRateToMain(
            state = transferWithSecondaryOnly,
            expectedFromCurrencyId = usd.id,
            expectedToCurrencyId = eur.id,
            rate = 0.85,
        )
        assertEquals("0.85", inverseUpdated.rateText)
        assertEquals("100.00", inverseUpdated.primaryAmountText)
        assertEquals("85.00", inverseUpdated.secondaryAmountText)
        assertFalse(inverseUpdated.primaryAmountError)

        // Stale currency pair is ignored (only clears downloading flag)
        val staleResult = applyDownloadedRateToMain(
            state = transferWithPrimary,
            expectedFromCurrencyId = eur.id,
            expectedToCurrencyId = usd.id,
            rate = 1.25,
        )
        assertEquals("0.9", staleResult.rateText)
        assertEquals("90.00", staleResult.secondaryAmountText)
        assertFalse(staleResult.isDownloadingRate)
    }

    @Test
    fun `applyDownloadedRateToSplit updates split transfer rate and rejects stale editor state`() {
        val splitState = baseState().copy(
            mode = TransactionEditorMode.TRANSACTION,
            fromAccountId = checkingUsd.id,
            isSplitMode = true,
            splitEditor = SplitEditorDialogState(
                localId = -1L,
                isTransfer = true,
                toAccountId = cardEur.id,
                fromAmountText = "200.00",
                toAmountText = "180.00",
                rateText = "0.9",
                toAmountError = true,
                isDownloadingRate = true,
                rateDownloadError = "network error",
            ),
        )

        val updated = applyDownloadedRateToSplit(
            state = splitState,
            expectedEditorLocalId = -1L,
            expectedFromCurrencyId = usd.id,
            expectedToCurrencyId = eur.id,
            rate = 0.92,
        )
        val editor = updated.splitEditor!!
        assertEquals("0.92", editor.rateText)
        assertEquals("200.00", editor.fromAmountText)
        assertEquals("184.00", editor.toAmountText)
        assertFalse(editor.toAmountError)
        assertFalse(editor.isDownloadingRate)
        assertNull(editor.rateDownloadError)

        // When fromAmount is blank and toAmount is entered, recomputes fromAmount via inverse rate
        val inverseState = splitState.copy(
            splitEditor = splitState.splitEditor!!.copy(
                fromAmountText = "",
                toAmountText = "92.00",
                fromAmountError = true,
            ),
        )
        val inverseUpdated = applyDownloadedRateToSplit(
            state = inverseState,
            expectedEditorLocalId = -1L,
            expectedFromCurrencyId = usd.id,
            expectedToCurrencyId = eur.id,
            rate = 0.92,
        )
        val inverseEditor = inverseUpdated.splitEditor!!
        assertEquals("100.00", inverseEditor.fromAmountText)
        assertEquals("92.00", inverseEditor.toAmountText)
        assertFalse(inverseEditor.fromAmountError)

        // Stale split editor localId leaves current editor untouched
        val staleLocalId = applyDownloadedRateToSplit(
            state = splitState,
            expectedEditorLocalId = -99L,
            expectedFromCurrencyId = usd.id,
            expectedToCurrencyId = eur.id,
            rate = 0.5,
        )
        val staleEditor = staleLocalId.splitEditor!!
        assertEquals("0.9", staleEditor.rateText)
        assertTrue(staleEditor.isDownloadingRate)
    }

    @Test
    fun `applyPayeeLastCategoryAutofill fills category, sign, and attributes and updates when switching payees`() {
        val payeeLidl = PayeeId(10)
        val payeeEmployer = PayeeId(11)

        // 1. Fresh transaction with no category selected -> autofills Groceries + attribute
        val initial = baseState().copy(payeeId = payeeLidl, isExpense = false)
        val afterLidl = applyPayeeLastCategoryAutofill(
            state = initial,
            expectedPayeeId = payeeLidl,
            lastCategoryId = groceries.id,
            autoSelectedCategoryId = null,
            hasUserTouchedCategory = false,
        )
        assertEquals(groceries.id.value, afterLidl.state.categoryId?.value)
        assertEquals(groceries.id.value, afterLidl.autoSelectedCategoryId?.value)
        assertTrue(afterLidl.state.isExpense)
        assertTrue(attrTax.id in afterLidl.state.attributeValues)

        // 2. Switching to another payee before touching category replaces the auto-selected category
        val switchedPayee = afterLidl.state.copy(payeeId = payeeEmployer)
        val afterEmployer = applyPayeeLastCategoryAutofill(
            state = switchedPayee,
            expectedPayeeId = payeeEmployer,
            lastCategoryId = salary.id,
            autoSelectedCategoryId = afterLidl.autoSelectedCategoryId,
            hasUserTouchedCategory = false,
        )
        assertEquals(salary.id.value, afterEmployer.state.categoryId?.value)
        assertEquals(salary.id.value, afterEmployer.autoSelectedCategoryId?.value)
        assertFalse(afterEmployer.state.isExpense)
    }

    @Test
    fun `applyPayeeLastCategoryAutofill preserves entered sign and never overrides manual, existing, split, or stale state`() {
        val payeeId = PayeeId(10)

        // Preserves sign when amount is already entered
        val withAmount = baseState().copy(
            payeeId = payeeId,
            primaryAmountText = "25.00",
            isExpense = true,
        )
        val afterWithAmount = applyPayeeLastCategoryAutofill(
            state = withAmount,
            expectedPayeeId = payeeId,
            lastCategoryId = salary.id,
            autoSelectedCategoryId = null,
            hasUserTouchedCategory = false,
        )
        assertEquals(salary.id.value, afterWithAmount.state.categoryId?.value)
        assertTrue(afterWithAmount.state.isExpense)

        // Does not override when user already touched category (even if cleared to null)
        val afterManualClear = applyPayeeLastCategoryAutofill(
            state = baseState().copy(payeeId = payeeId, categoryId = null),
            expectedPayeeId = payeeId,
            lastCategoryId = groceries.id,
            autoSelectedCategoryId = null,
            hasUserTouchedCategory = true,
        )
        assertNull(afterManualClear.state.categoryId)
        assertNull(afterManualClear.autoSelectedCategoryId)

        // Does not override an existing transaction's category when editing
        val editExisting = baseState().copy(
            isEditMode = true,
            payeeId = payeeId,
            categoryId = salary.id,
        )
        val afterEdit = applyPayeeLastCategoryAutofill(
            state = editExisting,
            expectedPayeeId = payeeId,
            lastCategoryId = groceries.id,
            autoSelectedCategoryId = null,
            hasUserTouchedCategory = false,
        )
        assertEquals(salary.id.value, afterEdit.state.categoryId?.value)
        assertNull(afterEdit.autoSelectedCategoryId)

        // Skips split mode, transfer mode, stale payee, and unknown category
        val splitState = baseState().copy(payeeId = payeeId, isSplitMode = true)
        assertEquals(
            PayeeCategoryAutofillResult(splitState, null),
            applyPayeeLastCategoryAutofill(splitState, payeeId, groceries.id, null, false),
        )

        val transferState = baseState().copy(mode = TransactionEditorMode.TRANSFER, payeeId = payeeId)
        assertEquals(
            PayeeCategoryAutofillResult(transferState, null),
            applyPayeeLastCategoryAutofill(transferState, payeeId, groceries.id, null, false),
        )

        val stalePayeeState = baseState().copy(payeeId = PayeeId(99))
        assertEquals(
            PayeeCategoryAutofillResult(stalePayeeState, null),
            applyPayeeLastCategoryAutofill(stalePayeeState, payeeId, groceries.id, null, false),
        )

        val unknownCategoryState = baseState().copy(payeeId = payeeId)
        assertEquals(
            PayeeCategoryAutofillResult(unknownCategoryState, null),
            applyPayeeLastCategoryAutofill(unknownCategoryState, payeeId, CategoryId(999), null, false),
        )
    }
}
