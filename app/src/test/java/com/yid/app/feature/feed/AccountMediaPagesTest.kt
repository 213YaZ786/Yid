package com.yid.app.feature.feed

import android.os.Looper
import com.yid.app.core.model.MediaType
import com.yid.app.data.cache.FeedCache
import com.yid.app.di.appModule
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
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
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Point 71, the pages behind the Media grid: Bluesky's own media filter, a page after another by its cursor, a list apart
 * from the posts' and never in their cache, a labelled post left out, a page left empty passed over, a failure told and
 * tried again by hand. The app's own view model from its Koin module, its HttpClient answered by an interceptor, as
 * https://github.com/213YaZ786/Yid/blob/main/app/src/test/java/com/yid/app/feature/feed/FollowOfferTest.kt#FollowOfferTest
 * The answers are reduced shapes of app.bsky.feed.getAuthorFeed's:
 * https://github.com/bluesky-social/atproto/blob/main/packages/api/lexicons/app/bsky/feed/getAuthorFeed.json
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36])
class AccountMediaPagesTest {

    /** The answer to each cursor of the media filter, "" for the first page. A cursor missing here is a dead network. */
    private val pages = mutableMapOf<String, String>()
    private val asked = CopyOnWriteArrayList<String>()

    private val answers = module {
        single<HttpClient> {
            HttpClient(OkHttp) {
                engine {
                    addInterceptor { chain ->
                        val url = chain.request().url.toString().also { asked += it }.toHttpUrl()
                        val body = when {
                            "getProfile" in url.encodedPath -> """{"did":"$DID","handle":"$HANDLE","displayName":"Anna Trail","labels":[]}"""
                            url.queryParameter("filter") == "posts_with_media" ->
                                pages[url.queryParameter("cursor").orEmpty()] ?: throw UnknownHostException("public.api.bsky.app")
                            else -> """{"feed":[{"post":${post("words", "")}}]}"""
                        }
                        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                            .body(body.toResponseBody("application/json".toMediaType())).build()
                    }
                }
            }
        }
    }

    private lateinit var model: FeedViewModel

    @Before
    fun setUp() {
        RuntimeEnvironment.getApplication().filesDir.listFiles()?.forEach { it.deleteRecursively() }
        startKoin {
            androidContext(RuntimeEnvironment.getApplication())
            modules(appModule, answers)
        }
        model = GlobalContext.get().get()
        model.load(HANDLE)
        until { model.state.value.feed != null && !model.state.value.loading }
        asked.clear()
    }

    @After
    fun stopKoinAgain() = stopKoin()

