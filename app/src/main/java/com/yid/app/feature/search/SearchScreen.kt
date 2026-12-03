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
import com.yid.app.ui.component.PostCard
import com.yid.app.ui.component.PageGutter
import androidx.compose.ui.res.pluralStringResource
import com.yid.app.R
import com.yid.app.ui.icon.YidIcons
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/**
 * Search through every post saved on this phone, instantly and offline. [onBack] stays in the route's signature: the
 * system back returns, the page has no arrow (point 49).
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/search/SearchScreen.kt#SearchScreen
 */
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenPost: (Post) -> Unit,
    onOpenFeed: (String) -> Unit,
    /** A tag tapped in a post opens Search with it typed in. */
    initialQuery: String? = null,
    viewModel: SearchViewModel = koinViewModel()
) {
    LaunchedEffect(initialQuery) { initialQuery?.let(viewModel::setQuery) }
    val state by viewModel.state.collectAsState()
    val typed by viewModel.typed.collectAsState()
    val downloader: MediaDownloader = koinInject()
    val settingsStore: SettingsStore = koinInject()
    val settings by settingsStore.settings.collectAsState()
    SearchContent(
        state = state,
        typed = typed,
        showCounts = settings.showCounts,
        onQueryChange = viewModel::setQuery,
        onOpenPost = onOpenPost,
        onOpenFeed = onOpenFeed,
        onDownload = { item, post -> downloader.download(item, post.authorHandle, post.permalink) }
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
    focusRequest: Boolean = true
) {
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
    val placeholder = if (state.loaded && state.savedCount > 0) {
        pluralStringResource(
            R.plurals.search_saved_posts, state.savedCount,
            java.text.NumberFormat.getIntegerInstance().format(state.savedCount)
        )
    } else "Search saved posts"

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
                leadingIcon = { Icon(YidIcons.Search, contentDescription = null) },
                trailingIcon = {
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
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                focusRequester = focusRequester,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PageGutter)
            )
        }
    ) { padding ->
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
                        modifier = Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 32.dp).animateItem()
                    )
                }
            }

            items(state.results, key = { it.id }) { post ->
                PostCard(
                    post = post,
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
                    modifier = Modifier.animateItem()
                )
            }
        }
    }
}
