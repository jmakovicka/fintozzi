package dev.jmakovicka.fintozzi.ui.account.impl

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp

@Composable
internal fun rememberAccountReorderDragState(
    lazyListState: LazyListState,
    groupBounds: (index: Int) -> IntRange,
    onDragStart: () -> Unit,
    onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    onDragEnd: () -> Unit,
): AccountReorderDragState {
    val haptic = LocalHapticFeedback.current
    val overscrollThresholdPx = with(LocalDensity.current) { 64.dp.toPx() }
    val currentGroupBounds by rememberUpdatedState(groupBounds)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    val state = remember(lazyListState, overscrollThresholdPx) {
        AccountReorderDragState(
            lazyListState = lazyListState,
            haptic = haptic,
            overscrollThresholdPx = overscrollThresholdPx,
            groupBounds = { index -> currentGroupBounds(index) },
            onDragStarted = { currentOnDragStart() },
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

internal class AccountReorderDragState(
    private val lazyListState: LazyListState,
    private val haptic: HapticFeedback,
    private val overscrollThresholdPx: Float,
    private val groupBounds: (index: Int) -> IntRange,
    private val onDragStarted: () -> Unit,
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
        onDragStarted()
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
        val draggedMiddle = draggedStart + currentInfo.size / 2f

        val targetInfo = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
            item.index != currentIndex &&
                item.index in allowedRange &&
                draggedMiddle >= item.offset &&
                draggedMiddle <= (item.offset + item.size)
        } ?: return

        val targetIndex = targetInfo.index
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
    dragState: AccountReorderDragState,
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
