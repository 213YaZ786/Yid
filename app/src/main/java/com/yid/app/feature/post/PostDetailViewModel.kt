package com.yid.app.feature.post

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yid.app.core.common.AppError
import com.yid.app.core.common.Outcome
import com.yid.app.core.model.Conversation
import com.yid.app.core.model.Post
import com.yid.app.core.model.ReplySort
import com.yid.app.data.cache.FeedCache
import com.yid.app.data.repository.FeedRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ThreadState {
    data object Loading : ThreadState
    data class Ready(val conversation: Conversation) : ThreadState
    data class Failed(val error: AppError) : ThreadState
}

// A profile's reading state, for the replies under a post:
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/feed/FeedViewModel.kt#FeedUiState
/**
 * What the replies are doing: the order picked for this page ([sort]), being asked ([loading]) or refused ([error])
 * while the replies on screen stay.
 */
data class RepliesUiState(
    val sort: ReplySort = ReplySort.TOP,
    val loading: Boolean = false,
    val error: AppError? = null
)

data class PostDetailUiState(
    val post: Post? = null,
    val lookingUp: Boolean = true,
    val thread: ThreadState = ThreadState.Loading,
    /** Labelled sensitive by Bluesky (FeedRepository.loadConversation kept nothing of it): the page says so alone. */
    val sensitive: Boolean = false,
    /** Its author asks for signed-in readers: the page says so alone. */
    val signedInOnly: Boolean = false,
    val replies: RepliesUiState = RepliesUiState()
) {
    /** Neither the phone nor the server could produce the post. */
    val missing: Boolean get() = post == null && !lookingUp && thread !is ThreadState.Loading
}

/**
 * Shows the post at once from what the phone already has, then fetches its
 * conversation: what it answers, the author's thread, and the replies.
 * Replies are never saved, they are only worth reading fresh.
 */
class PostDetailViewModel(
    private val cache: FeedCache,
    private val repository: FeedRepository
) : ViewModel() {

    /** What Share and Copy link hand out: the post's bsky.app address. */
    fun shareLink(post: Post): String = post.permalink

    private val _state = MutableStateFlow(PostDetailUiState())
    val state: StateFlow<PostDetailUiState> = _state.asStateFlow()

    private var loadedId: String? = null
    private var hint: String? = null

    /**
     * [id] is the post's AT URI. Bluesky names the author inside it, so a
     * post opened from any link can always be looked up, and the thread
     * brings the post itself when the phone does not have it.
     */
    fun load(id: String, from: String?) {
        if (loadedId == id) return
        loadedId = id
        hint = from
        viewModelScope.launch {
            // The cache and RecentPosts hold nothing labelled (FeedCache's canonical, loadConversation's filter).
            val known = (cache.find(id, from) ?: RecentPosts.get(id))?.takeUnless { it.neverShown }
            _state.value = PostDetailUiState(post = known, lookingUp = false, thread = ThreadState.Loading)
            fetchThread()
        }
    }

    fun reload() {
        val id = loadedId ?: return
        loadedId = null
        sortJob?.cancel()
        shownSort = ReplySort.TOP
        _state.value = PostDetailUiState()
        load(id, hint)
    }

    fun retryThread() {
        if (_state.value.thread is ThreadState.Loading) return
        _state.value = _state.value.copy(thread = ThreadState.Loading)
        viewModelScope.launch { fetchThread() }
    }

    /** The order the replies on screen came in, whatever order is being asked. */
    private var shownSort = ReplySort.TOP
    private var sortJob: Job? = null

    // A profile's refresh, for the replies alone: what is on screen stays while they are read again.
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/feed/FeedViewModel.kt#refresh
    /** Another order for this page's replies, or the refused one again ([retry]). The post and its thread stay as they are. */
    fun refresh(sort: ReplySort, retry: Boolean = false) {
        val current = _state.value
        val feed = (current.thread as? ThreadState.Ready)?.conversation ?: return
        if (if (retry) current.replies.loading else sort == current.replies.sort) return
        sortJob?.cancel()
        // Back to the order still on screen: nothing to ask.
        val loading = sort != shownSort
        _state.value = current.copy(replies = RepliesUiState(sort = sort, loading = loading))
        if (!loading) return
        val id = loadedId ?: return
        sortJob = viewModelScope.launch {
            when (val outcome = repository.loadConversation(id, sort)) {
                is Outcome.Success -> {
                    val merged = outcome.value
                    if (merged.sensitive || merged.signedInOnly) return@launch hide(merged)
                    RecentPosts.remember(merged.copy(main = null))
                    shownSort = sort
                    _state.value = _state.value.copy(
                        thread = ThreadState.Ready(feed.copy(replies = merged.replies, moreReplies = merged.moreReplies, sort = merged.sort)),
                        replies = RepliesUiState(sort = sort)
                    )
                }
                is Outcome.Failure -> _state.value = _state.value.copy(
                    replies = _state.value.replies.copy(loading = false, error = outcome.error)
                )
            }
        }
    }

    // The two marks of a labelled answer, moved out of fetchThread:
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/post/PostDetailViewModel.kt#fetchThread
    // not ported: fetchThread (in app/src/main/java/com/yid/app/feature/post/PostDetailViewModel.kt#fetchThread)
    /** An answer says the post is not to be shown: everything on the page goes and the page says so alone. */
    private fun hide(conversation: Conversation) {
        _state.value = PostDetailUiState(
            post = null, lookingUp = false, thread = ThreadState.Ready(conversation),
            sensitive = conversation.sensitive, signedInOnly = conversation.signedInOnly
        )
    }

    private suspend fun fetchThread() {
        val id = loadedId ?: return
        when (val outcome = repository.loadConversation(id)) {
            is Outcome.Success -> {
                val conversation = outcome.value
                // Labelled: the copy the phone showed first (stored before the label was read) goes with the rest.
                if (conversation.sensitive || conversation.signedInOnly) return hide(conversation)
                RecentPosts.remember(conversation)
                val known = _state.value.post
                _state.value = _state.value.copy(
                    post = conversation.main?.let { fresh -> known?.mergedWith(fresh) ?: fresh } ?: known,
                    thread = ThreadState.Ready(conversation)
                )
            }
            is Outcome.Failure -> _state.value = _state.value.copy(thread = ThreadState.Failed(outcome.error))
        }
    }
}

/**
 * Posts seen in conversations during this session, so tapping a reply opens
 * it at once instead of waiting for the network. Memory only, never saved.
 */
internal object RecentPosts {
    private const val CAPACITY = 300
    private val posts = object : LinkedHashMap<String, Post>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Post>?) = size > CAPACITY
    }

    @Synchronized
    fun get(id: String): Post? = posts[id]

    @Synchronized
    fun remember(conversation: Conversation) = remember(
        conversation.ancestors + listOfNotNull(conversation.main) + conversation.continuation + conversation.replies.flatten()
    )

    @Synchronized
    fun remember(shown: List<Post>) = shown.forEach { posts[it.id] = it }
}
