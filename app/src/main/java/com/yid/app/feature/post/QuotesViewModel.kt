package com.yid.app.feature.post

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yid.app.core.common.AppError
import com.yid.app.core.common.Outcome
import com.yid.app.core.model.Post
import com.yid.app.core.model.QuotesSort
import com.yid.app.data.repository.FeedRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// A profile's reading state, for the quotes of a post:
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/feed/FeedViewModel.kt#FeedUiState
data class QuotesUiState(
    val sort: QuotesSort = QuotesSort.TOP,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    /** Every quote read so far, each once. Null until a first page came. */
    val posts: List<Post>? = null,
    val nextCursor: String? = null,
    val error: AppError? = null,
    val pagingFailed: Boolean = false
) {
    val canLoadMore: Boolean get() = nextCursor != null
}

/** The posts that quote a post, read from the network page after page. Nothing of it is saved. */
class QuotesViewModel(private val repository: FeedRepository) : ViewModel() {

    private val _state = MutableStateFlow(QuotesUiState())
    val state: StateFlow<QuotesUiState> = _state.asStateFlow()

    private var uri: String? = null
    private var reading: Job? = null

    fun load(uri: String) {
        if (this.uri == uri) return
        this.uri = uri
        refresh()
    }

    /** The other order starts its own list, as Bluesky's two tabs each have theirs. */
    fun setSort(sort: QuotesSort) {
        if (sort == _state.value.sort) return
        _state.value = QuotesUiState(sort = sort)
        refresh()
    }

    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/feed/FeedViewModel.kt#refresh
    fun refresh() {
        val uri = uri ?: return
        val sort = _state.value.sort
        reading?.cancel()
        reading = viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, loadingMore = false, error = null)
            val fresh = fetchNextNonEmptyPage(uri, sort, emptyList(), null)
            val failed = fresh.error
            // A refresh that failed keeps the quotes already on screen. One that read a page before failing has news.
            _state.value = if (failed != null && fresh.posts.isEmpty()) {
                _state.value.copy(loading = false, error = failed)
            } else {
                _state.value.copy(
                    loading = false, posts = fresh.posts, nextCursor = fresh.nextCursor, error = null, pagingFailed = failed != null
                )
            }
        }
    }

    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/feed/FeedViewModel.kt#loadMore
    fun loadMore(manual: Boolean = false) {
        val current = _state.value
        val uri = uri ?: return
        val cursor = current.nextCursor ?: return
        if (current.loadingMore || current.loading) return
        if (current.pagingFailed && !manual) return
        reading = viewModelScope.launch {
            _state.value = _state.value.copy(loadingMore = true, pagingFailed = false)
            val before = current.posts.orEmpty()
            val merged = fetchNextNonEmptyPage(uri, current.sort, before, cursor)
            _state.value = _state.value.copy(
                posts = merged.posts,
                nextCursor = merged.nextCursor,
                loadingMore = false,
                // Pages with nothing new in them, one after the other: the reader asks for the next ones.
                pagingFailed = merged.nextCursor != null && merged.posts.size <= before.size
            )
        }
    }

    private class Pages(val posts: List<Post>, val nextCursor: String?, val error: AppError?)

    /**
     * Fetches the next page, and keeps going (up to a limit) while pages come back
     * empty, e.g. every quote on it was a duplicate. Otherwise the list can stop
     * loading, because the end of the list never moves.
     */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/post-quotes.ts#fetchNextNonEmptyPage
    // The page's own cursor coming back leads nowhere further: it is the end.
    private suspend fun fetchNextNonEmptyPage(uri: String, sort: QuotesSort, pages: List<Post>, cursor: String?): Pages {
        var last = cursor
        for (i in 0 until MAX_EMPTY_PAGE_FETCHES) {
            val res = when (val fetched = repository.loadQuotes(uri, sort, last)) {
                is Outcome.Success -> fetched.value
                is Outcome.Failure -> return Pages(pages, last, fetched.error)
            }
            val posts = removeDuplicateQuotes(pages, res.posts)
            RecentPosts.remember(posts)
            val hasNextPage = res.cursor != null && res.cursor != last
            last = res.cursor.takeIf { hasNextPage }
            if (!hasNextPage || posts.isNotEmpty()) return Pages(pages + posts, last, null)
        }
        return Pages(pages, last, null)
    }

    /**
     * Drops quotes already seen on an earlier page. "Top" pages come from a ranking
     * that can be rebuilt mid-scroll, which can repeat a quote.
     */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/post-quotes.ts#removeDuplicateQuotes
    private fun removeDuplicateQuotes(pages: List<Post>, page: List<Post>): List<Post> {
        val seen = pages.mapTo(HashSet()) { post -> post.id }
        return page.filter { post -> seen.add(post.id) }
    }

    private companion object {
        const val MAX_EMPTY_PAGE_FETCHES = 5
    }
}
