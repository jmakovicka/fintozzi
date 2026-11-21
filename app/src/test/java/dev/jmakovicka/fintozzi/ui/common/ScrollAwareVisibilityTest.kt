package dev.jmakovicka.fintozzi.ui.common

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScrollAwareVisibilityTest {

    @Test
    fun `hides on downward scroll past threshold and reveals on upward scroll`() {
        val state = ScrollAwareVisibilityState(initialVisible = true, thresholdPx = 24f)

        // Small downward jitter below threshold stays visible
        state.onScrollDelta(-10f)
        assertTrue(state.isVisible)

        // Crossing downward threshold hides controls
        state.onScrollDelta(-15f)
        assertFalse(state.isVisible)

        // Small upward jitter below threshold stays hidden
        state.onScrollDelta(12f)
        assertFalse(state.isVisible)

        // Crossing upward threshold reveals controls
        state.onScrollDelta(14f)
        assertTrue(state.isVisible)
    }

    @Test
    fun `direction reversal resets accumulated delta`() {
        val state = ScrollAwareVisibilityState(initialVisible = true, thresholdPx = 24f)

        state.onScrollDelta(-20f)
        // Reversing resets accumulator so another -15f does not cross -24f
        state.onScrollDelta(5f)
        state.onScrollDelta(-15f)
        assertTrue(state.isVisible)

        state.onScrollDelta(-10f)
        assertFalse(state.isVisible)
    }

    @Test
    fun `nestedScrollConnection ignores unconsumed scroll and responds to consumed scroll`() {
        val state = ScrollAwareVisibilityState(initialVisible = true, thresholdPx = 20f)

        // Unconsumed overscroll / non-scrollable list: consumed == Zero
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset.Zero,
            available = Offset(0f, -100f),
            source = NestedScrollSource.UserInput,
        )
        assertTrue(state.isVisible)

        // Real downward scroll consumed by list
        state.nestedScrollConnection.onPostScroll(
            consumed = Offset(0f, -25f),
            available = Offset.Zero,
            source = NestedScrollSource.UserInput,
        )
        assertFalse(state.isVisible)

        // Explicit show() restores visibility (e.g., when list returns to top)
        state.show()
        assertTrue(state.isVisible)
    }
}
