package com.yid.app.feature.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yid.app.core.common.AppError
import com.yid.app.core.common.Outcome
import com.yid.app.core.link.BskyLink
import com.yid.app.core.model.AccountPack
import com.yid.app.core.model.Actor
import com.yid.app.core.model.FollowedAccount
import com.yid.app.data.accounts.AccountStore
import com.yid.app.data.accounts.FolderNames
import com.yid.app.data.accounts.SubscriptionCodec
import com.yid.app.data.bsky.BskyParser
import com.yid.app.data.repository.FeedRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// A profile's reading state, for a pack of accounts:
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/feed/FeedViewModel.kt#FeedUiState
data class StarterPackUiState(
    val link: BskyLink.Pack? = null,
    val loading: Boolean = true,
    val starterPack: AccountPack? = null,
    val error: AppError? = null,
    /** The handles whose check was taken off, in lower case. Every other account is included. */
    val removed: Set<String> = emptySet(),
    /** The folder chosen in the menu. Null is the one named after the pack. */
    val folder: String? = null
) {
    fun included(profile: Actor): Boolean = profile.handle.lowercase() !in removed

    /** The accounts the button follows: ticked, and not followed yet. */
    fun listItems(followed: Set<String>): List<Actor> =
        starterPack?.accounts.orEmpty().filter { included(it) && it.handle.lowercase() !in followed }

    /** The folder named after the pack: an existing one when the name is taken, whatever its case. */
    fun packFolder(folders: List<String>): String =
        FolderNames.resolve(BskyParser.enforceLen(starterPack?.displayName.orEmpty(), MAX_FOLDER_NAME), folders)

    fun targetFolder(folders: List<String>): String = folder?.takeIf { it in folders } ?: packFolder(folders)

    private companion object {
        const val MAX_FOLDER_NAME = 40
    }
}

/** The accounts of a starter pack or a list, and following the ticked ones at once. */
class StarterPackViewModel(
    private val repository: FeedRepository,
    private val store: AccountStore
) : ViewModel() {

    private val _state = MutableStateFlow(StarterPackUiState())
    val state: StateFlow<StarterPackUiState> = _state.asStateFlow()

    val accounts: StateFlow<List<FollowedAccount>> = store.accounts
    val folders: StateFlow<List<String>> = store.folders

    private var loadedId: String? = null

    /** [id] is the pack's AT URI, checked again here: the page is opened with whatever its address holds. */
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/post/PostDetailViewModel.kt#load
    fun load(id: String) {
        if (loadedId == id) return
        loadedId = id
        _state.value = StarterPackUiState(link = BskyLink.packFromAtUri(id))
        fetchStarterPack()
    }

    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/post/PostDetailViewModel.kt#retryThread
    // not ported: retryThread (in app/src/main/java/com/yid/app/feature/post/PostDetailViewModel.kt#retryThread)
    fun retry() {
        if (_state.value.loading) return
        _state.value = _state.value.copy(loading = true, error = null)
        fetchStarterPack()
    }

    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/post/PostDetailViewModel.kt#fetchThread
    // not ported: fetchThread (in app/src/main/java/com/yid/app/feature/post/PostDetailViewModel.kt#fetchThread)
    private fun fetchStarterPack() {
        val link = _state.value.link
        if (link == null) {
            _state.value = _state.value.copy(loading = false, error = AppError.AccountNotFound(""))
            return
        }
        viewModelScope.launch {
            when (val outcome = repository.loadPack(link)) {
                is Outcome.Success -> _state.value = _state.value.copy(loading = false, starterPack = outcome.value)
                is Outcome.Failure -> _state.value = _state.value.copy(loading = false, error = outcome.error)
            }
        }
    }

    /** Takes an account's check off, or puts it back. */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/components/StarterPack/Wizard/WizardListCard.tsx#L156-L169
    fun onPress(profile: Actor) = _state.update { state ->
        val handle = profile.handle.lowercase()
        state.copy(removed = if (state.included(profile)) state.removed + handle else state.removed - handle)
    }

    fun setFolder(folder: String?) = _state.update { it.copy(folder = folder) }

    /**
     * Follows every ticked account in one write, filed in the folder shown. Home then reads the new ones as after any
     * follow, two at a time. The accounts are those on screen, the source reads them again before it writes.
     */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/screens/StarterPack/StarterPackScreen.tsx#L347-L408
    fun onFollowAll(): Int {
        val followed = store.accounts.value.mapTo(HashSet()) { it.handle.lowercase() }
        val folder = _state.value.targetFolder(store.folders.value)
        return store.addAll(_state.value.listItems(followed).map { SubscriptionCodec.Entry(it.handle, folder) })
    }
}
