package com.yid.app.data.repository

import com.yid.app.core.model.Feed
import com.yid.app.core.model.FollowedAccount
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostKind
import com.yid.app.core.model.QuotedPost
import com.yid.app.data.accounts.AccountStore
import com.yid.app.data.accounts.SubscriptionCodec
import com.yid.app.data.cache.FeedCache
import com.yid.app.di.appModule
import com.yid.app.sync.NewPosts
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.java.KoinJavaComponent.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

// Test protocol: JUnit 4 on Robolectric, the app's real stores from Koin over an empty files folder, as SensitivePostsTest.
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/data/repository/SensitivePostsTest.kt#setUp
/**
 * Reposts and quotes hidden for one account (requests.md point 64): gone from Home, its folders and the notices, kept in
 * the cache, back when the choice is undone, and out of what the other apps read in the exported file. Then an author's thread (point 61):
 * in Home, never a notice for each of its posts.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36])
class HiddenPostsTest {

    private lateinit var accounts: AccountStore
    private lateinit var cache: FeedCache
    private lateinit var timeline: TimelineRepository

    /** An hour ago: inside any retention. */
    private val base = System.currentTimeMillis() - 3_600_000

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        startKoin {
            androidContext(context)
            modules(appModule)
        }
        accounts = get(AccountStore::class.java)
        cache = get(FeedCache::class.java)
        timeline = get(TimelineRepository::class.java)
        accounts.add("example.com")
        accounts.add("second.example.com")
    }

    @After
    fun tearDown() = stopKoin()

    private fun post(rkey: String, minutes: Int, kind: PostKind = PostKind.ORIGINAL, author: String = "example.com", quoted: QuotedPost? = null) = Post(
        id = "at://did:web:$author/app.bsky.feed.post/$rkey", authorHandle = author, authorName = author, text = "Post $rkey",
        publishedAtMillis = base + minutes * 60_000L, permalink = "https://bsky.app/profile/$author/post/$rkey",
        kind = kind, relatedHandle = "example.com".takeIf { kind == PostKind.REPOST }, quoted = quoted
    )

    private val quote = QuotedPost("quoted.example.com", "Quoted", "Hello", "https://bsky.app/profile/quoted.example.com/post/q")
    private val own = post("own", 5)
    private val repost = post("repost", 4, PostKind.REPOST, author = "other.example.com")
    private val quoting = post("quoting", 3, quoted = quote)
    private val thread = post("thread", 2, PostKind.REPLY)
    private val all = listOf(own, repost, quoting, thread)

    private fun keys(posts: List<Post>) = posts.map { it.id.substringAfterLast('/') }
    private fun home(folder: String? = null) = runBlocking { keys(timeline.cached(folder).posts) }
    private fun feed(handle: String, posts: List<Post>) = Feed(handle, handle, posts, "public.api.bsky.app", 1)

    @Test
    fun `hidden reposts and quotes leave Home and come back`() = runBlocking {
        cache.write(feed("example.com", all))
        assertEquals(listOf("own", "repost", "quoting", "thread"), home())

        accounts.setHideReposts("example.com", true)
        assertEquals(listOf("own", "quoting", "thread"), home())
        accounts.setHideQuotes("example.com", true)
        assertEquals(listOf("own", "thread"), home(FollowedAccount.MAIN))

        // The cache keeps everything: the account's own page and automatic saving read it.
        assertEquals(4, cache.read("example.com")!!.posts.size)
        assertEquals(4, timeline.stored().size)

        accounts.setHideReposts("example.com", false)
        accounts.setHideQuotes("example.com", false)
        assertEquals(listOf("own", "repost", "quoting", "thread"), home())
    }

    @Test
    fun `a post hidden for one account still shows from another that has it`() = runBlocking {
        cache.write(feed("example.com", listOf(repost)))
        cache.write(feed("second.example.com", listOf(repost)))
        accounts.setHideReposts("example.com", true)
        assertEquals(listOf("repost"), home())
        accounts.setHideReposts("second.example.com", true)
        assertEquals(emptyList<String>(), home())
    }

    @Test
    fun `what an account hides is not announced`() {
        val before = mapOf("example.com" to NewPosts.snapshot(listOf(post("old", 0))))
        val followed = listOf(FollowedAccount("Example.com", hideReposts = true, hideQuotes = true))
        assertEquals(setOf("own", "repost", "quoting"), keys(NewPosts.detect(before, mapOf("example.com" to all), sinceMillis = 0)).toSet())
        val after = mapOf("example.com" to FeedTuner.of(followed, "example.com").tune(all))
        assertEquals(listOf("own"), keys(NewPosts.detect(before, after, sinceMillis = 0)))
    }

    @Test
    fun `a thread of ten posts makes one notice`() {
        val before = mapOf("example.com" to NewPosts.snapshot(listOf(post("old", 0))))
        val ten = listOf(post("t1", 1)) + (2..10).map { post("t$it", it, PostKind.REPLY) }
        assertEquals(listOf("t1"), keys(NewPosts.detect(before, mapOf("example.com" to ten), sinceMillis = 0)))
    }

    @Test
    fun `an accounts file from before the two choices is read, both off`() {
        val folder = RuntimeEnvironment.getApplication().filesDir
        File(folder, "accounts.json").writeText("""[{"handle":"nasa.gov","folder":"Space","addedAtMillis":5}]""")
        val read = AccountStore(RuntimeEnvironment.getApplication())
        assertEquals(listOf(FollowedAccount("nasa.gov", folder = "Space", addedAtMillis = 5)), read.accounts.value)
        // A choice made is kept by the next start.
        read.setHideReposts("NASA.gov", true)
        val again = AccountStore(RuntimeEnvironment.getApplication()).accounts.value.single()
        assertTrue(again.hideReposts)
        assertFalse(again.hideQuotes)
    }

    @Test
    fun `the exported file keeps the fields the other apps read alone`() {
        val plain = FollowedAccount("nasa.gov", folder = "Space")
        val folders = listOf(FollowedAccount.MAIN, "Space")
        // Our own choices are under "yid" alone (point 73), the keys the other apps read are the same without them.
        val files = listOf(plain, plain.copy(hideReposts = true, hideQuotes = true))
            .map { SubscriptionCodec.export(listOf(it), folders, nowMillis = 0).substringBefore(",\"yid\":") }
        assertEquals(files[0], files[1])
        assertTrue(files[0].endsWith("]"))
    }
}
