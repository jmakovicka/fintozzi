package dev.jmakovicka.fintozzi.data.blotter

import dev.jmakovicka.fintozzi.db.entities.TransactionId

enum class BlotterMassOperation {
    CLEAR,
    RECONCILE,
    DELETE,
}

/**
 * O(1) multi-selection state over a potentially large, paged blotter.
 *
 * Mirrors Financisto's inverted-set representation: when [allSelected] is `false`, [toggledIds]
 * holds the explicitly selected IDs; when [allSelected] is `true`, [toggledIds] holds the
 * explicitly deselected exceptions.
 */
data class BlotterMassSelectionState(
    val allSelected: Boolean = false,
    val toggledIds: Set<TransactionId> = emptySet(),
) {
    fun isSelected(id: TransactionId): Boolean =
        if (allSelected) id !in toggledIds else id in toggledIds

    fun selectedCount(totalCount: Int): Int {
        if (totalCount <= 0) return 0
        return if (allSelected) {
            (totalCount - toggledIds.size).coerceAtLeast(0)
        } else {
            toggledIds.size.coerceAtMost(totalCount)
        }
    }

    fun isAllEffectivelySelected(totalCount: Int): Boolean =
        totalCount > 0 && selectedCount(totalCount) >= totalCount

    fun toggle(id: TransactionId): BlotterMassSelectionState {
        val next = if (id in toggledIds) {
            toggledIds - id
        } else {
            toggledIds + id
        }
        return copy(toggledIds = next)
    }

    fun selectAll(): BlotterMassSelectionState =
        BlotterMassSelectionState(allSelected = true, toggledIds = emptySet())

    fun clear(): BlotterMassSelectionState = EMPTY

    fun resolveSelectedIds(allMatchingIds: List<TransactionId>): List<TransactionId> =
        if (allSelected) {
            allMatchingIds.filter { it !in toggledIds }
        } else if (toggledIds.isEmpty()) {
            emptyList()
        } else {
            allMatchingIds.filter { it in toggledIds }
        }

    companion object {
        val EMPTY = BlotterMassSelectionState()
    }
}
