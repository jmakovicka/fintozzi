package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.paging.PagingSource
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Locale
import kotlin.time.Instant

class BlotterPagingSourceTest {

    @Test
    fun `paging source advances offsets and stops on short final page`() = runBlocking {
        val allItems = (1..5).map { "item-$it" }
        val source = BlotterPagingSource { limit, offset ->
            allItems.drop(offset).take(limit)
        }

        val firstPage = source.load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 2, placeholdersEnabled = false),
        ) as PagingSource.LoadResult.Page
        assertEquals(listOf("item-1", "item-2"), firstPage.data)
        assertNull(firstPage.prevKey)
        assertEquals(2, firstPage.nextKey)

        val secondPage = source.load(
            PagingSource.LoadParams.Append(key = 2, loadSize = 2, placeholdersEnabled = false),
        ) as PagingSource.LoadResult.Page
        assertEquals(listOf("item-3", "item-4"), secondPage.data)
        assertEquals(0, secondPage.prevKey)
        assertEquals(4, secondPage.nextKey)

        val finalPage = source.load(
            PagingSource.LoadParams.Append(key = 4, loadSize = 2, placeholdersEnabled = false),
        ) as PagingSource.LoadResult.Page
        assertEquals(listOf("item-5"), finalPage.data)
        assertEquals(2, finalPage.prevKey)
        assertNull(finalPage.nextKey)
    }

    @Test
    fun `paging source surfaces exceptions as LoadResult Error`() = runBlocking {
        val source = BlotterPagingSource<String> { _, _ ->
            throw IllegalStateException("database error")
        }

        val result = source.load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 20, placeholdersEnabled = false),
        )
        assertTrue(result is PagingSource.LoadResult.Error)
    }

    @Test
    fun `toBlotterListItemUiModel maps regular, split, and transfer entries`() {
        val eur = Currency(
            id = CurrencyId(1),
            name = "EUR",
            title = "Euro",
            symbol = "€",
            isDefault = true,
            decimals = 2,
            decimalSeparator = "'.'",
            groupSeparator = "','",
            symbolFormat = SymbolFormat.RIGHT_SPACE,
        )
        val currencies = mapOf(eur.id to eur)
        val timestamp = Instant.fromEpochMilliseconds(1_763_683_200_000L)

        val expenseEntry = BlotterEntry(
            transaction = Transaction(
                id = TransactionId(10),
                fromAccountId = AccountId(1),
                fromAmount = -4_250,
                datetime = timestamp,
                status = TransactionStatus.CLEARED,
                note = "Lunch",
            ),
            fromAccount = BlotterEntry.Companion.Account("Wallet", eur.id, true),
            toAccount = null,
            category = BlotterEntry.Companion.Category("Food", null, CategoryType.EXPENSE),
            projectTitle = null,
            locationName = null,
            payeeTitle = "Bistro",
            fromAccountBalance = 15_750,
            toAccountBalance = null,
        )

        val expenseUi = expenseEntry.toBlotterListItemUiModel(currencies, Locale.US)
        assertEquals("Wallet", expenseUi.accountTitle)
        assertEquals("Food (Bistro: Lunch)", expenseUi.title)
        assertEquals(BlotterEntryKind.EXPENSE, expenseUi.kind)
        assertEquals("-42.50 €", expenseUi.formattedAmount)
        assertEquals(BlotterAmountTone.NEGATIVE, expenseUi.amountTone)
        assertEquals("157.50 €", expenseUi.formattedBalance)

        val splitEntry = expenseEntry.copy(
            transaction = expenseEntry.transaction.copy(
                id = TransactionId(11),
                isSplitParent = true,
                note = "Monthly run",
            ),
            category = null,
            payeeTitle = "Supermarket",
        )
        val splitUi = splitEntry.toBlotterListItemUiModel(currencies, Locale.US)
        assertEquals(BlotterEntryKind.SPLIT, splitUi.kind)
        assertEquals("[Supermarket...] Monthly run", splitUi.title)

        val transferEntry = BlotterEntry(
            transaction = Transaction(
                id = TransactionId(12),
                fromAccountId = AccountId(1),
                toAccountId = AccountId(2),
                fromAmount = -20_000,
                toAmount = 20_000,
                datetime = timestamp,
                status = TransactionStatus.RECONCILED,
            ),
            fromAccount = BlotterEntry.Companion.Account("Checking", eur.id, true),
            toAccount = BlotterEntry.Companion.Account("Savings", eur.id, true),
            category = null,
            projectTitle = null,
            locationName = null,
            payeeTitle = null,
            fromAccountBalance = 80_000,
            toAccountBalance = 120_000,
        )
        val transferUi = transferEntry.toBlotterListItemUiModel(currencies, Locale.US)
        assertNull(transferUi.accountTitle)
        assertEquals("Checking » Savings", transferUi.title)
        assertEquals(BlotterEntryKind.TRANSFER, transferUi.kind)
        assertEquals("200.00 €", transferUi.formattedAmount)
        assertEquals(BlotterAmountTone.TRANSFER, transferUi.amountTone)
        assertEquals("800.00 € » 1,200.00 €", transferUi.formattedBalance)
    }
}
