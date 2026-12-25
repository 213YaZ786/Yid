package com.yid.app.feature.accounts

import android.os.Looper
import com.yid.app.core.common.AppError
import com.yid.app.core.common.Outcome
import com.yid.app.core.link.BskyLink
import com.yid.app.core.model.AccountPack
import com.yid.app.data.accounts.AccountStore
import com.yid.app.data.bsky.BskyParser
import com.yid.app.data.repository.FeedRepository
import com.yid.app.di.appModule
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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

// Test protocol: Bluesky's own test of the walk over a list's pages (every page, a repeated cursor, the most members),
// https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/__tests__/list-members.test.ts#L14-L73
// on Robolectric, the app's real classes over an HttpClient whose OkHttp interceptor answers every request:
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/data/repository/SensitivePostsTest.kt#setUp
/**
 * A starter pack and a list read, then followed at once (requests.md point 69): the real StarterPackViewModel,
 * FeedRepository, BskyApi and AccountStore. Neutral words, no real account. The answers come from outside, so what is
 * broken in them is left out and what is without end is cut.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36])
class StarterPackTest {

    /** The answer per method, given the request. A method missing here answers 404. */
    private val answers = Collections.synchronizedMap(LinkedHashMap<String, (HttpUrl) -> Pair<Int, String>>())
    private val requested = Collections.synchronizedList(mutableListOf<HttpUrl>())

    private lateinit var store: AccountStore
    private lateinit var viewModel: StarterPackViewModel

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
                    val (code, body) = answers[url.pathSegments.last()]?.invoke(url) ?: (404 to "")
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
        store = get(AccountStore::class.java)
        viewModel = get(StarterPackViewModel::class.java)
    }

    @After
    fun tearDown() = stopKoin()

    private fun label(value: String, uri: String, src: String = "did:plc:ar7c4by46qjdydhdevvrndac") =
        """"labels":[{"src":"$src","uri":"$uri","val":"$value","cts":"2026-12-01T09:00:00.000Z"}]"""

    private fun subject(name: String, more: String = "\"labels\":[]") =
        """{"did":"did:web:$name.example.com","handle":"$name.example.com","displayName":"Name $name",$more}"""

    private fun item(name: String, more: String = "\"labels\":[]") = """{"uri":"u$name","subject":${subject(name, more)}}"""

    private fun list(items: List<String>, cursor: String? = null, name: String = "Night skies", more: String = "\"labels\":[]") =
        200 to """{"list":{"uri":"$LIST","name":"$name","creator":${subject("maker")},$more},"items":[${items.joinToString(",")}]${cursor?.let { ",\"cursor\":\"$it\"" }.orEmpty()}}"""

    private fun pack(record: String = """{"name":"Night skies","description":"People who look up."}""", list: String = """{"uri":"$LIST","name":"l"}""", more: String = "\"labels\":[]") =
        200 to """{"starterPack":{"uri":"$PACK","creator":${subject("maker")},"record":$record,"list":$list,$more}}"""

    private fun read(link: BskyLink.Pack = BskyLink.StarterPack("did:web:maker.example.com", "rkey")): Outcome<AccountPack> =
        runBlocking { get<FeedRepository>(FeedRepository::class.java).loadPack(link) }

    private fun Outcome<AccountPack>.value() = (this as Outcome.Success).value
    private fun Outcome<AccountPack>.error() = (this as Outcome.Failure).error
    private fun calls(method: String) = requested.filter { it.pathSegments.last() == method }

    @Test
    fun `fetches every page of the pack's list, the first chosen first`() {
        answers["app.bsky.graph.getStarterPack"] = { pack() }
        answers["app.bsky.graph.getList"] = { url ->
            when (url.queryParameter("cursor")) {
                null -> list(listOf(item("d"), item("c")), "1")
                "1" -> list(listOf(item("b"), item("a")), "2")
                else -> list(emptyList())
            }
        }
        val read = read().value()
        assertEquals("Night skies", read.displayName)
        assertEquals("maker.example.com", read.creator?.handle)
        assertEquals("People who look up.", read.bio)
        assertEquals(listOf("a", "b", "c", "d").map { "$it.example.com" }, read.accounts.map { it.handle })
        assertEquals(0, read.leftOut)
        assertEquals(listOf("100", "100", "100"), calls("app.bsky.graph.getList").map { it.queryParameter("limit") })
        assertEquals(LIST, calls("app.bsky.graph.getList").first().queryParameter("list"))
    }

    @Test
    fun `stops after 150 members`() {
        answers["app.bsky.graph.getStarterPack"] = { pack() }
        answers["app.bsky.graph.getList"] = { url ->
            val page = url.queryParameter("cursor")?.toInt() ?: 0
            list(List(100) { item("p$page-$it") }, "${page + 1}")
        }
        assertEquals(150, read().value().accounts.size)
        assertEquals(listOf("100", "50"), calls("app.bsky.graph.getList").map { it.queryParameter("limit") })
    }

    @Test
    fun `rejects a repeated cursor, and a list without end`() {
        answers["app.bsky.graph.getStarterPack"] = { pack() }
        answers["app.bsky.graph.getList"] = { list(emptyList(), "repeated") }
        assertTrue(read().error() is AppError.ServerError)
        assertEquals(2, calls("app.bsky.graph.getList").size)

        requested.clear()
        answers["app.bsky.graph.getList"] = { url -> list(emptyList(), "${(url.queryParameter("cursor")?.toInt() ?: 0) + 1}") }
        assertTrue(read().error() is AppError.ServerError)
        assertTrue(calls("app.bsky.graph.getList").size <= 10)
    }

    @Test
    fun `a list named by its handle is asked for by its DID`() {
        answers["com.atproto.identity.resolveHandle"] = { 200 to """{"did":"did:web:maker.example.com"}""" }
        answers["app.bsky.graph.getList"] = { list(listOf(item("a"))) }
        assertEquals(1, read(BskyLink.AccountList("maker.example.com", "rkey")).value().accounts.size)
        assertEquals(LIST, calls("app.bsky.graph.getList").single().queryParameter("list"))
        assertTrue(calls("app.bsky.graph.getStarterPack").isEmpty())
    }

    @Test
    fun `accounts labelled, asking for signed-in readers, opted out or without a handle are left out and counted`() {
        answers["app.bsky.graph.getStarterPack"] = { pack() }
        val shy = "did:web:shy.example.com"
        answers["app.bsky.graph.getList"] = {
            list(
                listOf(
                    item("good"),
                    item("bad", label("porn", "did:web:bad.example.com")),
                    item("shy", label("!no-unauthenticated", "at://$shy/app.bsky.actor.profile/self", shy)),
                    """{"uri":"u","subjectOptedOut":true,"subject":${subject("out")}}""",
                    item("labeler", "\"associated\":{\"labeler\":true}"),
                    """{"subject":{"did":"did:plc:abc","handle":"handle.invalid"}}""",
                    """{"subject":{"did":"did:plc:abc","handle":"../../etc"}}""",
                    """{"subject":{"did":"did:plc:abc","handle":"did:plc:abc"}}""",
                    """{"subject":7}""", "null", "[]"
                )
            )
        }
        val read = read().value()
        assertEquals(listOf("good.example.com"), read.accounts.map { it.handle })
        assertEquals(10, read.leftOut)
    }

    @Test
    fun `a pack labelled comes back without a word and its accounts are never asked for`() {
        answers["app.bsky.graph.getStarterPack"] = { pack(more = label("porn", PACK)) }
        val read = read().value()
        assertTrue(read.sensitive)
        assertEquals("", read.displayName)
        assertNull(read.creator)
        assertNull(read.bio)
        assertTrue(calls("app.bsky.graph.getList").isEmpty())
    }

    @Test
    fun `an answer of another shape is a failure, never a crash`() {
        val broken = listOf(
            "", "null", "[]", "{}", "<html>", """{"starterPack":7}""", """{"starterPack":{}}""",
            """{"starterPack":{"record":{"name":"n"}}}""", """{"starterPack":{"record":{"name":7},"list":{"uri":"$LIST"}}}""",
            """{"list":7,"items":[]}""", """{"list":{"uri":"$LIST","name":"n"}}""", """{"list":{"uri":"$LIST","name":"n"},"items":{}}""",
            """{"list":{"uri":"$LIST"},"items":[]}""", """{"list":{"name":"n"},"items":[]}""", "[".repeat(200)
        )
        broken.forEach {
            assertNull(it, BskyParser.starterPack(it))
            assertNull(it, BskyParser.getListMembers(it, 100))
            assertNull(it, BskyParser.resolvedDid(it))
        }
        assertNull(BskyParser.resolvedDid("""{"did":"https://example.com"}"""))
        // A list's address that is not one is never asked for.
        listOf("https://example.com/list", "at://did:plc:abc/app.bsky.feed.post/rkey", "at://../app.bsky.graph.list/rkey").forEach { uri ->
            requested.clear()
            answers["app.bsky.graph.getStarterPack"] = { pack(list = """{"uri":"$uri"}""") }
            assertTrue(uri, read().error() is AppError.ServerError)
            assertEquals(uri, 1, requested.size)
        }
    }

    @Test
    fun `a name and a description without end are cut, an emoji never in two`() {
        val name = "A\\n\\n" + "long name ".repeat(400)
        val description = "\uD83C\uDF19".repeat(5_000)
        val read = BskyParser.starterPack(pack(record = """{"name":"$name","description":"$description"}""").second)!!
        assertTrue(read.displayName.length <= 64)
        assertFalse('\n' in read.displayName)
        assertEquals("\uD83C\uDF19".repeat(300), read.bio)
        assertNull(BskyParser.starterPack(pack(record = """{"name":"  \n "}""").second))
    }

    @Test
    fun `a pack gone, a handle nobody has and an address that names no pack say so`() {
        answers["app.bsky.graph.getStarterPack"] = { 400 to """{"error":"InvalidRequest","message":"Starter pack not found"}""" }
        open(PACK)
        assertTrue(viewModel.state.value.error is AppError.AccountNotFound)

        answers["com.atproto.identity.resolveHandle"] = { 400 to """{"error":"InvalidRequest","message":"Unable to resolve handle"}""" }
        assertTrue(read(BskyLink.AccountList("nobody.example.com", "rkey")).error() is AppError.AccountNotFound)

        requested.clear()
        open("at://did:plc:abc/app.bsky.feed.post/rkey")
        assertTrue(viewModel.state.value.error is AppError.AccountNotFound)
        assertTrue(requested.isEmpty())
    }

    // The view model runs on the main looper, paused by Robolectric: it is run until the pack is there.
    private fun open(uri: String) {
        viewModel.load(uri)
        repeat(1_000) {
            shadowOf(Looper.getMainLooper()).idle()
            if (!viewModel.state.value.loading) return
            Thread.sleep(10)
        }
        error("never read, asked $requested")
    }

    private fun openThree() {
        answers["app.bsky.graph.getStarterPack"] = { pack() }
        answers["app.bsky.graph.getList"] = { list(listOf(item("c"), item("b"), item("a"))) }
        open(PACK)
    }

    private fun followed() = store.accounts.value.associate { it.handle to it.folder }

    @Test
    fun `the ticked accounts are followed in one write, in a new folder named after the pack`() {
        store.add("b.example.com")
        openThree()
        viewModel.onPress(viewModel.state.value.starterPack!!.accounts.first { it.handle == "c.example.com" })
        var writes = -1
        val scope = CoroutineScope(Dispatchers.Unconfined)
        scope.launch { store.accounts.collect { writes++ } }
        assertEquals(1, viewModel.onFollowAll())
        scope.cancel()
        assertEquals(1, writes)
        // The one followed before stays where it was, the one unticked is not followed.
        assertEquals(mapOf("b.example.com" to "Main", "a.example.com" to "Night skies"), followed())
        assertEquals(listOf("Main", "Night skies"), store.folders.value)
    }

    @Test
    fun `a taken name reuses its folder, and any other folder can be chosen`() {
        store.createFolder("night SKIES")
        store.createFolder("News")
        openThree()
        assertEquals("night SKIES", viewModel.state.value.targetFolder(store.folders.value))
        viewModel.setFolder("News")
        assertEquals("News", viewModel.state.value.targetFolder(store.folders.value))
        viewModel.setFolder(null)
        viewModel.onPress(viewModel.state.value.starterPack!!.accounts.first())
        viewModel.onPress(viewModel.state.value.starterPack!!.accounts.first())
        assertEquals(3, viewModel.onFollowAll())
        assertEquals(setOf("night SKIES"), followed().values.toSet())
        assertEquals(0, viewModel.onFollowAll())
        assertNotNull(viewModel.state.value.starterPack)
    }

    @Test
    fun `a folder's name is cut at 40 characters`() {
        answers["app.bsky.graph.getStarterPack"] = { pack(record = """{"name":"${"a".repeat(60)}"}""") }
        answers["app.bsky.graph.getList"] = { list(listOf(item("a"))) }
        open(PACK)
        assertEquals("a".repeat(40), viewModel.state.value.targetFolder(store.folders.value))
    }

    private companion object {
        const val PACK = "at://did:web:maker.example.com/app.bsky.graph.starterpack/rkey"
        const val LIST = "at://did:web:maker.example.com/app.bsky.graph.list/rkey"
    }
}
