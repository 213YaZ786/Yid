package com.yid.app.data.bsky

import com.yid.app.core.model.MediaType
import com.yid.app.core.model.PostKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shapes of public.api.bsky.app answers of September 2026, reduced to the
 * fields read, with neutral content.
 */
class BskyParserTest {

    private val feed = BskyParser.feed(PROFILE, FEED, "example.com", nowMillis = 1_000)

    @Test
    fun `reads the profile around the posts`() {
        assertEquals("example.com", feed.handle)
        assertEquals("Example", feed.displayName)
        assertEquals("A bio", feed.bio)
        assertEquals("https://cdn.bsky.app/img/banner/plain/did:plc:abc/b", feed.bannerUrl)
        assertEquals("Joined May 2023", feed.joined)
        assertEquals(120L, feed.stats?.followers)
        assertEquals("next-page", feed.nextCursor)
    }

    @Test
    fun `marks the pin and the repost`() {
        val (pinned, repost) = feed.posts
        assertTrue(pinned.isPinned)
        assertEquals(PostKind.REPOST, repost.kind)
        assertEquals("example.com", repost.relatedHandle)
        assertEquals("other.bsky.social", repost.authorHandle)
    }

    @Test
    fun `turns embeds into pictures, videos, link cards and quotes`() {
        val pinned = feed.posts[0]
        assertEquals(listOf(MediaType.PHOTO), pinned.media.map { it.type })
        assertEquals("https://cdn.bsky.app/img/feed_fullsize/plain/did:plc:abc/img1", pinned.media.single().downloadUrl)
        assertEquals(listOf("https://example.org/article"), pinned.links)

        val repost = feed.posts[1]
        val video = repost.media.single()
        assertEquals(MediaType.VIDEO, video.type)
        assertTrue(video.downloadUrl.endsWith("playlist.m3u8"))
        assertEquals("Quoted text", repost.quoted?.text)
        assertEquals(PostKind.REPOST, repost.kind)

        val card = feed.posts[2].card!!
        assertEquals("An article", card.title)
        assertEquals("example.org", card.destination)
        assertEquals("https://example.org/a", card.url)
    }

    @Test
    fun `ids are AT URIs and permalinks bsky app addresses`() {
        val post = feed.posts[0]
        assertEquals("at://did:plc:abc/app.bsky.feed.post/p1", post.id)
        assertEquals("https://bsky.app/profile/did:plc:abc/post/p1", post.permalink)
        assertEquals(1_695_000_000_000L - 1_695_000_000_000L % 1000, post.publishedAtMillis - post.publishedAtMillis % 1000)
    }

    @Test
    fun `reads a thread with parents, the author's continuation and replies`() {
        val conversation = BskyParser.conversation(THREAD)!!
        assertEquals(listOf("at://did:plc:abc/app.bsky.feed.post/parent"), conversation.ancestors.map { it.id })
        assertEquals("at://did:plc:abc/app.bsky.feed.post/main", conversation.main?.id)
        assertEquals(listOf("at://did:plc:abc/app.bsky.feed.post/self"), conversation.continuation.map { it.id })
        assertEquals(listOf(listOf("at://did:plc:xyz/app.bsky.feed.post/r1", "at://did:plc:abc/app.bsky.feed.post/r1a")), conversation.replies.map { chain -> chain.map { it.id } })
    }

    @Test
    fun `a missing post is no conversation`() {
        assertNull(BskyParser.conversation("""{"thread":{"${'$'}type":"app.bsky.feed.defs#notFoundPost","uri":"at://x/app.bsky.feed.post/y","notFound":true}}"""))
    }

    @Test
    fun `a video sent as a GIF stays a GIF, and a reply names who it answers`() {
        val reply = feed.posts[3]
        assertEquals(MediaType.GIF, reply.media.single().type)
        assertEquals(PostKind.REPLY, reply.kind)
        assertEquals("example.com", reply.relatedHandle)
    }

    @Test
    fun `reads every count and draws avatars from thumbnails`() {
        val stats = feed.posts[0].stats!!
        assertEquals(listOf(1, 2, 4, 3), listOf(stats.replies, stats.reposts, stats.quotes, stats.likes))
        assertEquals("https://cdn.bsky.app/img/avatar_thumbnail/plain/did:plc:abc/av", feed.posts[0].avatarUrl)
        // The profile header keeps the original.
        assertEquals("https://cdn.bsky.app/img/avatar/plain/did:plc:abc/av", feed.avatarUrl)
    }

