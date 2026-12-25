package com.yid.app.feature.search

import com.yid.app.ui.component.GlassSearchField
import com.yid.app.ui.component.FloatingFrame
import com.yid.app.ui.component.FloatingTop
import com.yid.app.ui.component.navigationBarBottom
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import com.yid.app.data.read.ReadMarks
import com.yid.app.ui.component.BoldIconButton
import com.yid.app.ui.component.QuietButton
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yid.app.core.media.MediaDownloader
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.Post
import com.yid.app.data.settings.SettingsStore
import com.yid.app.feature.media.MediaViewer
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.data.mute.MutedWord
import com.yid.app.data.mute.MutedWordStore
import com.yid.app.ui.component.LocalLeftHanded
import com.yid.app.ui.component.MutedPost
import com.yid.app.ui.component.OneHandedMode
import com.yid.app.ui.component.PostCard
import com.yid.app.ui.component.mutedWordsBeside
import com.yid.app.ui.component.PageGutter
import androidx.compose.ui.res.pluralStringResource
import com.yid.app.R
import com.yid.app.ui.icon.YidIcons
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

/**
 * Search through every post saved on this phone, instantly and offline. [onBack] stays in the route's signature: the
 * system back returns, the page has no arrow (point 49).
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/search/SearchScreen.kt#SearchScreen
 *
 * Opened from an account's page it is the same page with a fixed [author] and the account's name in the field, as
 * Bluesky's ProfileSearch hands its shell fixedParams and an inputPlaceholder (requests.md point 72):
 * https://raw.githubusercontent.com/bluesky-social/social-app/main/src/screens/Profile/ProfileSearch.tsx#ProfileSearchScreen
 */
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenPost: (Post) -> Unit,
    onOpenFeed: (String) -> Unit,
    /** A tag tapped in a post opens Search with it typed in. */
    initialQuery: String? = null,
    /** The account whose posts alone are searched. */
    author: String? = null,
    viewModel: SearchViewModel = koinViewModel { parametersOf(author) }
) {
    LaunchedEffect(initialQuery) { initialQuery?.let(viewModel::setQuery) }
    val state by viewModel.state.collectAsState()
    val typed by viewModel.typed.collectAsState()
    val downloader: MediaDownloader = koinInject()
    val settingsStore: SettingsStore = koinInject()
    val settings by settingsStore.settings.collectAsState()
    val recentSearchQueries by viewModel.recentSearchQueries.collectAsState()
    // A read post's text dimmed among the results as in the feeds (point 52).
    val readIds by koinInject<ReadMarks>().read.collectAsState()
    val mutedWords by koinInject<MutedWordStore>().items.collectAsState()
    SearchContent(
        state = state,
        typed = typed,
        showCounts = settings.showCounts,
        onQueryChange = viewModel::setQuery,
        onOpenPost = onOpenPost,
        onOpenFeed = onOpenFeed,
        onDownload = { item, post -> downloader.download(item, post.authorHandle, post.permalink) },
        recentSearchQueries = recentSearchQueries,
        onSearchTriggered = viewModel::onSearchTriggered,
        onRemoveItemClick = viewModel::onRemoveItemClick,
        onClearRecentSearches = viewModel::clearRecentSearches,
        readIds = readIds,
        mutedWords = mutedWords,
        author = author
    )
}

/**
 * [SearchScreen] without its view model, downloader and settings: the same field, hint and results, drawn from what it
 * is given, so the screenshot test draws the real screen; [focusRequest] is off on the JVM (no keyboard there). State
 * hoisting of https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/search/SearchScreen.kt#SearchScreen
 */
