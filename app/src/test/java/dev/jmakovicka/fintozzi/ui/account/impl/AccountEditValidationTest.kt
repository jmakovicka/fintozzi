package dev.jmakovicka.fintozzi.ui.account.impl

import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AccountEditValidationTest {

    @Test
    fun `account type capability flags match expected conditional fields`() {
        assertFalse(AccountType.CASH.hasIssuer)
        assertFalse(AccountType.CASH.hasNumber)
        assertFalse(AccountType.CASH.hasCreditLimit)

        assertTrue(AccountType.BANK.hasIssuer)
        assertFalse(AccountType.BANK.hasNumber)
        assertFalse(AccountType.BANK.hasCreditLimit)

        assertTrue(AccountType.DEBIT_CARD.hasIssuer)
        assertTrue(AccountType.DEBIT_CARD.hasNumber)
        assertFalse(AccountType.DEBIT_CARD.hasCreditLimit)

        assertTrue(AccountType.CREDIT_CARD.hasIssuer)
        assertTrue(AccountType.CREDIT_CARD.hasNumber)
        assertTrue(AccountType.CREDIT_CARD.hasCreditLimit)

        assertTrue(AccountType.ELECTRONIC.hasIssuer)
        assertFalse(AccountType.ELECTRONIC.hasNumber)
        assertFalse(AccountType.ELECTRONIC.hasCreditLimit)

        for (type in listOf(AccountType.ASSET, AccountType.LIABILITY, AccountType.OTHER)) {
            assertFalse(type.hasIssuer)
            assertFalse(type.hasNumber)
            assertFalse(type.hasCreditLimit)
        }
    }

    @Test
    fun `credit card stores negated limit and keeps issuer and number`() {
        val state = AccountEditUiState(
            isEditMode = false,
            isLoading = false,
            type = AccountType.CREDIT_CARD,
            title = "  Travel Card  ",
            selectedCurrencyId = CurrencyId(1),
            issuer = "  Demo Bank ",
            number = " 9012 ",
            limitAmountText = "2000.50",
            openingAmountText = "150.25",
            isOpeningAmountNegative = true,
            note = "  Foreign spend ",
            sortOrderText = "15",
            isIncludeIntoTotals = true,
        )

        val result = validateAccountEditState(state) as AccountValidationResult.Valid
        assertEquals("Travel Card", result.fields.title)
        assertEquals(AccountType.CREDIT_CARD, result.fields.type)
        assertEquals(CurrencyId(1), result.fields.currencyId)
        assertEquals("Demo Bank", result.fields.issuer)
        assertEquals("9012", result.fields.number)
        assertEquals(Amount(-200050L), result.fields.creditLimit)
        assertEquals("Foreign spend", result.fields.note)
        assertEquals(15, result.fields.sortOrder)
        assertTrue(result.fields.isIncludeIntoTotals)
        assertEquals(Amount(-15025L), result.openingAmount)
    }

    @Test
    fun `switching to cash clears issuer, number, and credit limit`() {
        val state = AccountEditUiState(
            isEditMode = true,
            isLoading = false,
            type = AccountType.CASH,
            title = "Wallet",
            selectedCurrencyId = CurrencyId(1),
            issuer = "Old Bank",
            number = "1234",
            limitAmountText = "invalid-ignored",
            openingAmountText = "invalid-ignored-in-edit",
            note = "   ",
            sortOrderText = "",
            isIncludeIntoTotals = false,
        )

        val result = validateAccountEditState(state) as AccountValidationResult.Valid
        assertNull(result.fields.issuer)
        assertNull(result.fields.number)
        assertEquals(Amount.ZERO, result.fields.creditLimit)
        assertNull(result.fields.note)
        assertEquals(0, result.fields.sortOrder)
        assertFalse(result.fields.isIncludeIntoTotals)
        assertEquals(Amount.ZERO, result.openingAmount)
    }

    @Test
    fun `electronic account preserves issuer and clears number and limit`() {
        val state = AccountEditUiState(
            isEditMode = false,
            isLoading = false,
            type = AccountType.ELECTRONIC,
            title = "Online Wallet",
            selectedCurrencyId = CurrencyId(2),
            issuer = "PayPal",
            number = "9999",
            limitAmountText = "500",
        )

        val result = validateAccountEditState(state) as AccountValidationResult.Valid
        assertEquals("PayPal", result.fields.issuer)
        assertNull(result.fields.number)
        assertEquals(Amount.ZERO, result.fields.creditLimit)
    }

    @Test
    fun `reports validation errors for missing required fields and malformed numbers`() {
        val state = AccountEditUiState(
            isEditMode = false,
            isLoading = false,
            type = AccountType.CREDIT_CARD,
            title = "   ",
            selectedCurrencyId = null,
            limitAmountText = "-100",
            openingAmountText = "abc",
            sortOrderText = "1000",
        )

        val result = validateAccountEditState(state) as AccountValidationResult.Invalid
        assertTrue(result.titleError)
        assertTrue(result.currencyError)
        assertTrue(result.limitAmountError)
        assertTrue(result.openingAmountError)
        assertTrue(result.sortOrderError)
    }
}
