package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.coroutines.CancellationException

/**
 * Offset-based [PagingSource] backed by [loadPage] and an optional [loadCount].
 *
 * When [loadCount] is supplied, pages report exact [LoadResult.Page.itemsBefore] and
 * [LoadResult.Page.itemsAfter] counts and enable [jumpingSupported] so fast-scrolling across large
 * blotters can jump directly to arbitrary positions via placeholders.
 */
internal class BlotterPagingSource<T : Any>(
    private val loadCount: (suspend () -> Int)? = null,
    private val loadPage: suspend (limit: Int, offset: Int) -> List<T>,
) : PagingSource<Int, T>() {

    @Volatile
    private var cachedTotalCount: Int? = null

    override val jumpingSupported: Boolean
        get() = loadCount != null

    override fun getRefreshKey(state: PagingState<Int, T>): Int? {
        val anchorPosition = state.anchorPosition ?: return null
        return (anchorPosition - state.config.initialLoadSize / 2).coerceAtLeast(0)
    }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> {
        return try {
            val totalCount = loadCount?.let { countLoader ->
                cachedTotalCount ?: countLoader().coerceAtLeast(0).also { cachedTotalCount = it }
            }

            if (totalCount == 0) {
                return LoadResult.Page(
                    data = emptyList(),
                    prevKey = null,
                    nextKey = null,
                    itemsBefore = 0,
                    itemsAfter = 0,
                )
            }

            val (offset, limit) = when (params) {
                is LoadParams.Prepend -> {
                    val endOffset = params.key.coerceAtLeast(0)
                    val startOffset = (endOffset - params.loadSize).coerceAtLeast(0)
                    startOffset to (endOffset - startOffset)
                }
                is LoadParams.Append -> {
                    params.key.coerceAtLeast(0) to params.loadSize
                }
                is LoadParams.Refresh -> {
                    val requestedOffset = (params.key ?: 0).coerceAtLeast(0)
                    val clampedOffset = if (totalCount != null && requestedOffset >= totalCount) {
                        (totalCount - params.loadSize).coerceAtLeast(0)
                    } else {
                        requestedOffset
                    }
                    clampedOffset to params.loadSize
                }
            }

            if (limit <= 0) {
                return LoadResult.Page(
                    data = emptyList(),
                    prevKey = null,
                    nextKey = null,
                    itemsBefore = if (totalCount != null) {
                        offset.coerceAtMost(totalCount)
                    } else {
                        LoadResult.Page.COUNT_UNDEFINED
                    },
                    itemsAfter = if (totalCount != null) {
                        (totalCount - offset).coerceAtLeast(0)
                    } else {
                        LoadResult.Page.COUNT_UNDEFINED
                    },
                )
            }

            val items = loadPage(limit, offset)
            val reachedEnd = items.size < limit
            val prevKey = if (offset == 0) null else offset
            val nextKey = when {
                reachedEnd -> null
                totalCount != null -> {
                    val endOffset = offset + items.size
                    if (endOffset < totalCount) endOffset else null
                }
                else -> offset + items.size
            }
            val itemsBefore = if (totalCount != null) {
                offset.coerceAtMost(totalCount)
            } else {
                LoadResult.Page.COUNT_UNDEFINED
            }
            val itemsAfter = when {
                totalCount == null -> LoadResult.Page.COUNT_UNDEFINED
                reachedEnd -> 0
                else -> (totalCount - offset - items.size).coerceAtLeast(0)
            }

            LoadResult.Page(
                data = items,
                prevKey = prevKey,
                nextKey = nextKey,
                itemsBefore = itemsBefore,
                itemsAfter = itemsAfter,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }
}
