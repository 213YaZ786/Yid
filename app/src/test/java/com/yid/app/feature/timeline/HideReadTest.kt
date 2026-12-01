package com.yid.app.feature.timeline

import com.yid.app.core.model.Post
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Local unit tests on the JVM (https://developer.android.com/training/testing/local-tests), after the shape of
// FailureMessageTest. The rule under test is NetNewsWire's readFiltered:
// https://raw.githubusercontent.com/Ranchero-Software/NetNewsWire/main/Modules/Account/Sources/Account/SidebarItem.swift#readFiltered
class HideReadTest {
    private fun post(n: Int) = Post(
        id = "at://did:plc:t/app.bsky.feed.post/$n",
        authorHandle = "a.example.com",
        authorName = "A",
        text = "post $n",
        publishedAtMillis = n * 1000L,
        permalink = "https://bsky.app/profile/a.example.com/post/$n"
    )

    private val posts = (1..4).map { post(it) }

    @Test
    fun readPostsAreLeftOut() {
        val snapshot = setOf(posts[0].id, posts[2].id)
        assertEquals(listOf(posts[1], posts[3]), withoutRead(posts, snapshot))
    }

    @Test
    fun postMarkedAfterTheSnapshotStays() {
        val snapshot = setOf(posts[0].id)
        val shown = withoutRead(posts, snapshot)
        // posts[1] is read now, the snapshot is the same: it stays.
        assertTrue(posts[1] in shown)
    }

    @Test
    fun aNewSnapshotDropsIt() {
        val renewed = setOf(posts[0].id, posts[1].id)
        assertFalse(posts[1] in withoutRead(posts, renewed))
    }

    @Test
    fun feedsDefaultToOffAndAreKeptApart() {
        val table = mapOf("" to true)
        assertTrue(readFiltered(table, ""))
        assertFalse(readFiltered(table, "News"))
        assertFalse(readFiltered(mapOf("News" to false), "News"))
    }

    @Test
    fun emptyTableShowsAll() {
        assertFalse(readFiltered(emptyMap(), ""))
        assertEquals(posts, withoutRead(posts, emptySet()))
    }
}