@Composable
internal fun SearchContent(
    state: SearchUiState,
    typed: String,
    showCounts: Boolean,
    onQueryChange: (String) -> Unit,
    onOpenPost: (Post) -> Unit,
    onOpenFeed: (String) -> Unit,
    onDownload: (MediaItem, Post) -> Unit,
    focusRequest: Boolean = true,
    recentSearchQueries: List<String> = emptyList(),
    onSearchTriggered: (String) -> Unit = {},
    onRemoveItemClick: (String) -> Unit = {},
    onClearRecentSearches: () -> Unit = {},
    readIds: Set<String> = emptySet(),
    mutedWords: List<MutedWord> = emptyList(),
    author: String? = null
) {
    val folding = remember(typed, mutedWords) { mutedWordsBeside(typed, mutedWords) }
    var revealed by remember { mutableStateOf(setOf<String>()) }
    val uriHandler = LocalUriHandler.current
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var viewing by remember { mutableStateOf<Pair<Post, Int>?>(null) }

    if (focusRequest) LaunchedEffect(Unit) { focusRequester.requestFocus() }

    viewing?.let { (post, index) ->
        MediaViewer(
            postId = post.id,
            media = post.media,
            startIndex = index,
            onDownload = { onDownload(it, post) },
            onDismiss = { viewing = null }
        )
    }

    // "Search" bare and the field under it, both pinned in FloatingFrame's top as Settings' title; the results scroll
    // under the pair and fade out (Frontr's point 55, Frontr's SearchScreen.kt:145-174). No bar, no back arrow, no count
    // line: the count is in the field's placeholder.
    val listState = rememberLazyListState()
    // One line, only for a state (requests.md point 38): nothing saved, or no match.
    val hint = when {
        !state.loaded -> null
        state.savedCount == 0 -> "Nothing saved yet"
        typed.isBlank() -> null
        state.results.isEmpty() -> "No saved post matches"
        else -> null
    }
    val placeholder = if (author != null) {
        "Search @$author"
    } else if (state.loaded && state.savedCount > 0) {
        pluralStringResource(
            R.plurals.search_saved_posts, state.savedCount,
            java.text.NumberFormat.getIntegerInstance().format(state.savedCount)
        )
    } else "Search saved posts"

    // Left-handed, Clear is laid first, the sign after the text (ui/component/OneHanded.kt).
    val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
    val sign: @Composable () -> Unit = { Icon(YidIcons.Search, contentDescription = null) }
    val clear: @Composable () -> Unit = {
        if (typed.isNotEmpty()) {
            // A tap target of 48 dp in the field's glass, without a Material icon button.
            Icon(
                YidIcons.Close,
                contentDescription = "Clear",
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { onQueryChange("") }
                    .padding(12.dp)
            )
        }
    }

    FloatingFrame(
        bottom = navigationBarBottom(),
        scroll = listState,
        softEdge = true,
        top = {
            FloatingTop("Search")
            GlassSearchField(
                value = typed,
                onValueChange = onQueryChange,
                placeholder = placeholder,
                onCard = false,
                leadingIcon = if (oneHandedMode == OneHandedMode.START && typed.isNotEmpty()) clear else sign,
                trailingIcon = if (oneHandedMode == OneHandedMode.START && typed.isNotEmpty()) sign else clear,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                // A search is remembered when it is submitted, as NiA's onSearchTriggered on the keyboard's action.
                keyboardActions = KeyboardActions(onSearch = {
                    onSearchTriggered(typed)
                    focus.clearFocus()
                }),
                focusRequester = focusRequester,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PageGutter)
            )
        }
    ) { padding ->
        val motion = MaterialTheme.motionScheme
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            // Horizontal padding rather than a narrower list, so a drag in
            // the margins of a wide window scrolls too.
            contentPadding = PaddingValues(
                start = LocalReadableInset.current,
                end = LocalReadableInset.current,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding()
            )
        ) {
            // The hint, under the field, placed with animateItem as the posts are.
            if (hint != null) {
                item(key = "status") {
                    Text(
                        hint,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 32.dp).animateItem(motion.defaultEffectsSpec(), motion.defaultSpatialSpec(), motion.defaultEffectsSpec())
                    )
                }
            }

            // The field empty: the recent searches, as NiA's EmptyQuery state draws RecentSearchesBody; none, nothing.
            if (typed.isBlank() && recentSearchQueries.isNotEmpty()) {
                item(key = "recent") {
                    RecentSearchesBody(
                        recentSearchQueries = recentSearchQueries,
                        onClearRecentSearches = onClearRecentSearches,
                        onRecentSearchClicked = {
                            onQueryChange(it)
                            onSearchTriggered(it)
                            focus.clearFocus()
                        },
                        onRemoveItemClick = onRemoveItemClick,
                        modifier = Modifier.animateItem(motion.defaultEffectsSpec(), motion.defaultSpatialSpec(), motion.defaultEffectsSpec())
                    )
                }
            }

            items(state.results, key = { it.id }) { post ->
                val row = Modifier.animateItem(motion.defaultEffectsSpec(), motion.defaultSpatialSpec(), motion.defaultEffectsSpec())
                // Folded on a muted word as in the feeds, a word being searched for itself aside (requests.md point 63).
                MutedPost(post, folding, revealed, onReveal = { revealed = revealed + it }, modifier = row) {
                    PostCard(
                        post = post,
                        read = post.id in readIds,
                        onClick = {
                            focus.clearFocus()
                            onOpenPost(post)
                        },
                        onOpenProfile = onOpenFeed,
                        onOpenLink = { uriHandler.openUri(it) },
                        onDownload = { onDownload(it, post) },
                        showStats = showCounts,
                        onOpenMedia = { index -> viewing = post to index },
                        marks = typed,
                        modifier = row
                    )
                }
            }
        }
    }
}

