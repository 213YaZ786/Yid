package com.yid.app.feature.post

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.yid.app.core.media.MediaDownloader
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.Post
import com.yid.app.core.model.QuotesSort
import com.yid.app.data.mute.MutedWord
import com.yid.app.data.mute.MutedWordStore
import com.yid.app.data.read.ReadMarks
import com.yid.app.data.settings.SettingsStore
import com.yid.app.feature.media.MediaViewer
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.DropdownMenuGroup
import com.yid.app.ui.component.EmptyZone
import com.yid.app.ui.component.ErrorPanel
import com.yid.app.ui.component.FeedFooter
import com.yid.app.ui.component.FloatingFrame
import com.yid.app.ui.component.FloatingTop
import com.yid.app.ui.component.GlassMenu
import com.yid.app.ui.component.ListFooter
import com.yid.app.ui.component.LoadingMark
import com.yid.app.ui.component.LocalInlinePlaying
import com.yid.app.ui.component.MenuPill
import com.yid.app.ui.component.MutedPost
import com.yid.app.ui.component.PostCard
import com.yid.app.ui.component.PullRevealBox
import com.yid.app.ui.component.RejectOnFailure
import com.yid.app.ui.component.ScrollUpButton
import com.yid.app.ui.component.SelectableDropdownMenuItem
import com.yid.app.ui.component.navigationBarBottom
import com.yid.app.ui.component.rememberInlineTarget
import com.yid.app.ui.icon.YidIcons
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/** The posts that quote the post [uri], opened by the Quotes button of its page. */
// The page is a profile's, its posts read and drawn the same way, under the title of Bluesky's own page of quotes:
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/feed/FeedScreen.kt#FeedScreen
// https://raw.githubusercontent.com/bluesky-social/social-app/main/src/view/com/post-thread/PostQuotes.tsx#PostQuotes
// not ported: FeedScreen (in app/src/main/java/com/yid/app/feature/feed/FeedScreen.kt#FeedScreen)
// The count under Bluesky's title stays out: the post's row says it once.
@Composable
fun QuotesScreen(
    uri: String,
    onOpenPost: (Post) -> Unit,
    onOpenFeed: (String) -> Unit,
    viewModel: QuotesViewModel = koinViewModel()
) {
    val state by viewModel.state.collectAsState()
    RejectOnFailure(state.error)
    val downloader: MediaDownloader = koinInject()
    val settingsStore: SettingsStore = koinInject()
    val settings by settingsStore.settings.collectAsState()
    // The posts Home has seen go by, dimmed here too. Unknown until the file is read.
    val readMarks: ReadMarks = koinInject()
    val readIds by readMarks.read.collectAsState()
    val marksReady by readMarks.readyState.collectAsState()
    val mutedWords by koinInject<MutedWordStore>().items.collectAsState()

    LaunchedEffect(uri) { viewModel.load(uri) }

    PostQuotes(
        state = state,
        showStats = settings.showCounts,
        readIds = if (marksReady) readIds else emptySet(),
        mutedWords = mutedWords,
        onSort = viewModel::setSort,
        onRefresh = viewModel::refresh,
        onEndReached = viewModel::loadMore,
        onOpenPost = onOpenPost,
        onOpenFeed = onOpenFeed,
        onDownload = { item, post -> downloader.download(item, post.authorHandle, post.permalink) }
    )
}

