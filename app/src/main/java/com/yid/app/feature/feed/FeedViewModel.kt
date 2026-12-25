package com.yid.app.feature.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yid.app.core.common.AppError
import com.yid.app.core.common.Outcome
import com.yid.app.core.common.valueOrNull
import com.yid.app.core.media.AutoMediaDownloader
import com.yid.app.core.model.Feed
import com.yid.app.core.model.FollowedAccount
import com.yid.app.core.model.Post
import com.yid.app.data.accounts.AccountStore
import com.yid.app.data.cache.FeedCache
import com.yid.app.data.repository.FeedRepository
import com.yid.app.feature.post.RecentPosts
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class FeedUiState(
    val handle: String = "",
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val feed: Feed? = null,
    val error: AppError? = null,
    val pagingFailed: Boolean = false,
    val media: MediaUiState = MediaUiState()
) {
    val canLoadMore: Boolean get() = feed?.nextCursor != null
}

// The reading state above, for the posts of the account's media grid (requests.md point 71), a list of its own:
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/feed/FeedViewModel.kt#FeedUiState
data class MediaUiState(
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    /** Every post with a media read so far, each once. Null until a first page came. */
    val posts: List<Post>? = null,
    val nextCursor: String? = null,
    val error: AppError? = null,
    val pagingFailed: Boolean = false
) {
    val canLoadMore: Boolean get() = nextCursor != null
}

