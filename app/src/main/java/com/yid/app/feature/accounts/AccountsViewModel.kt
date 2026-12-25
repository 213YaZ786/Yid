package com.yid.app.feature.accounts

import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import com.yid.app.data.bsky.BskyApi
import com.yid.app.core.model.Actor
import com.yid.app.core.common.Outcome
import com.yid.app.core.common.present
import com.yid.app.data.repository.FeedRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yid.app.core.link.BskyLink
import com.yid.app.core.model.FollowedAccount
import com.yid.app.data.accounts.AccountStore
import com.yid.app.data.cache.FeedCache
import com.yid.app.data.settings.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One followed account as the list shows it, enriched from the local cache. */
data class AccountRow(
    val handle: String,
    val name: String?,
    val avatarUrl: String?,
    val lastPostMillis: Long?,
    val folder: String = FollowedAccount.MAIN,
    /** Bluesky labels it: none of its posts is shown, its row says so. */
    val sensitive: Boolean = false,
    /** It asks for signed-in readers: none of its posts is shown, its row says so. */
    val signedInOnly: Boolean = false,
    /** What the reader hid of it on Home, see [FollowedAccount]. */
    val hideReposts: Boolean = false,
    val hideQuotes: Boolean = false
)

/**
 * Accounts and search in one place. The query filters the accounts you follow,
 * and when it is a valid handle you do not follow yet, the screen offers to
 * open that profile. Nothing is ever followed without an explicit tap.
 */