/** [QuotesScreen] over data handed in, so the screenshot test draws the real page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PostQuotes(
    state: QuotesUiState,
    showStats: Boolean,
    onSort: (QuotesSort) -> Unit,
    onRefresh: () -> Unit,
    onEndReached: (Boolean) -> Unit,
    onOpenPost: (Post) -> Unit,
    onOpenFeed: (String) -> Unit,
    onDownload: (MediaItem, Post) -> Unit,
    readIds: Set<String> = emptySet(),
    mutedWords: List<MutedWord> = emptyList()
) {
    val uriHandler = LocalUriHandler.current
    val listState = rememberLazyListState()
    val motion = MaterialTheme.motionScheme
    var viewing by remember { mutableStateOf<Pair<Post, Int>?>(null) }
    var revealed by remember { mutableStateOf(setOf<String>()) }
    val shown = state.posts.orEmpty()

    viewing?.let { (post, index) ->
        MediaViewer(
            postId = post.id,
            media = post.media,
            startIndex = index,
            onDownload = { onDownload(it, post) },
            onDismiss = { viewing = null }
        )
    }

    val shouldLoadMore by remember(shown.size) {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            shown.isNotEmpty() && last >= shown.size - 5
        }
    }
    LaunchedEffect(shouldLoadMore, state.canLoadMore, state.pagingFailed) {
        if (shouldLoadMore) onEndReached(false)
    }

    val inline = rememberInlineTarget(listState = listState, posts = shown, keyOf = { it.id }, paused = viewing != null)
    CompositionLocalProvider(LocalInlinePlaying provides inline) {
        FloatingFrame(
            bottom = navigationBarBottom(),
            scroll = listState,
            softEdge = true,
            top = { FloatingTop("Quotes") },
            overlay = {
                val scope = rememberCoroutineScope()
                val farFromTop by remember { derivedStateOf { listState.firstVisibleItemIndex >= 5 } }
                ScrollUpButton(
                    visible = farFromTop,
                    icon = YidIcons.ArrowUp,
                    onClick = { scope.launch { listState.animateScrollToItem(0) } },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp + navigationBarBottom())
                )
            }
        ) { padding ->
            PullRevealBox(
                // The first read has the page's own mark, a refresh the pull's.
                isRefreshing = state.loading && state.posts != null,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = LocalReadableInset.current,
                        end = LocalReadableInset.current,
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding()
                    )
                ) {
                    // The order stays while its quotes are read. Nothing to order on a page with no quote.
                    if (shown.isNotEmpty() || state.loading || state.error != null) item(key = "sort") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            SortedPostQuotes(quoteSort = state.sort, setQuoteSort = onSort)
                        }
                    }
                    if (state.loading && state.posts == null) item(key = "loading") {
                        Box(Modifier.fillParentMaxHeight(0.6f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            LoadingMark(size = 72.dp)
                        }
                    }
                    state.error?.let {
                        item(key = "error") {
                            ErrorPanel(
                                modifier = if (shown.isEmpty()) Modifier.fillParentMaxHeight(0.6f) else Modifier.padding(vertical = 16.dp),
                                error = it,
                                onRetry = onRefresh
                            )
                        }
                    }
                    if (shown.isEmpty() && !state.loading && state.error == null) item(key = "empty") {
                        EmptyZone(title = "No quotes yet", message = "", modifier = Modifier.fillParentMaxHeight(0.7f))
                    }
                    items(shown, key = { it.id }) { post ->
                        val row = Modifier.animateItem(motion.defaultEffectsSpec(), motion.defaultSpatialSpec(), motion.defaultEffectsSpec())
                        MutedPost(post, mutedWords, revealed, onReveal = { revealed = revealed + it }, modifier = row) {
                            PostCard(
                                post = post,
                                read = post.id in readIds,
                                onClick = { onOpenPost(post) },
                                onOpenProfile = onOpenFeed,
                                onOpenLink = { uriHandler.openUri(it) },
                                onDownload = { onDownload(it, post) },
                                showStats = showStats,
                                onOpenMedia = { index -> viewing = post to index },
                                modifier = row
                            )
                        }
                    }
                    if (shown.isNotEmpty()) item(key = "footer") {
                        ListFooter(
                            footer = when {
                                state.loadingMore -> FeedFooter.Loading
                                state.canLoadMore -> if (state.pagingFailed) FeedFooter.Retry else FeedFooter.More
                                else -> FeedFooter.End
                            },
                            more = "Load more quotes",
                            failed = "More quotes did not load",
                            onLoadMore = { onEndReached(true) },
                            modifier = Modifier.animateItem(motion.defaultEffectsSpec(), motion.defaultSpatialSpec(), motion.defaultEffectsSpec())
                        )
                    }
                }
            }
        }
    }
}

/** Bluesky's Top and Latest, the two orders of the quotes, in the menu the replies' order has. */
// https://raw.githubusercontent.com/bluesky-social/social-app/main/src/screens/PostThread/components/HeaderDropdown.tsx#HeaderDropdown
// not ported: HeaderDropdown (in app/src/main/java/com/yid/app/feature/post/PostDetailScreen.kt#HeaderDropdown)
@Composable
private fun SortedPostQuotes(quoteSort: QuotesSort, setQuoteSort: (QuotesSort) -> Unit) {
    val label = { item: QuotesSort ->
        when (item) {
            QuotesSort.TOP -> "Top"
            QuotesSort.LATEST -> "Latest"
        }
    }
    var open by remember { mutableStateOf(false) }
    Box {
        MenuPill(icon = YidIcons.Tune, label = label(quoteSort), expanded = open, onClick = { open = true }, trailingIcon = YidIcons.ExpandMore)
        GlassMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuGroup(index = 0, count = 1) {
                QuotesSort.entries.forEach { item ->
                    val onPress = {
                        open = false
                        setQuoteSort(item)
                    }
                    SelectableDropdownMenuItem(selected = quoteSort == item, onClick = onPress, text = label(item))
                }
            }
        }
    }
}