    /** The main looper run until [done], the network answering on its own threads meanwhile. */
    private fun until(done: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!done()) {
            shadowOf(Looper.getMainLooper()).idle()
            check(System.currentTimeMillis() < end) { "timed out: ${model.state.value.media}" }
            Thread.sleep(10)
        }
    }

    private val media get() = model.state.value.media
    private fun shown() = media.posts?.map { it.id.substringAfterLast('/') }

    private fun first() {
        model.loadMedia()
        until { !media.loading && (media.posts != null || media.error != null) }
    }

    private fun next(manual: Boolean = false) {
        model.loadMoreMedia(manual)
        until { !media.loadingMore }
    }

    private fun page(cursor: String?, vararg posts: String) =
        """{"feed":[${posts.joinToString(",")}]${cursor?.let { ",\"cursor\":\"$it\"" }.orEmpty()}}"""

    private fun item(rkey: String, embed: String = picture(rkey), label: String? = null, extra: String = "") = """{"post":${post(rkey, embed, label)}$extra}"""

    private fun post(rkey: String, embed: String, label: String? = null): String =
        """{"uri":"${uri(rkey)}","cid":"c$rkey","author":{"did":"$DID","handle":"$HANDLE","labels":[]},""" +
            """"record":{"${T}type":"app.bsky.feed.post","text":"Post $rkey","createdAt":"2026-11-01T09:00:00.000Z"}$embed,""" +
            """"indexedAt":"2026-11-01T09:00:01.000Z","labels":[${label?.let { "{\"src\":\"did:plc:mod\",\"uri\":\"${uri(rkey)}\",\"val\":\"$it\",\"cts\":\"2026-11-01T10:00:00.000Z\"}" }.orEmpty()}]}"""

    private fun picture(rkey: String) =
        ""","embed":{"${T}type":"app.bsky.embed.images#view","images":[{"thumb":"https://cdn.bsky.app/t/$rkey","fullsize":"https://cdn.bsky.app/f/$rkey","alt":""}]}"""

    private val film =
        ""","embed":{"${T}type":"app.bsky.embed.video#view","cid":"v","playlist":"https://video.bsky.app/watch/v/playlist.m3u8","thumbnail":"https://video.bsky.app/watch/v/thumbnail.jpg"}"""

    private fun uri(rkey: String) = "at://$DID/app.bsky.feed.post/$rkey"

    @Test
    fun `the first page asks for the media alone, the next one by its cursor`() {
        pages[""] = page("c2", item("a"), item("b", film))
        pages["c2"] = page(null, item("c"))
        first()
        assertEquals(listOf("a", "b"), shown())
        assertEquals(MediaType.VIDEO, media.posts!![1].media.single().type)
        assertTrue(media.canLoadMore)
        // One request: no profile read again, no pinned post asked for.
        val url = asked.single().toHttpUrl()
        assertEquals("/xrpc/app.bsky.feed.getAuthorFeed", url.encodedPath)
        assertEquals("posts_with_media", url.queryParameter("filter"))
        assertEquals(HANDLE, url.queryParameter("actor"))
        assertNull(url.queryParameter("includePins"))
        next()
        assertEquals(listOf("a", "b", "c"), shown())
        assertFalse(media.canLoadMore)
        // The end: nothing more is asked.
        val before = asked.size
        next(manual = true)
        assertEquals(before, asked.size)
    }

    // The posts' list leaves the author's replies to others out, the grid keeps their pictures as Bluesky's does.
    @Test
    fun `a picture posted in a reply is there`() {
        val parent = """{"uri":"at://did:web:other.example.com/app.bsky.feed.post/p","author":{"did":"did:web:other.example.com","handle":"other.example.com"}}"""
        pages[""] = page(null, item("reply", extra = ""","reply":{"root":$parent,"parent":$parent}"""))
        first()
        assertEquals(listOf("reply"), shown())
    }

    @Test
    fun `a labelled post is left out, a page left empty is passed over`() {
        pages[""] = page("c2", item("bad", label = "porn"))
        pages["c2"] = page("c3")
        pages["c3"] = page(null, item("warned", label = "!warn"), item("ok"))
        first()
        assertEquals(listOf("warned", "ok"), shown())
        assertTrue(media.posts!!.first().warned)
        assertEquals(listOf(null, "c2", "c3"), asked.map { it.toHttpUrl().queryParameter("cursor") })
    }

    @Test
    fun `a page that says itself again is the end`() {
        pages[""] = page("c2", item("a"))
        pages["c2"] = page("c2", item("a"))
        first()
        next()
        assertEquals(listOf("a"), shown())
        assertFalse(media.canLoadMore)
        assertEquals(2, asked.size)
    }

    @Test
    fun `the grid's posts are in no cache, the profile's list stays its own`() {
        pages[""] = page(null, item("a"))
        first()
        assertEquals(listOf("words"), model.state.value.feed!!.posts.map { it.id.substringAfterLast('/') })
        val cached = runBlocking { GlobalContext.get().get<FeedCache>().allPosts() }
        assertEquals(listOf("words"), cached.map { it.id.substringAfterLast('/') })
    }

    @Test
    fun `a first read that fails says so, and is read again`() {
        first()
        assertNotNull(media.error)
        assertNull(media.posts)
        // The profile above it is untouched.
        assertNull(model.state.value.error)
        pages[""] = page(null, item("a"))
        first()
        assertNull(media.error)
        assertEquals(listOf("a"), shown())
    }

    @Test
    fun `a next page that fails waits for a tap`() {
        pages[""] = page("c2", item("a"))
        first()
        next()
        assertTrue(media.pagingFailed)
        assertEquals(listOf("a"), shown())
        // The scroll alone does not ask again.
        val before = asked.size
        next()
        assertEquals(before, asked.size)
        pages["c2"] = page(null, item("b"))
        next(manual = true)
        assertEquals(listOf("a", "b"), shown())
        assertFalse(media.pagingFailed)
    }

    private companion object {
        const val HANDLE = "trail.example.com"
        const val DID = "did:web:trail.example.com"
        const val T = "$"
    }
}
