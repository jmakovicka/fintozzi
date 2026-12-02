package dev.jmakovicka.fintozzi.data.category

import dev.jmakovicka.fintozzi.data.blotter.CategoryTreeNode
import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryAttribute
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import java.util.Locale

data class CategoryHierarchyNode(
    val category: Category,
    val depth: Int,
    val childCount: Int,
    val descendantCount: Int,
    val siblingIndex: Int,
    val siblingCount: Int,
    val isExpanded: Boolean,
    val attributeNames: List<String>,
) {
    val hasChildren: Boolean
        get() = childCount > 0

    val canMoveUp: Boolean
        get() = siblingIndex > 0

    val canMoveDown: Boolean
        get() = siblingIndex < siblingCount - 1
}

data class CategoryEditableFields(
    val title: String,
    val parentId: CategoryId?,
    val type: CategoryType,
    val attributeIds: List<AttributeId>,
) {
    fun normalized(): CategoryEditableFields = CategoryEditableFields(
        title = title.trim().take(CategoryTreeHelper.MAX_TITLE_LENGTH),
        parentId = parentId,
        type = type,
        attributeIds = attributeIds.distinct(),
    )
}

/**
 * Pure-Kotlin tree building, flattening, path formatting, inheritance, and sibling reordering
 * helpers for hierarchical [Category] management.
 */
object CategoryTreeHelper {

    const val MAX_TITLE_LENGTH: Int = 100

    val siblingComparator: Comparator<Category> =
        compareBy<Category> { it.sortOrder }
            .thenBy { it.title.lowercase() }
            .thenBy { it.id.value }

    val titleComparator: Comparator<Category> =
        compareBy<Category> { it.title.lowercase() }
            .thenBy { it.id.value }

    /**
     * Groups categories by effective parent ID (treating missing or self-referencing parents as
     * top-level `null`) with each sibling list sorted by [siblingComparator].
     */
    fun groupChildrenByParent(categories: List<Category>): Map<CategoryId?, List<Category>> {
        if (categories.isEmpty()) return emptyMap()
        val byId = categories.associateBy { it.id }
        return categories
            .groupBy { category ->
                val parentId = category.parentId
                if (parentId != null && parentId in byId && parentId != category.id) {
                    parentId
                } else {
                    null
                }
            }
            .mapValues { (_, children) -> children.sortedWith(siblingComparator) }
    }

    /**
     * Returns all category IDs that have at least one direct child.
     */
    fun expandableCategoryIds(categories: List<Category>): Set<CategoryId> {
        val childrenByParent = groupChildrenByParent(categories)
        return childrenByParent.keys.filterNotNullTo(LinkedHashSet())
    }

    /**
     * Returns `true` when at least one sibling group (top-level or under any parent) contains
     * 2 or more categories that can meaningfully change relative order.
     */
    fun canReorder(categories: List<Category>): Boolean =
        groupChildrenByParent(categories).values.any { it.size >= 2 }

    /**
     * Builds the visible pre-order list of [CategoryHierarchyNode]s for [CategoryListScreen],
     * expanding only branches whose IDs are in [expandedIds].
     */
    fun buildVisibleHierarchy(
        categories: List<Category>,
        expandedIds: Set<CategoryId>,
        attributeNamesByCategory: Map<CategoryId, List<String>> = emptyMap(),
    ): List<CategoryHierarchyNode> {
        if (categories.isEmpty()) return emptyList()

        val childrenByParent = groupChildrenByParent(categories)
        val descendantCounts = HashMap<CategoryId, Int>(categories.size)

        fun countDescendants(id: CategoryId, path: MutableSet<CategoryId>): Int {
            descendantCounts[id]?.let { return it }
            if (!path.add(id)) return 0
            val children = childrenByParent[id].orEmpty()
            var total = 0
            for (child in children) {
                total += 1 + countDescendants(child.id, path)
            }
            path.remove(id)
            descendantCounts[id] = total
            return total
        }

        val result = ArrayList<CategoryHierarchyNode>(categories.size)
        val visited = HashSet<CategoryId>(categories.size)

        fun visit(parentId: CategoryId?, depth: Int) {
            val siblings = childrenByParent[parentId].orEmpty()
            siblings.forEachIndexed { index, child ->
                if (!visited.add(child.id)) return@forEachIndexed
                val directChildren = childrenByParent[child.id].orEmpty()
                val isExpanded = directChildren.isNotEmpty() && child.id in expandedIds
                result.add(
                    CategoryHierarchyNode(
                        category = child,
                        depth = depth,
                        childCount = directChildren.size,
                        descendantCount = countDescendants(child.id, HashSet()),
                        siblingIndex = index,
                        siblingCount = siblings.size,
                        isExpanded = isExpanded,
                        attributeNames = attributeNamesByCategory[child.id].orEmpty(),
                    ),
                )
                if (isExpanded) {
                    visit(child.id, depth + 1)
                }
            }
        }

        visit(parentId = null, depth = 0)
        return result
    }

