package com.yid.app.feature.feed

import com.yid.app.ui.component.ZoneAlertDialog
import com.yid.app.ui.component.EmptyZone
import com.yid.app.ui.component.ScrollUpButton
import com.yid.app.ui.icon.YidIcons
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.yid.app.ui.component.QuietButton
import androidx.compose.ui.graphics.Color
import com.yid.app.ui.component.RejectOnFailure
import com.yid.app.ui.component.rememberHaptics
import com.yid.app.ui.component.LoadingMark
import com.yid.app.ui.component.PullRevealBox
import com.yid.app.ui.component.navigationBarBottom
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.core.media.MediaDownloader
import com.yid.app.data.settings.SettingsStore
import com.yid.app.data.read.ReadMarks
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.feature.media.MediaViewer
import com.yid.app.ui.component.ErrorPanel
import com.yid.app.ui.component.LocalDockPadding
import com.yid.app.ui.component.LocalInlinePlaying
import com.yid.app.ui.component.PostCard
import com.yid.app.ui.component.rememberInlineTarget
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import com.yid.app.data.mute.MutedWordStore
import com.yid.app.ui.component.FeedFooter
import com.yid.app.ui.component.ListFooter
import com.yid.app.ui.component.MutedPost
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.yid.app.ui.component.BoldButton
import com.yid.app.ui.component.ButtonGap
import com.yid.app.ui.component.PageGutter
import com.yid.app.ui.component.mediaGridColumns

// Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/EmptyZone.kt#EmptyZone
// (its title, message, actionLabel and onAction, as this screen's empty states draw it), for a blur with noOverride as
// https://github.com/bluesky-social/social-app/blob/main/src/components/moderation/ContentHider.tsx#ContentHider has
// it: the label alone, no Show. Its one action, for an account already followed, is Unfollow (the screen's dialog).
// As Frontr's SensitiveCommunity; an account asking for signed-in readers names that instead.
// not ported: EmptyZone's icon and iconShape (a title alone)
// not ported: ContentHider (its pane, override, labelName, ModerationDetailsDialog and "Learn more": nothing to show,
// explain or open), ignoreMute and isJustAMute (muted words fold a post in FoldedPost)
/** What the page of an account Bluesky labels shows: one centred line, and Unfollow when it is followed. */
@Composable
internal fun SensitiveAccount(signedInOnly: Boolean, isFollowing: Boolean, onAction: () -> Unit, modifier: Modifier = Modifier) {
    EmptyZone(
        title = if (signedInOnly) "This account asks readers to sign in" else "This account is marked sensitive",
        message = "",
        actionLabel = if (isFollowing) "Unfollow" else null,
        onAction = if (isFollowing) onAction else null,
        modifier = modifier
    )
}

/**
 * The page's sections under its header, one button each, the one shown filled.
 * https://raw.githubusercontent.com/bluesky-social/social-app/main/src/view/com/pager/TabBar.web.tsx#TabBar
 * not ported: onPressItem (platform: two buttons that never scroll sideways, a second tap does nothing)
 */
@Composable
private fun TabBar(items: List<String>, selectedPage: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGap, Alignment.CenterHorizontally)) {
        items.forEachIndexed { i, item ->
            BoldButton(onClick = { onSelect(i) }, filled = i == selectedPage) {
                Text(item, Modifier.semantics { selected = i == selectedPage })
            }
        }
    }
}

