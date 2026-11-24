package dev.jmakovicka.fintozzi.data.category

import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CategoryTreeHelperTest {

    private val food = Category(id = CategoryId(1), title = "Food", type = CategoryType.EXPENSE, sortOrder = 0)
    private val groceries = Category(
        id = CategoryId(2),
        title = "Groceries",
        parentId = food.id,
        type = CategoryType.EXPENSE,
        sortOrder = 0,
    )
    private val organic = Category(
        id = CategoryId(3),
        title = "Organic",
        parentId = groceries.id,
        type = CategoryType.EXPENSE,
        sortOrder = 0,
    )
    private val dining = Category(
        id = CategoryId(4),
        title = "Dining",
        parentId = food.id,
        type = CategoryType.EXPENSE,
        sortOrder = 1,
    )
    private val salary = Category(id = CategoryId(5), title = "Salary", type = CategoryType.INCOME, sortOrder = 1)
    private val transport = Category(id = CategoryId(6), title = "Transport", type = CategoryType.EXPENSE, sortOrder = 2)

    private val all = listOf(organic, dining, transport, food, salary, groceries)

    @Test
    fun buildVisibleHierarchyRespectsExpandedIdsAndTracksCounts() {
        // Collapsed: only top-level categories in sortOrder
        val collapsed = CategoryTreeHelper.buildVisibleHierarchy(
            categories = all,
            expandedIds = emptySet(),
            attributeNamesByCategory = mapOf(food.id to listOf("Receipt")),
        )
        assertEquals(listOf(food.id, salary.id, transport.id), collapsed.map { it.category.id })
        assertEquals(2, collapsed[0].childCount)
        assertEquals(3, collapsed[0].descendantCount)
        assertEquals(0, collapsed[0].siblingIndex)
        assertEquals(3, collapsed[0].siblingCount)
        assertFalse(collapsed[0].canMoveUp)
        assertTrue(collapsed[0].canMoveDown)
        assertEquals(listOf("Receipt"), collapsed[0].attributeNames)

        // Expand food only: shows groceries and dining, hides organic
        val foodExpanded = CategoryTreeHelper.buildVisibleHierarchy(
            categories = all,
            expandedIds = setOf(food.id),
        )
        assertEquals(
            listOf(
                food.id to 0,
                groceries.id to 1,
                dining.id to 1,
                salary.id to 0,
                transport.id to 0,
            ),
            foodExpanded.map { it.category.id to it.depth },
        )
        assertEquals(1, foodExpanded[1].descendantCount)
        assertFalse(foodExpanded[1].isExpanded)

        // Expand all
        val allExpandable = CategoryTreeHelper.expandableCategoryIds(all)
        assertEquals(setOf(food.id, groceries.id), allExpandable)
        val expanded = CategoryTreeHelper.buildVisibleHierarchy(
            categories = all,
            expandedIds = allExpandable,
        )
        assertEquals(
            listOf(
                food.id to 0,
                groceries.id to 1,
                organic.id to 2,
                dining.id to 1,
                salary.id to 0,
                transport.id to 0,
            ),
            expanded.map { it.category.id to it.depth },
        )
    }

    @Test
    fun collectSubtreeIdsIncludesDescendantsAndHandlesCycles() {
        assertEquals(
            setOf(food.id, groceries.id, dining.id, organic.id),
            CategoryTreeHelper.collectSubtreeIds(food.id, all).toSet(),
        )

        val cycleA = Category(id = CategoryId(10), title = "A", parentId = CategoryId(11))
        val cycleB = Category(id = CategoryId(11), title = "B", parentId = CategoryId(10))
        assertEquals(
            setOf(cycleA.id, cycleB.id),
            CategoryTreeHelper.collectSubtreeIds(cycleA.id, listOf(cycleA, cycleB)).toSet(),
        )
    }

    @Test
    fun selectableParentsExcludesSelfAndDescendants() {
        val forFood = CategoryTreeHelper.selectableParents(all, editingCategoryId = food.id)
        assertEquals(listOf(salary.id, transport.id), forFood.map { it.category.id })

        val forGroceries = CategoryTreeHelper.selectableParents(all, editingCategoryId = groceries.id)
        assertEquals(
            listOf(food.id, dining.id, salary.id, transport.id),
            forGroceries.map { it.category.id },
        )

        val forNew = CategoryTreeHelper.selectableParents(all, editingCategoryId = null)
        assertEquals(all.size, forNew.size)
    }

    @Test
    fun formatCategoryPathBuildsRootToNodeBreadcrumb() {
        assertNull(CategoryTreeHelper.formatCategoryPath(null, all))
        assertEquals("Food", CategoryTreeHelper.formatCategoryPath(food.id, all))
        assertEquals("Food › Groceries › Organic", CategoryTreeHelper.formatCategoryPath(organic.id, all))
        assertNull(CategoryTreeHelper.formatCategoryPath(CategoryId(999), all))
    }

    @Test
    fun inheritedAttributesAggregatesActiveAncestorAttributes() {
        val receipt = Attribute(id = AttributeId(1), type = AttributeType.CHECKBOX, title = "Receipt")
        val store = Attribute(id = AttributeId(2), type = AttributeType.TEXT, title = "Store")
        val inactive = Attribute(
            id = AttributeId(3),
            type = AttributeType.TEXT,
            title = "Legacy",
            isActive = false,
        )
        val links = listOf(
            CategoryAttribute(categoryId = food.id, attributeId = receipt.id),
            CategoryAttribute(categoryId = groceries.id, attributeId = store.id),
            CategoryAttribute(categoryId = groceries.id, attributeId = receipt.id),
            CategoryAttribute(categoryId = groceries.id, attributeId = inactive.id),
        )

        val inheritedForOrganic = CategoryTreeHelper.inheritedAttributes(
            parentId = groceries.id,
            categories = all,
            categoryAttributes = links,
            attributes = listOf(store, receipt, inactive),
        )
        assertEquals(listOf(receipt.id, store.id), inheritedForOrganic.map { it.id })
        assertTrue(
            CategoryTreeHelper.inheritedAttributes(
                parentId = null,
                categories = all,
                categoryAttributes = links,
                attributes = listOf(store, receipt),
            ).isEmpty(),
        )
    }

    @Test
    fun reorderSiblingsSupportsTopUpDownBottomAndNoOps() {
        val roots = listOf(food, salary, transport)

        assertNull(CategoryTreeHelper.reorderSiblings(roots, food.id, CategoryMoveDirection.UP))
        assertNull(CategoryTreeHelper.reorderSiblings(roots, food.id, CategoryMoveDirection.TOP))
        assertNull(CategoryTreeHelper.reorderSiblings(roots, transport.id, CategoryMoveDirection.DOWN))
        assertNull(CategoryTreeHelper.reorderSiblings(roots, transport.id, CategoryMoveDirection.BOTTOM))

        assertEquals(
            listOf(salary.id, food.id, transport.id),
            CategoryTreeHelper.reorderSiblings(roots, food.id, CategoryMoveDirection.DOWN),
        )
        assertEquals(
            listOf(salary.id, transport.id, food.id),
            CategoryTreeHelper.reorderSiblings(roots, food.id, CategoryMoveDirection.BOTTOM),
        )
        assertEquals(
            listOf(transport.id, food.id, salary.id),
            CategoryTreeHelper.reorderSiblings(roots, transport.id, CategoryMoveDirection.TOP),
        )
        assertEquals(
            listOf(food.id, transport.id, salary.id),
            CategoryTreeHelper.reorderSiblings(roots, transport.id, CategoryMoveDirection.UP),
        )
    }

    @Test
    fun sortAllByTitleReindexesEverySiblingGroupAlphabetically() {
        val updates = CategoryTreeHelper.sortAllByTitle(all)
        // Roots: Food (0), Salary (1), Transport (2)
        assertEquals(0, updates[food.id])
        assertEquals(1, updates[salary.id])
        assertEquals(2, updates[transport.id])
        // Children of Food: Dining (0), Groceries (1)
        assertEquals(0, updates[dining.id])
        assertEquals(1, updates[groceries.id])
        // Child of Groceries: Organic (0)
        assertEquals(0, updates[organic.id])
    }
}