// Compared with LinkedOut's FeedViewModel for the profile header (requests.md point 16): the state it feeds the screen
// (loading, feed, error) is the same, the pull reads `loading` with a feed on screen, so nothing of it changes here.
// https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/feed/FeedViewModel.kt#FeedViewModel
// not ported: kind, AccountKind and knownKind (LinkedIn's person and company pages: a Bluesky account is one kind)
// A profile's posts are saved for offline reading like Home's (requests.md point 25): media.consider after a refresh and
// after an older page.
class FeedViewModel(
    private val repository: FeedRepository,
    private val accounts: AccountStore,
    private val cache: FeedCache,
    private val media: AutoMediaDownloader
) : ViewModel() {

    private val _state = MutableStateFlow(FeedUiState())
    val state: StateFlow<FeedUiState> = _state.asStateFlow()

    /** Followed accounts, so the screen can show Follow or Following. */
    val followed: StateFlow<List<FollowedAccount>> = accounts.accounts

    /**
     * Follows or unfollows the account on screen. A feed can now be opened
     * from the Accounts search without following it, so this is where following happens.
     */
    fun toggleFollow() {
        val handle = _state.value.handle
        if (handle.isBlank()) return
        if (accounts.accounts.value.any { it.handle.equals(handle, ignoreCase = true) }) {
            accounts.remove(handle)
        } else if (_state.value.feed?.neverShown != false) {
            // An account Bluesky labels, or one asking for signed-in readers, is never followed, even by a stray call;
            // nor one whose profile was not read (offline, still loading): its labels are unknown.
            return
        } else if (accounts.add(handle)) {
            _state.value.feed?.displayName
                ?.takeIf { it.isNotBlank() && it != handle }
                ?.let { accounts.updateDisplayName(handle, it) }
        }
    }

    fun load(handle: String) {
        if (_state.value.handle == handle && _state.value.feed != null) return
        _state.value = FeedUiState(handle = handle, loading = true)

        viewModelScope.launch {
            // Show what is on disk first. Opening an account you have read
            // before should be instant, even with no network.
            cache.read(handle)?.let { cached ->
                _state.value = _state.value.copy(feed = cached)
            }
            refresh()
        }
    }

    fun refresh() {
        val handle = _state.value.handle
        if (handle.isBlank()) return

        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)

            when (val outcome = repository.loadFeed(handle)) {
                is Outcome.Success -> {
                    val merged = cache.append(outcome.value)
                    accounts.updateDisplayName(handle, outcome.value.displayName)
                    _state.value = _state.value.copy(
                        loading = false,
                        loadingMore = false,
                        feed = merged,
                        error = null,
                        pagingFailed = false
                    )
                    // A profile's posts are saved for offline reading like Home's.
                    media.consider(merged.posts)
                }
                is Outcome.Failure -> _state.value = _state.value.copy(
                    loading = false,
                    error = outcome.error
                )
            }
        }
    }

    fun loadMore(manual: Boolean = false) {
        val current = _state.value
        val cursor = current.feed?.nextCursor ?: return
        if (current.loadingMore || current.loading) return
        if (current.pagingFailed && !manual) return

        viewModelScope.launch {
            _state.value = _state.value.copy(loadingMore = true, pagingFailed = false)
            val before = current.feed?.posts?.size ?: 0
            when (val outcome = repository.loadFeed(current.handle, cursor)) {
                is Outcome.Success -> {
                    val merged = cache.append(outcome.value, isPagedFetch = true)
                    _state.value = _state.value.copy(
                        feed = merged,
                        loadingMore = false,
                        pagingFailed = merged.posts.size <= before
                    )
                    media.consider(merged.posts)
                }
                is Outcome.Failure -> _state.value = _state.value.copy(
                    loadingMore = false,
                    pagingFailed = true,
                    error = outcome.error
                )
            }
        }
    }

    // The grid's own reading, as the posts' above. A pull, a further page and a first look each have their function.
    // not ported: refresh (in app/src/main/java/com/yid/app/feature/feed/FeedViewModel.kt#refresh)
    // not ported: loadMore (in app/src/main/java/com/yid/app/feature/feed/FeedViewModel.kt#loadMore)
    private var readingMedia: Job? = null

    /** The account's media, read the first time its grid is shown, and again after a first read that failed. */
    fun loadMedia() {
        val current = _state.value.media
        if (current.posts == null && !current.loading) refreshMedia()
    }

    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/feed/FeedViewModel.kt#refresh
    fun refreshMedia() {
        val handle = _state.value.handle
        if (handle.isBlank()) return
        readingMedia?.cancel()
        readingMedia = viewModelScope.launch {
            _state.value = _state.value.copy(media = _state.value.media.copy(loading = true, loadingMore = false, error = null))
            val fresh = fetchNextNonEmptyPage(handle, emptyList(), null)
            val failed = fresh.error
            // A refresh that failed keeps the media already on screen. One that read a page before failing has news.
            _state.value = _state.value.copy(
                media = if (failed != null && fresh.posts.isEmpty()) {
                    _state.value.media.copy(loading = false, error = failed)
                } else {
                    MediaUiState(posts = fresh.posts, nextCursor = fresh.nextCursor, pagingFailed = failed != null)
                }
            )
        }
    }

    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/feed/FeedViewModel.kt#loadMore
    fun loadMoreMedia(manual: Boolean = false) {
        val handle = _state.value.handle
        val current = _state.value.media
        val cursor = current.nextCursor ?: return
        if (current.loadingMore || current.loading) return
        if (current.pagingFailed && !manual) return

        readingMedia = viewModelScope.launch {
            _state.value = _state.value.copy(media = current.copy(loadingMore = true, pagingFailed = false))
            val before = current.posts.orEmpty()
            val merged = fetchNextNonEmptyPage(handle, before, cursor)
            _state.value = _state.value.copy(
                media = current.copy(
                    posts = merged.posts,
                    nextCursor = merged.nextCursor,
                    loadingMore = false,
                    pagingFailed = merged.nextCursor != null && merged.posts.size <= before.size
                )
            )
        }
    }

    private class Pages(val posts: List<Post>, val nextCursor: String?, val error: AppError?)

    /**
     * Fetches the next page, and keeps going (up to a limit) while pages come back empty: every post on it left out, or
     * already read. The page's own cursor coming back leads nowhere further: it is the end.
     */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/post-quotes.ts#fetchNextNonEmptyPage
    private suspend fun fetchNextNonEmptyPage(handle: String, pages: List<Post>, cursor: String?): Pages {
        var last = cursor
        for (i in 0 until MAX_EMPTY_PAGE_FETCHES) {
            val res = when (val fetched = repository.loadMedia(handle, last)) {
                is Outcome.Success -> fetched.value
                is Outcome.Failure -> return Pages(pages, last, fetched.error)
            }
            val seen = pages.mapTo(HashSet()) { post -> post.id }
            val posts = res.posts.filter { post -> seen.add(post.id) }
            // The post page opens on what the reader saw: these posts are in no cache.
            RecentPosts.remember(posts)
            val hasNextPage = res.nextCursor != null && res.nextCursor != last
            last = res.nextCursor.takeIf { hasNextPage }
            if (!hasNextPage || posts.isNotEmpty()) return Pages(pages + posts, last, null)
        }
        return Pages(pages, last, null)
    }

    private companion object {
        const val MAX_EMPTY_PAGE_FETCHES = 5
    }
}
