package com.yid.app.data.repository

import com.yid.app.core.common.Outcome
import com.yid.app.core.debug.RequestLog
import com.yid.app.core.media.AutoMediaDownloader
import com.yid.app.core.media.OfflineMedia
import com.yid.app.core.model.Feed
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.core.network.HostThrottle
import com.yid.app.data.accounts.AccountStore
import com.yid.app.data.bsky.BskyApi
import com.yid.app.data.cache.FeedCache
import com.yid.app.data.marks.PostMarks
import com.yid.app.data.read.ReadMarks
import com.yid.app.sync.NewPosts
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * What Bluesky labels adult or graphic, and an account that asks for signed-in readers, never enters the app
 * (requests.md point 50): the real FeedRepository, FeedCache, TimelineRepository and BskyApi, over answers given by an
 * OkHttp interceptor instead of the network (no request leaves the test). A labelled post reaches no list (Home, a
 * profile, Search, a post looked up), is never chosen for an automatic download or a notification, and its stored,
 * liked, archived and saved copies go at the next refresh; a followed labelled account brings nothing; a labelled post
 * opened by its link comes back empty. As Frontr's SensitivePostsTest
 * (https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/data/repository/SensitivePostsTest.kt),
 * with Liked, Archived and Saved media added.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36])
class SensitivePostsTest {

    private var profile = ""
    private var page = ""
    private var thread = ""
    private val requested = mutableListOf<String>()

