package com.yid.app.screenshot

import android.view.View
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.common.AppError
import com.yid.app.core.model.Conversation
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.di.appModule
import com.yid.app.feature.post.PostPage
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
 * the page, the counts and the three round actions on one row, "N replies" once.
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
        ThreadState.Ready(Conversation(ancestors, main, continuation, replies, "public.api.bsky.app"))

    @Composable
    private fun Page(thread: ThreadState, shown: Post = main) {
        PostPage(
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

    // Scrolled by a real swipe up (point 51, Frontr's point 78): every row shows up to the window's top, no band under
    // the status bar.
    // Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostPageScreenshotTest.kt#scrolled
    // not ported: the rest of Frontr's PostPageScreenshotTest (its comments, none, loading, folded and wrapEdge pictures
    // are drawn above by this file's own states; Bluesky's thread has no folding).
    @Test
    fun scrolled() = capture("post_page_scrolled", interact = ::statusBarThenSwipe) { Page(longThread) }

    // A phone's status bar, 48 dp, sent to the page before the swipe, so what scrolls under it is seen.
    private fun statusBarThenSwipe() {
        val top = (48 * compose.activity.resources.displayMetrics.density).roundToInt()
        sendInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, top, 0, 0))
        compose.waitForIdle()
        swipe()
    }

    // Ported from https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation-layout/src/androidDeviceTest/kotlin/androidx/compose/foundation/layout/WindowInsetsPaddingTest.kt#sendInsets
    // not ported: the rest of WindowInsetsPaddingTest (InsetsView, its padding tests, setUseTestInsets: internal to
    // foundation-layout), only sendInsets and dispatchApplyWindowInsets; the insets go to the activity's content view.
    private fun sendInsets(type: Int, sentInsets: Insets): WindowInsetsCompat {
        val insets = WindowInsetsCompat.Builder().setInsets(type, sentInsets).build()
        return dispatchApplyWindowInsets(insets)
    }

    private fun dispatchApplyWindowInsets(insets: WindowInsetsCompat): WindowInsetsCompat {
        return compose.runOnIdle {
            val windowInsets = insets.toWindowInsets()!!
            val view = compose.activity.findViewById<View>(android.R.id.content)
            val returnedInsets = view.dispatchApplyWindowInsets(windowInsets)
            WindowInsetsCompat.toWindowInsetsCompat(returnedInsets, view)
        }
    }

    // Enough replies for the page to scroll on the tablet too.
    private val longThread = ready(
        ancestors = listOf(earlier),
        continuation = listOf(continued),
        replies = listOf(listOf(arabic, ben), listOf(longName)) + (1..12).map { n ->
            listOf(post("r$n", "reader$n.example.org", "Reader $n", "Walked it this morning, the upper part is dry and the view is clear.", n))
        }
    )

    // A real swipe up on the root, then idle, as the draft scrolls its page.
    // Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostPageScreenshotTest.kt#swipe
    private fun swipe() {
        compose.onRoot().performTouchInput { swipeUp() }
        compose.waitForIdle()
    }
}
