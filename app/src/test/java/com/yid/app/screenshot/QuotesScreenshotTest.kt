package com.yid.app.screenshot

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.common.AppError
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.core.model.QuotedPost
import com.yid.app.core.model.QuotesSort
import com.yid.app.data.mute.MutedWord
import com.yid.app.di.appModule
import com.yid.app.feature.post.PostQuotes
import com.yid.app.feature.post.QuotesUiState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The page of a post's quotes (requests.md point 68) as the app draws it, over fixed data: the list with an Arabic and
 * a very long name and a muted quote folded, its order's menu open, no quote, a first read refused, and the next page
 * refused under the quotes read. As the post page's states:
 * https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/screenshot/PostPageStatesScreenshotTest.kt#PostPageStatesScreenshotTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class QuotesScreenshotTest : ScreenshotBase() {

    // The post card reads the settings and the downloader through Koin.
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
        quoted = QuotedPost(
            handle = "trail.example.com",
            name = "Anna Trail",
            text = "The ridge path is open again after the storm.",
            permalink = "https://bsky.app/profile/trail.example.com/post/main"
        ),
        stats = stats
    )

    private val posts = listOf(
        post("ben", "ben.example.org", "Ben Marsh", "Good news for Sunday.", 1, PostStats(replies = 2, reposts = 1, quotes = 0, likes = 31)),
        post("ar", "noura.example.net", "نورة الحسيني", "شكراً على التحديث، سنمشي يوم الأحد", 2),
        post("mud", "valley.example.org", "Valley Rangers", "Bring boots, there is mud on the upper part.", 3),
        post(
            "long", "a-very-long-handle-for-a-trail-trust.bsky.social",
            "Dr. Alexandra Featherstonehaugh-Mountbatten of the Upper Valleys", "Our volunteers cleared the lower bend this morning.", 4
        )
    )

    private var sorted: QuotesSort? = null

    @Composable
    private fun Page(state: QuotesUiState) = PostQuotes(
        state = state,
        showStats = true,
        onSort = { sorted = it },
        onRefresh = {},
        onEndReached = {},
        onOpenPost = {},
        onOpenFeed = {},
        onDownload = { _, _ -> },
        mutedWords = listOf(MutedWord("mud"))
    )

    private val list = QuotesUiState(loading = false, posts = posts)

    @Test
    fun list() {
        capture("quotes_list") { Page(list) }
        captureEdge("quotes_list", smallest = true) { Page(list) }
    }

    @Test
    fun menu() {
        capture("quotes_menu", interact = {
            compose.onNodeWithText("Top").performClick()
            compose.waitForIdle()
        }, window = true, phoneOnly = true) { Page(list) }
        compose.onNodeWithText("Latest").performClick()
        compose.waitForIdle()
        assertEquals(QuotesSort.LATEST, sorted)
    }

    @Test
    fun empty() {
        val none = QuotesUiState(loading = false, posts = emptyList())
        capture("quotes_empty") { Page(none) }
        captureEdge("quotes_empty", smallest = true) { Page(none) }
    }

    @Test
    fun failed() {
        val failed = QuotesUiState(loading = false, error = AppError.Offline)
        capture("quotes_failed") { Page(failed) }
        captureEdge("quotes_failed", smallest = true) { Page(failed) }
    }

    @Test
    fun moreFailed() = capture("quotes_more_failed", phoneOnly = true, interact = {
        compose.onNodeWithText("More quotes did not load").assertExists()
    }) { Page(list.copy(posts = posts.take(1), nextCursor = "1", pagingFailed = true)) }
}