    private lateinit var accounts: AccountStore
    private lateinit var cache: FeedCache
    private lateinit var postMarks: PostMarks
    private lateinit var offline: OfflineMedia
    private lateinit var feeds: FeedRepository
    private lateinit var timeline: TimelineRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        val log = RequestLog()
        // Every request is answered here by its method: the test never reaches a network.
        val client = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    val url = chain.request().url.toString()
                    requested += url
                    val body = when {
                        "getProfile" in url -> profile
                        "getAuthorFeed" in url -> page
                        else -> thread
                    }
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            }
        }
        val api = BskyApi(client, HostThrottle(), log)
        accounts = AccountStore(context)
        cache = FeedCache(context, log)
        postMarks = PostMarks(context)
        offline = OfflineMedia(context)
        feeds = FeedRepository(api, ReadMarks(context), postMarks, offline)
        timeline = TimelineRepository(accounts, feeds, cache)
    }

    /** A copy of [rkey] as a version before this change stored it: no label, its picture named. */
    private fun stored(rkey: String, minutes: Long, handle: String = "example.com") = Post(
        id = "at://did:web:$handle/app.bsky.feed.post/$rkey", authorHandle = handle, authorName = "Example", text = "Post $rkey",
        // 2026-12-01T09:00Z plus [minutes], as the page's posts are dated.
        publishedAtMillis = 1_796_115_600_000L + minutes * 60_000, permalink = "https://bsky.app/profile/$handle/post/$rkey",
        media = listOf(MediaItem("https://cdn.bsky.app/img/feed_thumbnail/plain/$rkey", "https://cdn.bsky.app/img/feed_fullsize/plain/$rkey", MediaType.PHOTO))
    )

    /** A saved picture of [post] in the offline folder, as the downloader leaves it. */
    private fun saved(post: Post) = offline.fileFor(post.id, post.authorHandle, 0, post.media.first()).apply {
        parentFile?.mkdirs()
        writeText("picture")
    }

    @Test
    fun `a labelled post reaches no list, no download and no notification, and its copies go`() = runBlocking {
        accounts.add("example.com")
        // Stored, liked, archived and saved before the label was read: the labelled post beside a plain one.
        val old = stored("bad1", 1)
        cache.write(Feed("example.com", "Example", listOf(old, stored("ok1", 0)), BskyApi.HOST, 1))
        postMarks.toggleLike(old)
        postMarks.toggleArchive(old)
        saved(old)
        val before = mapOf("example.com" to NewPosts.snapshot(cache.read("example.com")!!.posts))

        val other = mock.profileViewBasic(handle = "other.example.com", labels = listOf(mock.label(`val` = "!no-unauthenticated", uri = "at://did:web:other.example.com/app.bsky.actor.profile/self", src = "did:web:other.example.com")))
        profile = mock.profileViewBasic(handle = "example.com", displayName = "Example")
        page = feedPage(
            item(mock.postView(rkey = "bad1", minutes = 1, labels = listOf(mock.label(`val` = "porn", uri = "at://did:web:example.com/app.bsky.feed.post/bad1")))),
            item(mock.postView(rkey = "bad2", minutes = 5, selfLabels = listOf("nudity"))),
            // A repost of a post whose author asks for signed-in readers.
            item(mock.postView(rkey = "bad3", minutes = 6, author = other), ""","reason":{"${'$'}type":"app.bsky.feed.defs#reasonRepost","by":$profile}"""),
            item(mock.postView(rkey = "ok2", minutes = 4)),
            item(mock.postView(rkey = "warn1", minutes = 3, labels = listOf(mock.label(`val` = "!warn", uri = "at://did:web:example.com/app.bsky.feed.post/warn1"))))
        )
        val merged = timeline.refresh()

        val ids = merged.posts.map { it.id.substringAfterLast('/') }
        assertEquals(listOf("ok2", "warn1", "ok1"), ids)
        assertTrue(merged.posts.none { it.neverShown })
        // Home read from the disk, Search, a post looked up by its id.
        assertEquals(ids, timeline.cached().posts.map { it.id.substringAfterLast('/') })
        assertTrue(cache.allPosts().none { "bad" in it.id })
        assertNull(cache.find(old.id, "example.com"))
        assertNull(cache.find("at://did:web:example.com/app.bsky.feed.post/bad2", null))
        assertFalse(old.id in cache.storedPostIds())
        // Liked, Archived and Saved media lose their copies.
        assertTrue(postMarks.marks.value.liked.isEmpty())
        assertTrue(postMarks.marks.value.archived.isEmpty())
        assertTrue(offline.entries().none { it.postId == old.id })
        // Automatic saving: neither the labelled posts nor a warned post's media before its Show.
        assertEquals(listOf("ok1", "ok2"), AutoMediaDownloader.selectFresh(merged.posts, since = 0, max = 10).map { it.id.substringAfterLast('/') })
        // Notifications: what the sync would announce, read from the cache as SyncWorker does.
        val fresh = NewPosts.detect(before, mapOf("example.com" to cache.read("example.com")!!.posts), sinceMillis = 0)
        assertTrue(fresh.none { "bad" in it.id })
        assertTrue(fresh.any { it.id.endsWith("ok2") })
        // A profile's own page (FeedViewModel reads loadFeed, then the cache) holds none.
        val own = feeds.loadFeed("example.com") as Outcome.Success
        assertTrue(own.value.posts.none { it.neverShown })
        assertTrue(cache.append(own.value).posts.none { "bad" in it.id })
        // No request asked for a labelled post's media: the interceptor saw only the AppView.
        assertTrue(requested.all { "public.api.bsky.app" in it })
    }

    @Test
    fun `a followed account labelled brings nothing, its stored, liked and saved posts gone`() = runBlocking {
        accounts.add("example.com")
        val old = stored("old1", 0)
        cache.write(Feed("example.com", "Example", listOf(old), BskyApi.HOST, 1, avatarUrl = "https://cdn.bsky.app/img/avatar/plain/x"))
        postMarks.toggleLike(old)
        saved(old)

        // Its posts carry no label of their own: the account's does.
        profile = mock.profileViewBasic(handle = "example.com", labels = listOf(mock.label(`val` = "sexual", uri = "did:web:example.com")))
        page = feedPage(item(mock.postView(rkey = "in1", minutes = 1)), item(mock.postView(rkey = "in2", minutes = 2)))
        val merged = timeline.refresh()

        assertTrue(merged.posts.isEmpty())
        val kept = cache.read("example.com")!!
        assertTrue(kept.sensitive)
        assertTrue(kept.posts.isEmpty())
        assertNull(kept.avatarUrl)
        assertNull(kept.nextCursor)
        assertTrue(cache.allPosts().isEmpty())
        assertTrue(cache.storedPostIds().isEmpty())
        assertTrue(postMarks.marks.value.liked.isEmpty())
        assertTrue(offline.entries().isEmpty())
        // Its page, opened, says so with nothing to draw.
        val own = (feeds.loadFeed("example.com") as Outcome.Success).value
        assertTrue(own.sensitive)
        assertTrue(own.posts.isEmpty())
        assertNull(own.avatarUrl)
    }

    @Test
    fun `an account asking for signed-in readers brings nothing`() = runBlocking {
        accounts.add("example.com")
        profile = mock.profileViewBasic(handle = "example.com", labels = listOf(mock.label(`val` = "!no-unauthenticated", uri = "at://did:web:example.com/app.bsky.actor.profile/self", src = "did:web:example.com")))
        page = feedPage(item(mock.postView(rkey = "in1", minutes = 1)))
        assertTrue(timeline.refresh().posts.isEmpty())
        val kept = cache.read("example.com")!!
        assertTrue(kept.signedInOnly)
        assertFalse(kept.sensitive)
        assertTrue(kept.posts.isEmpty())
    }

    @Test
    fun `a labelled post's page comes back empty, a labelled reply leaves the thread`() = runBlocking {
        val main = mock.postView(rkey = "main", minutes = 1, labels = listOf(mock.label(`val` = "graphic-media", uri = "at://did:web:example.com/app.bsky.feed.post/main")))
        thread = """{"thread":{"${'$'}type":"app.bsky.feed.defs#threadViewPost","post":$main,"replies":[]}}"""
        val hidden = (feeds.loadConversation("at://did:web:example.com/app.bsky.feed.post/main") as Outcome.Success).value
        assertTrue(hidden.sensitive)
        assertNull(hidden.main)
        assertTrue(hidden.ancestors.isEmpty() && hidden.continuation.isEmpty() && hidden.replies.isEmpty())

        val other = mock.profileViewBasic(handle = "other.example.com")
        val plain = mock.postView(rkey = "main", minutes = 1)
        val badReply = mock.postView(rkey = "r1", minutes = 2, author = other, labels = listOf(mock.label(`val` = "porn", uri = "at://did:web:other.example.com/app.bsky.feed.post/r1")))
        val goodReply = mock.postView(rkey = "r2", minutes = 3, author = other)
        fun node(post: String) = """{"${'$'}type":"app.bsky.feed.defs#threadViewPost","post":$post,"replies":[]}"""
        thread = """{"thread":{"${'$'}type":"app.bsky.feed.defs#threadViewPost","post":$plain,"replies":[${node(badReply)},${node(goodReply)}]}}"""
        val shown = (feeds.loadConversation("at://did:web:example.com/app.bsky.feed.post/main") as Outcome.Success).value
        assertFalse(shown.sensitive)
        assertEquals(listOf(listOf("r2")), shown.replies.map { chain -> chain.map { it.id.substringAfterLast('/') } })
    }

    // The start's sweep (requests.md point 51), as YidApplication runs it: posts stored by a version that did not read
    // the labels go once, the flag is set, and posts stored afterwards survive a second start. Liked and Archived keep
    // their copies. As Frontr's case of the same name:
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/FrontrApplication.kt#sweepStoredPosts
    @Test
    fun `posts stored before the marks are dropped once, not twice`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val store = com.yid.app.data.settings.SettingsStore(context)
        cache.write(Feed("example.com", "Example", listOf(stored("old2", 0)), "public.api.bsky.app", 1))
        postMarks.toggleLike(stored("old2", 0))
        assertFalse(store.current.storedPostsSwept)

        com.yid.app.YidApplication.sweepStoredPosts(store, cache)
        assertTrue(cache.allPosts().isEmpty())
        assertNull(cache.read("example.com"))
        assertTrue(store.current.storedPostsSwept)
        assertTrue(com.yid.app.data.settings.SettingsStore(context).current.storedPostsSwept)
        assertTrue(postMarks.marks.value.isLiked("at://did:web:example.com/app.bsky.feed.post/old2"))

        cache.write(Feed("example.com", "Example", listOf(stored("new1", 2)), "public.api.bsky.app", 1))
        com.yid.app.YidApplication.sweepStoredPosts(store, cache)
        assertEquals(listOf("at://did:web:example.com/app.bsky.feed.post/new1"), cache.allPosts().map { it.id })
    }

    private fun feedPage(vararg items: String) = """{"feed":[${items.joinToString(",")}]}"""

    private fun item(postView: String, extra: String = "") = """{"post":$postView$extra}"""

    /**
     * The AppView's answers as JSON text, built as atproto's own moderation tests build them: an account (did:web of its
     * handle), a postView of it dated [minutes] after 2026-12-01T09:00Z with a picture, and a label from a labeler.
     */
    // Ported from https://github.com/bluesky-social/atproto/blob/main/packages/api/src/mocker.ts#mock
    // (postView with the record mock.post builds inside it, profileViewBasic, label; neg and selfLabels added)
    // not ported: embedRecordView, actorViewerState, listViewBasic, replyNotification, followNotification (quotes are
    // BskyParserTest's; no viewer, list or notification is read)
    private object mock {
        fun postView(
            rkey: String,
            minutes: Int,
            author: String = profileViewBasic(handle = "example.com", displayName = "Example"),
            labels: List<String> = emptyList(),
            selfLabels: List<String> = emptyList()
        ): String {
            val did = Regex("\"did\":\"([^\"]+)\"").find(author)!!.groupValues[1]
            val record = """{"${'$'}type":"app.bsky.feed.post","text":"Post $rkey","langs":["en"],"createdAt":"2026-12-01T09:${"%02d".format(minutes)}:00.000Z"""" +
                (if (selfLabels.isEmpty()) "" else ""","labels":{"values":[${selfLabels.joinToString(",") { "{\"val\":\"$it\"}" }}]}""") + "}"
            val embed = """{"${'$'}type":"app.bsky.embed.images#view","images":[{"thumb":"https://cdn.bsky.app/img/feed_thumbnail/plain/$rkey","fullsize":"https://cdn.bsky.app/img/feed_fullsize/plain/$rkey","alt":""}]}"""
            return """{"uri":"at://$did/app.bsky.feed.post/$rkey","cid":"c$rkey","author":$author,"record":$record,"embed":$embed,""" +
                """"indexedAt":"2026-12-01T09:00:01.000Z","labels":[${labels.joinToString(",")}]}"""
        }

        fun profileViewBasic(handle: String, displayName: String? = null, labels: List<String> = emptyList()): String =
            """{"did":"did:web:$handle","handle":"$handle"${displayName?.let { ",\"displayName\":\"$it\"" } ?: ""},"labels":[${labels.joinToString(",")}]}"""

        fun label(`val`: String, uri: String, src: String? = null): String =
            """{"src":"${src ?: "did:plc:fake-labeler"}","uri":"$uri","val":"${`val`}","cts":"2026-12-01T10:00:00.000Z"}"""
    }
}
