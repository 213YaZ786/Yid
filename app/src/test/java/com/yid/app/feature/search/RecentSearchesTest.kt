package com.yid.app.feature.search

import com.yid.app.core.debug.RequestLog
import com.yid.app.data.cache.FeedCache
import com.yid.app.data.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Point 52 (3): Search's recent searches, as Now in Android's onSearchTriggered and clearRecentSearches
 * (https://github.com/android/nowinandroid/blob/main/feature/search/impl/src/main/kotlin/com/google/samples/apps/nowinandroid/feature/search/impl/SearchScreen.kt#SearchScreen)
 * and Bluesky's onRemoveItemClick and onClearAll
 * (https://github.com/bluesky-social/social-app/blob/main/src/screens/Search/components/SearchHistory.tsx#SearchHistory):
 * the newest first, each once, ten at most, one removed, all cleared, and kept in the app's settings file across a
 * restart (a new SettingsStore over the same files). The stores are built on Robolectric's application as
 * SensitivePostsTest builds them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36])
class RecentSearchesTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private lateinit var store: SettingsStore
    private lateinit var searchViewModel: SearchViewModel

    @Before
    fun setUp() {
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        store = SettingsStore(context)
        searchViewModel = SearchViewModel(FeedCache(context, RequestLog()), store)
    }

    private val recent get() = store.current.recentSearches

    @Test
    fun `none at first`() = assertEquals(emptyList<String>(), recent)

    @Test
    fun `the newest first`() {
        searchViewModel.onSearchTriggered("bluesky")
        searchViewModel.onSearchTriggered("night")
        assertEquals(listOf("night", "bluesky"), recent)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(listOf("night", "bluesky"), searchViewModel.recentSearchQueries.value)
    }

    @Test
    fun `a search made again moves to the top, once`() {
        searchViewModel.onSearchTriggered("bluesky")
        searchViewModel.onSearchTriggered("night")
        searchViewModel.onSearchTriggered(" bluesky ")
        assertEquals(listOf("bluesky", "night"), recent)
    }

    @Test
    fun `a blank search is not kept`() {
        searchViewModel.onSearchTriggered("   ")
        assertEquals(emptyList<String>(), recent)
    }

    @Test
    fun `ten at most, the oldest dropped`() {
        (1..12).forEach { searchViewModel.onSearchTriggered("term $it") }
        assertEquals(MAX_RECENT_SEARCHES, recent.size)
        assertEquals("term 12", recent.first())
        assertEquals("term 3", recent.last())
    }

    @Test
    fun `one removed, the others kept in order`() {
        listOf("a1", "b2", "c3").forEach(searchViewModel::onSearchTriggered)
        searchViewModel.onRemoveItemClick("b2")
        assertEquals(listOf("c3", "a1"), recent)
    }

    @Test
    fun `all cleared`() {
        listOf("a1", "b2").forEach(searchViewModel::onSearchTriggered)
        searchViewModel.clearRecentSearches()
        assertEquals(emptyList<String>(), recent)
    }

    @Test
    fun `kept across a restart`() {
        listOf("a1", "b2").forEach(searchViewModel::onSearchTriggered)
        assertEquals(listOf("b2", "a1"), SettingsStore(context).current.recentSearches)
    }
}
