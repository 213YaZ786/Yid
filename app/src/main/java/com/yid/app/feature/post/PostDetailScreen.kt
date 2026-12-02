package com.yid.app.feature.post

import com.yid.app.ui.component.ZoneSurface
import androidx.compose.ui.graphics.Color
import com.yid.app.ui.component.RejectOnFailure
import com.yid.app.ui.component.LoadingMark
import com.yid.app.ui.component.plus
import com.yid.app.ui.component.BoldButton
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.FloatingTopBar
import com.yid.app.ui.component.PostCard
import com.yid.app.core.common.present
import com.yid.app.core.common.AppError
import androidx.compose.material3.TextButton
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import com.yid.app.ui.component.pageCanScroll
import androidx.compose.foundation.layout.size
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.WindowInsets
import com.yid.app.feature.BarAction
import com.yid.app.ui.component.BarTitle
import com.yid.app.ui.component.navigationBarBottom
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import com.yid.app.R
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yid.app.core.media.MediaDownloader
import com.yid.app.data.settings.SettingsStore
import com.yid.app.core.link.LinkRouter
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.feature.media.MediaViewer
import com.yid.app.ui.component.Avatar
import com.yid.app.ui.component.ContextLine
import com.yid.app.ui.component.LinkCardBlock
import com.yid.app.ui.component.MediaBlock
import com.yid.app.ui.component.QuoteBlock
import com.yid.app.ui.component.compactCount
import com.yid.app.ui.component.contextLine
import com.yid.app.ui.icon.YidIcons
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * One post, read in full. Everything comes from the local cache, so opening a
 * post is instant and costs no request. Text is selectable, mentions open the
 * profile in the app, links open the real URL, and sharing uses the bsky.app
 * address so the recipient needs nothing special to open it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostDetailScreen(
    id: String,
    from: String?,
    onBack: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onOpenPost: (Post) -> Unit,
    viewModel: PostDetailViewModel = koinViewModel()
) {
    val state by viewModel.state.collectAsState()
    RejectOnFailure((state.thread as? ThreadState.Failed)?.error)
    val context = LocalContext.current

    LaunchedEffect(id) { viewModel.load(id, from) }

    val post = state.post

    Scaffold(
        // The page's ground is painted under the whole app, see MainActivity.
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        // The page below owns the status and navigation bars once, in its own padding: the folding bar of
        // ConversationView sits in its own Scaffold, which takes none either.
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        // Ported from LinkedOut's PostDetailScreen: the post's own page folds its bar, the waiting and missing page keeps a bar that
        // stays put, a way back while the post loads and when it is gone.
        // https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/post/PostDetailScreen.kt#PostDetailScreen
        // not ported: Crossfade of the states and of the missing page (point 18, the animations)
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (post != null) {
                ConversationView(
                    onBack = onBack,
                    onShare = { share(context, viewModel.shareLink(post)) },
                    post = post,
                    thread = state.thread,
                    onOpenProfile = onOpenProfile,
                    onOpenPost = onOpenPost,
                    onRetry = viewModel::retryThread,
                    shareLink = viewModel.shareLink(post)
                )
            } else {
                Column(
                    Modifier.fillMaxSize().padding(
                        start = LocalReadableInset.current,
                        end = LocalReadableInset.current,
                        bottom = navigationBarBottom()
                    )
                ) {
                    PostBar(onBack = onBack, onShare = null)
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (state.missing) {
                            val error = (state.thread as? ThreadState.Failed)?.error
                            Text(
                                // The server's own reason when it gave one, a deletion or
                                // a suspension, rather than a guess.
                                (error as? AppError.PostUnavailable)
                                    ?.present()?.let { "${it.headline}. ${it.explanation}" }
                                    ?: "This post can't be shown. It may have been deleted, and it is not saved on this phone.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.align(Alignment.Center).padding(32.dp)
                            )
                        } else {
                            LoadingMark(Modifier.align(Alignment.Center), size = 96.dp)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The page's top: the floating bar with "Post", a Back and Share once the post is known.
 * Ported from LinkedOut's PostBar
 * https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/post/PostDetailScreen.kt#PostBar
 * not ported: the AnimatedVisibility of Share and its kept last click (point 18, the animations: Share shows when the post is known)
 * not ported: PostDetailScreen (above, its own port)
 * not ported: ReplyCard (Yiḍ's own, kept as it is, inside ConversationView)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostBar(onBack: () -> Unit, onShare: (() -> Unit)?, scrollBehavior: TopAppBarScrollBehavior? = null) {
    FloatingTopBar(
        scrollBehavior = scrollBehavior,
        title = { BarTitle("Post") },
        navigationIcon = { BarAction(YidIcons.ArrowBack, "Back", onBack) },
        actions = {
            if (onShare != null) BarAction(YidIcons.Share, "Share", onShare)
        }
    )
}

/**
 * The post in the middle of its conversation: what it answers above, then
 * the post itself in full, the author's own thread, and the replies.
 * Ported from LinkedOut's ConversationView
 * https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/post/PostDetailScreen.kt#ConversationView
 * not ported: the animateItem of its rows (point 18, the animations)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConversationView(
    onBack: () -> Unit,
    onShare: () -> Unit,
    post: Post,
    thread: ThreadState,
    onOpenProfile: (String) -> Unit,
    onOpenPost: (Post) -> Unit,
    onRetry: () -> Unit,
    shareLink: String
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val downloader: MediaDownloader = koinInject()
    val settingsStore: SettingsStore = koinInject()
    val settings by settingsStore.settings.collectAsState()
    var viewing by remember { mutableStateOf<Pair<Post, Int>?>(null) }
    val conversation = (thread as? ThreadState.Ready)?.conversation

    viewing?.let { (shown, index) ->
        MediaViewer(
            postId = shown.id,
            media = shown.media,
            startIndex = index,
            onDownload = { downloader.download(it, shown.authorHandle, shown.permalink) },
            onDismiss = { viewing = null }
        )
    }

    @Composable
    fun ReplyCard(item: Post, modifier: Modifier = Modifier) {
        PostCard(
            post = item,
            onClick = { onOpenPost(item) },
            onOpenProfile = onOpenProfile,
            onOpenLink = { uriHandler.openUri(it) },
            onDownload = { downloader.download(it, item.authorHandle, item.permalink) },
            showStats = settings.showCounts,
            onOpenMedia = { index -> viewing = item to index },
            modifier = modifier
        )
    }

    // The bar folds away going down and returns going up, the list full screen
    // (https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/post/PostDetailScreen.kt#ConversationView).
    // The status and navigation bars are the list's own, the Scaffold takes none (the bar clears the status bar itself).
    // Point 40: it returns only at the list's top, so it never covers the replies.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AppBar.kt#exitUntilCollapsedScrollBehavior
    val listState = rememberLazyListState()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { pageCanScroll(listState) })
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { PostBar(onBack = onBack, onShare = onShare, scrollBehavior = scrollBehavior) }
    ) { padding ->
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        // Horizontal padding rather than a narrower list, so a drag in the
        // margins of a wide window scrolls too.
        contentPadding = PaddingValues(
            start = LocalReadableInset.current,
            end = LocalReadableInset.current,
            bottom = navigationBarBottom()
        ).plus(padding)
    ) {
        val ancestors = conversation?.ancestors.orEmpty()
        if (ancestors.isNotEmpty()) {
            item(key = "earlier") { SectionLabel("Earlier in the conversation") }
            items(ancestors, key = { "a" + it.id }) { ReplyCard(it) }
        }

        item(key = "main") {
            PostBody(
                post = post,
                showCounts = settings.showCounts,
                onOpenProfile = onOpenProfile,
                onOpenMedia = { index -> viewing = post to index },
                shareLink = shareLink
            )
        }

        val continuation = conversation?.continuation.orEmpty()
        if (continuation.isNotEmpty()) {
            item(key = "threadlabel") { SectionLabel("Thread") }
            items(continuation, key = { "t" + it.id }) { ReplyCard(it) }
        }

        item(key = "replieslabel") { SectionLabel("Replies") }

        when (thread) {
            ThreadState.Loading -> item(key = "loading") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LoadingMark(size = 22.dp)
                    Text("Loading replies", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            is ThreadState.Failed -> item(key = "failed") {
                val presentation = thread.error.present()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // A saved post that is gone from Bluesky: say so plainly.
                    // There are no replies to fetch and retrying changes nothing.
                    val gone = thread.error as? AppError.PostUnavailable
                    Text(
                        if (gone != null) "No longer available on Bluesky" else "Replies couldn't be loaded",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        if (gone != null) presentation.explanation else presentation.headline,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (gone == null) {
                        BoldButton(onClick = onRetry) { Text("Try again") }
                    }
                }
            }

            is ThreadState.Ready -> {
                val chains = thread.conversation.replies
                if (chains.isEmpty()) {
                    item(key = "noreplies") {
                        Text(
                            "No replies yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(24.dp)
                        )
                    }
                } else {
                    chains.forEachIndexed { chainIndex, chain ->
                        chain.forEachIndexed { index, reply ->
                            item(key = "r$chainIndex-${reply.id}") {
                                // Answers inside a chain sit slightly in, so the
                                // exchange reads as one conversation.
                                ReplyCard(reply, if (index > 0) Modifier.padding(start = 24.dp) else Modifier)
                            }
                        }
                    }
                    item(key = "more") {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            BoldButton(onClick = { LinkRouter.openOutside(context, post.permalink) }) {
                                Text("See all replies on Bluesky")
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PostBody(
    post: Post,
    showCounts: Boolean,
    onOpenProfile: (String) -> Unit,
    onOpenMedia: (Int) -> Unit,
    shareLink: String
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val downloader: MediaDownloader = koinInject()

    // The same zone a post gets in a list, so the opened post reads as the
    // same object, only larger.
    ZoneSurface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(24.dp)
    ) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        post.contextLine()?.let { ContextLine(it, icon = if (post.isPinned) YidIcons.Pin else null) }

        Surface(
            onClick = { onOpenProfile(post.authorHandle) },
            shape = RoundedCornerShape(16.dp),
            // See through: this is a tap target on the zone, not a second
            // card inside the first one.
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Row(
                modifier = Modifier.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Avatar(url = post.avatarUrl, name = post.authorName, size = 48.dp, sharedKey = post.id)
                Column {
                    Text(
                        post.authorName.ifBlank { "@${post.authorHandle}" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "@${post.authorHandle}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (post.text.isNotBlank()) {
            val linkColor = MaterialTheme.colorScheme.primary
            val annotated = remember(post.id, post.text, post.links, post.facets, linkColor) {
                linkify(post.text, post.links, linkColor, onOpenProfile, post.facets)
            }
            SelectionContainer {
                Text(
                    annotated,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 27.sp)
                )
            }
        }

        if (post.media.isNotEmpty()) {
            MediaBlock(
                post = post,
                onDownload = { downloader.download(it, post.authorHandle, post.permalink) },
                onOpen = onOpenMedia
            )
        }

        post.card?.let { card ->
            LinkCardBlock(card = card, onClick = { card.url?.let(uriHandler::openUri) })
        }

        post.quoted?.let { quote ->
            QuoteBlock(
                handle = quote.handle,
                name = quote.name,
                text = quote.text,
                onClick = { uriHandler.openUri(quote.permalink) }
            )
        }

        fullDate(post.publishedAtMillis)?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        post.stats?.takeIf { showCounts }?.let { stats ->
            StatsLine(stats)
        }

        val url = post.permalink
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Straight to the Bluesky app or a browser. Through the app's own link handler
            // this would land back on this screen.
            BoldButton(onClick = { LinkRouter.openOutside(context, url) }, filled = true) { Text("Open on Bluesky") }
            // Share and copy hand out the post's bsky.app address.
            BoldButton(onClick = { share(context, shareLink) }) { Text("Share") }
            BoldButton(onClick = { copy(context, shareLink) }) { Text("Copy link") }
        }
    }
    }
}

/**
 * Every count the source gave, one item per count in a wrapping row, the number bold and its word beside it from the
 * count's plural (ThreadItemAnchor's row of counts, Metrics' plural()). Counts it did not give are not guessed.
 * https://github.com/bluesky-social/social-app/blob/main/src/screens/PostThread/components/ThreadItemAnchor.tsx#ThreadItemAnchor
 * https://github.com/bluesky-social/social-app/blob/main/src/screens/Profile/Header/Metrics.tsx#ProfileHeaderMetrics
 * The FlowRow call, its spacedBy arrangements: https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation-layout/samples/src/main/java/androidx/compose/foundation/layout/samples/FlowRowSample.kt#SimpleFlowRow
 */
// not ported: ThreadItemAnchor (the rest of the anchor post: avatar, name, text, embeds, view and bookmark counts, controls,
// the links to the reposts and quotes lists, the border line and the hiding of a zero count)
// not ported: ProfileHeaderMetrics (the followers, following and posts counts of a profile, drawn by ProfileHeader)
// not ported: SimpleFlowRow (the sample's padding, wrapContentHeight and its demo items)
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StatsLine(stats: PostStats) {
    val replyCount = stats.replies
    val repostCount = stats.reposts
    val quoteCount = stats.quotes
    val likeCount = stats.likes
    val hasEngagement = replyCount != null || repostCount != null || quoteCount != null || likeCount != null
    if (!hasEngagement) return
    // flex_wrap, align_center, rowGap gap_sm, columnGap gap_lg
    FlowRow(
        Modifier.fillMaxWidth(1f),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        replyCount?.let { Plural(it, R.plurals.post_replies) }
        repostCount?.let { Plural(it, R.plurals.post_reposts) }
        quoteCount?.let { Plural(it, R.plurals.post_quotes) }
        likeCount?.let { Plural(it, R.plurals.post_likes) }
    }
}

// formatPostStatCount then Plural in one Text, the look of MTGA's and Frontr's counts: one item per count, never cut.
@Composable
private fun Plural(value: Int, plurals: Int) {
    Text(
        compactCount(value) + " " + pluralStringResource(plurals, value),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        softWrap = false,
        maxLines = 1
    )
}

private fun fullDate(millis: Long): String? {
    if (millis <= 0L) return null
    return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(millis))
}

private fun share(context: Context, url: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
    }
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

/** Android 13 and later confirm the copy themselves, so no toast is added. */
private fun copy(context: Context, url: String) {
    context.getSystemService(ClipboardManager::class.java)
        ?.setPrimaryClip(ClipData.newPlainText("Post link", url))
}
