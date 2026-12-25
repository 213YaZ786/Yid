package com.yid.app.feature.post

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import com.yid.app.ui.component.RejectOnFailure
import com.yid.app.ui.component.LoadingMark
import com.yid.app.ui.component.BoldButton
import com.yid.app.ui.component.BoldIconButton
import com.yid.app.ui.component.FloatingFrame
import com.yid.app.ui.component.PageGutter
import com.yid.app.ui.component.StatsRow
import com.yid.app.ui.component.plus
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.PostCard
import com.yid.app.core.common.present
import com.yid.app.core.common.AppError
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import com.yid.app.ui.component.navigationBarBottom
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShapeDefaults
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
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yid.app.core.media.MediaDownloader
import com.yid.app.data.settings.SettingsStore
import com.yid.app.core.link.LinkRouter
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.core.model.ReplySort
import com.yid.app.data.mute.MutedWordStore
import com.yid.app.ui.component.DropdownMenuGroup
import com.yid.app.ui.component.FeedFooter
import com.yid.app.ui.component.GlassMenu
import com.yid.app.ui.component.ListFooter
import com.yid.app.ui.component.LocalLeftHanded
import com.yid.app.ui.component.MenuPill
import com.yid.app.ui.component.MutedPost
import com.yid.app.ui.component.OneHandedMode
import com.yid.app.ui.component.SelectableDropdownMenuItem
import com.yid.app.feature.media.MediaViewer
import com.yid.app.feature.settings.SettingsIcons
import com.yid.app.ui.component.Avatar
import com.yid.app.ui.component.ContextLine
import androidx.compose.runtime.saveable.rememberSaveable
import com.yid.app.ui.component.ContentHider
import com.yid.app.ui.component.EmptyZone
import com.yid.app.ui.component.ModerationUI
import com.yid.app.ui.component.LinkCardBlock
import com.yid.app.ui.component.MediaBlock
import com.yid.app.ui.component.QuoteBlock
import com.yid.app.ui.component.compactCount
import com.yid.app.ui.component.contextLine
import com.yid.app.ui.glass.LocalGlass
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
@Composable
fun PostDetailScreen(
    id: String,
    from: String?,
    @Suppress("UNUSED_PARAMETER") onBack: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onOpenPost: (Post) -> Unit,
    /** The posts that quote this one, by its id. */
    onOpenQuotes: (String) -> Unit,
    viewModel: PostDetailViewModel = koinViewModel()
) {
    val state by viewModel.state.collectAsState()
    RejectOnFailure((state.thread as? ThreadState.Failed)?.error)

    LaunchedEffect(id) { viewModel.load(id, from) }

    val post = state.post

    // No top bar and no arrow (point 49, Frontr's point 54): the system back returns, Share, Open on Bluesky and Copy
    // link are among the post's own buttons. The page's ground is painted under the whole app, see MainActivity; the
    // list scrolls full screen with no fade at its top (point 51, Frontr's point 78): every row shows up to the window's
    // top, under the status bar. PostPage turns FloatingFrame's softEdge off, the kit's own switch, as
    // View.setVerticalFadingEdgeEnabled(false)
    // (https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/view/View.java#setVerticalFadingEdgeEnabled);
    // the waiting and missing states centred on the page (Frontr's PostDetailScreen.kt:137-176).
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/post/PostDetailScreen.kt#PostDetailScreen
    // (its Scaffold and FloatingTopBar left out; onBack stays in the route's signature).
    val listState = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        when {
            // Labelled by Bluesky: one centred line, as the page's other failed states, and nothing else (no Try
            // again, no Open on Bluesky). FeedRepository.loadConversation kept nothing of the post.
            state.sensitive || state.signedInOnly -> SensitivePost(signedInOnly = state.signedInOnly, modifier = Modifier.fillMaxSize())
            post != null -> PostPage(
                listState = listState,
                post = post,
                thread = state.thread,
                onOpenProfile = onOpenProfile,
                onOpenPost = onOpenPost,
                onRetry = viewModel::retryThread,
                shareLink = viewModel.shareLink(post),
                replies = state.replies,
                onSort = { viewModel.refresh(it) },
                onRetrySort = { viewModel.refresh(state.replies.sort, retry = true) },
                onOpenQuotes = { onOpenQuotes(post.id) }
            )
            state.missing -> {
                val error = (state.thread as? ThreadState.Failed)?.error
                Text(
                    // The headline, then its one line under it when it has one.
                    (error as? AppError.PostUnavailable)
                        ?.present()?.let { listOf(it.headline, it.explanation).filter(String::isNotBlank).joinToString("\n") }
                        ?: "This post can't be shown\nNot saved on this phone",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = PageGutter + LocalReadableInset.current)
                )
            }
            else -> LoadingMark(Modifier.align(Alignment.Center), size = 96.dp)
        }
    }
}

