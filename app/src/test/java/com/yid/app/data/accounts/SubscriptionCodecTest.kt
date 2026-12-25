package com.yid.app.data.accounts

import com.yid.app.core.model.ByteSlice
import com.yid.app.core.model.Facet
import com.yid.app.core.model.FacetFeature
import com.yid.app.core.model.FollowedAccount
import com.yid.app.core.model.FollowedAccount.Companion.MAIN
import com.yid.app.core.model.LinkCard
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.core.model.QuotedPost
import com.yid.app.core.update.UpdateMode
import com.yid.app.data.marks.Marks
import com.yid.app.data.mute.MutedWord
import com.yid.app.data.settings.AutoDownload
import com.yid.app.data.settings.Settings
import com.yid.app.data.settings.StartTab
import com.yid.app.data.settings.ThemeMode
import com.yid.app.ui.component.SyncFrequency
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionCodecTest {

    @Test
    fun `folders survive an export and an import`() {
        val accounts = listOf(
            FollowedAccount("nasa.gov", folder = "Science"),
            FollowedAccount("esa.int", folder = "Science"),
            FollowedAccount("nytimes.com", folder = "News"),
            FollowedAccount("someone.bsky.social")
        )
        val file = SubscriptionCodec.export(accounts, listOf(MAIN, "News", "Science", "Empty"), nowMillis = 0)

        assertEquals(
            listOf(
                SubscriptionCodec.Entry("nasa.gov", "Science"),
                SubscriptionCodec.Entry("esa.int", "Science"),
                SubscriptionCodec.Entry("nytimes.com", "News"),
                SubscriptionCodec.Entry("someone.bsky.social", null)
            ),
            SubscriptionCodec.import(file)
        )
        assertTrue("\"name\":\"Empty\"" in file)
        assertTrue("\"name\":\"Main\"" !in file)
    }

    @Test
    fun `plain text takes handles and bsky links, a post link gives its author`() {
        assertEquals(
            listOf(SubscriptionCodec.Entry("nasa.gov"), SubscriptionCodec.Entry("esa.int"), SubscriptionCodec.Entry("jane.bsky.social")),
            SubscriptionCodec.import("https://bsky.app/profile/nasa.gov/post/3mw2cdr44fc2a\n@esa.int, jane.bsky.social")
        )
    }

    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/data/accounts/SubscriptionCodecTest.kt#L34-L40
    @Test
    fun `plain text with a link to a starter pack or a list follows no one of it`() {
        assertEquals(
            listOf(SubscriptionCodec.Entry("esa.int")),
            SubscriptionCodec.import("https://bsky.app/starter-pack/nasa.gov/3k\nhttps://bsky.app/profile/nasa.gov/lists/3k\n@esa.int")
        )
    }

    // Point 73, the whole backup. The protocol is QuaX's own test of its backup: every section written comes back, an
    // older file is still read, a file of the other shape too.
    // https://raw.githubusercontent.com/Teskann/QuaX/master/test/settings/settings_data_test.dart

    private val did = "did:plc:nasa"

    private fun uri(rkey: String) = "at://$did/app.bsky.feed.post/$rkey"

    private fun post(rkey: String) = Post(
        id = uri(rkey), authorHandle = "nasa.gov", authorName = "NASA", text = "Liftoff \uD83D\uDE80 nasa.gov",
        publishedAtMillis = 1_750_000_000_000, permalink = "https://bsky.app/profile/$did/post/$rkey",
        avatarUrl = "https://cdn.bsky.app/img/avatar/plain/a", links = listOf("https://nasa.gov"),
        media = listOf(
            MediaItem("https://cdn.bsky.app/img/feed_thumbnail/plain/b", "https://cdn.bsky.app/img/feed_fullsize/plain/b", MediaType.PHOTO, altText = "A rocket")
        ),
        quoted = QuotedPost("esa.int", "ESA", "Ready", "https://bsky.app/profile/did:plc:esa/post/77"),
        card = LinkCard("Artemis", "The mission", "nasa.gov", "https://cdn.bsky.app/img/card", "https://nasa.gov/artemis"),
        stats = PostStats(replies = 1, reposts = 2, quotes = 3, likes = 4), authorVerified = true,
        facets = listOf(Facet(ByteSlice(13, 21), listOf(FacetFeature(uri = "https://nasa.gov"))))
    )

    private val accounts = listOf(
        FollowedAccount("nasa.gov", folder = "Science", hideReposts = true),
        FollowedAccount("esa.int", hideQuotes = true),
        FollowedAccount("someone.bsky.social")
    )
    private val marks = Marks(liked = listOf(post("2"), post("1")), archived = listOf(post("3").copy(warned = true)))
    private val words = listOf(MutedWord("election", expiresAt = 1_999_000_000_000), MutedWord("vote", targets = listOf("tag")))
    private val chosen = Settings(
        themeMode = ThemeMode.DARK, startMuted = true, autoplayVideos = false, textScale = 1.3f, startTab = StartTab.ACCOUNTS,
        launchRefresh = SyncFrequency.EVERY_3_HOURS, leftHanded = true, autoDownloadMedia = AutoDownload.UNMETERED,
        // Of the phone, never in the file.
        backgroundSync = true, notifyNewPosts = true, recentSearches = listOf("private search"), homeFolder = "Science",
        hideRead = mapOf("private folder" to true), keepPostsDays = 7, updates = UpdateMode.OFF, autoDownloadedUntilMillis = 1_760_000_000_000
    )
    private val full = SubscriptionCodec.export(accounts, listOf(MAIN, "Empty", "Science"), 0, marks, words, chosen)

    @Test
    fun `every section written comes back`() {
        val data = SubscriptionCodec.importFromFile(full)
        assertEquals(
            listOf(
                SubscriptionCodec.Entry("nasa.gov", "Science", hideReposts = true),
                SubscriptionCodec.Entry("esa.int", hideQuotes = true),
                SubscriptionCodec.Entry("someone.bsky.social")
            ),
            data.userSubscriptions
        )
        assertEquals(listOf("Empty", "Science"), data.subscriptionGroups)
        assertEquals(marks, data.tweets)
        assertEquals(words, data.mutedWords)
        assertEquals(
            chosen.copy(
                backgroundSync = false, notifyNewPosts = false, recentSearches = emptyList(), homeFolder = null,
                hideRead = emptyMap(), keepPostsDays = 0, updates = Settings().updates, autoDownloadedUntilMillis = 0
            ),
            SubscriptionCodec.fromMap(Settings(), data.settings)
        )
        assertTrue("\"version\":1" in full)
    }

    @Test
    fun `the phone's own state is never written`() {
        listOf(
            "private search", "private folder", "backgroundSync", "notify", "recentSearches", "homeFolder", "hideRead",
            "welcomeSeen", "autoDownloadedUntil", "keepPostsDays", "storedPostsSwept", "/data/"
        ).forEach { assertTrue(it, it !in full) }
    }

    @Test
    fun `an accounts file of an older version is read, nothing else in it`() {
        val old = """{"exported_by":"Yiḍ","subscriptions":[{"id":"nasa.gov","screen_name":"nasa.gov","name":"nasa.gov",
            "profile_image_url_https":null,"verified":0,"in_feed":1,"created_at":"2026-09-11 10:12:00"}],
            "subscriptionGroups":[{"id":"g","name":"Space","icon":"","color":null,"created_at":"2026-09-11T10:12:00Z"}],
            "subscriptionGroupMembers":[{"group_id":"g","profile_id":"nasa.gov"}]}"""
        assertEquals(
            SubscriptionCodec.SettingsData(userSubscriptions = listOf(SubscriptionCodec.Entry("nasa.gov", "Space")), subscriptionGroups = listOf("Space")),
            SubscriptionCodec.importFromFile(old)
        )
    }

    @Test
    fun `a broken file, a deep one and another app's give nothing`() {
        listOf(
            full.dropLast(40), "{", "[", "{}", "[]", "null", "[".repeat(200_000), """{"yid":[],"tweets":{},"subscriptions":"x"}""",
            """{"version":3,"tasks":[{"title":"Milk"}]}""",
            // An X reader's backup: its handles are no domain name, its folders would be empty.
            """{"exported_by":"MTGA","subscriptions":[{"id":"NASA","screen_name":"NASA"}],"subscriptionGroups":[{"id":"g","name":"Space"}],
                "subscriptionGroupMembers":[{"group_id":"g","profile_id":"NASA"}],"settings":{"theme.mode":"dark"}}"""
        ).forEach { assertEquals(it.take(20), SubscriptionCodec.SettingsData(), SubscriptionCodec.importFromFile(it)) }
    }

    @Test
    fun `a wrong type or a value out of bounds is left out, the rest is kept`() {
        val file = """{"subscriptions":[{"screen_name":"../../evil"},{"screen_name":7},{"screen_name":["a"]},{"screen_name":"nasa.gov","id":"1"}],
            "subscriptionGroups":[{"id":"g","name":"${"x".repeat(5_000)}\u0000\n"},{"id":"h"},4],
            "subscriptionGroupMembers":[{"group_id":"g","profile_id":"1"}],
            "yid":{"version":"99","accounts":{"nasa.gov":{"hideReposts":"true","hideQuotes":true},"esa.int":3},
            "liked":[{"id":"1"},7,${good("5")},${good("5").replace(uri("5"), "at://$did/app.bsky.graph.list/5")},${good("5").replace(uri("5"), "https://evil.example/5")},
              ${good("6").replace("https://cdn.bsky.app/img/feed_thumbnail/plain/b", "file:///data/data/com.yid.app/files/settings.json")},
              ${good("7").replace("\"text\"", "\"sensitive\":true,\"text\"")},${good("8").replace("\"text\"", "\"signedInOnly\":true,\"text\"")}],
            "archived":{"a":1},
            "mutedWords":[{"value":7},{"value":"${"w".repeat(101)}"},{"value":"ok","targets":["content","evil"]},{"value":"none","targets":["evil"]}],
            "settings":{"glass":"false","textScale":90.0,"startTab":"NOWHERE","themeMode":3,"compactPosts":true,
              "backgroundSync":true,"updates":"OFF","recentSearches":["x"],"keepPostsDays":1}}}"""
        val data = SubscriptionCodec.importFromFile(file)
        assertEquals(listOf(SubscriptionCodec.Entry("nasa.gov", "x".repeat(100), hideQuotes = true)), data.userSubscriptions)
        assertEquals(listOf("x".repeat(100)), data.subscriptionGroups)
        // The picture kept in a file of the phone is out, its post stays. A post labelled comes back in no list.
        assertEquals(listOf(uri("5") to 1, uri("6") to 0), data.tweets.liked.map { it.id to it.media.size })
        assertEquals(emptyList<Post>(), data.tweets.archived)
        assertEquals(listOf(MutedWord("ok", listOf("content"))), data.mutedWords)
        assertEquals(Settings(compactPosts = true), SubscriptionCodec.fromMap(Settings(), data.settings))
    }

    // Nothing a file says opens anything but Bluesky's post, a web page or a picture by https.
    @Test
    fun `the addresses of a post are made again or checked`() {
        val evil = post("1").copy(
            permalink = "https://evil.example/", avatarUrl = "content://com.yid.app.shared/media.jpg", links = listOf("intent://x", "https://nasa.gov"),
            quoted = QuotedPost("esa.int", "ESA", "Ready", "https://evil.example/profile/did:plc:esa/post/77"),
            card = LinkCard("Artemis", null, "nasa.gov", "http://nasa.gov/a.png", "file:///sdcard/a"),
            stats = PostStats(likes = -4), publishedAtMillis = Long.MAX_VALUE,
            facets = listOf(Facet(ByteSlice(13, 21), listOf(FacetFeature(uri = "javascript:alert(1)"))), Facet(ByteSlice(0, 4), listOf(FacetFeature(tag = "space"))))
        )
        val read = SubscriptionCodec.importFromFile(SubscriptionCodec.export(emptyList(), emptyList(), 0, Marks(liked = listOf(evil)))).tweets.liked.single()
        assertEquals("https://bsky.app/profile/$did/post/1", read.permalink)
        assertNull(read.avatarUrl)
        assertEquals(listOf("https://nasa.gov"), read.links)
        assertNull(read.quoted)
        assertEquals(LinkCard("Artemis", null, "nasa.gov", null, null), read.card)
        assertEquals(PostStats(likes = 0), read.stats)
        assertTrue(read.publishedAtMillis <= System.currentTimeMillis() + 86_400_000L)
        assertEquals(listOf("space"), read.facets.flatMap { it.features }.map { it.tag })
    }

    @Test
    fun `a quote Bluesky labels keeps its place and not a word`() {
        val hidden = post("1").copy(quoted = QuotedPost("esa.int", "ESA", "Words to hide", "https://bsky.app/profile/did:plc:esa/post/77", sensitive = true))
        val read = SubscriptionCodec.importFromFile(SubscriptionCodec.export(emptyList(), emptyList(), 0, Marks(archived = listOf(hidden)))).tweets.archived.single()
        assertEquals(QuotedPost("", "", "", "", sensitive = true), read.quoted)
    }

    @Test
    fun `counts are bounded`() {
        val handles = (1..6_000).joinToString(",") { "{\"screen_name\":\"a$it.example.com\"}" }
        val groups = (1..300).joinToString(",") { "{\"id\":\"$it\",\"name\":\"f$it\"}" }
        val data = SubscriptionCodec.importFromFile("""{"subscriptions":[$handles],"subscriptionGroups":[$groups]}""")
        assertEquals(5_000 to 200, data.userSubscriptions.size to data.subscriptionGroups.size)
    }

    // A post as the file holds it, found in a backup of that one post.
    private fun good(rkey: String): String =
        Json.parseToJsonElement(SubscriptionCodec.export(emptyList(), emptyList(), 0, Marks(archived = listOf(post(rkey)))))
            .jsonObject["yid"]!!.jsonObject["archived"]!!.jsonArray.single().toString()
}
