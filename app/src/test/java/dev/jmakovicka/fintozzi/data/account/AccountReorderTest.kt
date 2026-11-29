package dev.jmakovicka.fintozzi.data.account

import dev.jmakovicka.fintozzi.data.common.EntityFilterUtils
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class AccountReorderTest {

    private data class Item(val label: String, val isActive: Boolean)

    private val created = Instant.fromEpochMilliseconds(1_700_000_000_000L)

    private fun account(
        id: Long,
        title: String,
        isActive: Boolean = true,
        sortOrder: Int = 0,
    ) = Account(
        id = AccountId(id),
        title = title,
        creationDatetime = created,
        currencyId = CurrencyId(1),
        isActive = isActive,
        sortOrder = sortOrder,
    )

    @Test
    fun `canReorder requires at least two accounts in the same active or closed group`() {
        assertFalse(AccountReorder.canReorder(emptyList()))
        assertFalse(AccountReorder.canReorder(listOf(true)))
        assertFalse(AccountReorder.canReorder(listOf(true, false)))
        assertTrue(AccountReorder.canReorder(listOf(true, true)))
        assertTrue(AccountReorder.canReorder(listOf(false, false)))
        assertTrue(AccountReorder.canReorder(listOf(true, false, false)))
    }

    @Test
    fun `moveWithinGroup handles down, up, adjacent, first-to-last, last-to-first, and no-op`() {
        val items = listOf(
            Item("a", true),
            Item("b", true),
            Item("c", true),
            Item("d", true),
        )

        assertEquals(
            listOf("b", "c", "a", "d"),
            AccountReorder.moveWithinGroup(items, 0, 2) { it.isActive }.map { it.label },
        )
        assertEquals(
            listOf("c", "a", "b", "d"),
            AccountReorder.moveWithinGroup(items, 2, 0) { it.isActive }.map { it.label },
        )
        assertEquals(
            listOf("a", "c", "b", "d"),
            AccountReorder.moveWithinGroup(items, 1, 2) { it.isActive }.map { it.label },
        )
        assertEquals(
            listOf("a", "b", "c", "d"),
            AccountReorder.moveWithinGroup(items, 1, 1) { it.isActive }.map { it.label },
        )
        assertEquals(
            listOf("b", "c", "d", "a"),
            AccountReorder.moveWithinGroup(items, 0, 3) { it.isActive }.map { it.label },
        )
        assertEquals(
            listOf("d", "a", "b", "c"),
            AccountReorder.moveWithinGroup(items, 3, 0) { it.isActive }.map { it.label },
        )
    }

    @Test
    fun `moveWithinGroup blocks moves across active and closed groups or out of bounds`() {
        val mixed = listOf(
            Item("active1", true),
            Item("active2", true),
            Item("closed1", false),
            Item("closed2", false),
        )

        // Crossing active <-> closed is rejected
        assertEquals(
            mixed,
            AccountReorder.moveWithinGroup(mixed, 1, 2) { it.isActive },
        )
        assertEquals(
            mixed,
            AccountReorder.moveWithinGroup(mixed, 2, 0) { it.isActive },
        )

        // Out-of-bounds indices are rejected
        assertEquals(
            mixed,
            AccountReorder.moveWithinGroup(mixed, -1, 1) { it.isActive },
        )
        assertEquals(
            mixed,
            AccountReorder.moveWithinGroup(mixed, 0, 99) { it.isActive },
        )

        // Moving within closed group works
        assertEquals(
            listOf("active1", "active2", "closed2", "closed1"),
            AccountReorder.moveWithinGroup(mixed, 2, 3) { it.isActive }.map { it.label },
        )
    }

    @Test
    fun `computeSortOrders assigns descending positive values matching ACCOUNT_COMPARATOR`() {
        val orderedIds = listOf(AccountId(30), AccountId(10), AccountId(20), AccountId(40))
        val sortOrders = AccountReorder.computeSortOrders(orderedIds)

        assertEquals(
            mapOf(
                AccountId(30) to 4,
                AccountId(10) to 3,
                AccountId(20) to 2,
                AccountId(40) to 1,
            ),
            sortOrders,
        )

        // Round-trip through EntityFilterUtils.ACCOUNT_COMPARATOR: active [30, 10], closed [20, 40],
        // plus a newly created active account (sortOrder = 0) which should appear at bottom of active accounts.
        val accounts = listOf(
            account(id = 40, title = "Archive A", isActive = false, sortOrder = sortOrders.getValue(AccountId(40))),
            account(id = 20, title = "Archive Z", isActive = false, sortOrder = sortOrders.getValue(AccountId(20))),
            account(id = 10, title = "Alpha", isActive = true, sortOrder = sortOrders.getValue(AccountId(10))),
            account(id = 30, title = "Zeta", isActive = true, sortOrder = sortOrders.getValue(AccountId(30))),
            account(id = 50, title = "Brand New", isActive = true, sortOrder = 0),
        )

        val sortedIds = accounts.sortedWith(EntityFilterUtils.ACCOUNT_COMPARATOR).map { it.id }
        assertEquals(
            listOf(AccountId(30), AccountId(10), AccountId(50), AccountId(20), AccountId(40)),
            sortedIds,
        )
    }

    @Test
    fun `hasOrderChanged detects order differences`() {
        val initial = listOf(AccountId(1), AccountId(2), AccountId(3))
        assertFalse(AccountReorder.hasOrderChanged(initial, listOf(AccountId(1), AccountId(2), AccountId(3))))
        assertTrue(AccountReorder.hasOrderChanged(initial, listOf(AccountId(2), AccountId(1), AccountId(3))))
    }
}