    @Test
    fun `reads people search results`() {
        val actors = BskyParser.actors("""{"actors":[{"did":"did:plc:1","handle":"nasa.gov","displayName":"NASA","avatar":"https://a/1"},{"did":"did:plc:2","handle":"esa.int"}]}""")
        assertEquals(listOf("nasa.gov", "esa.int"), actors.map { it.handle })
        assertEquals("NASA", actors[0].displayName)
    }

    // Labels (requests.md point 50): reduced shapes of public.api.bsky.app answers of December 2026, neutral content,
    // built by [mock]. MOD is a labeler, not the subject; an account of did:web:<handle> is its own source.

    /** One post of a getAuthorFeed page, with what the feed item adds ([item]: a reason or a reply). */
    private fun one(postView: String, item: String = ""): com.yid.app.core.model.Post =
        BskyParser.feed(null, """{"feed":[{"post":$postView$item}]}""", "example.com", nowMillis = 1_000).posts.single()

    private val author = mock.profileViewBasic(handle = "example.com", displayName = "Example")
    private val self = "did:web:example.com"
    private val postUri = "at://did:web:example.com/app.bsky.feed.post/fake"
    private val profileUri = "at://did:web:example.com/app.bsky.actor.profile/self"

    @Test
    fun `a post with no label, or a label not understood, is shown`() {
        val plain = one(mock.postView(record = mock.post(text = "Hello"), author = author))
        assertFalse(plain.sensitive || plain.warned || plain.signedInOnly)
        val unknown = one(mock.postView(record = mock.post(text = "Hello"), author = author, labels = listOf(mock.label(`val` = "some-value", uri = postUri), mock.label(`val` = "spam", uri = postUri))))
        assertFalse(unknown.sensitive || unknown.warned || unknown.signedInOnly)
    }

    @Test
    fun `porn, sexual, nudity, graphic-media and gore on a post make it sensitive`() {
        listOf("porn", "sexual", "nudity", "graphic-media", "gore").forEach { value ->
            val post = one(mock.postView(record = mock.post(text = "Hello"), author = author, labels = listOf(mock.label(`val` = value, uri = postUri))))
            assertTrue(value, post.sensitive)
            assertTrue(value, post.neverShown)
            assertFalse(value, post.warned)
        }
    }

    @Test
    fun `a negated label does not count`() {
        val post = one(mock.postView(record = mock.post(text = "Hello"), author = author, labels = listOf(mock.label(`val` = "porn", uri = postUri, neg = true))))
        assertFalse(post.sensitive)
    }

    @Test
    fun `the poster's own label counts, its own hide and warn do not`() {
        assertTrue(one(mock.postView(record = mock.post(text = "Hello", selfLabels = listOf("nudity")), author = author)).sensitive)
        // The same label served by the AppView with the author as its source.
        assertTrue(one(mock.postView(record = mock.post(text = "Hello"), author = author, labels = listOf(mock.label(`val` = "sexual", uri = postUri, src = self)))).sensitive)
        // !hide and !warn carry no-self: an author cannot set them on their own post.
        val selfHide = one(
            mock.postView(
                record = mock.post(text = "Hello"), author = author,
                labels = listOf(mock.label(`val` = "!hide", uri = postUri, src = self), mock.label(`val` = "!warn", uri = postUri, src = self))
            )
        )
        assertFalse(selfHide.sensitive || selfHide.warned)
        assertTrue(one(mock.postView(record = mock.post(text = "Hello"), author = author, labels = listOf(mock.label(`val` = "!hide", uri = postUri)))).sensitive)
    }

    @Test
    fun `warn covers the post, hides nothing`() {
        val post = one(mock.postView(record = mock.post(text = "Hello"), author = author, labels = listOf(mock.label(`val` = "!warn", uri = postUri))))
        assertTrue(post.warned)
        assertFalse(post.sensitive)
        assertFalse(post.neverShown)
    }

