package dev.jmakovicka.fintozzi.ui.common

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * Tracks whether scroll-aware floating bottom controls (such as a FAB and floating total pill)
 * should be visible based on consumed vertical scroll deltas.
 *
 * Attach [nestedScrollConnection] to a parent container wrapping the scrollable list via
 * `Modifier.nestedScroll(state.nestedScrollConnection)`.
 */
@Stable
class ScrollAwareVisibilityState(
    initialVisible: Boolean = true,
    private val thresholdPx: Float = 0f,
) {
    var isVisible: Boolean by mutableStateOf(initialVisible)
        private set

    private var accumulatedDelta: Float = 0f

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            onScrollDelta(consumed.y)
            return Offset.Zero
        }
    }

    internal fun onScrollDelta(deltaY: Float) {
        if (deltaY == 0f) return

        // Reset accumulated drag whenever scroll direction reverses
        if ((deltaY > 0f && accumulatedDelta < 0f) || (deltaY < 0f && accumulatedDelta > 0f)) {
            accumulatedDelta = 0f
        }
        accumulatedDelta += deltaY

        if (accumulatedDelta <= -thresholdPx) {
            isVisible = false
            accumulatedDelta = 0f
        } else if (accumulatedDelta >= thresholdPx) {
            isVisible = true
            accumulatedDelta = 0f
        }
    }

    fun show() {
        isVisible = true
        accumulatedDelta = 0f
    }

    fun hide() {
        isVisible = false
        accumulatedDelta = 0f
    }
}

/**
 * Remembers a [ScrollAwareVisibilityState] that hides floating bottom controls while scrolling
 * down and reveals them when scrolling up or whenever [listState] is at the top of the list.
 */
@Composable
fun rememberScrollAwareVisibilityState(
    listState: LazyListState? = null,
    threshold: Dp = 12.dp,
): ScrollAwareVisibilityState {
    val thresholdPx = with(LocalDensity.current) { threshold.toPx() }
    val state = remember(thresholdPx) {
        ScrollAwareVisibilityState(initialVisible = true, thresholdPx = thresholdPx)
    }

    if (listState != null) {
        LaunchedEffect(listState, state) {
            snapshotFlow { !listState.canScrollBackward }
                .distinctUntilChanged()
                .filter { it }
                .collect { state.show() }
        }
    }

    return state
}
