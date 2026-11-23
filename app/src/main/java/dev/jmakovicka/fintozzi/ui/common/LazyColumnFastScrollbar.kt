package dev.jmakovicka.fintozzi.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

private val AUTO_HIDE_DELAY = 1_500.milliseconds
private val THUMB_HEIGHT = 48.dp
private val THUMB_WIDTH_IDLE = 26.dp
private val THUMB_WIDTH_DRAGGING = 34.dp
private val TOUCH_STRIP_WIDTH = 44.dp
private val THUMB_HIT_SLOP = 24.dp

internal data class FastScrollTarget(
    val index: Int,
    val scrollOffsetPx: Int,
)

internal fun computeScrollFraction(
    firstVisibleItemIndex: Int,
    firstVisibleItemOffsetPx: Int,
    firstVisibleItemSizePx: Int,
    totalItemsCount: Int,
    viewportHeightPx: Int,
    averageItemSizePx: Float,
    afterContentPaddingPx: Int,
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
): Float {
    if (totalItemsCount <= 0 || viewportHeightPx <= 0 || averageItemSizePx <= 0f) return 0f
    if (!canScrollBackward) return 0f
    if (!canScrollForward) return 1f

    val safeFirstSize = firstVisibleItemSizePx.coerceAtLeast(1)
    val firstItemFraction = (firstVisibleItemOffsetPx.toFloat() / safeFirstSize).coerceIn(0f, 1f)
    val exactFirstIndex = firstVisibleItemIndex + firstItemFraction

    val visibleItemCount = viewportHeightPx / averageItemSizePx
    val afterPaddingItems = afterContentPaddingPx / averageItemSizePx
    val maxFirstIndex = (totalItemsCount + afterPaddingItems - visibleItemCount).coerceAtLeast(1f)
    return (exactFirstIndex / maxFirstIndex).coerceIn(0f, 1f)
}

internal fun computeScrollTarget(
    fraction: Float,
    totalItemsCount: Int,
    viewportHeightPx: Int,
    averageItemSizePx: Float,
    afterContentPaddingPx: Int,
): FastScrollTarget {
    if (totalItemsCount <= 0) return FastScrollTarget(0, 0)
    val clamped = fraction.coerceIn(0f, 1f)
    if (clamped <= 0.002f) return FastScrollTarget(0, 0)
    if (clamped >= 0.998f) return FastScrollTarget(totalItemsCount - 1, 0)

    val safeAvg = averageItemSizePx.coerceAtLeast(1f)
    val visibleItemCount = if (viewportHeightPx > 0) viewportHeightPx / safeAvg else 1f
    val afterPaddingItems = afterContentPaddingPx / safeAvg
    val maxFirstIndex = (totalItemsCount + afterPaddingItems - visibleItemCount).coerceAtLeast(0f)
    val targetExact = clamped * maxFirstIndex
    val targetIndex = targetExact.toInt().coerceIn(0, totalItemsCount - 1)
    val targetOffset = ((targetExact - targetIndex) * safeAvg).toInt().coerceAtLeast(0)
    return FastScrollTarget(index = targetIndex, scrollOffsetPx = targetOffset)
}

/**
 * Overlay fast-scroll handle for a lazy list backed by [listState] that appears during scrolls,
 * fades out after inactivity, and can be dragged to jump quickly across long lists.
 */