    @Test
    fun `an author labelled makes every post of theirs sensitive`() {
        val account = mock.profileViewBasic(handle = "example.com", labels = listOf(mock.label(`val` = "porn", uri = self)))
        assertTrue(one(mock.postView(record = mock.post(text = "Hello"), author = account)).sensitive)
        // A profile's own label, set on its profile record.
        val profile = mock.profileViewBasic(handle = "example.com", labels = listOf(mock.label(`val` = "nudity", uri = profileUri, src = self)))
        assertTrue(one(mock.postView(record = mock.post(text = "Hello"), author = profile)).sensitive)
    }

    @Test
    fun `an author asking for signed-in readers is read apart`() {
        val gated = mock.profileViewBasic(handle = "example.com", labels = listOf(mock.label(`val` = "!no-unauthenticated", uri = profileUri, src = self)))
        val post = one(mock.postView(record = mock.post(text = "Hello"), author = gated))
        assertTrue(post.signedInOnly)
        assertFalse(post.sensitive)
        assertTrue(post.neverShown)
    }

    @Test
    fun `a quote of a labelled post is hidden whole, the quoting post is not`() {
        val quotedUri = "at://did:web:quoted.example.com/app.bsky.feed.post/fake"
        val quoted = mock.profileViewBasic(handle = "quoted.example.com", displayName = "Quoted")
        listOf(
            mock.embedRecordView(record = mock.post(text = "Quoted text"), author = quoted, labels = listOf(mock.label(`val` = "sexual", uri = quotedUri))),
            mock.embedRecordView(record = mock.post(text = "Quoted text", selfLabels = listOf("nudity")), author = quoted),
            mock.embedRecordView(
                record = mock.post(text = "Quoted text"),
                author = mock.profileViewBasic(handle = "quoted.example.com", labels = listOf(mock.label(`val` = "porn", uri = "did:web:quoted.example.com")))
            ),
            mock.embedRecordView(
                record = mock.post(text = "Quoted text"),
                author = mock.profileViewBasic(
                    handle = "quoted.example.com",
                    labels = listOf(mock.label(`val` = "!no-unauthenticated", uri = "at://did:web:quoted.example.com/app.bsky.actor.profile/self", src = "did:web:quoted.example.com"))
                )
            )
        ).forEach { embed ->
            val post = one(mock.postView(record = mock.post(text = "Hello"), author = author, embed = embed))
            val quote = post.quoted!!
            assertTrue(quote.sensitive)
            assertEquals("", quote.text)
            assertEquals("", quote.handle)
            assertEquals("", quote.permalink)
            assertFalse(post.neverShown)
        }
        val warned = one(
            mock.postView(
                record = mock.post(text = "Hello"), author = author,
                embed = mock.embedRecordView(record = mock.post(text = "Quoted text"), author = quoted, labels = listOf(mock.label(`val` = "!warn", uri = quotedUri)))
            )
        ).quoted!!
        assertTrue(warned.warned)
        assertEquals("Quoted text", warned.text)
        assertFalse(one(mock.postView(record = mock.post(text = "Hello"), author = author, embed = mock.embedRecordView(record = mock.post(text = "Quoted text"), author = quoted))).quoted!!.sensitive)
    }

    @Test
    fun `a quote with media of a labelled post is hidden`() {
        val quoted = mock.embedRecordView(
            record = mock.post(text = "Quoted text"),
            author = mock.profileViewBasic(handle = "quoted.example.com"),
            labels = listOf(mock.label(`val` = "porn", uri = "at://did:web:quoted.example.com/app.bsky.feed.post/fake"))
        )
        val embed = """{"$T":"app.bsky.embed.recordWithMedia#view","media":{"$T":"app.bsky.embed.images#view","images":[{"thumb":"https://cdn.bsky.app/t","fullsize":"https://cdn.bsky.app/f","alt":""}]},"record":$quoted}"""
        val post = one(mock.postView(record = mock.post(text = "Hello"), author = author, embed = embed))
        assertTrue(post.quoted!!.sensitive)
        assertEquals(1, post.media.size)
    }

