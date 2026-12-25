package com.yid.app.feature.post

import android.os.Looper
import com.yid.app.core.model.Conversation
import com.yid.app.core.model.ReplySort
import com.yid.app.di.appModule
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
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
 * A post's page over getPostThreadV2 and the older getPostThread (requests.md point 62): the real PostDetailViewModel,
 * FeedRepository and BskyApi. Neutral words, no real post.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36])
class RepliesOrderTest {

    /** The answer per address part, the first that matches; anything else answers 404. */
    private val answers = Collections.synchronizedMap(LinkedHashMap<String, Pair<Int, String>>())
    private val requested = Collections.synchronizedList(mutableListOf<String>())

    private lateinit var viewModel: PostDetailViewModel

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        val client = HttpClient(OkHttp) {
            expectSuccess = false
            engine {
                addInterceptor { chain ->
                    val url = chain.request().url.toString()
                    requested += url
                    val (code, body) = synchronized(answers) { answers.entries.firstOrNull { url.contains(it.key) }?.value } ?: (404 to "")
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
        viewModel = get(PostDetailViewModel::class.java)
    }

    @After
    fun tearDown() = stopKoin()

    private fun post(rkey: String) =
        """{"uri":"at://did:web:example.com/app.bsky.feed.post/$rkey","cid":"c$rkey","author":{"did":"did:web:example.com","handle":"example.com"},
        "record":{"text":"Post $rkey","createdAt":"2026-12-01T09:00:00.000Z"},"indexedAt":"2026-12-01T09:00:01.000Z"}"""

    private fun item(rkey: String, depth: Int, type: String = "Post") =
        """{"uri":"u$rkey","depth":$depth,"value":{"${'$'}type":"app.bsky.unspecced.defs#threadItem$type","post":${post(rkey)},"moreReplies":0,"opThread":false}}"""

    private fun thread(vararg replies: String) =
        200 to """{"thread":[${(listOf(item("main", 0)) + replies.map { item(it, 1) }).joinToString(",")}],"hasOtherReplies":false}"""

    private val older = 200 to """{"thread":{"${'$'}type":"app.bsky.feed.defs#threadViewPost","post":${post("main")},"replies":[]}}"""

    private val conversation: Conversation get() = (viewModel.state.value.thread as ThreadState.Ready).conversation
    private fun replies() = conversation.replies.flatten().map { it.id.substringAfterLast('/') }

    // The view model runs on the main looper, paused by Robolectric: it is run until the state is there.
    private fun until(what: String, reached: (PostDetailUiState) -> Boolean) {
        repeat(1_000) {
            shadowOf(Looper.getMainLooper()).idle()
            if (reached(viewModel.state.value)) return
            Thread.sleep(10)
        }
        error("never $what: ${viewModel.state.value.replies} asked $requested")
    }

    private fun open() {
        viewModel.load("at://did:web:example.com/app.bsky.feed.post/main", null)
        until("read") { it.thread !is ThreadState.Loading }
    }

    private fun settle() = until("settled") { !it.replies.loading }

    @Test
    fun `the page asks for the whole thread in one request`() {
        answers["getPostThreadV2"] = thread("r1", "r2")
        open()
        assertEquals(listOf("r1", "r2"), replies())
        assertEquals(ReplySort.TOP, conversation.sort)
        val asked = requested.single()
        listOf("above=true", "below=10", "branchingFactor=1", "sort=top").forEach { assertTrue(it, it in asked) }
    }

    @Test
    fun `the new call refused or broken falls back to the older one, without an order`() {
        listOf(400 to "", 404 to "", 501 to "", 200 to "<html>", 200 to """{"thread":{}}""").forEach { broken ->
            answers["getPostThreadV2"] = broken
            answers["getPostThread?"] = older
            requested.clear()
            open()
            assertEquals("$broken", 2, requested.map { it.substringBefore('?') }.distinct().size)
            assertNotNull(conversation.main)
            assertNull(conversation.sort)
            assertTrue(conversation.moreReplies)
            // The fresh page of the next case.
            viewModel = get(PostDetailViewModel::class.java)
        }
    }

    @Test
    fun `a post gone or a rate limit does not ask twice`() {
        answers["getPostThread?"] = older
        answers["getPostThreadV2"] = 200 to """{"thread":[${item("main", 0, "NotFound")}],"hasOtherReplies":false}"""
        open()
        assertTrue(viewModel.state.value.thread is ThreadState.Failed)
        assertFalse(requested.any { "getPostThread?" in it })
    }

    @Test
    fun `another order asks the network again under the same post, the replies stay meanwhile`() {
        answers["sort=newest"] = thread("r2", "r1")
        answers["getPostThreadV2"] = thread("r1", "r2")
        open()
        val main = viewModel.state.value.post
        viewModel.refresh(ReplySort.NEWEST)
        assertTrue(viewModel.state.value.replies.loading)
        assertEquals(listOf("r1", "r2"), replies())
        settle()
        assertEquals(listOf("r2", "r1"), replies())
        assertEquals(ReplySort.NEWEST, viewModel.state.value.replies.sort)
        assertEquals(main, viewModel.state.value.post)
    }

    @Test
    fun `an order refused keeps the replies, and picking the shown order again asks nothing`() {
        answers["sort=oldest"] = 404 to ""
        answers["getPostThreadV2"] = thread("r1", "r2")
        answers["getPostThread?"] = older
        open()
        viewModel.refresh(ReplySort.OLDEST)
        settle()
        assertNotNull(viewModel.state.value.replies.error)
        assertEquals(listOf("r1", "r2"), replies())
        assertFalse(requested.any { "getPostThread?" in it })

        val asked = requested.size
        viewModel.refresh(ReplySort.TOP)
        settle()
        assertNull(viewModel.state.value.replies.error)
        assertEquals(asked, requested.size)

        viewModel.refresh(ReplySort.OLDEST)
        settle()
        answers["sort=oldest"] = thread("r2")
        viewModel.refresh(ReplySort.OLDEST, retry = true)
        settle()
        assertEquals(listOf("r2"), replies())
    }
}
