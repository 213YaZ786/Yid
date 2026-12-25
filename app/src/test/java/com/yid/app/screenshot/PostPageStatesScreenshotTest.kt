package com.yid.app.screenshot

import androidx.activity.compose.setContent
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import com.yid.app.YidSurface
import com.yid.app.data.settings.Settings
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.common.AppError
import com.yid.app.core.model.Conversation
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.core.model.ReplySort
import com.yid.app.data.mute.MutedWordStore
import com.yid.app.di.appModule
import com.yid.app.feature.post.PostPage
import com.yid.app.feature.post.RepliesUiState
import org.koin.core.context.GlobalContext
import com.yid.app.feature.post.ThreadState
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The post page of point 49 as the app draws it (PostPage, the real frame and conversation of PostDetailScreen) in each
 * of its states with fixed data: a short post with no reply, a thread (what it answers, the author's own thread, a chain
 * of replies with an Arabic and a very long name), the replies loading, failed and gone. No bar, no arrow, the post on
 * the page, the counts and the three round actions on one row, "Replies" with their order once.
 * Drawn as Frontr's PostPageScreenshotTest draws its PostPage with fixed data
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostPageScreenshotTest.kt#PostPageScreenshotTest
 * A state whose loading mark runs is drawn with the test clock held (mainClock.autoAdvance off), as the compose testing
 * guide does for animations: https://developer.android.com/develop/ui/compose/testing/time-manipulation
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class PostPageStatesScreenshotTest : ScreenshotBase() {

    // The conversation reads the settings and the downloader through Koin.
    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private fun post(rkey: String, handle: String, name: String, text: String, hoursAgo: Int, stats: PostStats? = null) = Post(
        id = "at://did:plc:$rkey/app.bsky.feed.post/$rkey",
        authorHandle = handle,
        authorName = name,
        text = text,
        publishedAtMillis = FIXED_NOW - hoursAgo * 60L * 60 * 1000,
        permalink = "https://bsky.app/profile/$handle/post/$rkey",
        stats = stats
    )

    private val main = post(
        "main", "trail.example.com", "Anna Trail",
        "The ridge path is open again after the storm. Two trees still lie across the lower bend.", 3,
        PostStats(replies = 3, reposts = 12, quotes = 1, likes = 248)
    )

    private val earlier = post("up", "valley.example.org", "Valley Rangers", "Is the ridge path open this weekend?", 5)

    private val continued = post("cont", "trail.example.com", "Anna Trail", "Update: the lower bend is cleared too.", 2)

    private val arabic = post("ar", "noura.example.net", "نورة الحسيني", "شكراً على التحديث، سنمشي يوم الأحد", 1)

    private val longName = post(
        "long", "a-very-long-handle-for-a-trail-trust.bsky.social",
        "Dr. Alexandra Featherstonehaugh-Mountbatten of the Upper Valleys", "Walking it on Sunday, thanks.", 1
    )

    private val ben = post("ben", "ben.example.org", "Ben Marsh", "Any mud on the upper part?", 1)

    private fun ready(ancestors: List<Post> = emptyList(), continuation: List<Post> = emptyList(), replies: List<List<Post>> = emptyList()) =
        ThreadState.Ready(Conversation(ancestors, main, continuation, replies, "public.api.bsky.app", sort = ReplySort.TOP))

    @Composable
    private fun Page(thread: ThreadState, shown: Post = main, replies: RepliesUiState = RepliesUiState()) {
        PostPage(
            replies = replies,
            listState = rememberLazyListState(),
            post = shown,
            thread = thread,
            onOpenProfile = {},
            onOpenPost = {},
            onRetry = {},
            shareLink = main.permalink
        )
    }

    // The loading mark turns for ever: the clock is held for its pictures, then given back.
    private fun held(block: () -> Unit) {
        compose.mainClock.autoAdvance = false
        try {
            block()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    private val thread = ready(
        ancestors = listOf(earlier),
        continuation = listOf(continued),
        replies = listOf(listOf(arabic, ben), listOf(longName))
    )

    // A post nobody answered: its counts say no reply, as the page under them.
    private val unanswered = main.copy(stats = PostStats(replies = 0, reposts = 2, quotes = 0, likes = 17))

    // Point 68: the button that opens the quotes is there when somebody quoted the post, its name says how many, and is
    // not there with none or when the server did not say. Drawn as this class's other states:
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/screenshot/PostPageStatesScreenshotTest.kt#PostPageStatesScreenshotTest
    @Test
    fun quotesButton() {
        var stats: PostStats? by mutableStateOf(main.stats)
        var opened = 0
        compose.activity.setContent {
            YidSurface(Settings(), dynamicColor = false) {
                PostPage(
                    replies = RepliesUiState(),
                    listState = rememberLazyListState(),
                    post = main.copy(stats = stats),
                    thread = ready(),
                    onOpenProfile = {},
                    onOpenPost = {},
                    onRetry = {},
                    shareLink = main.permalink,
                    onOpenQuotes = { opened++ }
                )
            }
        }
        compose.onNodeWithContentDescription("1 quote").performClick()
        compose.waitForIdle()
        assertEquals(1, opened)
        stats = PostStats(replies = 3, reposts = 12, quotes = 1_200, likes = 248)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("1.2K quotes").assertExists()
        listOf(PostStats(replies = 3, reposts = 12, quotes = 0, likes = 248), PostStats(replies = 3, reposts = 12, quotes = null, likes = 248), null).forEach {
            stats = it
            compose.waitForIdle()
            compose.onAllNodesWithContentDescription("quote", substring = true).assertCountEquals(0)
        }
    }

    @Test
    fun short() {
        capture("post_page_short") { Page(ready(), unanswered) }
        captureEdge("post_page_short") { Page(ready(), unanswered) }
    }

    @Test
    fun shortPlain() = capture("post_page_short", plain = true) { Page(ready(), unanswered) }

    @Test
    fun withThread() {
        capture("post_page_thread") { Page(thread) }
        captureEdge("post_page_thread") { Page(thread) }
    }

    // Point 55: a post written in Arabic on its page, its text laid out from the right on the page's width by its first
    // strong letter, its name read from the right and "@noura.example.net" whole; under it this class's Arabic reply,
    // Ben's Latin one from the left, and a short Arabic reply whose author has no name ("@omar.example.com" its first
    // line), which sits on the right. This class's post() and Page reused, as withThread draws them.
    // https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/style/TextDirection.kt#Content
    // As Frontr's PostPageScreenshotTest arabicComments and arabicCommentsEdge (its point 85).
    private val arabicMain = post(
        "armain", "noura.example.net", "نورة الحسيني",
        "افتتاح مكتبة جديدة في وسط المدينة. تفتح المكتبة أبوابها يوم السبت، مع قاعة للقراءة مفتوحة للجميع.", 3,
        PostStats(replies = 3, reposts = 4, quotes = 1, likes = 640)
    )

    private val arabicThread = ThreadState.Ready(
        Conversation(
            emptyList(), arabicMain, emptyList(),
            listOf(listOf(arabic, ben), listOf(post("arshort", "omar.example.com", "", "شكرا.", 1))),
            "public.api.bsky.app"
        )
    )

    @Test
    fun arabicPost() {
        capture("post_page_arabic") { Page(arabicThread, arabicMain) }
        captureEdge("post_page_arabic") { Page(arabicThread, arabicMain) }
    }

    @Test
    fun loading() = held {
        capture("post_page_loading") { Page(ThreadState.Loading) }
        captureEdge("post_page_loading") { Page(ThreadState.Loading) }
    }

    @Test
    fun failed() {
        val failed = ThreadState.Failed(AppError.Timeout("public.api.bsky.app", 20_000))
        capture("post_page_failed") { Page(failed) }
        captureEdge("post_page_failed") { Page(failed) }
    }

    @Test
    fun gone() {
        val gone = ThreadState.Failed(AppError.PostUnavailable("public.api.bsky.app", "This post is gone or hidden from logged out readers"))
        capture("post_page_gone") { Page(gone) }
        captureEdge("post_page_gone") { Page(gone) }
    }

    // Point 62, the replies' order drawn as this class's other states: its menu open (a window of its own, so the screen is
    // captured), another order being read, then refused, and an answer that says replies are missing from it.
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/screenshot/PostPageStatesScreenshotTest.kt#PostPageStatesScreenshotTest
    private val fewReplies = ready(replies = listOf(listOf(ben), listOf(longName)))

    @Test
    fun repliesMenu() = capture("post_replies_menu", interact = {
        compose.onNodeWithText("Most liked").performClick()
        compose.waitForIdle()
    }, window = true, phoneOnly = true) { Page(fewReplies) }

    @Test
    fun repliesLoading() = held {
        capture("post_replies_loading", phoneOnly = true) { Page(fewReplies, replies = RepliesUiState(ReplySort.NEWEST, loading = true)) }
    }

    @Test
    fun repliesFailed() = capture("post_replies_failed", phoneOnly = true, interact = {
        compose.onNodeWithText("Try again").assertExists()
    }) {
        Page(fewReplies, replies = RepliesUiState(ReplySort.OLDEST, error = AppError.Offline))
    }

    // The way to Bluesky shows when the answer says replies are missing, and not otherwise. The older call has no order.
    @Test
    fun repliesLeftOut() {
        val bluesky = "See all replies on Bluesky"
        val conversation = fewReplies.conversation
        capture("post_replies_more", phoneOnly = true, interact = {
            compose.onNodeWithText(bluesky).assertExists()
            compose.onAllNodesWithText("Most liked").assertCountEquals(0)
        }) { Page(ThreadState.Ready(conversation.copy(moreReplies = true, sort = null))) }
        capture("post_replies_all", phoneOnly = true, interact = {
            compose.onAllNodesWithText(bluesky).assertCountEquals(0)
            compose.onNodeWithText("Most liked").assertExists()
        }) { Page(fewReplies) }
    }

    // Point 63: a muted reply folds with Show, the post opened never does although it holds the word.
    @Test
    fun replyFolded() {
        val mutedWords = GlobalContext.get().get<MutedWordStore>()
        mutedWords.addMutedWord("mud")
        mutedWords.addMutedWord("storm")
        capture("post_reply_folded", phoneOnly = true, interact = {
            compose.onAllNodesWithText("Muted word: mud").assertCountEquals(1)
            compose.onAllNodesWithText("Muted word: storm").assertCountEquals(0)
        }) { Page(fewReplies) }
        compose.onNodeWithText("Show").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Muted word: mud").assertCountEquals(0)
        compose.onNodeWithText("Any mud on the upper part?").assertExists()
    }

    // Scrolled by a real swipe up (point 51, Frontr's point 78): every row shows up to the window's top, no band under
    // the status bar.
    // Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostPageScreenshotTest.kt#scrolled
    // not ported: the rest of Frontr's PostPageScreenshotTest (its comments, none, loading, folded and wrapEdge pictures
    // are drawn above by this file's own states; Bluesky's thread has no folding).
    @Test
    fun scrolled() = capture("post_page_scrolled", interact = ::statusBarThenSwipe) { Page(longThread) }

    // statusBarThenSwipe, sendInsets and swipe are ScreenshotBase's since point 53: every page's test takes them.

    // Enough replies for the page to scroll on the tablet too.
    private val longThread = ready(
        ancestors = listOf(earlier),
        continuation = listOf(continued),
        replies = listOf(listOf(arabic, ben), listOf(longName)) + (1..12).map { n ->
            listOf(post("r$n", "reader$n.example.org", "Reader $n", "Walked it this morning, the upper part is dry and the view is clear.", n))
        }
    )
}