    @Test
    fun `a repost of a labelled post keeps its label`() {
        val other = mock.profileViewBasic(handle = "other.example.com")
        val repost = one(
            mock.postView(record = mock.post(text = "Hello"), author = other, labels = listOf(mock.label(`val` = "graphic-media", uri = "at://did:web:other.example.com/app.bsky.feed.post/fake"))),
            item = ""","reason":{"$T":"app.bsky.feed.defs#reasonRepost","by":$author}"""
        )
        assertEquals(PostKind.REPOST, repost.kind)
        assertTrue(repost.sensitive)
    }

    @Test
    fun `a reply to a labelled post stays, its parent is not named`() {
        val reply = mock.postView(record = mock.post(text = "Hello", reply = true), author = author)
        val parent = mock.postView(record = mock.post(text = "Hello"), author = author, labels = listOf(mock.label(`val` = "sexual", uri = postUri)))
        val post = one(reply, item = ""","reply":{"parent":$parent,"root":$parent}""")
        assertEquals(PostKind.REPLY, post.kind)
        assertFalse(post.neverShown)
        assertNull(post.relatedHandle)
        val plainParent = mock.postView(record = mock.post(text = "Hello"), author = author)
        assertEquals("example.com", one(reply, item = ""","reply":{"parent":$plainParent,"root":$plainParent}""").relatedHandle)
    }

    // Requests.md point 61: the author's own thread enters, whatever the server sent beside it does not. Written over the
    // same mock answers as this file's other tests:
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/data/bsky/BskyParserTest.kt#BskyParserTest
    @Test
    fun `an author's own thread is kept, a reply to someone else never enters`() {
        val other = mock.profileViewBasic(handle = "other.example.com")
        val own = mock.postView(record = mock.post(text = "Hello"), author = author)
        val theirs = mock.postView(record = mock.post(text = "Hello"), author = other)
        val reply = mock.postView(record = mock.post(text = "Hello", reply = true), author = author)
        fun kept(item: String, profile: String? = author) =
            BskyParser.feed(profile, """{"feed":[{"post":$reply$item}]}""", "example.com", nowMillis = 1_000).posts.size
        listOf(author, null).forEach { profile ->
            assertEquals(1, kept(""","reply":{"parent":$own,"root":$own}""", profile))
            assertEquals(0, kept(""","reply":{"parent":$theirs,"root":$theirs}""", profile))
            // Answering itself inside somebody else's thread is still that conversation.
            assertEquals(0, kept(""","reply":{"parent":$own,"root":$theirs}""", profile))
            // The parent is gone: its address still names who wrote it.
            assertEquals(0, kept(""","reply":{"parent":{"uri":"at://did:web:other.example.com/app.bsky.feed.post/x","notFound":true},"root":$own}""", profile))
        }
        // A repost of a reply is a repost, a pinned reply is the account's own choice.
        assertEquals(1, kept(""","reply":{"parent":$theirs,"root":$theirs},"reason":{"$T":"app.bsky.feed.defs#reasonRepost","by":$author}"""))
        assertEquals(1, kept(""","reply":{"parent":$theirs,"root":$theirs},"reason":{"$T":"app.bsky.feed.defs#reasonPin"}"""))
    }

    @Test
    fun `a profile and people found carry the account's labels`() {
        val labelled = mock.profileViewBasic(handle = "example.com", labels = listOf(mock.label(`val` = "porn", uri = self)))
        assertTrue(BskyParser.feed(labelled, """{"feed":[]}""", "example.com", 1).sensitive)
        val gated = BskyParser.feed(
            mock.profileViewBasic(handle = "example.com", labels = listOf(mock.label(`val` = "!no-unauthenticated", uri = profileUri, src = self))),
            """{"feed":[]}""", "example.com", 1
        )
        assertTrue(gated.signedInOnly)
        assertFalse(gated.sensitive)
        assertFalse(BskyParser.feed(PROFILE, """{"feed":[]}""", "example.com", 1).neverShown)

        val actors = BskyParser.actors(
            """{"actors":[${mock.profileViewBasic(handle = "one.example.com", labels = listOf(mock.label(`val` = "nudity", uri = "did:web:one.example.com")))},
                ${mock.profileViewBasic(handle = "two.example.com", labels = listOf(mock.label(`val` = "!no-unauthenticated", uri = "at://did:web:two.example.com/app.bsky.actor.profile/self", src = "did:web:two.example.com")))},
                ${mock.profileViewBasic(handle = "three.example.com", labels = listOf(mock.label(`val` = "porn", uri = "did:web:three.example.com", neg = true)))}]}"""
        )
        assertEquals(listOf(true, false, false), actors.map { it.sensitive })
        assertEquals(listOf(false, true, false), actors.map { it.signedInOnly })
    }

