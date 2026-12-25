package com.yid.app.feature.post

import android.os.Looper
import com.yid.app.core.model.QuotesSort
import com.yid.app.data.bsky.BskyParser
import com.yid.app.di.appModule
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.java.KoinJavaComponent.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Collections

// Test protocol: JUnit 4 on Robolectric, set up as SensitivePostsTest: the app's real classes over an HttpClient whose
// OkHttp interceptor answers every request, so none leaves the test.
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/data/repository/SensitivePostsTest.kt#setUp
/**
 * The posts that quote a post (requests.md point 68): the real QuotesViewModel, FeedRepository and BskyApi. Neutral
 * words, no real post.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36])
class QuotesTest {

    /** The answer per order and cursor ("top", "top 1"); anything else answers 404. */
    private val answers = Collections.synchronizedMap(LinkedHashMap<String, Pair<Int, String>>())
    private val requested = Collections.synchronizedList(mutableListOf<HttpUrl>())

    private lateinit var viewModel: QuotesViewModel

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        val client = HttpClient(OkHttp) {
            expectSuccess = false
            engine {
                addInterceptor { chain ->
                    val url = chain.request().url
                    requested += url
                    val key = listOfNotNull(url.queryParameter("sort"), url.queryParameter("cursor")).joinToString(" ")
                    val (code, body) = answers[key] ?: (404 to "")
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("A")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            }
        }
        startKoin {
            androidContext(context)
            modules(appModule, module { single<HttpClient> { client } })
        }
        viewModel = get(QuotesViewModel::class.java)
    }

    @After
    fun tearDown() = stopKoin()

    private fun post(rkey: String, more: String = "\"labels\":[]") =
        """{"uri":"at://did:web:example.com/app.bsky.feed.post/$rkey","cid":"c$rkey","author":{"did":"did:web:example.com","handle":"example.com"},
        "record":{"text":"Post $rkey","createdAt":"2026-12-01T09:00:00.000Z"},"indexedAt":"2026-12-01T09:00:01.000Z",$more}"""

    private fun page(vararg posts: String, cursor: String? = null) =
        200 to """{"uri":"$QUOTED","posts":[${posts.joinToString(",")}]${cursor?.let { ",\"cursor\":\"$it\"" }.orEmpty()}}"""

    private fun shown() = viewModel.state.value.posts?.map { it.id.substringAfterLast('/') }

    // The view model runs on the main looper, paused by Robolectric: it is run until the state is there.
    private fun settle() {
        repeat(1_000) {
            shadowOf(Looper.getMainLooper()).idle()
            if (!viewModel.state.value.loading && !viewModel.state.value.loadingMore) return
            Thread.sleep(10)
        }
        error("never settled, asked $requested")
    }

    private fun open() {
        viewModel.load(QUOTED)
        settle()
    }

    @Test
    fun `reads page after page, a quote repeated by the ranking shown once`() {
        answers["top"] = page(post("a"), post("b"), cursor = "1")
        answers["top 1"] = page(post("b"), post("c"))
        open()
        assertEquals(listOf("a", "b"), shown())
        assertTrue(viewModel.state.value.canLoadMore)
        viewModel.loadMore()
        settle()
        assertEquals(listOf("a", "b", "c"), shown())
        assertFalse(viewModel.state.value.canLoadMore)
        assertTrue(requested.all { it.pathSegments.last() == "app.bsky.feed.getQuotes" && it.queryParameter("uri") == QUOTED })
    }

    @Test
    fun `pages with nothing new are read through, five at most, then the reader asks`() {
        answers["top"] = page(post("a"), cursor = "1")
        (1..30).forEach { answers["top $it"] = page(post("a"), cursor = "${it + 1}") }
        open()
        viewModel.loadMore()
        settle()
        assertEquals(6, requested.size)
        assertTrue(viewModel.state.value.pagingFailed)
        // The end of the list alone asks nothing more, a tap does.
        viewModel.loadMore()
        settle()
        assertEquals(6, requested.size)
        viewModel.loadMore(manual = true)
        settle()
        assertEquals(11, requested.size)
    }

    @Test
    fun `a page's own cursor coming back is the end`() {
        answers["top"] = page(post("a"), cursor = "1")
        answers["top 1"] = page(post("a"), cursor = "1")
        open()
        viewModel.loadMore()
        settle()
        assertEquals(2, requested.size)
        assertFalse(viewModel.state.value.canLoadMore)
    }

    @Test
    fun `the other order starts its own list`() {
        answers["top"] = page(post("a"), post("b"))
        answers["latest"] = page(post("b"), post("a"))
        open()
        viewModel.setSort(QuotesSort.LATEST)
        assertNull(shown())
        settle()
        assertEquals(listOf("b", "a"), shown())
    }

    @Test
    fun `nothing quoted is an empty list, a first read refused is a failure, a refresh refused keeps the list`() {
        answers["top"] = page()
        open()
        assertEquals(emptyList<String>(), shown())
        assertNull(viewModel.state.value.error)

        answers["latest"] = 500 to ""
        viewModel.setSort(QuotesSort.LATEST)
        settle()
        assertNull(shown())
        assertNotNull(viewModel.state.value.error)

        answers["latest"] = page(post("a"))
        viewModel.refresh()
        settle()
        answers["latest"] = 500 to ""
        viewModel.refresh()
        settle()
        assertEquals(listOf("a"), shown())
        assertNotNull(viewModel.state.value.error)
    }

    @Test
    fun `labelled quotes and those of signed-in readers' authors never reach the page`() {
        val src = "\"src\":\"did:plc:ar7c4by46qjdydhdevvrndac\",\"cts\":\"2026-12-01T09:00:00.000Z\""
        val labelled = post("bad", """"labels":[{$src,"uri":"at://did:web:example.com/app.bsky.feed.post/bad","val":"porn"}]""")
        val shy = """{"uri":"at://did:web:shy.example.com/app.bsky.feed.post/shy","cid":"c","author":{"did":"did:web:shy.example.com","handle":"shy.example.com",
            "labels":[{"src":"did:web:shy.example.com","uri":"at://did:web:shy.example.com/app.bsky.actor.profile/self","val":"!no-unauthenticated","cts":"2026-12-01T09:00:00.000Z"}]},
            "record":{"text":"Post shy","createdAt":"2026-12-01T09:00:00.000Z"},"indexedAt":"2026-12-01T09:00:01.000Z"}"""
        answers["top"] = page(labelled, shy, post("a"))
        open()
        assertEquals(listOf("a"), shown())
    }

    @Test
    fun `an answer of another shape is null, never a crash, and one without end is cut`() {
        listOf("", "null", "[]", "{}", "<html>", """{"posts":{}}""", """{"posts":7}""", "[".repeat(200)).forEach {
            assertNull(it, BskyParser.selectPostQuotes(it))
        }
        val broken = page("7", "null", "{}", """{"uri":7}""", post("a"), cursor = "x".repeat(100_000)).second
        val read = BskyParser.selectPostQuotes(broken)!!
        assertEquals(1, read.posts.size)
        assertNull(read.cursor)
        assertTrue(BskyParser.selectPostQuotes(page(*Array(5_000) { post("r$it") }).second)!!.posts.size <= 100)
    }

    @Test
    fun `a count absent stays absent`() {
        val read = BskyParser.selectPostQuotes(page(post("a"), post("b", "\"quoteCount\":3")).second)!!
        assertNull(read.posts[0].stats?.quotes)
        assertEquals(3, read.posts[1].stats?.quotes)
    }

    private companion object {
        const val QUOTED = "at://did:web:example.com/app.bsky.feed.post/main"
    }
}
