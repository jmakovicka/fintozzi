package dev.jmakovicka.fintozzi.ui.common

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun rememberLazyListReorderDragState(
    lazyListState: LazyListState,
    groupBounds: (index: Int) -> IntRange,
    onDragStart: (key: Long) -> Unit,
    onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    onDragEnd: () -> Unit,
    siblingBlockBounds: (draggedIndex: Int, adjacentIndex: Int) -> IntRange = { _, adjacent ->
        adjacent..adjacent
    },
): LazyListReorderDragState {
    val haptic = LocalHapticFeedback.current
    val overscrollThresholdPx = with(LocalDensity.current) { 64.dp.toPx() }
    val currentGroupBounds by rememberUpdatedState(groupBounds)
    val currentSiblingBlockBounds by rememberUpdatedState(siblingBlockBounds)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    val state = remember(lazyListState, overscrollThresholdPx) {
        LazyListReorderDragState(
            lazyListState = lazyListState,
            haptic = haptic,
            overscrollThresholdPx = overscrollThresholdPx,
            groupBounds = { index -> currentGroupBounds(index) },
            siblingBlockBounds = { draggedIndex, adjacentIndex ->
                currentSiblingBlockBounds(draggedIndex, adjacentIndex)
            },
            onDragStarted = { key -> currentOnDragStart(key) },
            onMove = { from, to -> currentOnMove(from, to) },
            onDragEnd = { currentOnDragEnd() },
        )
    }

    LaunchedEffect(state.draggingItemKey) {
        if (state.draggingItemKey == null) return@LaunchedEffect
        while (state.isDragging) {
            val overscroll = state.computeOverscroll()
            if (overscroll != 0f) {
                lazyListState.scrollBy(overscroll)
                state.checkForSwap()
            }
            withFrameNanos { }
        }
    }

    return state
}