    @Test
    fun `a thread's posts carry their labels`() {
        val main = mock.postView(record = mock.post(text = "Hello"), author = author, labels = listOf(mock.label(`val` = "porn", uri = postUri)))
        val thread = """{"thread":{"$T":"app.bsky.feed.defs#threadViewPost","post":$main,"replies":[]}}"""
        assertTrue(BskyParser.conversation(thread)!!.main!!.sensitive)
    }

    /**
     * Answers of the AppView, built as atproto's own moderation tests build them, as JSON text: a record, a postView,
     * an embedded quote, an account and a label. An account's did is did:web:<handle>, a label's source the labeler
     * unless said, as mock does.
     */
    // Ported from https://github.com/bluesky-social/atproto/blob/main/packages/api/src/mocker.ts#mock
    // (post, postView, embedRecordView, profileViewBasic, label; neg and the record's selfLabels added, which mock has not)
    // not ported: actorViewerState, listViewBasic, replyNotification, followNotification (no viewer, lists or
    // notifications are read), facets, langs, the counts and the viewer of a postView (other tests read them)
    private object mock {
        fun post(text: String, reply: Boolean = false, selfLabels: List<String> = emptyList()): String =
            """{"$T":"app.bsky.feed.post","text":"$text","langs":["en"],"createdAt":"2026-12-01T09:00:00.000Z"""" +
                (if (reply) ""","reply":{"parent":{"uri":"x"},"root":{"uri":"x"}}""" else "") +
                (if (selfLabels.isEmpty()) "" else ""","labels":{"$T":"com.atproto.label.defs#selfLabels","values":[${selfLabels.joinToString(",") { "{\"val\":\"$it\"}" }}]}""") +
                "}"

        fun postView(record: String, author: String, embed: String? = null, labels: List<String> = emptyList()): String {
            val did = Regex("\"did\":\"([^\"]+)\"").find(author)!!.groupValues[1]
            return """{"$T":"app.bsky.feed.defs#postView","uri":"at://$did/app.bsky.feed.post/fake","cid":"$FAKE_CID","author":$author,"record":$record,""" +
                (embed?.let { "\"embed\":$it," } ?: "") +
                """"indexedAt":"2026-12-01T09:00:01.000Z","labels":[${labels.joinToString(",")}]}"""
        }

        fun embedRecordView(record: String, author: String, labels: List<String> = emptyList()): String {
            val did = Regex("\"did\":\"([^\"]+)\"").find(author)!!.groupValues[1]
            return """{"$T":"app.bsky.embed.record#view","record":{"$T":"app.bsky.embed.record#viewRecord","uri":"at://$did/app.bsky.feed.post/fake",""" +
                """"cid":"$FAKE_CID","author":$author,"value":$record,"labels":[${labels.joinToString(",")}],"indexedAt":"2026-12-01T09:00:01.000Z"}}"""
        }

        fun profileViewBasic(handle: String, displayName: String? = null, labels: List<String> = emptyList()): String =
            """{"did":"did:web:$handle","handle":"$handle"${displayName?.let { ",\"displayName\":\"$it\"" } ?: ""},"labels":[${labels.joinToString(",")}]}"""

        fun label(`val`: String, uri: String, src: String? = null, neg: Boolean = false): String =
            """{"src":"${src ?: "did:plc:fake-labeler"}","uri":"$uri","val":"${`val`}","cts":"2026-12-01T10:00:00.000Z"${if (neg) ",\"neg\":true" else ""}}"""

        const val FAKE_CID = "bafyreiclp443lavogvhj3d2ob2cxbfuscni2k5jk7bebjzg7khl3esabwq"
    }

