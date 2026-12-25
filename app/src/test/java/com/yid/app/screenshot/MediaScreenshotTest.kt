package com.yid.app.screenshot

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ColorImage
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.di.appModule
import com.yid.app.feature.feed.FeedScreen
import com.yid.app.feature.media.MediaViewer
import com.yid.app.ui.component.LocalLeftHanded
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.UnknownHostException
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Points 71 and 72: the viewer with its description, over a white picture, folded and whole; an account's page with its
 * Search action and its Media grid, loading, empty, failed and at its end. The real MediaViewer and FeedScreen, Bluesky's
 * answers given by an OkHttp interceptor, as
 * https://github.com/213YaZ786/Yid/blob/main/app/src/test/java/com/yid/app/screenshot/ScrolledPagesScreenshotTest.kt#ScrolledPagesScreenshotTest
 * Every picture is a flat colour, Coil's own way of drawing a preview without the network:
 * https://raw.githubusercontent.com/coil-kt/coil/main/coil-compose-core/src/commonMain/kotlin/coil3/compose/LocalAsyncImagePreviewHandler.kt#AsyncImagePreviewHandler
 */
@OptIn(ExperimentalCoilApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class MediaScreenshotTest : ScreenshotBase() {

    private enum class Network { HOLD, FAIL, EMPTY, ANSWER }

    /** How the media filter is answered; the profile and its posts always are. */
    private var network = Network.ANSWER

    /** Whether the first page of media names a next one, which does not come. */
    private var nextPage = false
    private val held = CountDownLatch(1)

    private val answers = module {
        single<HttpClient> {
            HttpClient(OkHttp) {
                engine {
                    addInterceptor { chain ->
                        val url = chain.request().url
                        val actor = url.queryParameter("actor").orEmpty()
                        val body = when {
                            "getProfile" in url.encodedPath -> profile(actor)
                            url.queryParameter("filter") != "posts_with_media" -> """{"feed":[{"post":${post(actor, 0, "")}}]}"""
                            else -> {
                                if (network == Network.HOLD) held.await(60, TimeUnit.SECONDS)
                                val further = url.queryParameter("cursor") != null
                                if (network == Network.FAIL || (further && nextPage)) throw UnknownHostException("public.api.bsky.app")
                                if (network == Network.EMPTY || further) """{"feed":[]}""" else mediaPage(actor)
                            }
                        }
                        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                            .body(body.toResponseBody("application/json".toMediaType())).build()
                    }
                }
            }
        }
    }

    @Before
    fun startKoinOnce() {
        RuntimeEnvironment.getApplication().filesDir.listFiles()?.forEach { it.deleteRecursively() }
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule, answers)
        }
    }

    @After
    fun stopKoinAgain() {
        held.countDown()
        stopKoin()
    }

    private fun profile(handle: String) =
        """{"did":"did:web:$handle","handle":"$handle","displayName":"Anna Trail","description":"Paths, huts and weather of the upper valleys.",""" +
            """"followersCount":1284,"followsCount":210,"postsCount":3120,"createdAt":"2023-03-14T09:00:00.000Z","labels":[]}"""

    private fun post(handle: String, n: Int, embed: String, label: String? = null): String {
        val uri = "at://did:web:$handle/app.bsky.feed.post/3kmedia$n"
        val createdAt = Instant.ofEpochMilli(FIXED_NOW - (n + 1) * 60L * 60_000).toString()
        return """{"uri":"$uri","cid":"c$n","author":{"did":"did:web:$handle","handle":"$handle","displayName":"Anna Trail","labels":[]},""" +
            """"record":{"${T}type":"app.bsky.feed.post","text":"The ridge in pictures, day $n.","createdAt":"$createdAt"}$embed,"replyCount":2,""" +
            """"repostCount":5,"likeCount":40,"indexedAt":"2026-11-08T00:00:01.000Z",""" +
            """"labels":[${label?.let { "{\"src\":\"did:plc:mod\",\"uri\":\"$uri\",\"val\":\"$it\",\"cts\":\"2026-11-08T00:00:01.000Z\"}" }.orEmpty()}]}"""
    }

    private fun images(vararg alts: String) = ""","embed":{"${T}type":"app.bsky.embed.images#view","images":[${
        alts.joinToString(",") { """{"thumb":"https://cdn.bsky.app/t","fullsize":"https://cdn.bsky.app/f","alt":"$it"}""" }
    }]}"""

    private fun film(gif: Boolean) = ""","embed":{"${T}type":"app.bsky.embed.video#view","cid":"v","playlist":"https://video.bsky.app/watch/v/playlist.m3u8",""" +
        """"thumbnail":"https://video.bsky.app/watch/v/thumbnail.jpg"${if (gif) ",\"presentation\":\"gif\"" else ""}}"""

    // Two pictures, a film, one picture, a GIF, three pictures, one Bluesky warns about, one it labels.
    private fun mediaPage(handle: String) = "{\"feed\":[" + listOf(
        post(handle, 1, images("", "")), post(handle, 2, film(gif = false)), post(handle, 3, images("Fog in the valley")),
        post(handle, 4, film(gif = true)), post(handle, 5, images("", "", "")), post(handle, 6, images(""), label = "!warn"),
        post(handle, 7, images("Hidden"), label = "porn")
    ).joinToString(",") { "{\"post\":$it}" } + (if (nextPage) "],\"cursor\":\"c2\"}" else "]}")

    @Composable
    private fun Coloured(colour: Color, body: @Composable () -> Unit) =
        CompositionLocalProvider(LocalAsyncImagePreviewHandler provides AsyncImagePreviewHandler { ColorImage(colour.toArgb()) }, content = body)

    private val opened = mutableListOf<Post>()
    private val searched = mutableListOf<String>()

    @Composable
    private fun Page(handle: String = "trail.example.com") = Coloured(Color.Gray) {
        FeedScreen(handle = handle, onBack = {}, onOpenPost = { opened += it }, onOpenFeed = {}, onOpenSearch = { searched += it })
    }

    private fun waitFor(text: String) {
        compose.waitUntil(timeoutMillis = 15_000) { compose.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun waitForCells() {
        compose.waitUntil(timeoutMillis = 15_000) { compose.onAllNodesWithContentDescription("Photo").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun openMedia() {
        waitFor("Media")
        compose.onNodeWithText("Media").performClick()
        compose.waitForIdle()
    }

    private fun openGrid() {
        openMedia()
        waitForCells()
    }

    @Test
    fun grid() {
        capture("account_media", interact = {
            openGrid()
            // A film and a GIF say what they are, a picture its description, a post with a warning no picture of its own,
            // and the post Bluesky labels has no cell. The page read is the last one: nothing more is offered.
            compose.onNodeWithText("Video", useUnmergedTree = true).assertExists()
            compose.onNodeWithText("GIF", useUnmergedTree = true).assertExists()
            compose.onNodeWithContentDescription("Fog in the valley").assertExists()
            compose.onNodeWithContentDescription("Sensitive, hidden").assertExists()
            compose.onNodeWithContentDescription("Hidden").assertDoesNotExist()
            assertEquals(5, compose.onAllNodesWithContentDescription("Photo").fetchSemanticsNodes().size)
            assertTrue(compose.onNode(hasText("Media")).fetchSemanticsNode().config[SemanticsProperties.Selected])
            compose.onNodeWithText("Load older posts").assertDoesNotExist()
        }) { Page() }
        // The cell without a picture opens its post, where the card's pane has its Show, and never the viewer.
        compose.onNodeWithContentDescription("Sensitive, hidden").performClick()
        compose.waitForIdle()
        assertEquals("3kmedia6", opened.single().id.substringAfterLast('/'))
        compose.onNodeWithContentDescription("Close").assertDoesNotExist()
        // Back to the posts, which kept their own list.
        compose.onNodeWithText("Posts").performClick()
        waitFor("The ridge in pictures, day 0.")
    }

    // On the smallest window the header fills the screen: the page is scrolled to the grid, as SettingsScreenshotTest's
    // aboutEdge scrolls to Thanks.
    @Test
    fun gridEdge() = captureEdge("account_media", smallest = true, interact = {
        openMedia()
        compose.waitUntil(timeoutMillis = 15_000) {
            runCatching { compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasContentDescription("Fog in the valley")) }.isSuccess
        }
        waitForCells()
    }) { Page() }

    // The next page does not come: the media read stay, and the button under them reads it. The network held or failed
    // by a flag of the test, as FollowOfferTest's followingAfterAFailedLoad:
    // https://github.com/213YaZ786/Yid/blob/main/app/src/test/java/com/yid/app/feature/feed/FollowOfferTest.kt#followingAfterAFailedLoad
    @Test
    fun gridNextPageFailed() {
        nextPage = true
        capture("account_media_next_failed", phoneOnly = true, interact = {
            openGrid()
            waitFor("Older posts did not load")
        }) { Page() }
        nextPage = false
        compose.onAllNodesWithText("Try again").onFirst().performClick()
        compose.waitUntil(timeoutMillis = 15_000) { compose.onAllNodesWithText("Older posts did not load").fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun gridLoading() {
        network = Network.HOLD
        capture("account_media_loading", phoneOnly = true, interact = ::openMedia) { Page() }
    }

    @Test
    fun gridEmpty() {
        network = Network.EMPTY
        capture("account_media_empty", phoneOnly = true, interact = {
            openMedia()
            waitFor("No media yet")
        }) { Page() }
        captureEdge("account_media_empty", interact = {
            openMedia()
            waitFor("No media yet")
        }) { Page() }
    }

    // Failed, then read again by its button.
    @Test
    fun gridFailed() {
        network = Network.FAIL
        capture("account_media_failed", phoneOnly = true, interact = {
            openMedia()
            waitFor("Can't reach Bluesky")
            // The profile above stays as it was read.
            compose.onAllNodesWithText("Anna Trail").onFirst().assertExists()
        }) { Page() }
        network = Network.ANSWER
        compose.onAllNodesWithText("Try again").onFirst().performClick()
        waitForCells()
    }

    // A tap opens the viewer on that media, which leads to its post.
    @Test
    fun aCellOpensTheViewer() {
        capture("account_media_viewer", window = true, phoneOnly = true, interact = {
            openGrid()
            compose.onAllNodesWithContentDescription("Photo")[1].performClick()
            compose.waitForIdle()
            compose.onNodeWithText("2 / 2").assertExists()
            compose.onNodeWithContentDescription("Open post").assertExists()
        }) { Page() }
        compose.onNodeWithContentDescription("Open post").performClick()
        compose.waitForIdle()
        assertEquals("3kmedia1", opened.single().id.substringAfterLast('/'))
        compose.onNodeWithContentDescription("Open post").assertDoesNotExist()
    }

    // Search sits beside Follow, on the thumb's side when left-handed as the page's other actions, and opens on this
    // account's handle.
    @Test
    fun searchSwapsWithTheHand() {
        listOf(false, true).forEach { left ->
            capture("account_search_action" + if (left) "_left" else "", phoneOnly = true, interact = {
                waitFor("Follow")
                val search = compose.onNodeWithContentDescription("Search").fetchSemanticsNode().boundsInRoot.left
                val follow = compose.onAllNodesWithText("Follow").onFirst().fetchSemanticsNode().boundsInRoot.left
                assertEquals(left, follow < search)
                searched.clear()
                compose.onNodeWithContentDescription("Search").performClick()
                assertEquals(listOf("trail.example.com"), searched.toList())
            }) { CompositionLocalProvider(LocalLeftHanded provides left) { Page() } }
        }
    }

    private val altText = "A white hut on the ridge under a clear sky, its shutters folded back along the red wall. " +
        "Smoke drifts from the chimney of the first floor. In front, a row of marker posts, a water tank and the empty path the " +
        "walkers took an hour before. Far behind, the lake and two boats that keep the crossing closed until the storm is over."

    private fun photo(text: String?) = MediaItem("https://cdn.bsky.app/t", "https://cdn.bsky.app/f", MediaType.PHOTO, altText = text)

    @Composable
    private fun Viewer(text: String?) = Coloured(Color.White) {
        MediaViewer(postId = "1", media = listOf(photo(text), photo(null)), startIndex = 0, onDownload = {}, onDismiss = {})
    }

    // The words are under the picture, and the picture says them to a screen reader as before.
    @Test
    fun viewer() = capture("viewer_description", window = true, phoneOnly = true, interact = {
        listOf("Close", "Share", "Save to Downloads", altText).forEach { compose.onNodeWithContentDescription(it).assertExists() }
        compose.onNodeWithText(altText).assertExists()
        // Opened from its own post, the viewer has no way to it.
        compose.onNodeWithContentDescription("Open post").assertDoesNotExist()
    }) { Viewer(altText) }

    @Test
    fun viewerWhole() = capture("viewer_description_whole", window = true, phoneOnly = true, interact = {
        compose.onNodeWithText(altText).performClick()
        compose.waitForIdle()
        assertEquals("Show less", compose.onNode(hasText(altText)).fetchSemanticsNode().config[SemanticsActions.OnClick].label)
    }) { Viewer(altText) }

    @Test
    fun viewerEdge() = captureEdge("viewer_description", window = true, smallest = true) { Viewer(altText) }

    @Test
    fun viewerWholeEdge() = captureEdge("viewer_description_whole", window = true, smallest = true, interact = {
        compose.onNodeWithText(altText).performClick()
        compose.waitForIdle()
    }) { Viewer(altText) }

    // Few words take no tap, and a picture without a description draws none.
    @Test
    fun fewWordsTakeNoTap() = capture("viewer_description_short", window = true, phoneOnly = true, interact = {
        compose.onAllNodes(hasText("A white hut")).assertCountEquals(1)
        val words = compose.onNode(hasText("A white hut")).fetchSemanticsNode().config
        assertTrue(SemanticsActions.OnClick !in words || SemanticsProperties.Disabled in words)
        compose.onNodeWithContentDescription("Close").assertExists()
    }) { Viewer("A white hut") }

    private companion object {
        const val T = "$"
    }
}
