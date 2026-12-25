package com.yid.app.data.bsky

import com.yid.app.core.model.Conversation
import com.yid.app.core.model.ReplySort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Test protocol: JUnit 4 on the parser alone, over the answers' real shape reduced to the fields read, as BskyParserTest.
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/data/bsky/BskyParserTest.kt#THREAD
/**
 * getPostThreadV2 read into a Conversation (requests.md point 62): a flat list with a depth each, as public.api.bsky.app
 * answers in December 2026. Neutral words, no real post. The answer comes from outside: what is broken in it is left out.
 */
class ThreadV2Test {

    private val me = "did:plc:abc"
    private val them = "did:plc:xyz"

    private fun author(did: String) = """{"did":"$did","handle":"${if (did == me) "example.com" else "other.example.com"}"}"""

    private fun post(rkey: String, did: String) =
        """{"uri":"at://$did/app.bsky.feed.post/$rkey","cid":"c$rkey","author":${author(did)},
        "record":{"$T":"app.bsky.feed.post","createdAt":"2026-12-01T09:00:00.000Z","text":"Post $rkey"},"indexedAt":"2026-12-01T09:00:01.000Z"}"""

    private fun item(rkey: String, depth: Int, did: String = them, op: Boolean = false, more: Int = 0, hidden: Boolean = false) =
        """{"uri":"at://$did/app.bsky.feed.post/$rkey","depth":$depth,"value":{"$T":"app.bsky.unspecced.defs#threadItemPost",
        "post":${post(rkey, did)},"moreParents":false,"moreReplies":$more,"opThread":$op,"hiddenByThreadgate":$hidden,"mutedByViewer":false}}"""

    private fun empty(type: String, depth: Int) =
        """{"uri":"at://$them/app.bsky.feed.post/gone","depth":$depth,"value":{"$T":"app.bsky.unspecced.defs#$type"}}"""

    private fun read(vararg items: String, other: Boolean = false): Conversation? =
        BskyParser.conversationV2("""{"thread":[${items.joinToString(",")}],"hasOtherReplies":$other}""", ReplySort.TOP)

    private fun Conversation.chains() = replies.map { chain -> chain.map { it.id.substringAfterLast('/') } }
    private fun List<com.yid.app.core.model.Post>.keys() = map { it.id.substringAfterLast('/') }

    private val main = item("main", 0, me, op = true)

    @Test
    fun `above, the author's thread to its end, then the replies in the server's order`() {
        val read = read(
            item("up1", -2), item("up2", -1), main,
            item("t2", 1, me, op = true), item("t3", 2, me, op = true), item("t4", 3, me, op = true),
            item("r1", 1), item("r1a", 2, me), item("r1b", 3), item("r2", 1)
        )!!
        assertEquals(listOf("up1", "up2"), read.ancestors.keys())
        assertEquals("main", read.main!!.id.substringAfterLast('/'))
        assertEquals(listOf("t2", "t3", "t4"), read.continuation.keys())
        assertEquals(listOf(listOf("r1", "r1a", "r1b"), listOf("r2")), read.chains())
        assertFalse(read.moreReplies)
        assertEquals(ReplySort.TOP, read.sort)
    }

    @Test
    fun `a reply inside the author's thread starts its own chain`() {
        val read = read(main, item("t2", 1, me, op = true), item("r1", 2), item("r1a", 3), item("r2", 1))!!
        assertEquals(listOf("t2"), read.continuation.keys())
        assertEquals(listOf(listOf("r1", "r1a"), listOf("r2")), read.chains())
    }

    @Test
    fun `replies left out are said by the server alone`() {
        assertFalse(read(main, item("r1", 1))!!.moreReplies)
        assertTrue(read(main, item("r1", 1), other = true)!!.moreReplies)
        assertTrue(read(main, item("r1", 1, more = 3))!!.moreReplies)
    }

    @Test
    fun `a reply the author hid goes with what answers it, the rest is offered on Bluesky`() {
        val read = read(main, item("r1", 1, hidden = true), item("r1a", 2), item("r2", 1))!!
        assertEquals(listOf(listOf("r2")), read.chains())
        assertTrue(read.moreReplies)
    }

    @Test
    fun `a blocked reply goes with its branch, a missing parent ends the posts above`() {
        val read = read(
            item("up1", -3), empty("threadItemNotFound", -2), item("up3", -1), main,
            empty("threadItemBlocked", 1), item("under", 2), item("r2", 1)
        )!!
        assertEquals(listOf("up3"), read.ancestors.keys())
        assertEquals(listOf(listOf("r2")), read.chains())
    }

    @Test
    fun `a post gone or blocked has no main, one for signed-in readers says so`() {
        listOf("threadItemNotFound", "threadItemBlocked").forEach { type ->
            val gone = read(empty(type, 0))!!
            assertNull(gone.main)
            assertFalse(gone.signedInOnly)
        }
        val gated = read(empty("threadItemNoUnauthenticated", 0))!!
        assertNull(gated.main)
        assertTrue(gated.signedInOnly)
    }

    @Test
    fun `an answer of another shape is null, never a crash`() {
        listOf("", "null", "[]", "{}", "<html>", """{"thread":{}}""", """{"thread":[]}""", """{"thread":[1,null,"a",[]]}""",
            """{"thread":[{"depth":"0"}]}""", """{"thread":[{"depth":0,"value":7}]}""", """{"thread":[{"depth":0,"value":{"$T":"other"}}]}"""
        ).forEach { assertNull(it, BskyParser.conversationV2(it, ReplySort.TOP)) }
    }

    @Test
    fun `broken items among good ones are left out`() {
        val read = read(main, "7", """{"depth":1}""", """{"depth":1,"value":{"$T":"app.bsky.unspecced.defs#threadItemPost","post":{}}}""",
            item("r1", 1), item("r1", 1), item("main", 1, me))!!
        assertEquals(listOf(listOf("r1")), read.chains())
    }

    @Test
    fun `a list without end is cut and depth without end is walked flat`() {
        val read = read(main, *Array(5_000) { item("r$it", it + 1) })
        assertNotNull(read)
        assertTrue(read!!.replies.sumOf { it.size } < 500)
        assertTrue(read.moreReplies)
    }

    private companion object {
        const val T = "\$type"
    }
}
