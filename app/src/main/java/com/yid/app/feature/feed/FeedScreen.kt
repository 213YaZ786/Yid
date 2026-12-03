package com.yid.app.feature.feed

import com.yid.app.ui.component.ZoneAlertDialog
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import com.yid.app.ui.component.EmptyZone
import com.yid.app.ui.component.ScrollUpButton
import com.yid.app.ui.icon.YidIcons
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.yid.app.ui.component.pageCanScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import com.yid.app.ui.component.QuietButton
import androidx.compose.ui.graphics.Color
import com.yid.app.ui.component.RejectOnFailure
import com.yid.app.ui.component.rememberHaptics
import com.yid.app.ui.component.LoadingMark
import com.yid.app.ui.component.PullRevealBox
import com.yid.app.ui.component.BarTitle
import com.yid.app.ui.component.navigationBarBottom
import com.yid.app.ui.component.BoldButton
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
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.core.media.MediaDownloader
import com.yid.app.data.settings.SettingsStore
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.feature.media.MediaViewer
import com.yid.app.ui.component.FloatingTopBar
import com.yid.app.ui.component.ErrorPanel
import com.yid.app.ui.component.LocalDockPadding
import com.yid.app.ui.component.LocalInlinePlaying
import com.yid.app.ui.component.PostCard
import com.yid.app.ui.component.rememberInlineTarget
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import com.yid.app.data.mute.MutedWordStore
import com.yid.app.feature.timeline.matchAllMuteWords
import com.yid.app.ui.component.FoldedPost

// https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/feed/FeedScreen.kt#FeedFooter
private enum class FeedFooter { Loading, Retry, More, End }

