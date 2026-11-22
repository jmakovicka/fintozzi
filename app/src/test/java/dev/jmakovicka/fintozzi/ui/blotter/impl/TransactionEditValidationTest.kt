package dev.jmakovicka.fintozzi.ui.blotter.impl

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.entities.TransactionType
import dev.jmakovicka.fintozzi.ui.blotter.api.TransactionEditorMode
import org.junit.jupiter.api.Assertions.assertEquals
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
            projectId = ProjectId(3),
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
        assertEquals(-50_00L, result.draft.originalFromAmount)
        assertEquals(-54_25L, result.draft.fromAmount)
        assertEquals(0L, result.draft.toAmount)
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
        assertEquals(-250_00L, sameResult.draft.fromAmount)
        assertEquals(250_00L, sameResult.draft.toAmount)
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
        assertEquals(-500_00L, crossResult.draft.fromAmount)
        assertEquals(462_50L, crossResult.draft.toAmount)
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
                SplitItemDraft(localId = -1L, categoryId = groceries.id, fromAmount = -60_00L),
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
                SplitItemDraft(localId = -1L, categoryId = groceries.id, fromAmount = -333L),
                SplitItemDraft(localId = -2L, categoryId = groceries.id, fromAmount = -333L),
                SplitItemDraft(localId = -3L, categoryId = groceries.id, fromAmount = -334L),
            ),
        )
        val validResult = validateTransactionEditState(validMultiCurrencySplit) as TransactionValidationResult.Valid
        assertEquals(-11_00L, validResult.draft.fromAmount)
        assertEquals(-10_00L, validResult.draft.originalFromAmount)
        assertEquals(eur.id.value, validResult.draft.originalCurrencyId?.value)
        assertNull(validResult.draft.categoryId)
        assertNull(validResult.draft.projectId)
        assertEquals(-11_00L, validResult.draft.splits.sumOf { it.fromAmount })
        assertEquals(-10_00L, validResult.draft.splits.sumOf { it.originalFromAmount })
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
}
