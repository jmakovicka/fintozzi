package dev.jmakovicka.fintozzi.data.blotter

import dev.jmakovicka.fintozzi.db.entities.TransactionId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BlotterMassOperationsTest {

    private val id1 = TransactionId(1L)
    private val id2 = TransactionId(2L)
    private val id3 = TransactionId(3L)
    private val allIds = listOf(id1, id2, id3)

    @Test
    fun `empty state selects nothing`() {
        val state = BlotterMassSelectionState.EMPTY
        assertFalse(state.isSelected(id1))
        assertEquals(0, state.selectedCount(3))
        assertFalse(state.isAllEffectivelySelected(3))
        assertEquals(emptyList<TransactionId>(), state.resolveSelectedIds(allIds))
    }

    @Test
    fun `toggling individual items tracks count and effective all selected`() {
        var state = BlotterMassSelectionState.EMPTY
            .toggle(id1)
            .toggle(id3)

        assertTrue(state.isSelected(id1))
        assertFalse(state.isSelected(id2))
        assertTrue(state.isSelected(id3))
        assertEquals(2, state.selectedCount(3))
        assertFalse(state.isAllEffectivelySelected(3))
        assertEquals(listOf(id1, id3), state.resolveSelectedIds(allIds))

        state = state.toggle(id2)
        assertEquals(3, state.selectedCount(3))
        assertTrue(state.isAllEffectivelySelected(3))
        assertEquals(allIds, state.resolveSelectedIds(allIds))

        state = state.toggle(id1)
        assertFalse(state.isSelected(id1))
        assertEquals(2, state.selectedCount(3))
        assertFalse(state.isAllEffectivelySelected(3))
        assertEquals(listOf(id2, id3), state.resolveSelectedIds(allIds))
    }

    @Test
    fun `select all uses inverted set for exclusions`() {
        var state = BlotterMassSelectionState.EMPTY.selectAll()
        assertTrue(state.isSelected(id1))
        assertTrue(state.isSelected(id2))
        assertTrue(state.isSelected(id3))
        assertEquals(3, state.selectedCount(3))
        assertTrue(state.isAllEffectivelySelected(3))
        assertEquals(allIds, state.resolveSelectedIds(allIds))

        // Uncheck one item
        state = state.toggle(id2)
        assertTrue(state.isSelected(id1))
        assertFalse(state.isSelected(id2))
        assertTrue(state.isSelected(id3))
        assertEquals(2, state.selectedCount(3))
        assertFalse(state.isAllEffectivelySelected(3))
        assertEquals(listOf(id1, id3), state.resolveSelectedIds(allIds))

        // Re-check it
        state = state.toggle(id2)
        assertTrue(state.isSelected(id2))
        assertEquals(3, state.selectedCount(3))
        assertTrue(state.isAllEffectivelySelected(3))
        assertEquals(allIds, state.resolveSelectedIds(allIds))

        // Clear resets completely
        state = state.clear()
        assertEquals(BlotterMassSelectionState.EMPTY, state)
        assertEquals(0, state.selectedCount(3))
    }

    @Test
    fun `zero total count clamps counts safely`() {
        val selected = BlotterMassSelectionState.EMPTY.selectAll()
        assertEquals(0, selected.selectedCount(0))
        assertFalse(selected.isAllEffectivelySelected(0))

        val overExcluded = selected.toggle(id1).toggle(id2)
        assertEquals(0, overExcluded.selectedCount(1))
    }
}
