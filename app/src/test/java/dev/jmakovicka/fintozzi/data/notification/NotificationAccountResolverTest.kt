package dev.jmakovicka.fintozzi.data.notification

import dev.jmakovicka.fintozzi.data.notification.specialization.SpecializedAccountHint
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class NotificationAccountResolverTest {

    private val eurId = CurrencyId(1)
    private val t0 = Instant.fromEpochMilliseconds(1_740_000_000_000L)

    private fun account(
        id: Long,
        title: String,
        number: String? = null,
        sortOrder: Int = 0,
        isActive: Boolean = true,
    ) = Account(
        id = AccountId(id),
        title = title,
        number = number,
        creationDatetime = t0,
        currencyId = eurId,
        sortOrder = sortOrder,
        isActive = isActive,
    )

    @Test
    fun `prefers higher sortOrder and active accounts on ambiguous card number match`() {
        val accounts = listOf(
            account(id = 1, title = "Closed Card", number = "1234", sortOrder = 100, isActive = false),
            account(id = 2, title = "Lower Card", number = "1234", sortOrder = 10, isActive = true),
            account(id = 3, title = "Top Card", number = "1234", sortOrder = 50, isActive = true),
        )
        var ambiguousCount = 0
        val resolved = NotificationAccountResolver.resolveFromAccount(
            accountName = null,
            accountDigits = "1234",
            fallbackAccountId = null,
            allAccounts = accounts,
            onAmbiguousNumberMatch = { _, matches -> ambiguousCount = matches.size },
        )
        assertEquals(3L, resolved?.id?.value)
        assertEquals(3, ambiguousCount)
    }

    @Test
    fun `prefers exact-case title match before case-insensitive match`() {
        val accounts = listOf(
            account(id = 1, title = "checking", sortOrder = 50),
            account(id = 2, title = "Checking", sortOrder = 10),
        )
        val resolved = NotificationAccountResolver.resolveFromAccount(
            accountName = "Checking",
            accountDigits = null,
            fallbackAccountId = null,
            allAccounts = accounts,
        )
        assertEquals(2L, resolved?.id?.value)
    }

    @Test
    fun `treats SQL wildcard characters in label as literals`() {
        val accounts = listOf(
            account(id = 1, title = "Ordinary", number = "5678"),
            account(id = 2, title = "Promo", number = "50% Bonus"),
        )
        val resolved = NotificationAccountResolver.resolveSpecializedAccount(
            hint = SpecializedAccountHint(accountLabel = "50%"),
            allAccounts = accounts,
        )
        assertEquals(2L, resolved?.id?.value)
    }

    @Test
    fun `resolveToAccount excludes source account`() {
        val accounts = listOf(
            account(id = 1, title = "Checking"),
            account(id = 2, title = "Savings"),
        )
        assertNull(
            NotificationAccountResolver.resolveToAccount(
                transferToAccountName = "Checking",
                fallbackToAccountId = null,
                fromAccountId = AccountId(1),
                allAccounts = accounts,
            ),
        )
        assertEquals(
            2L,
            NotificationAccountResolver.resolveToAccount(
                transferToAccountName = "Savings",
                fallbackToAccountId = null,
                fromAccountId = AccountId(1),
                allAccounts = accounts,
            )?.id?.value,
        )
    }
}