internal class LazyListReorderDragState(
    private val lazyListState: LazyListState,
    private val haptic: HapticFeedback,
    private val overscrollThresholdPx: Float,
    private val groupBounds: (index: Int) -> IntRange,
    private val siblingBlockBounds: (draggedIndex: Int, adjacentIndex: Int) -> IntRange,
    private val onDragStarted: (key: Long) -> Unit,
    private val onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    private val onDragEnd: () -> Unit,
) {
    var draggingItemKey: Long? by mutableStateOf(null)
        private set

    private var draggingItemInitialOffset: Int = 0
    private var draggingItemDraggedDelta: Float by mutableFloatStateOf(0f)

    val isDragging: Boolean
        get() = draggingItemKey != null

    val draggingItemOffset: Float
        get() {
            val currentInfo = currentDraggingItemInfo() ?: return 0f
            val rawTargetTop = draggingItemInitialOffset + draggingItemDraggedDelta
            val clampedTargetTop = clampVisualTopToGroup(currentInfo, rawTargetTop)
            return clampedTargetTop - currentInfo.offset
        }

    fun isDraggingItem(key: Long): Boolean = draggingItemKey == key

    fun onDragStart(key: Long) {
        val info = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return
        draggingItemKey = key
        draggingItemInitialOffset = info.offset
        draggingItemDraggedDelta = 0f
        onDragStarted(key)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun onDrag(dragAmountY: Float) {
        if (draggingItemKey == null) return
        draggingItemDraggedDelta += dragAmountY
        checkForSwap()
    }

    fun onDragInterrupted() {
        val wasDragging = draggingItemKey != null
        draggingItemKey = null
        draggingItemInitialOffset = 0
        draggingItemDraggedDelta = 0f
        if (wasDragging) {
            onDragEnd()
        }
    }

    internal fun checkForSwap() {
        val currentInfo = currentDraggingItemInfo() ?: return
        val currentIndex = currentInfo.index
        val allowedRange = groupBounds(currentIndex)
        if (allowedRange.isEmpty()) return

        val draggedStart = clampVisualTopToGroup(
            currentInfo = currentInfo,
            rawTargetTop = draggingItemInitialOffset + draggingItemDraggedDelta,
        )
        val draggedEnd = draggedStart + currentInfo.size
        val visibleItems = lazyListState.layoutInfo.visibleItemsInfo

        val targetIndex: Int? = if (currentIndex > allowedRange.first) {
            val prevBlock = siblingBlockBounds(currentIndex, currentIndex - 1)
            val prevStart = prevBlock.first.coerceAtLeast(allowedRange.first)
            val prevStartInfo = visibleItems.firstOrNull { it.index == prevStart }
            if (prevStartInfo != null && draggedStart < prevStartInfo.offset + prevStartInfo.size / 2f) {
                prevStart
            } else {
                null
            }
        } else {
            null
        } ?: if (currentIndex < allowedRange.last) {
            val nextBlock = siblingBlockBounds(currentIndex, currentIndex + 1)
            val nextEnd = nextBlock.last.coerceAtMost(allowedRange.last)
            val nextEndInfo = visibleItems.firstOrNull { it.index == nextEnd }
            if (nextEndInfo != null && draggedEnd > nextEndInfo.offset + nextEndInfo.size / 2f) {
                nextEnd
            } else {
                null
            }
        } else {
            null
        }

        if (targetIndex == null || targetIndex == currentIndex) return

        val firstVisibleIndex = lazyListState.firstVisibleItemIndex
        val firstVisibleScrollOffset = lazyListState.firstVisibleItemScrollOffset
        onMove(currentIndex, targetIndex)
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

        if (currentIndex == firstVisibleIndex || targetIndex == firstVisibleIndex) {
            lazyListState.requestScrollToItem(firstVisibleIndex, firstVisibleScrollOffset)
        }
    }

    internal fun computeOverscroll(): Float {
        val currentInfo = currentDraggingItemInfo() ?: return 0f
        val allowedRange = groupBounds(currentInfo.index)
        if (allowedRange.isEmpty()) return 0f

        val layoutInfo = lazyListState.layoutInfo
        val viewportStart = layoutInfo.viewportStartOffset.toFloat()
        val viewportEnd = layoutInfo.viewportEndOffset.toFloat()
        val draggedStart = clampVisualTopToGroup(
            currentInfo = currentInfo,
            rawTargetTop = draggingItemInitialOffset + draggingItemDraggedDelta,
        )
        val draggedEnd = draggedStart + currentInfo.size

        val lastGroupItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == allowedRange.last }
        val canScrollDownInGroup = lazyListState.canScrollForward &&
            (lastGroupItem == null || lastGroupItem.offset + lastGroupItem.size > viewportEnd)

        val firstGroupItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == allowedRange.first }
        val canScrollUpInGroup = lazyListState.canScrollBackward &&
            (firstGroupItem == null || firstGroupItem.offset < viewportStart)

        return when {
            draggedEnd > viewportEnd - overscrollThresholdPx && canScrollDownInGroup -> {
                ((draggedEnd - (viewportEnd - overscrollThresholdPx)) * 0.2f)
                    .coerceIn(4f, 24f)
            }

            draggedStart < viewportStart + overscrollThresholdPx && canScrollUpInGroup -> {
                -((viewportStart + overscrollThresholdPx - draggedStart) * 0.2f)
                    .coerceIn(4f, 24f)
            }

            else -> 0f
        }
    }

    private fun clampVisualTopToGroup(
        currentInfo: LazyListItemInfo,
        rawTargetTop: Float,
    ): Float {
        val allowedRange = groupBounds(currentInfo.index)
        if (allowedRange.isEmpty()) return rawTargetTop

        val visible = lazyListState.layoutInfo.visibleItemsInfo
        val minTop = visible.firstOrNull { it.index == allowedRange.first }
            ?.offset?.toFloat()
            ?: Float.NEGATIVE_INFINITY
        val maxTop = visible.firstOrNull { it.index == allowedRange.last }
            ?.let { (it.offset + it.size - currentInfo.size).toFloat() }
            ?: Float.POSITIVE_INFINITY

        return if (minTop <= maxTop) {
            rawTargetTop.coerceIn(minTop, maxTop)
        } else {
            rawTargetTop
        }
    }

    private fun currentDraggingItemInfo(): LazyListItemInfo? {
        val key = draggingItemKey ?: return null
        return lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
    }
}

internal fun Modifier.reorderDragHandle(
    key: Long,
    dragState: LazyListReorderDragState,
): Modifier = pointerInput(key, dragState) {
    detectDragGestures(
        onDragStart = { dragState.onDragStart(key) },
        onDragEnd = { dragState.onDragInterrupted() },
        onDragCancel = { dragState.onDragInterrupted() },
        onDrag = { change, dragAmount ->
            change.consume()
            dragState.onDrag(dragAmount.y)
        },
    )
}

@Composable
internal fun ReorderDragHandle(
    contentDescription: String,
    enabled: Boolean,
    isDragging: Boolean,
    modifier: Modifier = Modifier,
) {
    val tint = when {
        isDragging -> MaterialTheme.colorScheme.primary
        enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    }

    Box(
        modifier = modifier
            .size(40.dp)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.DragHandle,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
    }
}
