package com.yid.app.feature.search

import android.os.Looper
import com.yid.app.core.debug.RequestLog
import com.yid.app.core.model.Feed
import com.yid.app.core.model.Post
import com.yid.app.data.cache.FeedCache
import com.yid.app.data.settings.SettingsStore
import com.yid.app.navigation.Routes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Point 72, Search opened from an account's page: its own posts alone are searched, in any letter case of its handle,
 * and the recent searches are the same list. Bluesky's ProfileSearchScreen gives the search a fixed author:
 * https://raw.githubusercontent.com/bluesky-social/social-app/main/src/screens/Profile/ProfileSearch.tsx#ProfileSearchScreen
 * The view model built from its parts as RecentSearchesTest builds it:
 * https://github.com/213YaZ786/Yid/blob/main/app/src/test/java/com/yid/app/feature/search/RecentSearchesTest.kt#setUp
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36])
class AccountSearchTest {

    private val context get() = RuntimeEnvironment.getApplication()

    private fun post(rkey: String, handle: String) = Post(
        id = "at://did:web:$handle/app.bsky.feed.post/$rkey", authorHandle = handle, authorName = handle,
        text = "Artemis on the pad", publishedAtMillis = 1_750_000_000_000 + rkey.length,
        permalink = "https://bsky.app/profile/$handle/post/$rkey"
    )

    /** The posts found by "artemis", by the last part of their id. The feed of NASA holds a repost of ESA. */
    private fun found(author: String?): List<String> {
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        val cache = FeedCache(context, RequestLog())
        runBlocking {
            cache.write(Feed("nasa.gov", "NASA", listOf(post("own", "nasa.gov"), post("reposted", "esa.int")), "public.api.bsky.app", 0))
            cache.write(Feed("esa.int", "ESA", listOf(post("other", "esa.int")), "public.api.bsky.app", 0))
        }
        val model = SearchViewModel(cache, SettingsStore(context), author)
        // The state is read while someone looks at it, as the page does.
        val seen: Job = CoroutineScope(Dispatchers.Default).launch { model.state.collect {} }
        model.setQuery("artemis")
        repeat(300) {
            shadowOf(Looper.getMainLooper()).idle()
            val state = model.state.value
            if (state.loaded && state.query == "artemis") return state.results.map { it.id.substringAfterLast('/') }.also { seen.cancel() }
            Thread.sleep(10)
        }
        seen.cancel()
        error("no results")
    }

    @Test
    fun `an account's search finds its own posts alone`() {
        assertEquals(listOf("own"), found("NASA.gov"))
        assertEquals(setOf("own", "reposted", "other"), found(null).toSet())
    }

    @Test
    fun `the route carries the handle, and the search of a tag none`() {
        assertEquals("search?author=nasa.gov", Routes.profileSearch("nasa.gov"))
        assertEquals("search?query=%23space", Routes.search("#space"))
    }

    @Test
    fun `a search made there is in the one list of recent searches`() {
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        val store = SettingsStore(context)
        SearchViewModel(FeedCache(context, RequestLog()), store, "nasa.gov").onSearchTriggered("artemis")
        assertEquals(listOf("artemis"), SearchViewModel(FeedCache(context, RequestLog()), store).recentSearchQueries.value)
    }
}
