package com.yid.app.feature.feed

import androidx.compose.ui.unit.dp
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.data.mute.MutedWord
import com.yid.app.ui.component.mediaGridColumns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Point 71, what the Media grid holds: each media of each post in the page's order, a post labelled never shown or folded
 * on a muted word left out, three columns on a phone and more on a wide window.
 * https://raw.githubusercontent.com/Teskann/QuaX/master/lib/profile/media_grid/media_grid_items/media_grid_item.dart#mediaItemsFromChains
 */
class AccountMediaTest {

    private fun post(id: String, medias: Int, text: String = "Post $id") = Post(
        id = id, authorHandle = "nasa.gov", authorName = "NASA", text = text, publishedAtMillis = 0,
        permalink = "https://bsky.app/profile/nasa.gov/post/$id",
        media = (0 until medias).map {
            MediaItem("https://cdn.bsky.app/img/feed_thumbnail/$id-$it", "https://cdn.bsky.app/img/feed_fullsize/$id-$it", MediaType.PHOTO)
        }
    )

    private fun keys(posts: List<Post>, muted: List<String> = emptyList(), revealed: Set<String> = emptySet()) =
        mediaItemsFromChains(posts, muted.map { MutedWord(it) }, revealed).map { it.key }

    @Test
    fun `every media of every post, in their order`() =
        assertEquals(listOf("1 0", "1 1", "3 0"), keys(listOf(post("1", 2), post("2", 0), post("3", 1))))

    @Test
    fun `a post labelled, or for signed-in readers, gives no cell`() =
        assertEquals(
            listOf("3 0"),
            keys(listOf(post("1", 2).copy(sensitive = true), post("2", 1).copy(signedInOnly = true), post("3", 1)))
        )

    // The cell of a post with a warning says so and draws no picture (AccountMediaTile), it leads to the post.
    @Test
    fun `a post with a warning keeps its cell`() =
        assertEquals(listOf("1 0"), keys(listOf(post("1", 1).copy(warned = true))))

    @Test
    fun `a post folded on a muted word is out until it is shown`() {
        val posts = listOf(post("1", 1, text = "Election night"), post("2", 1))
        assertEquals(listOf("2 0"), keys(posts, muted = listOf("election")))
        assertEquals(listOf("1 0", "2 0"), keys(posts, muted = listOf("election"), revealed = setOf("1")))
    }

    @Test
    fun `three columns on a phone, more on a wide window`() {
        assertEquals(listOf(3, 3, 3, 5), listOf(320.dp, 411.dp, 600.dp, 840.dp).map(::mediaGridColumns))
        assertTrue(mediaGridColumns(0.dp) == 3)
    }
}