@Composable
fun LazyColumnFastScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    topPadding: Dp = 8.dp,
    bottomPadding: Dp = 16.dp,
    onDraggingChanged: ((Boolean) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val hapticFeedback = LocalHapticFeedback.current

    var containerHeightPx by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var isThumbVisible by remember { mutableStateOf(false) }

    val isScrollable by remember(listState) {
        derivedStateOf {
            listState.layoutInfo.totalItemsCount > 0 &&
                (listState.canScrollForward || listState.canScrollBackward)
        }
    }

    val listScrollFraction by remember(listState) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) return@derivedStateOf 0f

            val avgItemSize = visibleItems.sumOf { it.size }.toFloat() / visibleItems.size
            val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
            computeScrollFraction(
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemOffsetPx = listState.firstVisibleItemScrollOffset,
                firstVisibleItemSizePx = visibleItems.first().size,
                totalItemsCount = layoutInfo.totalItemsCount,
                viewportHeightPx = viewportHeight,
                averageItemSizePx = avgItemSize,
                afterContentPaddingPx = layoutInfo.afterContentPadding,
                canScrollBackward = listState.canScrollBackward,
                canScrollForward = listState.canScrollForward,
            )
        }
    }

    LaunchedEffect(listState.isScrollInProgress, isDragging, isScrollable) {
        when {
            !isScrollable && !isDragging -> isThumbVisible = false
            listState.isScrollInProgress || isDragging -> isThumbVisible = true
            else -> {
                delay(AUTO_HIDE_DELAY)
                isThumbVisible = false
            }
        }
    }

    val latestOnDraggingChanged by rememberUpdatedState(onDraggingChanged)
    LaunchedEffect(isDragging) {
        latestOnDraggingChanged?.invoke(isDragging)
    }

    LaunchedEffect(isDragging, listState) {
        if (!isDragging) return@LaunchedEffect
        snapshotFlow { dragFraction }
            .conflate()
            .collect { fraction ->
                val layoutInfo = listState.layoutInfo
                val visibleItems = layoutInfo.visibleItemsInfo
                val avgItemSize = if (visibleItems.isNotEmpty()) {
                    visibleItems.sumOf { it.size }.toFloat() / visibleItems.size
                } else {
                    with(density) { 64.dp.toPx() }
                }
                val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
                val target = computeScrollTarget(
                    fraction = fraction,
                    totalItemsCount = layoutInfo.totalItemsCount,
                    viewportHeightPx = viewportHeight,
                    averageItemSizePx = avgItemSize,
                    afterContentPaddingPx = layoutInfo.afterContentPadding,
                )
                listState.scrollToItem(target.index, target.scrollOffsetPx)
            }
    }

    val topPaddingPx = with(density) { topPadding.toPx() }
    val bottomPaddingPx = with(density) { bottomPadding.toPx() }
    val thumbHeightPx = with(density) { THUMB_HEIGHT.toPx() }
    val hitSlopPx = with(density) { THUMB_HIT_SLOP.toPx() }

    val travelDistancePx = (containerHeightPx - topPaddingPx - bottomPaddingPx - thumbHeightPx)
        .coerceAtLeast(0f)
    val activeFraction = if (isDragging) dragFraction else listScrollFraction
    val thumbTopPx = topPaddingPx + activeFraction * travelDistancePx

    val thumbAlpha by animateFloatAsState(
        targetValue = if (isThumbVisible) 1f else 0f,
        animationSpec = tween(durationMillis = if (isThumbVisible) 140 else 280),
        label = "fastScrollbarAlpha",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) THUMB_WIDTH_DRAGGING else THUMB_WIDTH_IDLE,
        animationSpec = tween(durationMillis = 120),
        label = "fastScrollbarThumbWidth",
    )
    val thumbContainerColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f)
        },
        animationSpec = tween(durationMillis = 120),
        label = "fastScrollbarThumbContainerColor",
    )
    val thumbContentColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = 120),
        label = "fastScrollbarThumbContentColor",
    )

    val latestThumbTopPx by rememberUpdatedState(thumbTopPx)
    val latestTravelDistancePx by rememberUpdatedState(travelDistancePx)
    var frozenTouchBoxTopPx by remember { mutableFloatStateOf(0f) }
    var frozenTouchBoxHeightPx by remember { mutableFloatStateOf(0f) }
    var touchBoxParentY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { containerHeightPx = it.height },
    ) {
        if (thumbAlpha > 0.01f && containerHeightPx > 0) {
            val slideSign = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
            val slideOutPx = with(density) { 12.dp.toPx() } * (1f - thumbAlpha) * slideSign

            val thumbModifier = Modifier
                .align(Alignment.TopEnd)
                .width(thumbWidth)
                .height(THUMB_HEIGHT)
                .offset {
                    IntOffset(
                        x = slideOutPx.roundToInt(),
                        y = thumbTopPx.roundToInt(),
                    )
                }
                .graphicsLayer {
                    alpha = thumbAlpha
                }
                .let { base ->
                    if (isThumbVisible) base.systemGestureExclusion() else base
                }

            Surface(
                modifier = thumbModifier,
                shape = RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp),
                color = thumbContainerColor,
                contentColor = thumbContentColor,
                shadowElevation = if (isDragging) 6.dp else 3.dp,
                border = if (isDragging) {
                    null
                } else {
                    BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    )
                },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.UnfoldMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Hit target placed on top of the thumb (above Surface's own pointer blocker) and sized
        // strictly to the visible thumb + hit slop so list rows elsewhere are never intercepted.
        if (containerHeightPx > 0 && ((isThumbVisible && isScrollable) || isDragging)) {
            val activeTouchTopPx = if (isDragging) {
                frozenTouchBoxTopPx
            } else {
                (thumbTopPx - hitSlopPx).coerceAtLeast(0f)
            }
            val activeTouchHeightPx = if (isDragging) {
                frozenTouchBoxHeightPx
            } else {
                val touchBottomPx = (thumbTopPx + thumbHeightPx + hitSlopPx)
                    .coerceAtMost(containerHeightPx.toFloat())
                (touchBottomPx - activeTouchTopPx).coerceAtLeast(0f)
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .width(TOUCH_STRIP_WIDTH)
                    .height(with(density) { activeTouchHeightPx.toDp() })
                    .offset { IntOffset(x = 0, y = activeTouchTopPx.roundToInt()) }
                    .onPlaced { coordinates ->
                        touchBoxParentY = coordinates.positionInParent().y
                    }
                    .pointerInput(listState) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()

                            val currentParentY = touchBoxParentY
                            val downYInContainer = currentParentY + down.position.y
                            frozenTouchBoxTopPx = currentParentY
                            frozenTouchBoxHeightPx = size.height.toFloat()

                            val currentThumbTop = latestThumbTopPx
                            val grabOffsetY = (downYInContainer - currentThumbTop)
                                .coerceIn(0f, thumbHeightPx)
                            val initialTravel = latestTravelDistancePx
                            dragFraction = if (initialTravel > 0f) {
                                ((downYInContainer - grabOffsetY - topPaddingPx) / initialTravel)
                                    .coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            isDragging = true
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                        ?: break
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    change.consume()
                                    val travel = latestTravelDistancePx
                                    if (travel > 0f) {
                                        val pointerYInContainer = touchBoxParentY + change.position.y
                                        dragFraction = (
                                            (pointerYInContainer - grabOffsetY - topPaddingPx) /
                                                travel
                                            ).coerceIn(0f, 1f)
                                    }
                                }
                            } finally {
                                isDragging = false
                            }
                        }
                    },
            )
        }
    }
}