// Ported from https://github.com/bluesky-social/social-app/blob/main/src/components/moderation/ContentHider.tsx#ContentHider
// (a blur with noOverride: its label alone, no Show), as Frontr's SensitivePost. Drawn on the kit's EmptyZone, as the
// screens' empty states. An author asking for signed-in readers names that instead.
// not ported: ContentHiderActive's pane and override, labelName, ModerationDetailsDialog and its "Learn more"
// (nothing to explain or open), ignoreMute and isJustAMute (muted words fold a post in FoldedPost)
/** What a post Bluesky labels sensitive shows when opened by a link: one centred line, nothing else. */
@Composable
internal fun SensitivePost(signedInOnly: Boolean = false, modifier: Modifier = Modifier) {
    EmptyZone(
        title = if (signedInOnly) "This account asks readers to sign in" else "This post is marked sensitive",
        message = "",
        modifier = modifier
    )
}

/**
 * The page itself, the screen's pieces over data handed in (the screenshot test draws it with fixed data): the frame
 * with no fade at its top (softEdge off, point 51), then the conversation. The frame is the one SearchScreen uses; the body
 * is PostDetailScreen's former Scaffold content, as Frontr's PostPage (its :179-218), ported from
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/post/PostDetailScreen.kt#PostDetailScreen
 * not ported: loadingMore, failedMore and onLoadMore (Bluesky's thread arrives whole, it has no more-comments partial).
 */
@Composable
internal fun PostPage(
    listState: LazyListState,
    post: Post,
    thread: ThreadState,
    onOpenProfile: (String) -> Unit,
    onOpenPost: (Post) -> Unit,
    onRetry: () -> Unit,
    shareLink: String,
    replies: RepliesUiState = RepliesUiState(),
    onSort: (ReplySort) -> Unit = {},
    onRetrySort: () -> Unit = {},
    onOpenQuotes: () -> Unit = {}
) {
    FloatingFrame(
        bottom = navigationBarBottom(),
        scroll = listState,
        softEdge = false,
        top = {}
    ) { padding ->
        ConversationView(
            listState = listState,
            contentPadding = padding,
            post = post,
            thread = thread,
            onOpenProfile = onOpenProfile,
            onOpenPost = onOpenPost,
            onRetry = onRetry,
            shareLink = shareLink,
            replies = replies,
            onSort = onSort,
            onRetrySort = onRetrySort,
            onOpenQuotes = onOpenQuotes
        )
    }
}

/**
 * The post in the middle of its conversation: what it answers above, then
 * the post itself in full, the author's own thread, and the replies.
 */
