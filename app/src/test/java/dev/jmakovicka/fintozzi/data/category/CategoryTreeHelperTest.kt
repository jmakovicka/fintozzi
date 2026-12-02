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
    fun canReorderChecksWhetherAnySiblingGroupHasAtLeastTwoItems() {
        assertFalse(CategoryTreeHelper.canReorder(emptyList()))
        assertFalse(CategoryTreeHelper.canReorder(listOf(food)))
        // Single linear chain: Food -> Groceries -> Organic (each parent has 1 child)
        assertFalse(CategoryTreeHelper.canReorder(listOf(food, groceries, organic)))
        // Nested siblings under single root: Food -> (Groceries, Dining)
        assertTrue(CategoryTreeHelper.canReorder(listOf(food, groceries, dining)))
        // Multiple roots
        assertTrue(CategoryTreeHelper.canReorder(listOf(food, salary)))
    }

    @Test
    fun hierarchyBoundsAndParentResolutionWorkAcrossNestedSubtrees() {
        val visible = CategoryTreeHelper.buildVisibleHierarchy(
            categories = all,
            expandedIds = setOf(food.id, groceries.id),
        )
        // Order: 0:Food, 1:Groceries, 2:Organic, 3:Dining, 4:Salary, 5:Transport
        assertEquals(
            listOf(food.id, groceries.id, organic.id, dining.id, salary.id, transport.id),
            visible.map { it.category.id },
        )

        assertEquals(0..3, CategoryTreeHelper.subtreeBounds(visible, 0))
        assertEquals(1..2, CategoryTreeHelper.subtreeBounds(visible, 1))
        assertEquals(2..2, CategoryTreeHelper.subtreeBounds(visible, 2))
        assertEquals(0..5, CategoryTreeHelper.siblingGroupBounds(visible, 0))
        assertEquals(1..3, CategoryTreeHelper.siblingGroupBounds(visible, 1))
        assertEquals(2..2, CategoryTreeHelper.siblingGroupBounds(visible, 2))

        // From Salary (index 4, depth 0), adjacent index 3 (Dining, depth 1) belongs to Food's block 0..3
        assertEquals(0..3, CategoryTreeHelper.siblingSubtreeBlockBounds(visible, 4, 3))
        // From Dining (index 3, depth 1), adjacent index 2 (Organic, depth 2) belongs to Groceries' block 1..2
        assertEquals(1..2, CategoryTreeHelper.siblingSubtreeBlockBounds(visible, 3, 2))

        assertNull(CategoryTreeHelper.effectiveParentIdAt(visible, 0))
        assertEquals(food.id, CategoryTreeHelper.effectiveParentIdAt(visible, 1))
        assertEquals(groceries.id, CategoryTreeHelper.effectiveParentIdAt(visible, 2))
        assertEquals(food.id, CategoryTreeHelper.effectiveParentIdAt(visible, 3))

        assertEquals(listOf(food.id, salary.id, transport.id), CategoryTreeHelper.siblingIdsAt(visible, 4))
        assertEquals(listOf(groceries.id, dining.id), CategoryTreeHelper.siblingIdsAt(visible, 3))
    }

    @Test
    fun collapseSubtreeAndMoveVisibleNodeWithinSiblingsHandleBlocksAndBounds() {
        val visible = CategoryTreeHelper.buildVisibleHierarchy(
            categories = all,
            expandedIds = setOf(food.id, groceries.id),
        )
        // Collapse Food (index 0) during drag: [Food, Salary, Transport]
        val collapsedFood = CategoryTreeHelper.collapseSubtreeInVisibleNodes(visible, 0)
        assertEquals(listOf(food.id, salary.id, transport.id), collapsedFood.map { it.category.id })
        assertFalse(collapsedFood[0].isExpanded)

        // Move Salary (index 4) up past Food's expanded block (0..3) -> [Salary, Food, Groceries, Organic, Dining, Transport]
        val salaryUp = CategoryTreeHelper.moveVisibleNodeWithinSiblings(visible, fromIndex = 4, toIndex = 3)
        assertEquals(
            listOf(salary.id, food.id, groceries.id, organic.id, dining.id, transport.id),
            salaryUp.map { it.category.id },
        )
        assertEquals(0, salaryUp[0].siblingIndex)
        assertEquals(1, salaryUp[1].siblingIndex)
        assertEquals(2, salaryUp[5].siblingIndex)

        // Move Dining (index 3) up past Groceries+Organic (1..2) within Food -> [Food, Dining, Groceries, Organic, Salary, Transport]
        val diningUp = CategoryTreeHelper.moveVisibleNodeWithinSiblings(visible, fromIndex = 3, toIndex = 2)
        assertEquals(
            listOf(food.id, dining.id, groceries.id, organic.id, salary.id, transport.id),
            diningUp.map { it.category.id },
        )
        assertEquals(0, diningUp[1].siblingIndex)
        assertEquals(1, diningUp[2].siblingIndex)

        // Moving Dining outside its sibling group (to Salary at index 4) is a no-op
        assertEquals(visible, CategoryTreeHelper.moveVisibleNodeWithinSiblings(visible, fromIndex = 3, toIndex = 4))

        // Moving an expanded node (Food, 0..3) down past Salary (index 4) keeps its subtree attached
        val foodDown = CategoryTreeHelper.moveVisibleNodeWithinSiblings(visible, fromIndex = 0, toIndex = 4)
        assertEquals(
            listOf(salary.id, food.id, groceries.id, organic.id, dining.id, transport.id),
            foodDown.map { it.category.id },
        )
    }

    @Test
    fun applyOptimisticSiblingOrdersReordersRootAndNestedGroupsPreservingSubtrees() {
        val visible = CategoryTreeHelper.buildVisibleHierarchy(
            categories = all,
            expandedIds = setOf(food.id, groceries.id),
        )
        val reordered = CategoryTreeHelper.applyOptimisticSiblingOrders(
            nodes = visible,
            pendingOrders = mapOf(
                food.id to listOf(dining.id, groceries.id),
                null to listOf(transport.id, food.id, salary.id),
            ),
        )
        assertEquals(
            listOf(transport.id, food.id, dining.id, groceries.id, organic.id, salary.id),
            reordered.map { it.category.id },
        )
        assertEquals(0, reordered[0].siblingIndex)
        assertEquals(1, reordered[1].siblingIndex)
        assertEquals(0, reordered[2].siblingIndex)
        assertEquals(1, reordered[3].siblingIndex)
        assertEquals(2, reordered[5].siblingIndex)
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

    @Test
    fun buildDisambiguatedNamesReturnsPlainTitlesWhenAllNamesAreUnique() {
        assertTrue(CategoryTreeHelper.buildDisambiguatedNames(emptyList()).isEmpty())

        val names = CategoryTreeHelper.buildDisambiguatedNames(all)
        assertEquals("Food", names[food.id])
        assertEquals("Groceries", names[groceries.id])
        assertEquals("Organic", names[organic.id])
        assertEquals("Dining", names[dining.id])
        assertEquals("Salary", names[salary.id])
        assertEquals("Transport", names[transport.id])
    }

    @Test
    fun buildDisambiguatedNamesAddsImmediateParentForDuplicateSubcategories() {
        val living = Category(id = CategoryId(10), title = "Living")
        val livingTravel = Category(id = CategoryId(11), title = "Travel", parentId = living.id)
        val funRoot = Category(id = CategoryId(12), title = "Fun")
        val funTravel = Category(id = CategoryId(13), title = "Travel", parentId = funRoot.id)
        val groceriesOnly = Category(id = CategoryId(14), title = "Groceries", parentId = living.id)

        val names = CategoryTreeHelper.buildDisambiguatedNames(
            listOf(living, livingTravel, funRoot, funTravel, groceriesOnly),
        )
        assertEquals("Living", names[living.id])
        assertEquals("Living › Travel", names[livingTravel.id])
        assertEquals("Fun", names[funRoot.id])
        assertEquals("Fun › Travel", names[funTravel.id])
        assertEquals("Groceries", names[groceriesOnly.id])
    }

    @Test
    fun buildDisambiguatedNamesUsesMinimumAncestorsForMultiLevelAndPartialCollisions() {
        val personal = Category(id = CategoryId(20), title = "Personal")
        val personalTransport = Category(id = CategoryId(21), title = "Transport", parentId = personal.id)
        val personalFuel = Category(id = CategoryId(22), title = "Fuel", parentId = personalTransport.id)

        val business = Category(id = CategoryId(23), title = "Business")
        val businessTransport = Category(id = CategoryId(24), title = "Transport", parentId = business.id)
        val businessFuel = Category(id = CategoryId(25), title = "Fuel", parentId = businessTransport.id)

        val living = Category(id = CategoryId(26), title = "Living")
        val livingHome = Category(id = CategoryId(27), title = "Home", parentId = living.id)
        val homeFuel = Category(id = CategoryId(28), title = "Fuel", parentId = livingHome.id)

        val names = CategoryTreeHelper.buildDisambiguatedNames(
            listOf(
                personal,
                personalTransport,
                personalFuel,
                business,
                businessTransport,
                businessFuel,
                living,
                livingHome,
                homeFuel,
            ),
        )

        // Personal & Business Transport collide at 1 level -> need 1 parent
        assertEquals("Personal › Transport", names[personalTransport.id])
        assertEquals("Business › Transport", names[businessTransport.id])

        // Personal & Business Fuel collide at 2 levels ("Transport › Fuel") -> need 2 parents
        assertEquals("Personal › Transport › Fuel", names[personalFuel.id])
        assertEquals("Business › Transport › Fuel", names[businessFuel.id])

        // Home Fuel is already unique at 1 parent -> must NOT include "Living"
        assertEquals("Home › Fuel", names[homeFuel.id])
        assertEquals("Home", names[livingHome.id])
    }

    @Test
    fun buildDisambiguatedNamesHandlesRootVsChildCaseSensitivityShorterPathsDuplicateSiblingsAndCycles() {
        // Root vs child with case/whitespace differences
        val rootTravel = Category(id = CategoryId(30), title = "Travel")
        val funRoot = Category(id = CategoryId(31), title = "Fun")
        val childTravel = Category(id = CategoryId(32), title = " travel ", parentId = funRoot.id)

        val rootVsChild = CategoryTreeHelper.buildDisambiguatedNames(listOf(rootTravel, funRoot, childTravel))
        assertEquals("Travel", rootVsChild[rootTravel.id])
        assertEquals("Fun ›  travel ", rootVsChild[childTravel.id])

        // Shorter path colliding with deeper path
        val shortTransport = Category(id = CategoryId(40), title = "Transport")
        val shortFuel = Category(id = CategoryId(41), title = "Fuel", parentId = shortTransport.id)
        val work = Category(id = CategoryId(42), title = "Work")
        val workTransport = Category(id = CategoryId(43), title = "Transport", parentId = work.id)
        val workFuel = Category(id = CategoryId(44), title = "Fuel", parentId = workTransport.id)

        val shortVsDeep = CategoryTreeHelper.buildDisambiguatedNames(
            listOf(shortTransport, shortFuel, work, workTransport, workFuel),
        )
        assertEquals("Transport › Fuel", shortVsDeep[shortFuel.id])
        assertEquals("Work › Transport › Fuel", shortVsDeep[workFuel.id])

        // Unresolvable identical siblings terminate safely
        val dup1 = Category(id = CategoryId(50), title = "Travel", parentId = funRoot.id)
        val dup2 = Category(id = CategoryId(51), title = "Travel", parentId = funRoot.id)
        val dupNames = CategoryTreeHelper.buildDisambiguatedNames(listOf(funRoot, dup1, dup2))
        assertEquals("Fun › Travel", dupNames[dup1.id])
        assertEquals("Fun › Travel", dupNames[dup2.id])

        // Cycles terminate safely
        val cycleA = Category(id = CategoryId(60), title = "Loop", parentId = CategoryId(61))
        val cycleB = Category(id = CategoryId(61), title = "Loop", parentId = CategoryId(60))
        val cycleNames = CategoryTreeHelper.buildDisambiguatedNames(listOf(cycleA, cycleB))
        assertEquals("Loop › Loop", cycleNames[cycleA.id])
        assertEquals("Loop › Loop", cycleNames[cycleB.id])
    }

    @Test
    fun selectableParentsPopulatesDisambiguatedDisplayTitles() {
        val living = Category(id = CategoryId(10), title = "Living", sortOrder = 0)
        val livingTravel = Category(id = CategoryId(11), title = "Travel", parentId = living.id, sortOrder = 0)
        val funRoot = Category(id = CategoryId(12), title = "Fun", sortOrder = 1)
        val funTravel = Category(id = CategoryId(13), title = "Travel", parentId = funRoot.id, sortOrder = 0)

        val selectable = CategoryTreeHelper.selectableParents(
            categories = listOf(living, livingTravel, funRoot, funTravel),
            editingCategoryId = null,
        )
        assertEquals(
            mapOf(
                living.id to "Living",
                livingTravel.id to "Living › Travel",
                funRoot.id to "Fun",
                funTravel.id to "Fun › Travel",
            ),
            selectable.associate { it.category.id to it.displayTitle },
        )
    }
}
