package com.yid.app.data.bsky

import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.data.mute.MutedWord
import com.yid.app.ui.component.matchAllMuteWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A post's gallery (app.bsky.embed.gallery#view, up to 20 items) reaches the post's media as its pictures do, alone or
 * beside a quote, and its descriptions are looked at for the muted words.
 * https://raw.githubusercontent.com/bluesky-social/atproto/main/packages/api/lexicons/app/bsky/embed/gallery.json
 * The views and the muted words are atproto's own cases:
 * https://raw.githubusercontent.com/bluesky-social/atproto/main/packages/api/tests/moderation-mutewords.test.ts#galleryView
 * not ported: galleryRecord, fakeBlob (platform: the app reads views, never records)
 * not ported: the two cases of a quoted record's gallery (platform: a QuotedPost holds no media)
 */
class GalleryTest {

    private fun viewImage(n: Int, alt: String = "alt $n") =
        """{"${T}type":"app.bsky.embed.gallery#viewImage","thumbnail":"https://cdn.bsky.app/t$n","fullsize":"https://cdn.bsky.app/f$n",""" +
            """"alt":"$alt","aspectRatio":{"width":4,"height":3}}"""

    private fun galleryView(vararg items: String) = """{"${T}type":"app.bsky.embed.gallery#view","items":[${items.joinToString(",")}]}"""

    private fun postView(embed: String): Post {
        val post = """
            {"uri":"at://did:plc:abc/app.bsky.feed.post/p1","cid":"cp1",
             "author":{"did":"did:plc:abc","handle":"example.com","displayName":"Example"},
             "record":{"${T}type":"app.bsky.feed.post","createdAt":"2026-09-18T01:20:00.000Z","text":"innocent text"},
             "embed":$embed,"replyCount":0,"repostCount":0,"quoteCount":0,"likeCount":0,"indexedAt":"2026-09-18T01:20:01.000Z"}
        """.trimIndent()
        return BskyParser.feed(null, """{"feed":[{"post":$post}]}""", "example.com", nowMillis = 1_000).posts.single()
    }

    private fun gallery(count: Int) = galleryView(*Array(count) { viewImage(it) })

    private fun photos(count: Int) =
        List(count) { MediaItem("https://cdn.bsky.app/t$it", "https://cdn.bsky.app/f$it", MediaType.PHOTO, altText = "alt $it") }

    @Test
    fun `a gallery of 1, 4, 5 and 20 is read whole, in its order`() {
        listOf(1, 4, 5, 20).forEach { count -> assertEquals("$count pictures", photos(count), postView(gallery(count)).media) }
    }

    @Test
    fun `a gallery beside a quote is read, and the quote with it`() {
        val quoted = """{"record":{"${T}type":"app.bsky.embed.record#viewRecord","uri":"at://did:plc:q/app.bsky.feed.post/q1",""" +
            """"author":{"did":"did:plc:q","handle":"quoted.example.com","displayName":"Quoted"},"value":{"text":"Quoted text"}}}"""
        val post = postView("""{"${T}type":"app.bsky.embed.recordWithMedia#view","media":${gallery(5)},"record":$quoted}""")

        assertEquals(photos(5), post.media)
        assertEquals("Quoted text", post.quoted?.text)
    }

    @Test
    fun `an item of another kind, or without a picture, is left out`() {
        val video = """{"${T}type":"app.bsky.embed.gallery#viewVideo","thumbnail":"https://cdn.bsky.app/t","fullsize":"https://cdn.bsky.app/f","alt":""}"""
        val broken = """{"${T}type":"app.bsky.embed.gallery#viewImage","alt":"no address"}"""

        assertEquals(photos(2), postView(galleryView(viewImage(0), video, broken, "7", viewImage(1))).media)
    }

    // The view has no maxLength of its own: a server that sends more is held to the record's.
    @Test
    fun `no more than the lexicon's 20 are kept`() {
        assertEquals(photos(20), postView(gallery(300)).media)
    }

    @Test
    fun `an empty alt is null, a missing thumbnail is the picture itself`() {
        val bare = """{"${T}type":"app.bsky.embed.gallery#viewImage","fullsize":"https://cdn.bsky.app/f"}"""
        val media = postView(galleryView(viewImage(0, alt = ""), bare)).media

        assertNull(media[0].altText)
        assertEquals(MediaItem("https://cdn.bsky.app/f", "https://cdn.bsky.app/f", MediaType.PHOTO), media[1])
    }

    // atproto's "gallery embed alt text".
    @Test
    fun `matches alt text on a directly-attached gallery embed`() {
        val mutedWords = listOf(MutedWord("badword", listOf("content")))

        assertEquals("badword", matchAllMuteWords(postView(galleryView(viewImage(0, "fine"), viewImage(1, "this contains badword here"))), mutedWords))
    }

    @Test
    fun `does not match when no item alt contains a muted word`() {
        val mutedWords = listOf(MutedWord("badword", listOf("content")))

        assertNull(matchAllMuteWords(postView(galleryView(viewImage(0, "nothing here"), viewImage(1, "still nothing"))), mutedWords))
    }

    private companion object {
        const val T = "$"
    }
}
