package dev.jmakovicka.fintozzi.data.common

import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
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
    fun `filterVisibleCategories retains ancestors of active and pinned categories`() {
        val rootInactive = Category(id = CategoryId(1), title = "Root", isActive = false)
        val childPinned = Category(id = CategoryId(2), title = "Pinned Child", parentId = CategoryId(1), isActive = false)
        val hiddenSibling = Category(id = CategoryId(3), title = "Hidden", parentId = CategoryId(1), isActive = false)
        val activeParentInactive = Category(id = CategoryId(4), title = "Inactive Parent", isActive = false)
        val activeChild = Category(id = CategoryId(5), title = "Active Child", parentId = CategoryId(4), isActive = true)

        val visible = EntityFilterUtils.filterVisibleCategories(
            allCategories = listOf(rootInactive, childPinned, hiddenSibling, activeParentInactive, activeChild),
            pinnedIds = setOf(CategoryId(2)),
        )

        assertEquals(
            listOf(CategoryId(1), CategoryId(2), CategoryId(4), CategoryId(5)),
            visible.map { it.id },
        )
    }

    @Test
    fun `filterVisibleProjects keeps active and pinned projects and sorts by sortOrder ascending`() {
        val projects = listOf(
            Project(id = ProjectId(1), title = "Zeta", isActive = true, sortOrder = 2),
            Project(id = ProjectId(2), title = "Alpha", isActive = false, sortOrder = 1),
            Project(id = ProjectId(3), title = "Hidden", isActive = false, sortOrder = 0),
        )

        val visible = EntityFilterUtils
            .filterVisibleProjects(projects, pinnedIds = setOf(ProjectId(2)))
            .sortedWith(EntityFilterUtils.PROJECT_COMPARATOR)
        assertEquals(listOf(ProjectId(2), ProjectId(1)), visible.map { it.id })
    }
}
