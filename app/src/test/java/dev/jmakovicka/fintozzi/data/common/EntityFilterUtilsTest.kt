package dev.jmakovicka.fintozzi.data.common

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class EntityFilterUtilsTest {

    private val epoch = Instant.fromEpochMilliseconds(0)

    private fun account(
        id: Long,
        title: String,
        isActive: Boolean = true,
        sortOrder: Int = 0,
    ) = Account(
        id = AccountId(id),
        title = title,
        creationDatetime = epoch,
        currencyId = CurrencyId(1),
        isActive = isActive,
        sortOrder = sortOrder,
    )

    @Test
    fun `ACCOUNT_COMPARATOR sorts active first then sortOrder descending then title ascending`() {
        val accounts = listOf(
            account(id = 1, title = "Beta", isActive = true, sortOrder = 5),
            account(id = 2, title = "Alpha", isActive = true, sortOrder = 5),
            account(id = 3, title = "Gamma", isActive = true, sortOrder = 10),
            account(id = 4, title = "Archived", isActive = false, sortOrder = 99),
        )

        val sortedIds = accounts.sortedWith(EntityFilterUtils.ACCOUNT_COMPARATOR).map { it.id }
        assertEquals(listOf(AccountId(3), AccountId(2), AccountId(1), AccountId(4)), sortedIds)
    }

    @Test
    fun `filterVisibleAccounts keeps active and pinned accounts`() {
        val accounts = listOf(
            account(id = 1, title = "Active", isActive = true),
            account(id = 2, title = "Closed Pinned", isActive = false),
            account(id = 3, title = "Closed Hidden", isActive = false),
        )

        val visible = EntityFilterUtils.filterVisibleAccounts(accounts, pinnedIds = setOf(AccountId(2)))
        assertEquals(listOf(AccountId(1), AccountId(2)), visible.map { it.id })
    }

    @Test
    fun `filterVisibleTags keeps active and pinned tags and sorts alphabetically`() {
        val tags = listOf(
            Tag(id = TagId(1), title = "Zeta", isActive = true),
            Tag(id = TagId(2), title = "Alpha", isActive = false),
            Tag(id = TagId(3), title = "Hidden", isActive = false),
        )

        val visible = EntityFilterUtils
            .filterVisibleTags(tags, pinnedIds = setOf(TagId(2)))
            .sortedWith(EntityFilterUtils.TAG_COMPARATOR)
        assertEquals(listOf(TagId(2), TagId(1)), visible.map { it.id })
    }
}