class AccountsViewModel(
    private val store: AccountStore,
    private val cache: FeedCache,
    private val settings: SettingsStore,
    private val api: BskyApi,
    private val feeds: FeedRepository
) : ViewModel() {

    private val _people = MutableStateFlow<List<Actor>>(emptyList())

    /** People whose name or handle matches the search, from Bluesky's people search. */
    val people: StateFlow<List<Actor>> = _people.asStateFlow()

    private var peopleSearch: Job? = null

    /**
     * Searches people by name as the reader types. Bluesky handles are whole
     * domains, so a bare name is how most people are found. Waits for a pause
     * in typing and at least two letters, so a word costs one request and not
     * one per keystroke. A pasted link or a full handle needs no search.
     */
    fun searchPeople(query: String) {
        peopleSearch?.cancel()
        // A new query, a new try: an offline refusal is not kept on a paste made again.
        _followRefused.value = null
        val text = query.trim().removePrefix("@")
        if (text.length < 2 || '/' in text) {
            _people.value = emptyList()
            return
        }
        peopleSearch = viewModelScope.launch {
            delay(SEARCH_PAUSE_MS)
            _people.value = (api.searchActors(text) as? Outcome.Success)?.value.orEmpty()
        }
    }

    private data class Summary(
        val name: String?,
        val avatarUrl: String?,
        val lastPostMillis: Long?,
        val sensitive: Boolean = false,
        val signedInOnly: Boolean = false
    )

    private val summaries = MutableStateFlow<Map<String, Summary>>(emptyMap())

    /** Sorted by name, because this list is for finding an account, not for reading. */
    val rows: StateFlow<List<AccountRow>> = combine(store.accounts, summaries) { accounts, known ->
        accounts.map { account ->
            val summary = known[account.handle.lowercase()]
            AccountRow(
                handle = account.handle,
                name = summary?.name ?: account.displayName,
                avatarUrl = summary?.avatarUrl,
                lastPostMillis = summary?.lastPostMillis,
                folder = account.folder,
                sensitive = summary?.sensitive == true,
                signedInOnly = summary?.signedInOnly == true,
                hideReposts = account.hideReposts,
                hideQuotes = account.hideQuotes
            )
        }.sortedBy { (it.name ?: it.handle).lowercase() }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        store.accounts.onEach { refresh() }.launchIn(viewModelScope)
    }

    /** Re-reads avatars and last post dates. Cheap: local files only, no network. */
    fun refresh() {
        viewModelScope.launch {
            summaries.value = store.accounts.value.associate { account ->
                val feed = cache.read(account.handle)
                account.handle.lowercase() to Summary(
                    name = feed?.displayName?.takeIf { it.isNotBlank() && it != account.handle },
                    avatarUrl = feed?.avatarUrl,
                    lastPostMillis = feed?.posts
                        ?.maxOfOrNull { it.publishedAtMillis }
                        ?.takeIf { it > 0L },
                    sensitive = feed?.sensitive == true,
                    signedInOnly = feed?.sensitive != true && feed?.signedInOnly == true
                )
            }
        }
    }

    fun isFollowed(handle: String): Boolean =
        store.accounts.value.any { it.handle.equals(handle, ignoreCase = true) }

    private val _followRefused = MutableStateFlow<Pair<String, String>?>(null)

    /** The last follow refused: the handle and the one line its place shows (its profile page's own words). */
    val followRefused: StateFlow<Pair<String, String>?> = _followRefused.asStateFlow()

    fun follow(handle: String) {
        // An account Bluesky labels, or one asking for signed-in readers, is never followed, even by a stray call: the
        // people search's labels, else a profile read before (FeedCache keeps the mark), as Frontr's follow refuses a
        // community its cache marks sensitive. A pasted link or handle whose profile was never read has it read first
        // (FeedRepository.loadFeed: getProfile, then decideAccount through leaveOutSensitive), as
        // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/data/repository/FeedRepository.kt#leaveOutSensitive
        // keeps a community marked sensitive out; offline, nothing is followed and the line says so.
        viewModelScope.launch {
            // Already followed: no profile is fetched.
            if (isFollowed(handle)) return@launch
            val actor = _people.value.firstOrNull { it.handle.equals(handle, ignoreCase = true) }
            if (actor?.sensitive == true || actor?.signedInOnly == true) return@launch
            // The profile read before (FeedCache), else the search's labels, else the profile read now.
            val feed = cache.read(handle) ?: if (actor != null) null else {
                when (val outcome = feeds.loadFeed(handle)) {
                    is Outcome.Success -> outcome.value
                    is Outcome.Failure -> {
                        _followRefused.value = handle to outcome.error.present().headline
                        return@launch
                    }
                }
            }
            if (feed?.neverShown == true) {
                _followRefused.value = handle to
                    if (feed.sensitive) "This account is marked sensitive" else "This account asks readers to sign in"
                return@launch
            }
            _followRefused.value = null
            store.add(handle)
        }
    }

    // https://raw.githubusercontent.com/213YaZ786/LinkedOut/main/app/src/main/java/com/linkedout/app/feature/accounts/AccountsViewModel.kt#unfollow
    fun unfollow(handle: String) = store.remove(handle)

    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/accounts/AccountsViewModel.kt#setFolder
    // not ported: folder (in app/src/main/java/com/yid/app/feature/accounts/AccountsViewModel.kt#setFolder)
    fun setHideReposts(handle: String, hide: Boolean) = store.setHideReposts(handle, hide)

    fun setHideQuotes(handle: String, hide: Boolean) = store.setHideQuotes(handle, hide)

    /** Every folder, Main first. */
    val folders: StateFlow<List<String>> = store.folders

    /** Returns the folder to open, the existing one when the name is taken. */
    fun createFolder(name: String): String? = store.createFolder(name)

    fun setFolder(handle: String, folder: String) = store.setFolder(handle, folder)

    fun deleteFolder(name: String) = store.deleteFolder(name)

    /**
     * Returns the folder's new name. When Home was showing it, Home moves to
     * the new name with it rather than falling back to every account.
     */
    fun renameFolder(from: String, to: String): String? {
        val renamed = store.renameFolder(from, to) ?: return null
        if (settings.current.homeFolder == from) settings.update { it.copy(homeFolder = renamed) }
        return renamed
    }

    companion object {
        private const val SEARCH_PAUSE_MS = 400L

        /**
         * The query as a handle, or null when it cannot be one.
         *
         * A Bluesky handle is a whole domain, nytimes.com or jane.bsky.social, so
         * a bare word is not one: it is a name to search for instead. A pasted
         * link is read as a link, a profile gives its account and a post its
         * author, with or without the scheme.
         */
        fun asHandle(query: String): String? {
            val trimmed = query.trim().removePrefix("@")
            if ('/' !in trimmed) return FollowedAccount.normalise(trimmed)
            val url = if ("://" in trimmed) trimmed else "https://$trimmed"
            return when (val link = BskyLink.parse(url)) {
                is BskyLink.Profile -> link.actor
                is BskyLink.Post -> link.actor
                is BskyLink.Pack, null -> null
            }
        }

        // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/accounts/AccountsViewModel.kt#asHandle
        // not ported: asHandle (in app/src/main/java/com/yid/app/feature/accounts/AccountsViewModel.kt#asHandle)
        /** The query as a link to a starter pack or a list, with or without the scheme, or null when it is not one. */
        fun asPack(query: String): BskyLink.Pack? {
            val trimmed = query.trim()
            if ('/' !in trimmed) return null
            val url = if ("://" in trimmed) trimmed else "https://$trimmed"
            return BskyLink.parse(url) as? BskyLink.Pack
        }
    }
}
