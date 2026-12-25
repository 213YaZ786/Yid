package com.yid.app.core.link

import com.yid.app.data.bsky.BskyVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BskyLinkTest {

    @Test
    fun `reads profile and post addresses`() {
        assertEquals(BskyLink.Profile("nasa.gov"), BskyLink.parse("https://bsky.app/profile/nasa.gov"))
        assertEquals(BskyLink.Post("nasa.gov", "3mw2cdr44fc2a"), BskyLink.parse("https://bsky.app/profile/nasa.gov/post/3mw2cdr44fc2a?ref=x"))
    }

    @Test
    fun `reads AT URIs and builds web addresses back`() {
        val post = BskyLink.fromAtUri("at://did:plc:abc/app.bsky.feed.post/p1")!!
        assertEquals("at://did:plc:abc/app.bsky.feed.post/p1", post.atUri)
        assertEquals("https://bsky.app/profile/did:plc:abc/post/p1", BskyLink.webUrl(post.atUri))
    }

    // Bluesky's own test of these addresses, its names and its cases, then the rules of this app on top.
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/__tests__/lib/string.test.ts#L1011-L1087
    @Test
    fun `reads starter pack and list addresses, by handle and by DID`() {
        val validHttpUri = BskyLink.StarterPack(name = "haileyok.com", rkey = "rkey")
        assertEquals(validHttpUri, BskyLink.parse("https://bsky.app/start/haileyok.com/rkey"))
        assertEquals(validHttpUri, BskyLink.parse("https://bsky.app/starter-pack/haileyok.com/rkey"))
        assertEquals(validHttpUri, BskyLink.parse("https://www.bsky.app/start/haileyok.com/rkey/?utm_source=x#top"))
        assertEquals(BskyLink.StarterPack("did:plc:123", "rkey"), BskyLink.parse("https://bsky.app/start/did:plc:123/rkey"))
        val list = BskyLink.AccountList(name = "did:plc:123", rkey = "rkey")
        assertEquals(list, BskyLink.parse("https://bsky.app/profile/did:plc:123/lists/rkey"))
        val validAtUri = "at://did:plc:123/app.bsky.graph.starterpack/rkey"
        assertEquals(BskyLink.StarterPack("did:plc:123", "rkey"), BskyLink.packFromAtUri(validAtUri))
        listOf(validHttpUri, list).forEach { assertEquals(it, BskyLink.packFromAtUri(it.atUri)) }
    }

    @Test
    fun `refuses a pack whose name or rkey breaks the rules`() {
        val long = "a".repeat(513)
        listOf(
            "", "haileyok.com", "haileyok.com/rkey/other", "not a handle/rkey", "haileyok/rkey", "did:key:abc/rkey",
            "haileyok.com/rkey!", "haileyok.com/.", "haileyok.com/..", "haileyok.com/$long", "haileyok.com/rkey%2F.."
        ).forEach { invalid ->
            assertNull(invalid, BskyLink.parse("https://bsky.app/starter-pack/$invalid"))
            assertNull(invalid, BskyLink.parse("https://bsky.app/start/$invalid"))
            assertNull(invalid, BskyLink.packFromAtUri("at://" + invalid.replaceFirst("/", "/app.bsky.graph.starterpack/")))
        }
        listOf(
            "https://bsky.app/profile/haileyok.com/rkey", "https://bsky.app/profile/haileyok.com/lists",
            "https://bsky.app/profile/haileyok.com/lists/rkey!", "https://go.bsky.app/rkey", "https://example.com/start/haileyok.com/rkey"
        ).forEach { invalidHttpUri -> assertNull(invalidHttpUri, BskyLink.parse(invalidHttpUri)) }
        assertNull(BskyLink.packFromAtUri("at://did:plc:123/app.bsky.graph.starterpack"))
        assertNull(BskyLink.packFromAtUri("at://did:plc:123/app.bsky.graph.list_/rkey"))
    }

    @Test
    fun `leaves feeds and other sites alone`() {
        assertNull(BskyLink.parse("https://bsky.app/profile/nasa.gov/feed/space"))
        assertNull(BskyLink.parse("https://example.com/profile/nasa.gov"))
        assertNull(BskyLink.parse("https://bsky.app/profile/not a handle"))
    }

    @Test
    fun `finds the author and video in a playlist address`() {
        assertEquals(
            "did:plc:eclio37ymobqex2ncko63h4r" to "bafkre",
            BskyVideo.parts("https://video.bsky.app/watch/did%3Aplc%3Aeclio37ymobqex2ncko63h4r/bafkre/playlist.m3u8")
        )
        assertEquals(
            "https://enoki.us-east.host.bsky.network",
            BskyVideo.serviceEndpoint("""{"service":[{"id":"#atproto_pds","type":"AtprotoPersonalDataServer","serviceEndpoint":"https://enoki.us-east.host.bsky.network/"}]}""")
        )
    }
}