@Composable
private fun ConversationView(
    listState: LazyListState,
    contentPadding: PaddingValues,
    post: Post,
    thread: ThreadState,
    onOpenProfile: (String) -> Unit,
    onOpenPost: (Post) -> Unit,
    onRetry: () -> Unit,
    shareLink: String,
    replies: RepliesUiState = RepliesUiState(),
    onSort: (ReplySort) -> Unit = {},
    onRetrySort: () -> Unit = {},
    onOpenQuotes: () -> Unit = {}
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val downloader: MediaDownloader = koinInject()
    val settingsStore: SettingsStore = koinInject()
    val settings by settingsStore.settings.collectAsState()
    val mutedWords by koinInject<MutedWordStore>().items.collectAsState()
    var revealed by remember { mutableStateOf(setOf<String>()) }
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
        // The posts around the one opened fold on a muted word as in the feeds, never the one opened (requests.md point 63).
        MutedPost(item, mutedWords, revealed, onReveal = { revealed = revealed + it }, modifier = modifier) {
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
    }

    // The list under FloatingFrame's padding, the post 16 dp under the status bar (Frontr's ConversationView :271-281).
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        // Horizontal padding rather than a narrower list, so a drag in the
        // margins of a wide window scrolls too.
        contentPadding = PaddingValues(
            start = LocalReadableInset.current,
            end = LocalReadableInset.current,
            top = PageGutter
        ).plus(contentPadding)
    ) {
        // The cards carry their own margin; the post, the headings and the states sit on the page's gutter, so one
        // line runs down the screen (Frontr's :282-300).
        val gutter = Modifier.padding(horizontal = PageGutter)
        val ancestors = conversation?.ancestors.orEmpty()
        if (ancestors.isNotEmpty()) {
            item(key = "earlier") { SectionLabel("Earlier in the conversation") }
            items(ancestors, key = { "a" + it.id }) { ReplyCard(it) }
        }

        item(key = "main") {
            PostBody(
                modifier = gutter,
                post = post,
                showCounts = settings.showCounts,
                onOpenProfile = onOpenProfile,
                onOpenMedia = { index -> viewing = post to index },
                shareLink = shareLink,
                onOpenQuotes = onOpenQuotes
            )
        }

        val continuation = conversation?.continuation.orEmpty()
        if (continuation.isNotEmpty()) {
            item(key = "threadlabel") { SectionLabel("Thread") }
            items(continuation, key = { "t" + it.id }) { ReplyCard(it) }
        }

        // What the replies area says, it says centred in the space left, as Frontr's :308-358 (fillParentMaxHeight);
        // the heading "N replies" once, over the replies themselves.
        when (thread) {
            ThreadState.Loading -> item(key = "loading") {
                Row(
                    modifier = gutter.fillParentMaxHeight(0.5f).fillMaxWidth(),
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
                    modifier = gutter.fillParentMaxHeight(0.5f).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                ) {
                    // A saved post that is gone from Bluesky: say so plainly.
                    // There are no replies to fetch and retrying changes nothing.
                    val gone = thread.error as? AppError.PostUnavailable
                    Text(
                        if (gone != null) "No longer available on Bluesky" else "Replies couldn't be loaded",
                        style = MaterialTheme.typography.titleSmall,
                        textAlign = TextAlign.Center
                    )
                    // The cause in one line, only when it adds something to the title above.
                    val line = if (gone != null) presentation.explanation else presentation.headline
                    if (line.isNotBlank()) {
                        Text(
                            line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (gone == null) {
                        BoldButton(onClick = onRetry) { Text("Try again") }
                    }
                }
            }

            is ThreadState.Ready -> {
                val chains = thread.conversation.replies
                if (chains.isEmpty() && !thread.conversation.moreReplies) {
                    item(key = "noreplies") {
                        Box(gutter.fillParentMaxHeight(0.5f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                "No replies yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    // The heading names the replies and holds their order, never their count: that is said once, in the
                    // post's row of counts. The older call knows no order, so its replies have the heading alone.
                    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/screens/PostThread/components/HeaderDropdown.tsx#HeaderDropdown
                    if (chains.isNotEmpty()) item(key = "replies") {
                        val leftHanded = LocalLeftHanded.current
                        val sort = replies.sort.takeIf { thread.conversation.sort != null }
                        if (sort == null) SectionLabel("Replies") else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            // Left-handed, the menu is laid first, as the kit's rows do (ui/component/OneHanded.kt).
                            if (leftHanded) Box(Modifier.padding(start = PageGutter)) { HeaderDropdown(sort = sort, setSort = onSort) }
                            SectionLabel("Replies", Modifier.weight(1f))
                            if (!leftHanded) Box(Modifier.padding(end = PageGutter)) { HeaderDropdown(sort = sort, setSort = onSort) }
                        }
                    }
                    // Another order being asked, or refused: said here, over the replies that stay.
                    if (replies.loading || replies.error != null) item(key = "reorder") {
                        ListFooter(
                            footer = if (replies.loading) FeedFooter.Loading else FeedFooter.Retry,
                            more = "",
                            failed = null,
                            onLoadMore = onRetrySort
                        )
                    }
                    chains.forEachIndexed { chainIndex, chain ->
                        chain.forEachIndexed { index, reply ->
                            item(key = "r$chainIndex-${reply.id}") {
                                // Answers inside a chain sit slightly in, so the
                                // exchange reads as one conversation.
                                ReplyCard(reply, if (index > 0) Modifier.padding(start = 24.dp) else Modifier)
                            }
                        }
                    }
                    // Only when the answer says replies are missing from it (requests.md point 62).
                    if (thread.conversation.moreReplies) item(key = "more") {
                        Box(gutter.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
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

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = LocalGlass.current?.headingTint ?: MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = PageGutter)
    )
}

// https://raw.githubusercontent.com/bluesky-social/social-app/main/src/screens/PostThread/components/HeaderDropdown.tsx#HeaderDropdown
// Bluesky's thread options: a trigger with the sliders icon and a menu whose sorting rows carry the chosen one. The trigger
// is the kit's MenuPill, so it says the order it holds. "Show replies as" (view, setView) stays out: the page has the
// linear view alone.
/** The order of the replies, picked for this page. */
@Composable
private fun HeaderDropdown(sort: ReplySort, setSort: (ReplySort) -> Unit) {
    val label = { item: ReplySort ->
        when (item) {
            ReplySort.TOP -> "Most liked"
            ReplySort.NEWEST -> "Newest"
            ReplySort.OLDEST -> "Oldest"
        }
    }
    var open by remember { mutableStateOf(false) }
    Box {
        MenuPill(icon = YidIcons.Tune, label = label(sort), expanded = open, onClick = { open = true }, trailingIcon = YidIcons.ExpandMore)
        GlassMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuGroup(index = 0, count = 1) {
                ReplySort.entries.forEach { item ->
                    val onPress = {
                        open = false
                        setSort(item)
                    }
                    SelectableDropdownMenuItem(selected = sort == item, onClick = onPress, text = label(item))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PostBody(
    modifier: Modifier = Modifier,
    post: Post,
    showCounts: Boolean,
    onOpenProfile: (String) -> Unit,
    onOpenMedia: (Int) -> Unit,
    shareLink: String,
    onOpenQuotes: () -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val downloader: MediaDownloader = koinInject()

    // The post straight on the page (Frontr's :567-571): it is no tap target as a whole, so no zone around it.
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        post.contextLine()?.let { ContextLine(it, icon = if (post.isPinned) YidIcons.Pin else null) }

        Surface(
            onClick = { onOpenProfile(post.authorHandle) },
            shape = ShapeDefaults.Large,
            // See through: this is a tap target on the page, not a box
            // drawn around the author.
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
                    // The name and the handle from the network take their own direction (point 55, as PostCard's
                    // NameRow): "@name" stays whole in a right-to-left layout.
                    // https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/style/TextDirection.kt#Content
                    // not ported: Ltr, Rtl, ContentOrLtr, ContentOrRtl, Unspecified, valueOf, isSpecified, takeOrElse (the
                    // app needs Content only; Compose resolves the rest itself)
                    Text(
                        post.authorName.ifBlank { "@${post.authorHandle}" },
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "@${post.authorHandle}",
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (post.text.isNotBlank()) {
            val linkColor = MaterialTheme.colorScheme.primary
            val annotated = remember(post.id, post.text, post.links, post.facets, linkColor) {
                linkify(post.text, post.links, linkColor, onOpenProfile, post.facets)
            }
            // The text's first strong letter sets its direction, on the page's width (point 55, TextDirection.kt#Content),
            // so a short Arabic post sits on the right. The replies are PostCards, which do the same.
            SelectionContainer {
                Text(
                    annotated,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 18.sp,
                        lineHeight = 27.sp,
                        textDirection = TextDirection.Content
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // A !warn post's media and link card under PostCard's ContentHider pane until Show, per post for the screen's
        // life; not composed before, so not requested.
        var override by rememberSaveable(post.id) { mutableStateOf(false) }
        ContentHider(
            modui = if (post.warned && (post.media.isNotEmpty() || post.card != null)) ModerationUI(listOf("Sensitive")) else null,
            override = override,
            setOverride = { override = it },
            testID = "sensitive-${post.id}",
            childContainerStyle = Arrangement.spacedBy(12.dp)
        ) {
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
        }

        post.quoted?.let { quote ->
            QuoteBlock(
                handle = quote.handle,
                name = quote.name,
                text = quote.text,
                onClick = { uriHandler.openUri(quote.permalink) },
                hidden = quote.sensitive
            )
        }

        fullDate(post.publishedAtMillis)?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // One row (Frontr's :684-715): the feed card's StatsRow, called as it is, the counts on the start side, three
        // round actions on the end side; when the line is full the actions drop under the counts, still at the end
        // (the weighted item takes the rest of its line). The replies follow 16 dp under it.
        // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/post/PostDetailScreen.kt#PostBody
        val url = post.permalink
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            // Left-handed, the actions come first, on the start side, the counts after them (ui/component/OneHanded.kt).
            val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
            val counts: @Composable () -> Unit = { post.stats?.takeIf { showCounts }?.let { StatsRow(it) } }
            if (oneHandedMode == OneHandedMode.END) counts()
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp, if (oneHandedMode == OneHandedMode.START) Alignment.Start else Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Who quoted it, only when someone did, its count in its name for TalkBack.
                val quoteCount = post.stats?.quotes ?: 0
                if (quoteCount > 0) BoldIconButton(onClick = onOpenQuotes) {
                    Icon(YidIcons.Quote, contentDescription = "${compactCount(quoteCount)} ${pluralStringResource(R.plurals.post_quotes, quoteCount)}")
                }
                // Share and copy hand out the post's bsky.app address.
                BoldIconButton(onClick = { share(context, shareLink) }) {
                    Icon(YidIcons.Share, contentDescription = "Share")
                }
                // Straight to the Bluesky app or a browser. Through the app's own link handler
                // this would land back on this screen.
                BoldIconButton(onClick = { LinkRouter.openOutside(context, url) }) {
                    Icon(Globe, contentDescription = "Open on Bluesky")
                }
                BoldIconButton(onClick = { copy(context, shareLink) }) {
                    Icon(SettingsIcons.Link, contentDescription = "Copy link")
                }
            }
            if (oneHandedMode == OneHandedMode.START) counts()
        }
    }
}

/**
 * Every count the source gave, one item per count in a wrapping row, the number bold and its word beside it from the
 * count's plural (ThreadItemAnchor's row of counts, Metrics' plural()). Counts it did not give are not guessed.
 * The page no longer calls it (point 49: the card's StatsRow in the actions' row); CountsDraftScreenshotTest still draws it.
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

/**
 * Material public, for Open on Bluesky (YidIcons has no globe), from Frontr's icon set, with its build.
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/icon/FrontrIcons.kt#Globe
 * not ported: FrontrIcons' other icons (YidIcons has its own), build's autoMirror (only ArrowBack mirrors).
 */
private val Globe: ImageVector by lazy {
    build(
        "Globe",
        "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM11,19.93" +
            "c-3.95,-0.49 -7,-3.85 -7,-7.93 0,-0.62 0.08,-1.21 0.21,-1.79L9,15v1c0,1.1 0.9,2 2,2v1.93z" +
            "M17.9,17.39c-0.26,-0.81 -1,-1.39 -1.9,-1.39h-1v-3c0,-0.55 -0.45,-1 -1,-1L8,12v-2h2" +
            "c0.55,0 1,-0.45 1,-1L11,7h2c1.1,0 2,-0.9 2,-2v-0.41c2.93,1.19 5,4.06 5,7.41 0,2.08 -0.8,3.97 -2.1,5.39z"
    )
}

/**
 * FrontrIcons' build: a 24 dp icon from one path in a 24 viewport. The path's fill is only a mask: Icon tints it from
 * the theme.
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/icon/FrontrIcons.kt#build
 */
private fun build(name: String, pathData: String): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        addPath(
            pathData = PathParser().parsePathString(pathData).toNodes(),
            fill = SolidColor(Color.Black)
        )
    }.build()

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
