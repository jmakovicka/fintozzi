package dev.jmakovicka.fintozzi.ui.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LazyColumnFastScrollbarTest {

    @Test
    fun `computeScrollFraction returns 0 at top and 1 at bottom`() {
        val top = computeScrollFraction(
            firstVisibleItemIndex = 0,
            firstVisibleItemOffsetPx = 0,
            firstVisibleItemSizePx = 100,
            totalItemsCount = 100,
            viewportHeightPx = 1000,
            averageItemSizePx = 100f,
            afterContentPaddingPx = 0,
            canScrollBackward = false,
            canScrollForward = true,
        )
        assertEquals(0f, top, 1e-4f)

        val bottom = computeScrollFraction(
            firstVisibleItemIndex = 90,
            firstVisibleItemOffsetPx = 0,
            firstVisibleItemSizePx = 100,
            totalItemsCount = 100,
            viewportHeightPx = 1000,
            averageItemSizePx = 100f,
            afterContentPaddingPx = 0,
            canScrollBackward = true,
            canScrollForward = false,
        )
        assertEquals(1f, bottom, 1e-4f)
    }

    @Test
    fun `computeScrollFraction interpolates smoothly across items and offsets`() {
        val mid = computeScrollFraction(
            firstVisibleItemIndex = 45,
            firstVisibleItemOffsetPx = 0,
            firstVisibleItemSizePx = 100,
            totalItemsCount = 100,
            viewportHeightPx = 1000,
            averageItemSizePx = 100f,
            afterContentPaddingPx = 0,
            canScrollBackward = true,
            canScrollForward = true,
        )
        assertEquals(0.5f, mid, 1e-4f)

        val halfItemFurther = computeScrollFraction(
            firstVisibleItemIndex = 45,
            firstVisibleItemOffsetPx = 50,
            firstVisibleItemSizePx = 100,
            totalItemsCount = 100,
            viewportHeightPx = 1000,
            averageItemSizePx = 100f,
            afterContentPaddingPx = 0,
            canScrollBackward = true,
            canScrollForward = true,
        )
        assertEquals(45.5f / 90f, halfItemFurther, 1e-4f)
    }

    @Test
    fun `computeScrollTarget maps boundaries and midpoint accurately`() {
        val start = computeScrollTarget(
            fraction = 0f,
            totalItemsCount = 100,
            viewportHeightPx = 1000,
            averageItemSizePx = 100f,
            afterContentPaddingPx = 0,
        )
        assertEquals(FastScrollTarget(index = 0, scrollOffsetPx = 0), start)

        val middle = computeScrollTarget(
            fraction = 0.5f,
            totalItemsCount = 100,
            viewportHeightPx = 1000,
            averageItemSizePx = 100f,
            afterContentPaddingPx = 0,
        )
        assertEquals(FastScrollTarget(index = 45, scrollOffsetPx = 0), middle)

        val end = computeScrollTarget(
            fraction = 1f,
            totalItemsCount = 100,
            viewportHeightPx = 1000,
            averageItemSizePx = 100f,
            afterContentPaddingPx = 0,
        )
        assertEquals(FastScrollTarget(index = 99, scrollOffsetPx = 0), end)
    }

    @Test
    fun `computeScrollTarget accounts for afterContentPadding`() {
        val target = computeScrollTarget(
            fraction = 0.5f,
            totalItemsCount = 100,
            viewportHeightPx = 1000,
            averageItemSizePx = 100f,
            afterContentPaddingPx = 200,
        )
        // maxFirstIndex = 100 + 2 - 10 = 92 -> 0.5 * 92 = 46
        assertEquals(FastScrollTarget(index = 46, scrollOffsetPx = 0), target)
    }
}