/**
 * The recent searches under an empty field: Now in Android's RecentSearchesBody (its bold title, then each query a row
 * whose tap searches it again, the clear action), each row Bluesky's SearchHistoryItem (the query, then a round action
 * "Remove <q>" at its end) and Bluesky's "Clear all" under the title's list; rows on the page's gutter.
 * https://github.com/android/nowinandroid/blob/main/feature/search/impl/src/main/kotlin/com/google/samples/apps/nowinandroid/feature/search/impl/SearchScreen.kt#RecentSearchesBody
 * https://github.com/bluesky-social/social-app/blob/main/src/screens/Search/components/SearchHistory.tsx#SearchHistory
 * not ported: NiA's IconButton for the clear (the kit's QuietButton "Clear all" instead, under the list), its inner
 * LazyColumn (the rows are one item of the page's list) and headlineSmall (bodyLarge, the field's own size)
 * not ported: SearchHistory's selectedProfiles, RecentProfileItem and onProfileClick (Bluesky's profile history: the
 * typed text alone is kept)
 * not ported: parseHistoryEntry and countActiveFilters (Yiḍ's search has no filters), the analytics metric
 * not ported: Prompt.Basic (Clear all asks nothing: the words are the reader's own, typed again at no cost)
 */
@Composable
private fun RecentSearchesBody(
    recentSearchQueries: List<String>,
    onClearRecentSearches: () -> Unit,
    onRecentSearchClicked: (String) -> Unit,
    onRemoveItemClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = PageGutter),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Recent searches",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        )
        recentSearchQueries.forEach { recentSearch ->
            SearchHistoryItem(
                q = recentSearch,
                onPress = { onRecentSearchClicked(recentSearch) },
                onRemove = { onRemoveItemClick(recentSearch) }
            )
        }
        QuietButton(onClick = onClearRecentSearches, modifier = Modifier.padding(top = 8.dp)) {
            Text("Clear all")
        }
    }
}

/**
 * One recent search, Bluesky's SearchHistoryItem: the whole query a button that searches it again ("Search for <q>"),
 * the round remove action at its end ("Remove <q>").
 * https://github.com/bluesky-social/social-app/blob/main/src/screens/Search/components/SearchHistory.tsx#SearchHistory
 * not ported: SearchHistoryItem's filter count chip (no filters here)
 */
@Composable
private fun SearchHistoryItem(q: String, onPress: () -> Unit, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Left-handed, the remove action is laid first (ui/component/OneHanded.kt).
        val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
        val remove: @Composable () -> Unit = {
            BoldIconButton(onClick = onRemove) {
                Icon(YidIcons.Close, contentDescription = "Remove $q")
            }
        }
        if (oneHandedMode == OneHandedMode.START) remove()
        Box(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(MaterialTheme.shapes.large)
                .clickable(onClickLabel = "Search for $q", onClick = onPress)
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(q, style = MaterialTheme.typography.bodyLarge)
        }
        if (oneHandedMode == OneHandedMode.END) remove()
    }
}