/**
 * One account: Bluesky's compact profile header as the list's first item, then its posts, or its media.
 *
 * The header is always there, even before anything loaded, so you can follow an account whose feed is momentarily
 * unreachable. No bar is drawn (the system gesture goes back, the pull refreshes), even once the header has left.
 * Ports:
 * https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/feed/FeedScreen.kt#FeedScreen
 * not ported: kind and AccountKind (LinkedIn's person and company pages: a Bluesky account is one kind)
 * not ported: PullToRefreshBox and LinkedOut's own PullIndicator (Yiḍ calls the kit's PullRevealBox, requests.md point 3)
 * not ported: LinkedOut's glass backdrop under the list and ScrollUpButton (Yiḍ's profile has neither today)
 * not ported: "LinkedIn shows no posts" (LinkedIn's visitor wall; Bluesky has none)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    handle: String,
    onBack: () -> Unit,
    onOpenPost: (Post) -> Unit,
    onOpenFeed: (String) -> Unit,
    /** Search on this account alone, by its handle (requests.md point 72). */
    onOpenSearch: (String) -> Unit = {},
    viewModel: FeedViewModel = koinViewModel()
) {
    val state by viewModel.state.collectAsState()
    val haptics = rememberHaptics()
    var confirmUnfollow by remember { mutableStateOf(false) }
    if (confirmUnfollow) {
        ZoneAlertDialog(
            onDismissRequest = { confirmUnfollow = false },
            refuseObscuredTaps = true,
            title = { Text("Unfollow?") },
            confirmButton = {
                QuietButton(onClick = {
                    confirmUnfollow = false
                    haptics.done()
                    viewModel.toggleFollow()
                }) { Text("Unfollow") }
            },
            dismissButton = { QuietButton(onClick = { confirmUnfollow = false }) { Text("Cancel") } }
        )
    }
    RejectOnFailure(state.error)
    RejectOnFailure(state.media.error)
    val followed by viewModel.followed.collectAsState()
    val isFollowing = followed.any { it.handle.equals(handle, ignoreCase = true) }
    val uriHandler = LocalUriHandler.current
    val downloader: MediaDownloader = koinInject()
    val settingsStore: SettingsStore = koinInject()
    val settings by settingsStore.settings.collectAsState()
    // The posts Home has seen go by, dimmed here too (point 52); unknown until the file is read.
    val readMarks: ReadMarks = koinInject()
    val readIds by readMarks.read.collectAsState()
    val marksReady by readMarks.readyState.collectAsState()
    val listState = rememberLazyListState()
    // Post id, attachments, start index. The id is what lets the viewer find
    // a saved copy, and it is empty for the avatar and the banner, which belong to no post.
    var viewing by remember { mutableStateOf<Triple<String, List<MediaItem>, Int>?>(null) }


    val feed = state.feed
    val name = feed?.displayName?.takeIf { it.isNotBlank() && it != handle }

    // The account's two sections, for as long as the page is open (requests.md point 71).
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/view/screens/Profile.tsx#ProfileScreenLoaded
    // not ported: ProfileScreenLoaded (in app/src/main/java/com/yid/app/feature/feed/FeedScreen.kt#FeedScreen)
    // not ported: onPressCompose, onRefresh, onCurrentPageSelected, scrollSectionToTop, navToWizard (platform: a pager with an account signed in)
    // not ported: renderHeader (in app/src/main/java/com/yid/app/feature/feed/ProfileHeader.kt#ProfileHeader)
    var currentPage by rememberSaveable { mutableIntStateOf(0) }
    val sectionTitles = listOf("Posts", "Media")
    val mediaIndex = 1
    val showMedia = feed != null && currentPage == mediaIndex
    val mediaPosts = state.media.posts.orEmpty()

    viewing?.let { (postId, media, index) ->
        // The viewer holds the post's id only (empty for the avatar and the banner, which
        // belong to no post): the post is looked up in the list it was opened from.
        val viewed = (if (showMedia) mediaPosts else feed?.posts.orEmpty()).firstOrNull { it.id == postId }
        MediaViewer(
            postId = postId,
            media = media,
            startIndex = index,
            onDownload = { downloader.download(it, handle, viewed?.permalink) },
            onDismiss = { viewing = null },
            // From the grid the post itself is not on screen, so the viewer leads to it, as Saved media does.
            onOpenPost = viewed?.takeIf { showMedia }?.let { post ->
                {
                    viewing = null
                    onOpenPost(post)
                }
            }
        )
    }

    LaunchedEffect(handle) { viewModel.load(handle) }
    LaunchedEffect(showMedia) { if (showMedia) viewModel.loadMedia() }

    val shown = feed?.posts.orEmpty()
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/components/moderation/PostHider.tsx#PostHider
    // As Home: a post with a muted word is folded, Show opens it for this visit only.
    // not ported: PostHider's Link, cause icon, learn more tap, ModerationDetailsDialog, LayoutAnimation, the Hide label
    // and the profile cache (the kit's FoldedPost draws the row)
    val mutedWords by koinInject<MutedWordStore>().items.collectAsState()
    var revealed by remember { mutableStateOf(setOf<String>()) }
    // Each list has its own pages, its own failure and its own end.
    val canMore = if (showMedia) state.media.canLoadMore else state.canLoadMore
    val pagingFailed = if (showMedia) state.media.pagingFailed else state.pagingFailed
    val loadingMore = if (showMedia) state.media.loadingMore else state.loadingMore
    val medias = remember(mediaPosts, mutedWords, revealed) { mediaItemsFromChains(mediaPosts, mutedWords, revealed) }
    val readable = LocalReadableInset.current
    val columns = mediaGridColumns(with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } - readable * 2)

    // In the grid the end is counted in its rows. A page whose media are all folded on a muted word does not ask for
    // the next one by itself: the footer's button goes on.
    val rows = if (showMedia) (medias.size + columns - 1) / columns else shown.size
    val shouldLoadMore by remember(rows) {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            rows > 0 && last >= rows - 5
        }
    }
    LaunchedEffect(shouldLoadMore, canMore, pagingFailed, showMedia, medias.size.takeIf { showMedia }) {
        if (shouldLoadMore) if (showMedia) viewModel.loadMoreMedia() else viewModel.loadMore()
    }

    // An account Bluesky labels, or one that asks for signed-in readers: its page says so and nothing else, no header,
    // no post, no Follow. Already followed, its one action is Unfollow, else the reader could never drop it.
    if (feed?.neverShown == true) {
        SensitiveAccount(
            signedInOnly = !feed.sensitive,
            isFollowing = isFollowing,
            onAction = { confirmUnfollow = true },
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    // No bar on a profile (point 49): the header alone names it, back is the system's, refresh is the pull down. The
    // name bar that came in once the header had scrolled away goes, with its scroll behaviour and its state, as
    // Frontr's FeedScreen has none. [onBack] stays for the navigation host.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/feed/FeedScreen.kt#FeedScreen
    // The scaffold's padding stays unused: the list takes the insets itself, and using it would move the page.
    @Suppress("UnusedMaterial3ScaffoldPaddingParameter")
    Scaffold(
        // The page's ground is painted under the whole app, see MainActivity.
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        // The header starts at the window's top, its banner under the status bar: the list takes the insets itself.
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { _ ->
        Box(Modifier.fillMaxSize()) {
            val inline = rememberInlineTarget(
                listState = listState,
                posts = shown,
                keyOf = { it.id },
                paused = viewing != null || showMedia
            )
            CompositionLocalProvider(LocalInlinePlaying provides inline) {
                // The pull is Yiḍ's own mark at 72 dp alone in the layer, the list in place (the kit's PullRevealBox).
                // While the first load runs (no feed yet) the page's load mark shows alone, under the header.
                val pull = rememberPullToRefreshState()
                // It reads the list on screen again, the posts or the media.
                val pulling = if (showMedia) state.media.loading && state.media.posts != null else state.loading && feed != null
                val motion = MaterialTheme.motionScheme
                PullRevealBox(
                    isRefreshing = pulling,
                    onRefresh = { if (showMedia) viewModel.refreshMedia() else viewModel.refresh() },
                    modifier = Modifier.fillMaxSize(),
                    state = pull
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        // The header starts at the window's top, so the top is not padded. The readable inset is on
                        // the rows, not the list, so a drag in the margins of a wide window scrolls too and the
                        // banner stays edge to edge.
                        contentPadding = PaddingValues(bottom = navigationBarBottom() + LocalDockPadding.current)
                    ) {
                        item(key = "header") {
                            ProfileHeader(
                                handle = handle,
                                name = name,
                                feed = feed,
                                isFollowing = isFollowing,
                                // Follow only once the profile is read (its labels known, FeedViewModel.toggleFollow);
                                // Unfollow always. As Frontr's FeedScreen offers no Follow it cannot honour:
                                // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/feed/FeedScreen.kt#FeedScreen
                                onToggleFollow = if (isFollowing || feed != null) {
                                    {
                                        // Following answers at once; unfollowing asks first, a stray
                                        // tap on "Following" must not drop an account.
                                        if (isFollowing) {
                                            confirmUnfollow = true
                                        } else {
                                            haptics.done()
                                            viewModel.toggleFollow()
                                        }
                                    }
                                } else null,
                                // The profile's picture addresses are the originals (BskyParser keeps avatar and banner whole).
                                onOpenAvatar = { url ->
                                    viewing = Triple("", listOf(MediaItem(previewUrl = url, downloadUrl = url, type = MediaType.PHOTO)), 0)
                                },
                                // Shell.tsx onPressBanner opens the lightbox: the viewer gets the banner.
                                // https://github.com/bluesky-social/social-app/blob/main/src/screens/Profile/Header/Shell.tsx#onPressBanner
                                // not ported: the lightbox's own moderation and thumbRect
                                onOpenBanner = { url ->
                                    viewing = Triple("", listOf(MediaItem(previewUrl = url, downloadUrl = url, type = MediaType.PHOTO)), 0)
                                },
                                // The saved posts name their author by handle, and a page opened from a mention has only
                                // the DID until its profile is read.
                                onOpenSearch = (feed?.handle ?: handle).takeUnless { it.startsWith("did:") }?.let { author ->
                                    { onOpenSearch(author) }
                                }
                            )
                        }

                        // The sections once the profile is read, buttons under its header where Bluesky has a pager's tabs.
                        if (feed != null) item(key = "sections") {
                            TabBar(
                                items = sectionTitles,
                                selectedPage = currentPage,
                                onSelect = { currentPage = it },
                                modifier = Modifier.padding(horizontal = LocalReadableInset.current + PageGutter).padding(bottom = 8.dp)
                            )
                        }

                        if (showMedia) {
                            pagedMediaGrid(
                                state.media, medias, columns, Modifier.padding(horizontal = readable),
                                onRefresh = viewModel::refreshMedia, onLoadMore = { viewModel.loadMoreMedia(manual = true) }
                            ) { item ->
                                val post = item.post
                                AccountMediaTile(item, { viewing = Triple(post.id, post.media, item.mediaIndex) }, { onOpenPost(post) })
                            }
                            return@LazyColumn
                        }

                        // The profile's load mark for the first load, in the page under the header; a refresh of a
                        // profile already shown has the pull's own mark.
                        if (state.loading && feed == null) {
                            item(key = "loading") {
                                Box(Modifier.fillMaxWidth().padding(48.dp).animateItem(motion.defaultEffectsSpec(), motion.defaultSpatialSpec(), motion.defaultEffectsSpec()), contentAlignment = Alignment.Center) {
                                    LoadingMark(size = 72.dp)
                                }
                            }
                        }

                        state.error?.let {
                            item(key = "error") {
                                // EmptyZone under ErrorPanel sets the page's gutter itself: only the readable inset here.
                                ErrorPanel(
                                    modifier = Modifier.padding(horizontal = LocalReadableInset.current).padding(vertical = 16.dp).animateItem(motion.defaultEffectsSpec(), motion.defaultSpatialSpec(), motion.defaultEffectsSpec()),
                                    error = it,
                                    onRetry = viewModel::refresh
                                )
                            }
                        }

                        // A profile without posts says so, one title and one instruction (requests.md point 38), under its header.
                        // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/timeline/TimelineScreen.kt#TimelineScreen
                        if (shown.isEmpty()) {
                            if (!state.loading && state.error == null) item(key = "empty") {
                                EmptyZone(
                                    title = "No posts yet",
                                    message = "Pull down to refresh",
                                    modifier = Modifier.fillParentMaxHeight(0.5f).padding(horizontal = LocalReadableInset.current).animateItem(motion.defaultEffectsSpec(), motion.defaultSpatialSpec(), motion.defaultEffectsSpec())
                                )
                            }
                            return@LazyColumn
                        }

                        items(shown, key = { it.id }) { post ->
                            val row = Modifier.padding(horizontal = LocalReadableInset.current).animateItem(motion.defaultEffectsSpec(), motion.defaultSpatialSpec(), motion.defaultEffectsSpec())
                            MutedPost(post, mutedWords, revealed, onReveal = { revealed = revealed + it }, modifier = row) {
                                PostCard(
                                    post = post,
                                    read = marksReady && post.id in readIds,
                                    onClick = { onOpenPost(post) },
                                    onOpenProfile = onOpenFeed.takeIf { !post.authorHandle.equals(handle, ignoreCase = true) },
                                    onOpenLink = { uriHandler.openUri(it) },
                                    onDownload = { downloader.download(it, post.authorHandle, post.permalink) },
                                    showStats = settings.showCounts,
                                    onOpenMedia = { index -> viewing = Triple(post.id, post.media, index) },
                                    modifier = row
                                )
                            }
                        }

                        item(key = "footer") {
                            ListFooter(
                                footer = when {
                                    loadingMore -> FeedFooter.Loading
                                    canMore -> if (pagingFailed) FeedFooter.Retry else FeedFooter.More
                                    else -> FeedFooter.End
                                },
                                more = "Load older posts",
                                failed = "Older posts did not load",
                                onLoadMore = { viewModel.loadMore(manual = true) },
                                modifier = Modifier.animateItem(motion.defaultEffectsSpec(), motion.defaultSpatialSpec(), motion.defaultEffectsSpec()).padding(horizontal = LocalReadableInset.current)
                            )
                        }
                    }
                }
            }
            // The way back to the top, centred above the dock as Home's (requests.md point 41), once the header is far away.
            // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/ui/component/ScrollUpButton.kt#ScrollUpButton
            val scope = rememberCoroutineScope()
            val farFromTop by remember { derivedStateOf { listState.firstVisibleItemIndex >= 5 } }
            ScrollUpButton(
                visible = farFromTop,
                icon = YidIcons.ArrowUp,
                onClick = { scope.launch { listState.animateScrollToItem(0) } },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp + LocalDockPadding.current)
            )
        }
    }
}
