package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.compose.ui.graphics.Color
import androidx.paging.PagingSource
import dev.jmakovicka.fintozzi.data.repository.BlotterTransactionDetails
import dev.jmakovicka.fintozzi.db.dao.TransactionAttributeDetail
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.SymbolFormat
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.Transaction
import dev.jmakovicka.fintozzi.ui.common.TagBadgeUiModel
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import dev.jmakovicka.fintozzi.db.views.BlotterEntry
import dev.jmakovicka.fintozzi.ui.common.TransactionEntryKind
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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
        assertEquals(2, secondPage.prevKey)
        assertEquals(4, secondPage.nextKey)

        val finalPage = source.load(
            PagingSource.LoadParams.Append(key = 4, loadSize = 2, placeholdersEnabled = false),
        ) as PagingSource.LoadResult.Page
        assertEquals(listOf("item-5"), finalPage.data)
        assertEquals(4, finalPage.prevKey)
        assertNull(finalPage.nextKey)
    }

    @Test
    fun `paging source with total count supports placeholders, jumping, and non-overlapping prepends`() = runBlocking {
        val allItems = (0 until 10).map { "item-$it" }
        var countCalls = 0
        val source = BlotterPagingSource(
            loadCount = {
                countCalls++
                allItems.size
            },
            loadPage = { limit, offset ->
                allItems.drop(offset).take(limit)
            },
        )

        assertTrue(source.jumpingSupported)

        // Jump directly to offset 7 (near the end)
        val jumpedPage = source.load(
            PagingSource.LoadParams.Refresh(key = 7, loadSize = 4, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page
        assertEquals(listOf("item-7", "item-8", "item-9"), jumpedPage.data)
        assertEquals(7, jumpedPage.itemsBefore)
        assertEquals(0, jumpedPage.itemsAfter)
        assertEquals(7, jumpedPage.prevKey)
        assertNull(jumpedPage.nextKey)

        // Prepend from key 7 with loadSize 4 -> items 3..6
        val prevPage1 = source.load(
            PagingSource.LoadParams.Prepend(key = 7, loadSize = 4, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page
        assertEquals(listOf("item-3", "item-4", "item-5", "item-6"), prevPage1.data)
        assertEquals(3, prevPage1.itemsBefore)
        assertEquals(3, prevPage1.itemsAfter)
        assertEquals(3, prevPage1.prevKey)
        assertEquals(7, prevPage1.nextKey)

        // Prepend from key 3 with loadSize 4 -> clamps cleanly to 0..2 without overlapping item-3
        val prevPage2 = source.load(
            PagingSource.LoadParams.Prepend(key = 3, loadSize = 4, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page
        assertEquals(listOf("item-0", "item-1", "item-2"), prevPage2.data)
        assertEquals(0, prevPage2.itemsBefore)
        assertEquals(7, prevPage2.itemsAfter)
        assertNull(prevPage2.prevKey)
        assertEquals(3, prevPage2.nextKey)

        // Count should be cached per paging source snapshot
        assertEquals(1, countCalls)
    }

    @Test
    fun `paging source with zero total count returns empty page without loading rows`() = runBlocking {
        var pageCalled = false
        val source = BlotterPagingSource<String>(
            loadCount = { 0 },
            loadPage = { _, _ ->
                pageCalled = true
                emptyList()
            },
        )

        val page = source.load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 20, placeholdersEnabled = true),
        ) as PagingSource.LoadResult.Page
        assertTrue(page.data.isEmpty())
        assertEquals(0, page.itemsBefore)
        assertEquals(0, page.itemsAfter)
        assertNull(page.prevKey)
        assertNull(page.nextKey)
        assertTrue(!pageCalled)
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
                fromAmount = Amount(-4_250),
                datetime = timestamp,
                status = TransactionStatus.CLEARED,
                note = "Lunch",
            ),
            fromAccount = BlotterEntry.Companion.Account("Wallet", eur.id, true),
            toAccount = null,
            category = BlotterEntry.Companion.Category("Food", null, CategoryType.EXPENSE),
            tagIdsCsv = null,
            payeeTitle = "Bistro",
            fromAccountBalance = Amount(15_750),
            toAccountBalance = null,
        )

        val expenseUi = expenseEntry.toBlotterListItemUiModel(currencies, Locale.US)
        assertEquals("Wallet", expenseUi.accountTitle)
        assertEquals("Food (Bistro: Lunch)", expenseUi.title)
        assertEquals("Food", expenseUi.categoryTitle)
        assertEquals("Bistro", expenseUi.payeeTitle)
        assertEquals("Lunch", expenseUi.note)
        assertEquals(TransactionEntryKind.EXPENSE, expenseUi.kind)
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
        assertEquals(TransactionEntryKind.SPLIT, splitUi.kind)
        assertEquals("[Supermarket...] Monthly run", splitUi.title)
        assertNull(splitUi.categoryTitle)
        assertEquals("Supermarket", splitUi.payeeTitle)
        assertEquals("Monthly run", splitUi.note)

        val transferEntry = BlotterEntry(
            transaction = Transaction(
                id = TransactionId(12),
                fromAccountId = AccountId(1),
                toAccountId = AccountId(2),
                fromAmount = Amount(-20_000),
                toAmount = Amount(20_000),
                datetime = timestamp,
                status = TransactionStatus.RECONCILED,
            ),
            fromAccount = BlotterEntry.Companion.Account("Checking", eur.id, true),
            toAccount = BlotterEntry.Companion.Account("Savings", eur.id, true),
            category = null,
            tagIdsCsv = null,
            payeeTitle = null,
            fromAccountBalance = Amount(80_000),
            toAccountBalance = Amount(120_000),
        )
        val transferUi = transferEntry.toBlotterListItemUiModel(currencies, Locale.US)
        assertNull(transferUi.accountTitle)
        assertEquals("Checking » Savings", transferUi.title)
        assertEquals(TransactionEntryKind.TRANSFER, transferUi.kind)
        assertEquals("200.00 €", transferUi.formattedAmount)
        assertEquals(BlotterAmountTone.TRANSFER, transferUi.amountTone)
        assertEquals("800.00 € » 1,200.00 €", transferUi.formattedBalance)

        val outgoingAccountTransferUi = transferEntry.toBlotterListItemUiModel(
            currencies = currencies,
            locale = Locale.US,
            viewedAccountId = AccountId(1),
        )
        assertEquals("» Savings", outgoingAccountTransferUi.title)

        val incomingAccountTransferUi = transferEntry.toBlotterListItemUiModel(
            currencies = currencies,
            locale = Locale.US,
            viewedAccountId = AccountId(2),
        )
        assertEquals("Checking »", incomingAccountTransferUi.title)
    }

    @Test
    fun `toTransactionInfoUiModel maps regular multi-currency, transfer, and split details`() {
        val eur = Currency(
            id = CurrencyId(1),
            name = "EUR",
            title = "Euro",
            symbol = "€",
            isDefault = true,
            decimals = Currency.DEFAULT_DECIMALS,
            decimalSeparator = "'.'",
            groupSeparator = "','",
            symbolFormat = SymbolFormat.RIGHT_SPACE,
        )
        val usd = Currency(
            id = CurrencyId(2),
            name = "USD",
            title = "US Dollar",
            symbol = "$",
            decimals = Currency.DEFAULT_DECIMALS,
            decimalSeparator = "'.'",
            groupSeparator = "','",
            symbolFormat = SymbolFormat.LEFT,
        )
        val currencies = mapOf(eur.id to eur, usd.id to usd)
        val timestamp = Instant.fromEpochMilliseconds(1_763_683_200_000L)

        val tripTag = Tag(id = TagId(10), title = "Autumn Trip", color = 0xFF039BE5.toInt())
        val tagsById = mapOf(tripTag.id to tripTag)

        // Regular multi-currency expense with attributes
        val expenseEntry = BlotterEntry(
            transaction = Transaction(
                id = TransactionId(20),
                fromAccountId = AccountId(1),
                fromAmount = Amount(-1_710),
                originalCurrencyId = usd.id,
                originalFromAmount = Amount(-1_850),
                datetime = timestamp,
                status = TransactionStatus.CLEARED,
                note = "  Coffee before flight  ",
            ),
            fromAccount = BlotterEntry.Companion.Account("Travel Card", eur.id, true),
            toAccount = null,
            category = BlotterEntry.Companion.Category("Dining", null, CategoryType.EXPENSE),
            tagIdsCsv = "10",
            payeeTitle = "Airport Cafe",
            fromAccountBalance = Amount(-70_000),
            toAccountBalance = null,
        )
        val expenseInfo = BlotterTransactionDetails(
            entry = expenseEntry,
            splits = emptyList(),
            attributes = listOf(
                TransactionAttributeDetail("Reimbursable", AttributeType.CHECKBOX, null, "true"),
                TransactionAttributeDetail("Receipt", AttributeType.CHECKBOX, "Attached;Missing", "false"),
                TransactionAttributeDetail("Seat", AttributeType.TEXT, null, "14A"),
                TransactionAttributeDetail("Empty", AttributeType.TEXT, null, "   "),
            ),
        ).toTransactionInfoUiModel(currencies, Locale.US, tagsById = tagsById)

        assertEquals("Dining", expenseInfo.headerTitle)
        assertEquals("-17.10 €", expenseInfo.formattedPrimaryAmount)
        assertEquals("-$18.50", expenseInfo.formattedOriginalAmount)
        assertEquals("Travel Card", expenseInfo.fromAccountTitle)
        assertEquals("Airport Cafe", expenseInfo.payeeTitle)
        assertEquals(
            listOf(TagBadgeUiModel(id = tripTag.id, title = "Autumn Trip", color = tripTag.color)),
            expenseInfo.tags,
        )
        assertEquals("Coffee before flight", expenseInfo.note)
        assertEquals(
            listOf(
                BlotterTransactionAttributeUiModel("Reimbursable", AttributeDisplayValue.BooleanFlag(true)),
                BlotterTransactionAttributeUiModel("Receipt", AttributeDisplayValue.Text("Missing")),
                BlotterTransactionAttributeUiModel("Seat", AttributeDisplayValue.Text("14A")),
            ),
            expenseInfo.attributes,
        )

        // Cross-currency transfer
        val transferEntry = BlotterEntry(
            transaction = Transaction(
                id = TransactionId(21),
                fromAccountId = AccountId(1),
                toAccountId = AccountId(2),
                fromAmount = Amount(-10_000),
                toAmount = Amount(10_850),
                datetime = timestamp,
                status = TransactionStatus.RECONCILED,
            ),
            fromAccount = BlotterEntry.Companion.Account("Checking", eur.id, true),
            toAccount = BlotterEntry.Companion.Account("USD Card", usd.id, true),
            category = null,
            tagIdsCsv = null,
            payeeTitle = null,
            fromAccountBalance = Amount(90_000),
            toAccountBalance = Amount(10_850),
        )
        val transferInfo = BlotterTransactionDetails(
            entry = transferEntry,
            splits = emptyList(),
            attributes = emptyList(),
        ).toTransactionInfoUiModel(currencies, Locale.US)

        assertEquals(TransactionEntryKind.TRANSFER, transferInfo.kind)
        assertNull(transferInfo.headerTitle)
        assertEquals("100.00 € » $108.50", transferInfo.formattedPrimaryAmount)
        assertEquals("Checking", transferInfo.fromAccountTitle)
        assertEquals("-100.00 €", transferInfo.formattedFromAmount)
        assertEquals("USD Card", transferInfo.toAccountTitle)
        assertEquals("+$108.50", transferInfo.formattedToAmount)

        // Split parent with regular + transfer child splits
        val splitParent = expenseEntry.copy(
            transaction = Transaction(
                id = TransactionId(22),
                fromAccountId = AccountId(1),
                fromAmount = Amount(-12_000),
                datetime = timestamp,
                status = TransactionStatus.UNRECONCILED,
                isSplitParent = true,
            ),
            category = null,
            payeeTitle = "Superstore",
            tagIdsCsv = null,
        )
        val regularSplit = BlotterEntry(
            transaction = Transaction(
                id = TransactionId(23),
                parentId = TransactionId(22),
                fromAccountId = AccountId(1),
                fromAmount = Amount(-8_000),
                datetime = timestamp,
                note = "Produce",
            ),
            fromAccount = splitParent.fromAccount,
            toAccount = null,
            category = BlotterEntry.Companion.Category("Groceries", null, CategoryType.EXPENSE),
            tagIdsCsv = null,
            payeeTitle = null,
            fromAccountBalance = null,
            toAccountBalance = null,
        )
        val transferSplit = BlotterEntry(
            transaction = Transaction(
                id = TransactionId(24),
                parentId = TransactionId(22),
                fromAccountId = AccountId(1),
                toAccountId = AccountId(3),
                fromAmount = Amount(-4_000),
                toAmount = Amount(4_000),
                datetime = timestamp,
            ),
            fromAccount = splitParent.fromAccount,
            toAccount = BlotterEntry.Companion.Account("Wallet", eur.id, true),
            category = null,
            tagIdsCsv = null,
            payeeTitle = null,
            fromAccountBalance = null,
            toAccountBalance = null,
        )
        val splitInfo = BlotterTransactionDetails(
            entry = splitParent,
            splits = listOf(regularSplit, transferSplit),
            attributes = emptyList(),
        ).toTransactionInfoUiModel(currencies, Locale.US)

        assertEquals(TransactionEntryKind.SPLIT, splitInfo.kind)
        assertNull(splitInfo.headerTitle)
        assertEquals("-120.00 €", splitInfo.formattedPrimaryAmount)
        assertEquals(2, splitInfo.splits.size)
        assertEquals("Groceries (Produce)", splitInfo.splits[0].label)
        assertEquals("-80.00 €", splitInfo.splits[0].formattedAmount)
        assertEquals("Travel Card » Wallet", splitInfo.splits[1].label)
        assertEquals("40.00 €", splitInfo.splits[1].formattedAmount)
        assertEquals(BlotterAmountTone.TRANSFER, splitInfo.splits[1].amountTone)
    }

    @Test
    fun `blotter UI mappers prefer disambiguated category names when provided`() {
        val eur = Currency(id = CurrencyId(1), name = "EUR", title = "Euro", symbol = "€")
        val currencies = mapOf(eur.id to eur)
        val timestamp = Instant.fromEpochMilliseconds(1_735_000_000_000L)
        val livingTravelId = CategoryId(11)
        val funTravelId = CategoryId(13)
        val displayNames = mapOf(
            livingTravelId to "Living › Travel",
            funTravelId to "Fun › Travel",
        )

        val commuteEntry = BlotterEntry(
            transaction = Transaction(
                id = TransactionId(30),
                fromAccountId = AccountId(1),
                fromAmount = Amount(-350),
                categoryId = livingTravelId,
                datetime = timestamp,
                status = TransactionStatus.CLEARED,
                note = "Bus pass",
            ),
            fromAccount = BlotterEntry.Companion.Account("Wallet", eur.id, true),
            toAccount = null,
            category = BlotterEntry.Companion.Category("Travel", CategoryId(10), CategoryType.EXPENSE),
            tagIdsCsv = null,
            payeeTitle = null,
            fromAccountBalance = Amount(9_650),
            toAccountBalance = null,
        )

        val listUi = commuteEntry.toBlotterListItemUiModel(
            currencies = currencies,
            locale = Locale.US,
            categoryDisplayNames = displayNames,
        )
        assertEquals("Living › Travel (Bus pass)", listUi.title)

        val templateUi = commuteEntry.toBlotterTemplateUiModel(
            currencies = currencies,
            locale = Locale.US,
            categoryDisplayNames = displayNames,
        )
        assertEquals("Living › Travel (Bus pass)", templateUi.name)
        assertEquals("Wallet · Living › Travel · Bus pass", templateUi.subtitle)

        val vacationSplit = commuteEntry.copy(
            transaction = Transaction(
                id = TransactionId(31),
                parentId = TransactionId(30),
                fromAccountId = AccountId(1),
                fromAmount = Amount(-15_000),
                categoryId = funTravelId,
                datetime = timestamp,
            ),
            category = BlotterEntry.Companion.Category("Travel", CategoryId(12), CategoryType.EXPENSE),
        )
        val detailsUi = BlotterTransactionDetails(
            entry = commuteEntry,
            splits = listOf(vacationSplit),
            attributes = emptyList(),
        ).toTransactionInfoUiModel(
            currencies = currencies,
            locale = Locale.US,
            categoryDisplayNames = displayNames,
        )
        assertEquals("Living › Travel", detailsUi.headerTitle)
        assertEquals("Fun › Travel", detailsUi.splits.single().label)
    }

    @Test
    fun `buildBlotterRowTitle styles category, payee, note, split, and transfer without separators`() {
        val categoryColor = Color(0xFF111111)
        val payeeColor = Color(0xFF006399)
        val noteColor = Color(0xFF666666)
        val timestamp = Instant.fromEpochMilliseconds(1_763_683_200_000L)

        fun item(
            kind: TransactionEntryKind = TransactionEntryKind.EXPENSE,
            title: String = "",
            category: String? = null,
            payee: String? = null,
            note: String? = null,
        ) = BlotterListItemUiModel(
            id = TransactionId(1),
            accountTitle = "Wallet",
            title = title,
            kind = kind,
            status = TransactionStatus.CLEARED,
            datetime = timestamp,
            formattedAmount = "-10.00 €",
            amountTone = BlotterAmountTone.NEGATIVE,
            formattedBalance = null,
            categoryTitle = category,
            payeeTitle = payee,
            note = note,
        )

        fun render(item: BlotterListItemUiModel) = buildBlotterRowTitle(
            item = item,
            categoryColor = categoryColor,
            payeeColor = payeeColor,
            noteColor = noteColor,
            splitFallback = "Split transaction",
            noCategoryFallback = "No category",
        )

        fun spanColors(annotated: androidx.compose.ui.text.AnnotatedString): List<Pair<String, Color>> =
            annotated.spanStyles.map { range ->
                annotated.text.substring(range.start, range.end) to range.item.color
            }

        val fullRegular = render(item(category = "Food", payee = "Bistro", note = "Lunch"))
        assertEquals("Food Bistro Lunch", fullRegular.text)
        assertEquals(
            listOf("Food" to categoryColor, "Bistro" to payeeColor, "Lunch" to noteColor),
            spanColors(fullRegular),
        )

        val categoryAndNote = render(item(category = "Food", note = "Lunch"))
        assertEquals("Food Lunch", categoryAndNote.text)
        assertEquals(
            listOf("Food" to categoryColor, "Lunch" to noteColor),
            spanColors(categoryAndNote),
        )

        val payeeAndNote = render(item(payee = "Bistro", note = "Lunch"))
        assertEquals("Bistro Lunch", payeeAndNote.text)
        assertEquals(
            listOf("Bistro" to payeeColor, "Lunch" to noteColor),
            spanColors(payeeAndNote),
        )

        val emptyRegular = render(item())
        assertEquals("No category", emptyRegular.text)
        assertEquals(listOf("No category" to noteColor), spanColors(emptyRegular))

        val fullSplit = render(item(kind = TransactionEntryKind.SPLIT, payee = "Superstore", note = "Household"))
        assertEquals("[Superstore...] Household", fullSplit.text)
        assertEquals(
            listOf(
                "[" to categoryColor,
                "Superstore" to payeeColor,
                "...]" to categoryColor,
                "Household" to noteColor,
            ),
            spanColors(fullSplit),
        )

        val noteOnlySplit = render(item(kind = TransactionEntryKind.SPLIT, note = "Household"))
        assertEquals("[...] Household", noteOnlySplit.text)
        assertEquals(
            listOf("[...]" to categoryColor, "Household" to noteColor),
            spanColors(noteOnlySplit),
        )

        val emptySplit = render(item(kind = TransactionEntryKind.SPLIT))
        assertEquals("Split transaction", emptySplit.text)
        assertEquals(listOf("Split transaction" to categoryColor), spanColors(emptySplit))

        val transfer = render(item(kind = TransactionEntryKind.TRANSFER, title = "Checking » Savings"))
        assertEquals("Checking » Savings", transfer.text)
        assertEquals(listOf("Checking » Savings" to categoryColor), spanColors(transfer))
    }

    @Test
    fun `buildBlotterFilterOptions flags parent categories with hasChildren`() {
        val options = buildBlotterFilterOptions(
            accounts = emptyList(),
            currencies = emptyList(),
            categories = listOf(
                Category(id = CategoryId(1), title = "Food", parentId = null, type = CategoryType.EXPENSE),
                Category(id = CategoryId(2), title = "Groceries", parentId = CategoryId(1), type = CategoryType.EXPENSE),
                Category(id = CategoryId(3), title = "Salary", parentId = null, type = CategoryType.INCOME),
            ),
            payees = emptyList(),
            tags = emptyList(),
        )

        val hasChildrenById = options.categories.associate { it.id to it.hasChildren }
        assertEquals(
            mapOf(
                CategoryId(1) to true,
                CategoryId(2) to false,
                CategoryId(3) to false,
            ),
            hasChildrenById,
        )
    }

    @Test
    fun `computeTodayJumpIndex returns null without leading items before today and clamps to last row`() {
        assertNull(computeTodayJumpIndex(itemsBeforeTodayCount = 0, totalItemCount = 10))
        assertNull(computeTodayJumpIndex(itemsBeforeTodayCount = -1, totalItemCount = 10))
        assertNull(computeTodayJumpIndex(itemsBeforeTodayCount = 3, totalItemCount = 0))
        assertEquals(3, computeTodayJumpIndex(itemsBeforeTodayCount = 3, totalItemCount = 10))
        // All matching rows precede the today anchor -> clamp to the nearest item (last index)
        assertEquals(4, computeTodayJumpIndex(itemsBeforeTodayCount = 5, totalItemCount = 5))
        assertEquals(4, computeTodayJumpIndex(itemsBeforeTodayCount = 8, totalItemCount = 5))
    }

    @Test
    fun `shouldShowGoToTodayButton hides when absent, aligned at target, or target below is unreachable`() {
        // No future transactions
        assertFalse(
            shouldShowGoToTodayButton(
                todayJumpIndex = null,
                firstVisibleItemIndex = 0,
                firstVisibleItemScrollOffset = 0,
                canScrollForward = true,
            ),
        )

        // At top above target with scrollable list -> visible
        assertTrue(
            shouldShowGoToTodayButton(
                todayJumpIndex = 3,
                firstVisibleItemIndex = 0,
                firstVisibleItemScrollOffset = 0,
                canScrollForward = true,
            ),
        )

        // Already scrolled directly to target at offset 0 -> hidden
        assertFalse(
            shouldShowGoToTodayButton(
                todayJumpIndex = 3,
                firstVisibleItemIndex = 3,
                firstVisibleItemScrollOffset = 0,
                canScrollForward = true,
            ),
        )

        // Slightly scrolled past target within the same row -> visible to snap back
        assertTrue(
            shouldShowGoToTodayButton(
                todayJumpIndex = 3,
                firstVisibleItemIndex = 3,
                firstVisibleItemScrollOffset = 24,
                canScrollForward = true,
            ),
        )

        // Scrolled far below target -> visible even at the very bottom so user can jump back up
        assertTrue(
            shouldShowGoToTodayButton(
                todayJumpIndex = 3,
                firstVisibleItemIndex = 20,
                firstVisibleItemScrollOffset = 0,
                canScrollForward = false,
            ),
        )

        // List too short to scroll or already at bottom with target below firstVisibleItem -> hidden
        assertFalse(
            shouldShowGoToTodayButton(
                todayJumpIndex = 3,
                firstVisibleItemIndex = 0,
                firstVisibleItemScrollOffset = 0,
                canScrollForward = false,
            ),
        )
        assertFalse(
            shouldShowGoToTodayButton(
                todayJumpIndex = 15,
                firstVisibleItemIndex = 7,
                firstVisibleItemScrollOffset = 0,
                canScrollForward = false,
            ),
        )

        // Before LazyColumn has measured its first layout, do not suppress the button yet
        assertTrue(
            shouldShowGoToTodayButton(
                todayJumpIndex = 3,
                firstVisibleItemIndex = 0,
                firstVisibleItemScrollOffset = 0,
                canScrollForward = false,
                hasMeasuredLayout = false,
            ),
        )
    }
}