    /**
     * Collects [rootIds] and every descendant category ID in breadth-first order (cycle-safe).
     */
    fun collectSubtreeIds(
        rootIds: Collection<CategoryId>,
        categories: List<Category>,
    ): Set<CategoryId> {
        if (rootIds.isEmpty()) return emptySet()
        val childrenByParent = categories.groupBy { it.parentId }
        val expanded = LinkedHashSet<CategoryId>()
        val queue = ArrayDeque<CategoryId>()

        for (id in rootIds) {
            if (expanded.add(id)) {
                queue.addLast(id)
            }
        }
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            for (child in childrenByParent[current].orEmpty()) {
                if (expanded.add(child.id)) {
                    queue.addLast(child.id)
                }
            }
        }
        return expanded
    }

    /**
     * Collects [rootId] and every descendant category ID (cycle-safe).
     */
    fun collectSubtreeIds(
        rootId: CategoryId,
        categories: List<Category>,
    ): List<CategoryId> = collectSubtreeIds(listOf(rootId), categories).toList()

    /**
     * Flattens [categories] in editor sort order for choosing a parent category, excluding
     * [editingCategoryId] and all of its descendants to prevent hierarchy cycles.
     */
    fun selectableParents(
        categories: List<Category>,
        editingCategoryId: CategoryId?,
    ): List<CategoryTreeNode> {
        if (categories.isEmpty()) return emptyList()
        val excluded = if (editingCategoryId != null) {
            collectSubtreeIds(editingCategoryId, categories).toSet()
        } else {
            emptySet()
        }
        val disambiguatedNames = buildDisambiguatedNames(categories)
        val childrenByParent = groupChildrenByParent(categories)
        val result = ArrayList<CategoryTreeNode>(categories.size)
        val visited = HashSet<CategoryId>(categories.size)

        fun visit(parentId: CategoryId?, depth: Int) {
            for (child in childrenByParent[parentId].orEmpty()) {
                if (child.id in excluded || !visited.add(child.id)) continue
                result.add(
                    CategoryTreeNode(
                        category = child,
                        depth = depth,
                        displayTitle = disambiguatedNames[child.id] ?: child.title,
                    ),
                )
                visit(child.id, depth + 1)
            }
        }

        visit(parentId = null, depth = 0)
        return result
    }

    /**
     * Computes the shortest disambiguated display label for every category in [categories],
     * including the minimum number of ancestor titles (joined with [separator], e.g.,
     * `"Living › Travel"`) needed to distinguish categories that share the same title.
     *
     * Categories whose titles are already unique render as their plain title. If two categories
     * have identical ancestor chains (e.g., duplicate siblings under the same parent), expansion
     * stops once the root is reached. Cycle-safe.
     */
    fun buildDisambiguatedNames(
        categories: List<Category>,
        separator: String = " › ",
    ): Map<CategoryId, String> {
        if (categories.isEmpty()) return emptyMap()

        val byId = LinkedHashMap<CategoryId, Category>(categories.size)
        for (category in categories) {
            byId[category.id] = category
        }

        val chains = HashMap<CategoryId, List<String>>(byId.size)
        val normalizedChains = HashMap<CategoryId, List<String>>(byId.size)
        for ((id, category) in byId) {
            val segments = ArrayList<String>()
            val visited = HashSet<CategoryId>()
            var current: Category? = category
            while (current != null && visited.add(current.id)) {
                segments.add(current.title)
                current = current.parentId?.let { byId[it] }
            }
            val rootToLeaf = segments.asReversed()
            chains[id] = rootToLeaf
            normalizedChains[id] = rootToLeaf.map { it.trim().lowercase(Locale.ROOT) }
        }

        val distinctIds = byId.keys.toList()
        val segmentCounts = HashMap<CategoryId, Int>(distinctIds.size)
        for (id in distinctIds) {
            segmentCounts[id] = 1
        }

        val normalizedSeparator = separator.lowercase(Locale.ROOT)
        fun collisionKey(id: CategoryId): String {
            val norm = normalizedChains.getValue(id)
            val count = segmentCounts.getValue(id)
            return if (count == 1) {
                norm.last()
            } else {
                norm.subList(norm.size - count, norm.size).joinToString(normalizedSeparator)
            }
        }

        while (true) {
            val groups = HashMap<String, MutableList<CategoryId>>(distinctIds.size)
            for (id in distinctIds) {
                val key = collisionKey(id)
                groups.getOrPut(key) { ArrayList(2) }.add(id)
            }

            var expandedAny = false
            for (ids in groups.values) {
                if (ids.size <= 1) continue
                for (id in ids) {
                    val currentCount = segmentCounts.getValue(id)
                    val maxCount = chains.getValue(id).size
                    if (currentCount < maxCount) {
                        segmentCounts[id] = currentCount + 1
                        expandedAny = true
                    }
                }
            }
            if (!expandedAny) break
        }

        val result = LinkedHashMap<CategoryId, String>(distinctIds.size)
        for (id in distinctIds) {
            val chain = chains.getValue(id)
            val count = segmentCounts.getValue(id)
            result[id] = if (count == 1) {
                chain.last()
            } else {
                chain.subList(chain.size - count, chain.size).joinToString(separator)
            }
        }
        return result
    }

    /**
     * Formats the breadcrumb path from root down to [categoryId] (e.g., `"Food › Groceries"`).
     */
    fun formatCategoryPath(
        categoryId: CategoryId?,
        categories: List<Category>,
        separator: String = " › ",
    ): String? {
        if (categoryId == null) return null
        return formatCategoryPath(
            categoryId = categoryId,
            categoriesById = categories.associateBy { it.id },
            separator = separator,
        )
    }

    /**
     * Formats the breadcrumb path from root down to [categoryId] using a prebuilt [categoriesById]
     * lookup map (cycle-safe, O(depth)).
     */
    fun formatCategoryPath(
        categoryId: CategoryId?,
        categoriesById: Map<CategoryId, Category>,
        separator: String = " › ",
    ): String? {
        if (categoryId == null) return null
        val segments = ArrayList<String>()
        val visited = HashSet<CategoryId>()
        var current: CategoryId? = categoryId
        while (current != null && visited.add(current)) {
            val category = categoriesById[current] ?: break
            segments.add(category.title)
            current = category.parentId
        }
        if (segments.isEmpty()) return null
        return segments.asReversed().joinToString(separator)
    }

    /**
     * Resolves all active [Attribute]s inherited from [parentId] and its ancestors (cycle-safe),
     * deduplicated and sorted by `sortOrder` then `title`.
     */
    fun inheritedAttributes(
        parentId: CategoryId?,
        categories: List<Category>,
        categoryAttributes: List<CategoryAttribute>,
        attributes: List<Attribute>,
    ): List<Attribute> {
        if (parentId == null) return emptyList()
        val categoryById = categories.associateBy { it.id }
        val ancestorIds = LinkedHashSet<CategoryId>()
        var current: CategoryId? = parentId
        while (current != null && ancestorIds.add(current)) {
            current = categoryById[current]?.parentId
        }
        val attrIds = LinkedHashSet<AttributeId>()
        for (link in categoryAttributes) {
            if (link.categoryId in ancestorIds) {
                attrIds.add(link.attributeId)
            }
        }
        if (attrIds.isEmpty()) return emptyList()
        val attrById = attributes.associateBy { it.id }
        return attrIds.mapNotNull { attrById[it] }
            .filter { it.isActive }
            .sortedWith(
                compareBy<Attribute> { it.sortOrder }
                    .thenBy { it.title.orEmpty().lowercase() },
            )
    }

    /**
     * Returns the inclusive index range of the node at [index] and all of its currently visible
     * descendants in [nodes].
     */
    fun subtreeBounds(
        nodes: List<CategoryHierarchyNode>,
        index: Int,
    ): IntRange {
        if (index !in nodes.indices) return IntRange.EMPTY
        val baseDepth = nodes[index].depth
        var end = index
        while (end + 1 < nodes.size && nodes[end + 1].depth > baseDepth) {
            end++
        }
        return index..end
    }

    /**
     * Returns the inclusive index range covering all visible siblings of [nodes] at [index]
     * together with their visible descendants.
     */
    fun siblingGroupBounds(
        nodes: List<CategoryHierarchyNode>,
        index: Int,
    ): IntRange {
        if (index !in nodes.indices) return IntRange.EMPTY
        val targetDepth = nodes[index].depth
        var start = index
        while (start > 0 && nodes[start - 1].depth >= targetDepth) {
            start--
        }
        var end = index
        while (end + 1 < nodes.size && nodes[end + 1].depth >= targetDepth) {
            end++
        }
        return start..end
    }

    /**
     * Given a node at [draggedIndex] and an [adjacentIndex] inside its sibling group, returns the
     * inclusive index range of the sibling (at `nodes[draggedIndex].depth`) and all of its visible
     * descendants that owns [adjacentIndex].
     */
    fun siblingSubtreeBlockBounds(
        nodes: List<CategoryHierarchyNode>,
        draggedIndex: Int,
        adjacentIndex: Int,
    ): IntRange {
        if (draggedIndex !in nodes.indices || adjacentIndex !in nodes.indices) return IntRange.EMPTY
        val targetDepth = nodes[draggedIndex].depth
        if (nodes[adjacentIndex].depth < targetDepth) return IntRange.EMPTY

        var start = adjacentIndex
        while (start > 0 && nodes[start].depth > targetDepth) {
            start--
        }
        if (nodes[start].depth != targetDepth) return IntRange.EMPTY

        var end = adjacentIndex
        while (end + 1 < nodes.size && nodes[end + 1].depth > targetDepth) {
            end++
        }
        return start..end
    }

    /**
     * Resolves the effective parent ID of the node at [index] in a visible pre-order list
     * (`null` for top-level categories).
     */
    fun effectiveParentIdAt(
        nodes: List<CategoryHierarchyNode>,
        index: Int,
    ): CategoryId? {
        if (index !in nodes.indices) return null
        val targetDepth = nodes[index].depth
        if (targetDepth == 0) return null
        for (i in (index - 1) downTo 0) {
            if (nodes[i].depth == targetDepth - 1) {
                return nodes[i].category.id
            }
        }
        return null
    }

    /**
     * Returns the ordered sibling IDs (in their current visible order) for the sibling group
     * containing the node at [index].
     */
    fun siblingIdsAt(
        nodes: List<CategoryHierarchyNode>,
        index: Int,
    ): List<CategoryId> {
        val group = siblingGroupBounds(nodes, index)
        if (group.isEmpty()) return emptyList()
        val targetDepth = nodes[index].depth
        return buildList {
            for (i in group) {
                if (nodes[i].depth == targetDepth) {
                    add(nodes[i].category.id)
                }
            }
        }
    }

    /**
     * Collapses the expanded node at [index] in [nodes], removing its currently visible
     * descendants immediately beneath it. Returns [nodes] unchanged if not expanded.
     */
    fun collapseSubtreeInVisibleNodes(
        nodes: List<CategoryHierarchyNode>,
        index: Int,
    ): List<CategoryHierarchyNode> {
        if (index !in nodes.indices || !nodes[index].isExpanded) return nodes
        val subtree = subtreeBounds(nodes, index)
        val result = ArrayList<CategoryHierarchyNode>(nodes.size - (subtree.last - subtree.first))
        for (i in 0 until index) {
            result.add(nodes[i])
        }
        result.add(nodes[index].copy(isExpanded = false))
        for (i in (subtree.last + 1) until nodes.size) {
            result.add(nodes[i])
        }
        return result
    }

    /**
     * Moves the visible subtree rooted at [fromIndex] before or after the sibling block containing
     * [toIndex] within the same sibling group, updating `siblingIndex` metadata for affected
     * siblings. Returns [nodes] unchanged when the move is invalid or a no-op.
     */
    fun moveVisibleNodeWithinSiblings(
        nodes: List<CategoryHierarchyNode>,
        fromIndex: Int,
        toIndex: Int,
    ): List<CategoryHierarchyNode> {
        if (fromIndex !in nodes.indices || toIndex !in nodes.indices) return nodes
        val group = siblingGroupBounds(nodes, fromIndex)
        if (toIndex !in group) return nodes

        val fromBlock = subtreeBounds(nodes, fromIndex)
        if (toIndex in fromBlock) return nodes

        val targetDepth = nodes[fromIndex].depth
        val result = ArrayList<CategoryHierarchyNode>(nodes.size)

        if (toIndex > fromBlock.last) {
            val targetBlock = siblingSubtreeBlockBounds(nodes, fromIndex, toIndex)
            if (targetBlock.isEmpty()) return nodes
            val targetEnd = targetBlock.last
            for (i in 0 until fromBlock.first) result.add(nodes[i])
            for (i in (fromBlock.last + 1)..targetEnd) result.add(nodes[i])
            for (i in fromBlock) result.add(nodes[i])
            for (i in (targetEnd + 1) until nodes.size) result.add(nodes[i])
        } else {
            val targetBlock = siblingSubtreeBlockBounds(nodes, fromIndex, toIndex)
            if (targetBlock.isEmpty()) return nodes
            val targetStart = targetBlock.first
            for (i in 0 until targetStart) result.add(nodes[i])
            for (i in fromBlock) result.add(nodes[i])
            for (i in targetStart until fromBlock.first) result.add(nodes[i])
            for (i in (fromBlock.last + 1) until nodes.size) result.add(nodes[i])
        }

        var siblingOrdinal = 0
        for (i in group) {
            if (result[i].depth == targetDepth) {
                result[i] = result[i].copy(siblingIndex = siblingOrdinal++)
            }
        }
        return result
    }

    /**
     * Reorders visible sibling blocks in [nodes] according to [pendingOrders] (keyed by effective
     * parent ID) so optimistic drag results remain intact until Room emits the persisted order.
     */
    fun applyOptimisticSiblingOrders(
        nodes: List<CategoryHierarchyNode>,
        pendingOrders: Map<CategoryId?, List<CategoryId>>,
    ): List<CategoryHierarchyNode> {
        if (nodes.isEmpty() || pendingOrders.isEmpty()) return nodes
        var current = nodes
        for ((parentId, orderedIds) in pendingOrders) {
            current = applyOptimisticSiblingOrder(current, parentId, orderedIds)
        }
        return current
    }

    private fun applyOptimisticSiblingOrder(
        nodes: List<CategoryHierarchyNode>,
        parentId: CategoryId?,
        orderedIds: List<CategoryId>,
    ): List<CategoryHierarchyNode> {
        val (group, targetDepth) = if (parentId == null) {
            (0..nodes.lastIndex) to 0
        } else {
            val parentIdx = nodes.indexOfFirst { it.category.id == parentId }
            if (parentIdx == -1 || !nodes[parentIdx].isExpanded) return nodes
            val subtree = subtreeBounds(nodes, parentIdx)
            if (subtree.last <= parentIdx) return nodes
            ((parentIdx + 1)..subtree.last) to (nodes[parentIdx].depth + 1)
        }
        if (group.isEmpty()) return nodes

        val blocksById = LinkedHashMap<CategoryId, List<CategoryHierarchyNode>>()
        var cursor = group.first
        while (cursor <= group.last) {
            val block = subtreeBounds(nodes, cursor)
            val head = nodes[cursor]
            if (head.depth == targetDepth) {
                blocksById[head.category.id] = nodes.subList(block.first, block.last + 1)
            }
            cursor = block.last + 1
        }
        if (blocksById.size < 2) return nodes

        val reorderedBlocks = ArrayList<List<CategoryHierarchyNode>>(blocksById.size)
        val placed = HashSet<CategoryId>(blocksById.size)
        for (id in orderedIds) {
            val block = blocksById[id] ?: continue
            if (placed.add(id)) {
                reorderedBlocks.add(block)
            }
        }
        for ((id, block) in blocksById) {
            if (placed.add(id)) {
                reorderedBlocks.add(block)
            }
        }

        val result = ArrayList<CategoryHierarchyNode>(nodes.size)
        for (i in 0 until group.first) result.add(nodes[i])
        reorderedBlocks.forEachIndexed { siblingIdx, block ->
            result.add(block.first().copy(siblingIndex = siblingIdx))
            for (j in 1 until block.size) {
                result.add(block[j])
            }
        }
        for (i in (group.last + 1) until nodes.size) result.add(nodes[i])
        return result
    }

    /**
     * Computes new `sortOrder` values (`0..n-1`) for a sibling list sorted alphabetically by title.
     */
    fun sortSiblingsByTitle(siblings: List<Category>): List<CategoryId> =
        siblings.sortedWith(titleComparator).map { it.id }

    /**
     * Computes new `sortOrder` values (`0..n-1`) for every sibling group in [categories] sorted
     * alphabetically by title.
     */
    fun sortAllByTitle(categories: List<Category>): Map<CategoryId, Int> {
        if (categories.isEmpty()) return emptyMap()
        val childrenByParent = groupChildrenByParent(categories)
        val updates = LinkedHashMap<CategoryId, Int>(categories.size)
        for ((_, siblings) in childrenByParent) {
            siblings.sortedWith(titleComparator).forEachIndexed { index, category ->
                updates[category.id] = index
            }
        }
        return updates
    }
}