    private companion object {
        const val T = "\$type"

        fun author(did: String, handle: String, name: String?) =
            """{"did":"$did","handle":"$handle"${name?.let { ",\"displayName\":\"$it\"" } ?: ""},"avatar":"https://cdn.bsky.app/img/avatar/plain/$did/av"}"""

        fun post(rkey: String, did: String = "did:plc:abc", handle: String = "example.com", text: String = "Hello", embed: String? = null, record: String = "", replyTo: Boolean = false) = """
            {"uri":"at://$did/app.bsky.feed.post/$rkey","cid":"c$rkey","author":${author(did, handle, "Example")},
             "record":{"$T":"app.bsky.feed.post","createdAt":"2023-09-18T01:20:00.000Z","text":"$text"$record${if (replyTo) ",\"reply\":{\"parent\":{\"uri\":\"x\"},\"root\":{\"uri\":\"x\"}}" else ""}},
             ${embed?.let { "\"embed\":$it," } ?: ""}"replyCount":1,"repostCount":2,"quoteCount":4,"likeCount":3,"indexedAt":"2023-09-18T01:20:01.000Z"}
        """.trimIndent()

        val PROFILE = """{"did":"did:plc:abc","handle":"example.com","displayName":"Example","description":"A bio","avatar":"https://cdn.bsky.app/img/avatar/plain/did:plc:abc/av","banner":"https://cdn.bsky.app/img/banner/plain/did:plc:abc/b","followersCount":120,"followsCount":30,"postsCount":400,"createdAt":"2023-05-02T10:00:00.000Z"}"""

        val FEED = """
            {"feed":[
              {"post":${post("p1", text = "Read example.org/article", embed = """{"$T":"app.bsky.embed.images#view","images":[{"thumb":"https://cdn.bsky.app/img/feed_thumbnail/plain/did:plc:abc/img1","fullsize":"https://cdn.bsky.app/img/feed_fullsize/plain/did:plc:abc/img1","alt":""}]}""", record = ""","facets":[{"index":{"byteStart":5,"byteEnd":24},"features":[{"$T":"app.bsky.richtext.facet#link","uri":"https://example.org/article"}]}]""")},
               "reason":{"$T":"app.bsky.feed.defs#reasonPin"}},
              {"post":${post("p2", did = "did:plc:xyz", handle = "other.bsky.social", embed = """{"$T":"app.bsky.embed.recordWithMedia#view","media":{"$T":"app.bsky.embed.video#view","cid":"v1","playlist":"https://video.bsky.app/watch/did%3Aplc%3Axyz/v1/playlist.m3u8","thumbnail":"https://video.bsky.app/watch/did%3Aplc%3Axyz/v1/thumbnail.jpg"},"record":{"record":{"$T":"app.bsky.embed.record#viewRecord","uri":"at://did:plc:q/app.bsky.feed.post/q1","author":${author("did:plc:q", "quoted.bsky.social", "Quoted")},"value":{"text":"Quoted text"}}}}""")},
               "reason":{"$T":"app.bsky.feed.defs#reasonRepost","by":${author("did:plc:abc", "example.com", "Example")}}},
              {"post":${post("p3", embed = """{"$T":"app.bsky.embed.external#view","external":{"uri":"https://example.org/a","title":"An article","description":"About it","thumb":"https://cdn.bsky.app/img/feed_thumbnail/plain/did:plc:abc/t"}}""")}},
              {"post":${post("p4", replyTo = true, embed = """{"$T":"app.bsky.embed.video#view","cid":"v2","playlist":"https://video.bsky.app/watch/did%3Aplc%3Aabc/v2/playlist.m3u8","presentation":"gif"}""")},
               "reply":{"parent":${post("p3")},"root":${post("p3")}}}
            ],"cursor":"next-page"}
        """.trimIndent()

        fun threadPost(rkey: String, did: String, handle: String, replies: String = "[]", parent: String? = null) =
            """{"$T":"app.bsky.feed.defs#threadViewPost","post":${post(rkey, did, handle)}${parent?.let { ",\"parent\":$it" } ?: ""},"replies":$replies}"""

        val THREAD = """{"thread":${threadPost("main", "did:plc:abc", "example.com",
            parent = threadPost("parent", "did:plc:abc", "example.com"),
            replies = "[${threadPost("self", "did:plc:abc", "example.com")},${threadPost("r1", "did:plc:xyz", "other.bsky.social", replies = "[${threadPost("r1a", "did:plc:abc", "example.com")}]")}]")}}"""
    }
}
