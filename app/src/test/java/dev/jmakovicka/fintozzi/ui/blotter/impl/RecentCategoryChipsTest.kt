package dev.jmakovicka.fintozzi.ui.blotter.impl

import dev.jmakovicka.fintozzi.data.blotter.CategoryTreeNode
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RecentCategoryChipsTest {

    private fun node(
        id: Long,
        title: String,
        displayTitle: String = title,
        type: CategoryType = CategoryType.EXPENSE,
    ): CategoryTreeNode = CategoryTreeNode(
        category = Category(id = CategoryId(id), title = title, type = type),
        depth = if (displayTitle == title) 0 else 1,
        displayTitle = displayTitle,
    )

    @Test
    fun `preserves order, deduplicates ids, and drops missing categories`() {
        val nodes = listOf(
            node(1, "Food"),
            node(2, "Groceries", "Food : Groceries"),
            node(3, "Salary", type = CategoryType.INCOME),
        )

        val chips = buildRecentCategoryChips(
            recentCategoryIds = listOf(
                CategoryId(3),
                CategoryId(99),
                CategoryId(2),
                CategoryId(3),
            ),
            items = nodes,
            idOf = { it.category.id },
            titleOf = { it.category.title },
            displayTitleOf = { it.displayTitle },
            typeOf = { it.category.type },
        )

        assertEquals(
            listOf(
                RecentCategoryChipModel(CategoryId(3), "Salary", CategoryType.INCOME),
                RecentCategoryChipModel(CategoryId(2), "Groceries", CategoryType.EXPENSE),
            ),
            chips,
        )
    }

    @Test
    fun `disambiguates duplicate short titles with displayTitle`() {
        val nodes = listOf(
            node(10, "Maintenance", "Car : Maintenance"),
            node(11, "maintenance", "Home : maintenance"),
            node(12, "Groceries", "Food : Groceries"),
        )

        val chips = buildRecentCategoryChips(
            recentCategoryIds = listOf(CategoryId(10), CategoryId(12), CategoryId(11)),
            items = nodes,
            idOf = { it.category.id },
            titleOf = { it.category.title },
            displayTitleOf = { it.displayTitle },
            typeOf = { it.category.type },
        )

        assertEquals(
            listOf(
                RecentCategoryChipModel(CategoryId(10), "Car : Maintenance", CategoryType.EXPENSE),
                RecentCategoryChipModel(CategoryId(12), "Groceries", CategoryType.EXPENSE),
                RecentCategoryChipModel(CategoryId(11), "Home : maintenance", CategoryType.EXPENSE),
            ),
            chips,
        )
    }

    @Test
    fun `returns empty when recent ids or items are empty`() {
        val nodes = listOf(node(1, "Food"))
        assertTrue(
            buildRecentCategoryChips(
                recentCategoryIds = emptyList(),
                items = nodes,
                idOf = { it.category.id },
                titleOf = { it.category.title },
                displayTitleOf = { it.displayTitle },
                typeOf = { it.category.type },
            ).isEmpty(),
        )
        assertTrue(
            buildRecentCategoryChips(
                recentCategoryIds = listOf(CategoryId(1)),
                items = emptyList<CategoryTreeNode>(),
                idOf = { it.category.id },
                titleOf = { it.category.title },
                displayTitleOf = { it.displayTitle },
                typeOf = { it.category.type },
            ).isEmpty(),
        )
    }
}
