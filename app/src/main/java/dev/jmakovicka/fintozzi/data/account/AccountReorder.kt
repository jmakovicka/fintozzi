package dev.jmakovicka.fintozzi.data.account

import dev.jmakovicka.fintozzi.db.entities.AccountId

/**
 * Pure domain helpers for drag-and-drop account reordering.
 *
 * Accounts in Fintozzi are ordered by [dev.jmakovicka.fintozzi.data.common.EntityFilterUtils.ACCOUNT_COMPARATOR]:
 * active accounts first (`isActive` descending), then `sortOrder` **descending** (higher value
 * appears first), then `title` ascending. Reordering therefore constrains moves within the same
 * active/closed group and persists descending positive sort-order values (`N, N-1, ..., 1`).
 */
object AccountReorder {

    /**
     * Returns `true` when at least one group (active or closed) contains 2 or more accounts
     * that can meaningfully change relative order.
     */
    fun canReorder(isActiveFlags: List<Boolean>): Boolean {
        var activeCount = 0
        var closedCount = 0
        for (isActive in isActiveFlags) {
            if (isActive) {
                activeCount++
                if (activeCount >= 2) return true
            } else {
                closedCount++
                if (closedCount >= 2) return true
            }
        }
        return false
    }

    /**
     * Moves the item at [fromIndex] to [toIndex] if both indices are in bounds, distinct, and
     * belong to the same group according to [groupOf]. Otherwise returns [items] unchanged.
     */
    fun <T> moveWithinGroup(
        items: List<T>,
        fromIndex: Int,
        toIndex: Int,
        groupOf: (T) -> Boolean,
    ): List<T> {
        if (fromIndex == toIndex) return items
        if (fromIndex !in items.indices || toIndex !in items.indices) return items
        if (groupOf(items[fromIndex]) != groupOf(items[toIndex])) return items
        val mutable = items.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        return mutable
    }

    /**
     * Assigns strictly positive descending `sortOrder` values (`size, size - 1, ..., 1`) so
     * sorting by `sortOrder` descending preserves [orderedAccountIds] top-to-bottom, while
     * newly created accounts with default `sortOrder = 0` naturally sort to the bottom.
     */
    fun computeSortOrders(orderedAccountIds: List<AccountId>): Map<AccountId, Int> {
        val distinctIds = orderedAccountIds.distinct()
        val total = distinctIds.size
        return buildMap(total) {
            distinctIds.forEachIndexed { index, accountId ->
                put(accountId, total - index)
            }
        }
    }

    /**
     * Returns `true` when [currentIds] differs in order or membership from [initialIds].
     */
    fun hasOrderChanged(
        initialIds: List<AccountId>,
        currentIds: List<AccountId>,
    ): Boolean = initialIds != currentIds
}
