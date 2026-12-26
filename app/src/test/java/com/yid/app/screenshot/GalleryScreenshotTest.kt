package com.yid.app.screenshot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ColorImage
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.core.model.QuotedPost
import com.yid.app.di.appModule
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.PostCard
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Point 74, a post's gallery in its card: past Bluesky's four, squares three across, each opening the viewer at its own
 * picture; four or fewer stacked as before. Counts as ImageEmbed's:
 * https://raw.githubusercontent.com/bluesky-social/social-app/main/src/components/Post/Embed/ImageEmbed.tsx#MAX_GRID_IMAGES
 * The pictures are Coil's preview colours, a grey each, nothing is fetched:
 * https://raw.githubusercontent.com/coil-kt/coil/main/coil-compose-core/src/commonMain/kotlin/coil3/compose/LocalAsyncImagePreviewHandler.kt#AsyncImagePreviewHandler
 */
@OptIn(ExperimentalCoilApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class GalleryScreenshotTest : ScreenshotBase() {

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private fun gallery(images: Int, quoted: QuotedPost? = null) = Post(
        id = "at://did:plc:gallery/app.bsky.feed.post/3kgallery$images",
        authorHandle = "trail.example.com",
        authorName = "Anna Trail",
        text = "The ridge in $images pictures.",
        publishedAtMillis = FIXED_NOW - 3 * 60 * 60 * 1000,
        permalink = "https://bsky.app/profile/trail.example.com/post/3kgallery$images",
        stats = PostStats(replies = 2, reposts = 5, quotes = 1, likes = 40),
        media = List(images) { MediaItem("https://cdn.bsky.app/t$it", "https://cdn.bsky.app/f$it", MediaType.PHOTO) },
        quoted = quoted
    )

    private val quote = QuotedPost(
        handle = "layla.example.org",
        name = "Layla",
        text = "Which side of the valley is this?",
        permalink = "https://bsky.app/profile/layla.example.org/post/3kquoted"
    )

    private val opened = mutableListOf<Int>()

    @Composable
    private fun Card(post: Post) {
        val greys = AsyncImagePreviewHandler { request ->
            val n = request.data.toString().substringAfterLast('t').toInt()
            val grey = 0x60 + n * 37 % 0x80
            ColorImage((0xFF shl 24) or (grey shl 16) or (grey shl 8) or grey)
        }
        CompositionLocalProvider(LocalAsyncImagePreviewHandler provides greys) {
            // The feed scrolls, so a card taller than the window does too.
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = LocalReadableInset.current, vertical = 8.dp)
            ) {
                PostCard(post = post, onClick = {}, onOpenLink = {}, onDownload = {}, onOpenMedia = { opened += it })
            }
        }
    }

    private fun picture(name: String) = compose.onNodeWithContentDescription(name)

    // The whole box, past the window's edge too, where boundsInRoot is cut.
    private fun boundsOf(name: String): Rect = picture(name).fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }

    // Every picture is there under its number, three across, and opens at its own place.
    private fun checkGrid(images: Int) {
        val cells = List(images) { boundsOf("Photo ${it + 1} of $images") }
        cells.forEachIndexed { index, cell ->
            assertEquals("a square", cell.width, cell.height, 1f)
            assertEquals("its line", cells[index - index % 3].top, cell.top, 0.5f)
            assertEquals("its column", cells[index % 3].left, cell.left, 0.5f)
        }
        assertTrue("three across", cells[0].right < cells[1].left && cells[1].right < cells[2].left)
        assertTrue("then the next line", cells[3].top > cells[0].bottom)
        opened.clear()
        listOf(0, 4, images - 1).forEach { picture("Photo ${it + 1} of $images").performSemanticsAction(SemanticsActions.OnClick) }
        assertEquals(listOf(0, 4, images - 1), opened)
    }

    @Test
    fun five() = capture("post_card_gallery_5", interact = { checkGrid(5) }) { Card(gallery(5)) }

    @Test
    fun fiveBesideAQuote() = capture("post_card_gallery_quote", phoneOnly = true, interact = { checkGrid(5) }) { Card(gallery(5, quote)) }

    @Test
    fun twenty() = capture("post_card_gallery_20", phoneOnly = true, interact = { checkGrid(20) }) { Card(gallery(20)) }

    @Test
    fun fiveEdge() = captureEdge("post_card_gallery_5", smallest = true, interact = { checkGrid(5) }) { Card(gallery(5)) }

    // Four or fewer stay as they were: one under the other, on the card's whole width.
    @Test
    fun fourAsBefore() = capture("post_card_gallery_4", phoneOnly = true, interact = {
        val cells = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Photo")).fetchSemanticsNodes().map { it.boundsInRoot }
        assertEquals(4, cells.size)
        cells.zipWithNext().forEach { (above, below) ->
            assertEquals(above.left, below.left, 0.5f)
            assertTrue(below.top > above.bottom)
        }
    }) { Card(gallery(4)) }
}
