package dev.jmakovicka.fintozzi.ui.blotter.impl

import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.coroutines.CancellationException

/**
 * Offset-based [PagingSource] backed by [loadPage].
 *
 * Uses integer item offsets as keys so pages remain aligned across loads and refreshes.
 */
internal class BlotterPagingSource<T : Any>(
    private val loadPage: suspend (limit: Int, offset: Int) -> List<T>,
) : PagingSource<Int, T>() {

    override fun getRefreshKey(state: PagingState<Int, T>): Int? {
        val anchorPosition = state.anchorPosition ?: return null
        val pageSize = state.config.pageSize
        return ((anchorPosition / pageSize) * pageSize).coerceAtLeast(0)
    }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> {
        val offset = (params.key ?: 0).coerceAtLeast(0)
        return try {
            val items = loadPage(params.loadSize, offset)
            val prevKey = if (offset == 0) null else (offset - params.loadSize).coerceAtLeast(0)
            val nextKey = if (items.size < params.loadSize) null else offset + items.size
            LoadResult.Page(
                data = items,
                prevKey = prevKey,
                nextKey = nextKey,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }
}