/**
 * One account: Bluesky's compact profile header as the list's first item, then its posts.
 *
 * The header is always there, even before anything loaded, so you can follow an account whose feed is momentarily
 * unreachable. While it is on screen no bar is drawn (the system gesture goes back, the pull refreshes); once it has
 * left, the floating capsule comes in with the name as its title.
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
    val followed by viewModel.followed.collectAsState()
    val isFollowing = followed.any { it.handle.equals(handle, ignoreCase = true) }
    val uriHandler = LocalUriHandler.current
    val downloader: MediaDownloader = koinInject()
    val settingsStore: SettingsStore = koinInject()
    val settings by settingsStore.settings.collectAsState()
    val listState = rememberLazyListState()
    // Post id, attachments, start index. The id is what lets the viewer find
    // a saved copy, and it is empty for the avatar and the banner, which belong to no post.
    var viewing by remember { mutableStateOf<Triple<String, List<MediaItem>, Int>?>(null) }

    val feed = state.feed
    val name = feed?.displayName?.takeIf { it.isNotBlank() && it != handle }
    // Declared before the scroll behaviour, which reads it.
    val headerGone by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }

    viewing?.let { (postId, media, index) ->
        MediaViewer(
            postId = postId,
            media = media,
            startIndex = index,
            // The viewer holds the post's id only (empty for the avatar and the banner, which
            // belong to no post): its address is looked up in the feed.
            onDownload = {
                downloader.download(it, handle, feed?.posts?.firstOrNull { post -> post.id == postId }?.permalink)
            },
            onDismiss = { viewing = null }
        )
    }

    LaunchedEffect(handle) { viewModel.load(handle) }

    val shown = feed?.posts.orEmpty()
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/components/moderation/PostHider.tsx#PostHider
    // As Home: a post with a muted word is folded, Show opens it for this visit only.
    // not ported: PostHider's Link, cause icon, learn more tap, ModerationDetailsDialog, LayoutAnimation, the Hide label
    // and the profile cache (the kit's FoldedPost draws the row)
    val mutedWords by koinInject<MutedWordStore>().items.collectAsState()
    var revealed by remember { mutableStateOf(setOf<String>()) }
    val canMore = state.canLoadMore
    val pagingFailed = state.pagingFailed
    val loadingMore = state.loadingMore

    val shouldLoadMore by remember(shown.size) {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            shown.isNotEmpty() && last >= shown.size - 5
        }
    }
    LaunchedEffect(shouldLoadMore, canMore, pagingFailed) {
        if (shouldLoadMore) viewModel.loadMore()
    }

    // Material's behaviour consumes every upward drag until its bar exists, so with no bar drawn the list never
    // scrolled and the bar never came. canScroll lets it handle scroll only once the bar is on screen.
    // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AppBar.kt#enterAlwaysScrollBehavior
    // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AppBar.kt#EnterAlwaysScrollBehavior
    // not ported: enterAlwaysScrollBehavior (Material's own function is called with canScroll, not copied)
    // not ported: onPreScroll, onPostScroll, onPostFling (the behaviour's connection: Material's own runs, FeedScrollBehaviorTest drives it)
    // not ported: flingAnimationSpec, snapAnimationSpec, isScrollingContentAtStart (the app keeps Material's defaults)
    // Point 40: the bar leaves on the way down and returns only at the list's top (Material's exitUntilCollapsed, the
    // canScroll of PageScroll.kt), and fades in where it stood instead of popping in at once.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AppBar.kt#exitUntilCollapsedScrollBehavior
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { headerGone && pageCanScroll(listState) })
    // The bar's fade and the footer's fades read the theme's expressive effects springs (Suite U19, 2026-12-03).
    // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#MotionScheme
    val motionScheme = MaterialTheme.motionScheme

    Scaffold(
        // The page's ground is painted under the whole app, see MainActivity.
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        // The header starts at the window's top, its banner under the status bar: the list takes the insets itself.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AnimatedVisibility(visible = headerGone, enter = fadeIn(motionScheme.defaultEffectsSpec()), exit = fadeOut(motionScheme.defaultEffectsSpec())) {
                FloatingTopBar(
                    scrollBehavior = scrollBehavior,
                    title = { BarTitle(name ?: "@$handle") }
                )
            }
        }
    ) { _ ->
        Box(Modifier.fillMaxSize()) {
            val inline = rememberInlineTarget(
                listState = listState,
                posts = shown,
                keyOf = { it.id },
                paused = viewing != null
            )
            CompositionLocalProvider(LocalInlinePlaying provides inline) {
                // The pull is Yiḍ's own mark at 72 dp alone in the layer, the list in place (the kit's PullRevealBox).
                // While the first load runs (no feed yet) the page's load mark shows alone, under the header.
                val pull = rememberPullToRefreshState()
                val pulling = state.loading && feed != null
                PullRevealBox(
                    isRefreshing = pulling,
                    onRefresh = viewModel::refresh,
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
                                onToggleFollow = {
                                    // Following answers at once; unfollowing asks first, a stray
                                    // tap on "Following" must not drop an account.
                                    if (isFollowing) {
                                        confirmUnfollow = true
                                    } else {
                                        haptics.done()
                                        viewModel.toggleFollow()
                                    }
                                },
                                // The profile's picture addresses are the originals (BskyParser keeps avatar and banner whole).
                                onOpenAvatar = { url ->
                                    viewing = Triple("", listOf(MediaItem(previewUrl = url, downloadUrl = url, type = MediaType.PHOTO)), 0)
                                },
                                // Shell.tsx onPressBanner opens the lightbox: the viewer gets the banner.
                                // https://github.com/bluesky-social/social-app/blob/main/src/screens/Profile/Header/Shell.tsx#onPressBanner
                                // not ported: the lightbox's own moderation and thumbRect
                                onOpenBanner = { url ->
                                    viewing = Triple("", listOf(MediaItem(previewUrl = url, downloadUrl = url, type = MediaType.PHOTO)), 0)
                                }
                            )
                        }

                        // The profile's load mark for the first load, in the page under the header; a refresh of a
                        // profile already shown has the pull's own mark.
                        if (state.loading && feed == null) {
                            item(key = "loading") {
                                Box(Modifier.fillMaxWidth().padding(48.dp).animateItem(), contentAlignment = Alignment.Center) {
                                    LoadingMark(size = 72.dp)
                                }
                            }
                        }

                        state.error?.let {
                            item(key = "error") {
                                ErrorPanel(
                                    modifier = Modifier.padding(horizontal = LocalReadableInset.current).padding(16.dp).animateItem(),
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
                                    message = "Pull down to refresh.",
                                    modifier = Modifier.fillParentMaxHeight(0.5f).padding(horizontal = LocalReadableInset.current).animateItem()
                                )
                            }
                            return@LazyColumn
                        }

                        items(shown, key = { it.id }) { post ->
                            val mutedWord = remember(post, mutedWords) { matchAllMuteWords(post, mutedWords) }
                            if (mutedWord != null && post.id !in revealed) {
                                Box(Modifier.padding(horizontal = LocalReadableInset.current).padding(vertical = 5.dp).animateItem()) {
                                    FoldedPost(mutedWord, onShow = { revealed = revealed + post.id })
                                }
                                return@items
                            }
                            PostCard(
                                post = post,
                                onClick = { onOpenPost(post) },
                                onOpenProfile = onOpenFeed.takeIf { !post.authorHandle.equals(handle, ignoreCase = true) },
                                onOpenLink = { uriHandler.openUri(it) },
                                onDownload = { downloader.download(it, post.authorHandle, post.permalink) },
                                showStats = settings.showCounts,
                                onOpenMedia = { index -> viewing = Triple(post.id, post.media, index) },
                                modifier = Modifier.padding(horizontal = LocalReadableInset.current).animateItem()
                            )
                        }

                        item(key = "footer") {
                            // https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/feed/FeedScreen.kt#FeedScreen
                            // https://github.com/androidx/androidx/blob/androidx-main/compose/animation/animation/samples/src/main/java/androidx/compose/animation/samples/AnimatedContentSamples.kt#SimpleAnimatedContentSample
                            // The footer's states (mark, button, text) fade through one another: animateContentSize is the
                            // one animator of the height, so AnimatedContent's own size change snaps.
                            // not ported: FeedScreen (the screen is this file's own, only the footer and the animated items are taken)
                            // not ported: simpleAnimatedContentSample (the sample's function; its AnimatedContent is used here, inline)
                            // not ported: foo, bar, baz (the sample's own demo functions)
                            val footer = when {
                                loadingMore -> FeedFooter.Loading
                                canMore -> if (pagingFailed) FeedFooter.Retry else FeedFooter.More
                                else -> FeedFooter.End
                            }
                            Box(
                                modifier = Modifier.animateItem().fillMaxWidth().padding(horizontal = LocalReadableInset.current).animateContentSize().padding(vertical = if (footer == FeedFooter.End) 0.dp else 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedContent(
                                    targetState = footer,
                                    transitionSpec = {
                                        (fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec()))
                                            .using(SizeTransform(clip = false) { _, _ -> snap() })
                                    },
                                    label = "feedFooter"
                                ) { shown ->
                                    when (shown) {
                                        FeedFooter.Loading -> LoadingMark(size = 28.dp)
                                        FeedFooter.Retry -> Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                "Older posts did not load",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            BoldButton(onClick = { viewModel.loadMore(manual = true) }) { Text("Try again") }
                                        }
                                        FeedFooter.More -> BoldButton(onClick = { viewModel.loadMore(manual = true) }) {
                                            Text("Load older posts")
                                        }
                                        // The end of a list says nothing (requests.md point 38).
                                        FeedFooter.End -> Spacer(Modifier.height(0.dp))
                                    }
                                }
                            }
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
