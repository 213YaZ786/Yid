package com.yid.app.screenshot

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.data.mute.MutedWord
import com.yid.app.di.appModule
import com.yid.app.feature.search.SearchContent
import com.yid.app.feature.search.SearchUiState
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
 * Search of point 49 as the app draws it (SearchContent, the real screen without its view model): "Search" bare and
 * pinned with the field under it, no arrow, no count line, the typed words marked in the cards. Its states: nothing
 * saved, words typed with matches (an Arabic and a very long name among them), no match.
 * Drawn as Frontr's SearchScreenshotTest draws its SearchContent
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SearchScreenshotTest.kt#SearchScreenshotTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class SearchScreenshotTest : ScreenshotBase() {

    // The post card reads the settings through Koin.
    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private fun post(rkey: String, handle: String, name: String, text: String) = Post(
        id = "at://did:plc:$rkey/app.bsky.feed.post/$rkey",
        authorHandle = handle,
        authorName = name,
        text = text,
        publishedAtMillis = FIXED_NOW - 4L * 60 * 60 * 1000,
        permalink = "https://bsky.app/profile/$handle/post/$rkey",
        stats = PostStats(replies = 2, reposts = 5, likes = 40)
    )

    private val results = listOf(
        post("a", "trail.example.com", "Anna Trail", "The ridge path is open again after the storm. Ridge walkers, take the upper bend."),
        post("b", "noura.example.net", "نورة الحسيني", "Photos from the ridge at dawn, ridge mist over the valley"),
        post(
            "c", "a-very-long-handle-for-a-trail-trust.bsky.social",
            "Dr. Alexandra Featherstonehaugh-Mountbatten of the Upper Valleys", "Volunteers needed to clear the ridge path"
        )
    )

    // Point 63: "dawn" folds its post, "ridge" folds none, being what was typed.
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/screenshot/SearchScreenshotTest.kt#SearchScreenshotTest
    @Test
    fun muted() = capture("search_muted", phoneOnly = true, interact = {
        compose.onAllNodesWithText("Muted word", substring = true).assertCountEquals(1)
        compose.onNodeWithText("Muted word: dawn").assertExists()
    }) { Search(marked, "ridge path", listOf(MutedWord("dawn"), MutedWord("ridge"))) }

    @Composable
    private fun Search(state: SearchUiState, typed: String, mutedWords: List<MutedWord> = emptyList()) {
        SearchContent(
            mutedWords = mutedWords,
            state = state,
            typed = typed,
            showCounts = true,
            onQueryChange = {},
            onOpenPost = {},
            onOpenFeed = {},
            onDownload = { _, _ -> },
            focusRequest = false
        )
    }

    private val nothingSaved = SearchUiState(loaded = true, savedCount = 0)
    private val marked = SearchUiState(query = "ridge path", loaded = true, savedCount = 1284, results = results)
    private val noMatch = SearchUiState(query = "lighthouse", loaded = true, savedCount = 1284)

    @Test
    fun empty() {
        capture("search_empty") { Search(nothingSaved, "") }
        captureEdge("search_empty") { Search(nothingSaved, "") }
    }

    @Test
    fun typedWithMarks() {
        capture("search_marked") { Search(marked, "ridge path") }
        captureEdge("search_marked") { Search(marked, "ridge path") }
    }

    @Test
    fun typedWithMarksPlain() = capture("search_marked", plain = true) { Search(marked, "ridge path") }

    // Point 53: results enough to scroll on a phone, drawn once scrolled by a swipe under a 48 dp status bar
    // (ScreenshotBase's statusBarThenSwipe, after the post page's `scrolled`).
    // Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostPageScreenshotTest.kt#scrolled
    private val manyResults = marked.copy(
        results = results + (1..10).map { n ->
            post("r$n", "reader$n.example.org", "Reader $n", "Walked the ridge path this morning, the upper part is dry and the view is clear.")
        }
    )

    @Test
    fun scrolled() = capture("search_scrolled", interact = ::statusBarThenSwipe, phoneOnly = true) { Search(manyResults, "ridge path") }

    // Point 52 (3): the field empty over the recent searches, the newest first, the longest one a whole question; then
    // the same in Arabic, right to left. Written as this class's empty() above, the list given to SearchContent as
    // Now in Android's RecentSearchesBodyPreview gives its queries
    // (https://github.com/android/nowinandroid/blob/main/feature/search/impl/src/main/kotlin/com/google/samples/apps/nowinandroid/feature/search/impl/SearchScreen.kt#RecentSearchesBodyPreview).
    // not ported: the preview's NiaTheme and its own query list (ScreenshotBase draws the app's theme; the queries are
    // what a Bluesky reader types)
    private val recentSearchQueries = listOf(
        "ridge path", "@trail.example.com",
        "which huts on the upper ridge stay open after the first snow and who keeps their keys", "storm", "night sky"
    )

    private val arabicQueries = listOf("طريق الجبل", "نورة", "أي الأكواخ على الحافة العليا تبقى مفتوحة بعد أول ثلج", "عاصفة")

    @Composable
    private fun Recent(queries: List<String>, author: String? = null) {
        SearchContent(
            state = SearchUiState(query = "", loaded = true, savedCount = 1284, results = emptyList()),
            typed = "",
            showCounts = true,
            onQueryChange = {},
            onOpenPost = {},
            onOpenFeed = {},
            onDownload = { _, _ -> },
            focusRequest = false,
            recentSearchQueries = queries,
            author = author
        )
    }

    // Point 72: Search opened from an account, its field naming it, over the same recent searches; a long handle at
    // 200 % and on a narrow phone. Bluesky's ProfileSearchScreen gives its field the same words:
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/screens/Profile/ProfileSearch.tsx#ProfileSearchScreen
    @Test
    fun account() = capture("search_account", phoneOnly = true) { Recent(recentSearchQueries, "trail.example.com") }

    @Test
    fun accountEdge() = captureEdge("search_account", smallest = true) {
        Recent(recentSearchQueries, "a-very-long-handle-for-a-trail-trust.bsky.social")
    }

    @Test
    fun recent() = capture("search_recent") { Recent(recentSearchQueries) }

    @Test
    fun recentEdge() = captureEdge("search_recent") { Recent(recentSearchQueries) }

    @Test
    fun recentArabic() = capture("search_recent_arabic") {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { Recent(arabicQueries) }
    }

    @Test
    fun noMatch() {
        capture("search_no_match") { Search(noMatch, "lighthouse") }
        captureEdge("search_no_match") { Search(noMatch, "lighthouse") }
    }
}
