package com.yid.app.feature.settings

import android.net.Uri
import android.os.Looper
import com.yid.app.core.debug.RequestLog
import com.yid.app.core.media.OfflineMedia
import com.yid.app.core.model.FollowedAccount
import com.yid.app.core.model.Post
import com.yid.app.core.network.HostThrottle
import com.yid.app.data.accounts.AccountStore
import com.yid.app.data.accounts.SubscriptionCodec
import com.yid.app.data.bsky.BskyApi
import com.yid.app.data.cache.FeedCache
import com.yid.app.data.marks.Marks
import com.yid.app.data.marks.PostMarks
import com.yid.app.data.mute.MutedWord
import com.yid.app.data.mute.MutedWordStore
import com.yid.app.data.read.ReadMarks
import com.yid.app.data.repository.FeedRepository
import com.yid.app.data.settings.Settings
import com.yid.app.data.settings.SettingsStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.io.File
import java.net.UnknownHostException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Point 73, what a restore brings and the line it leaves: one account and one folder in the singular, everything merged,
 * the settings on a yes alone, another file said plainly. The cases follow QuaX's own test of its backup:
 * https://raw.githubusercontent.com/Teskann/QuaX/master/test/settings/settings_data_test.dart
 * The profiles are read through the real FeedRepository and BskyApi over answers given in the network's place, as this
 * app's FollowLabelledTest:
 * https://github.com/213YaZ786/Yid/blob/main/app/src/test/java/com/yid/app/data/repository/FollowLabelledTest.kt#setUp
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36])
class ImportMessageTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private lateinit var settingsViewModel: SettingsViewModel
    private lateinit var settings: SettingsStore
    private lateinit var accounts: AccountStore
    private lateinit var marks: PostMarks
    private lateinit var mutedWords: MutedWordStore
    private var offline = false

    @Before
    fun setUp() {
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        val log = RequestLog()
        val client = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    if (offline) throw UnknownHostException("public.api.bsky.app")
                    val url = chain.request().url
                    val actor = url.queryParameter("actor").orEmpty()
                    val body = if ("getProfile" in url.toString()) """{"did":"did:web:$actor","handle":"$actor","labels":[]}""" else """{"feed":[]}"""
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body(body.toResponseBody("application/json".toMediaType())).build()
                }
            }
        }
        settings = SettingsStore(context)
        accounts = AccountStore(context)
        marks = PostMarks(context)
        mutedWords = MutedWordStore(context.filesDir)
        val feeds = FeedRepository(BskyApi(client, HostThrottle(), log), ReadMarks(context), marks, OfflineMedia(context))
        settingsViewModel = SettingsViewModel(settings, FeedCache(context, log), accounts, OfflineMedia(context), context, feeds, marks, mutedWords)
    }

    // The file is read on Dispatchers.IO and the message set back on the main thread: the looper runs until it is, or
    // until the settings are asked for when nothing else was in the file.
    private fun importText(text: String): String? {
        val file = File(context.cacheDir, "import.txt").apply { writeText(text) }
        settingsViewModel.messageShown()
        settingsViewModel.keepSettings()
        settingsViewModel.importAccounts(Uri.fromFile(file))
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            settingsViewModel.message.value?.let { return it }
            Thread.sleep(10)
        }
        return settingsViewModel.message.value
    }

    @Test
    fun `one account is said in the singular`() {
        assertEquals("Followed 1 new account", importText("@nasa.gov"))
    }

    @Test
    fun `several accounts in the plural, by handle or by link`() {
        assertEquals("Followed 2 new accounts", importText("@nasa.gov, https://bsky.app/profile/esa.int"))
    }

    @Test
    fun `one folder is said in the singular`() {
        val export = SubscriptionCodec.export(
            listOf(FollowedAccount(handle = "nasa.gov", folder = "News"), FollowedAccount(handle = "esa.int", folder = "News")),
            listOf(FollowedAccount.MAIN, "News")
        )
        assertEquals("Followed 2 new accounts, in 1 folder", importText(export))
    }

    @Test
    fun `an account already followed is counted apart`() {
        importText("@nasa.gov")
        assertEquals("Followed 1 new account, 1 already followed", importText("@nasa.gov, @esa.int"))
    }

    private fun post(rkey: String) = Post(
        id = "at://did:web:nasa.gov/app.bsky.feed.post/$rkey", authorHandle = "nasa.gov", authorName = "NASA", text = "Post $rkey",
        publishedAtMillis = 1_750_000_000_000, permalink = "https://bsky.app/profile/did:web:nasa.gov/post/$rkey"
    )

    private val backup = SubscriptionCodec.export(
        listOf(FollowedAccount(handle = "nasa.gov", folder = "News", hideReposts = true)),
        listOf(FollowedAccount.MAIN, "Empty", "News"),
        marks = Marks(liked = listOf(post("1"), post("2")), archived = listOf(post("3"))),
        mutedWords = listOf(MutedWord("election")),
        settings = Settings(pureBlack = true, glass = false)
    )

    private fun Marks.keys() = liked.map { it.id.substringAfterLast('/') } to archived.map { it.id.substringAfterLast('/') }

    @Test
    fun `a backup brings its posts and words, and its settings on a yes alone`() {
        assertEquals("Followed 1 new account, in 2 folders, 3 posts, 1 word", importText(backup))
        assertEquals(listOf("1", "2") to listOf("3"), marks.marks.value.keys())
        assertEquals(listOf("election"), mutedWords.items.value.map { it.value })
        // Read again from the phone's files, as the next start does.
        val account = AccountStore(context).accounts.value.single()
        assertEquals("News", account.folder)
        assertTrue(account.hideReposts)
        assertTrue("Empty" in AccountStore(context).folders.value)
        // Asked, not used.
        assertEquals(Settings(), settings.current)
        assertNotNull(settingsViewModel.settingsToImport.value)
        settingsViewModel.importSettings()
        assertEquals(Settings(pureBlack = true, glass = false), settings.current)
        assertNull(settingsViewModel.settingsToImport.value)
    }

    @Test
    fun `Keep mine leaves the settings, and the same settings are not asked`() {
        importText(backup)
        settingsViewModel.keepSettings()
        assertEquals(Settings(), settings.current)
        assertNull(settingsViewModel.settingsToImport.value)
        settings.update { it.copy(pureBlack = true, glass = false) }
        assertEquals("Followed 0 new accounts, 1 already followed, in 2 folders", importText(backup))
        assertNull(settingsViewModel.settingsToImport.value)
    }

    @Test
    fun `nothing of the phone is removed or replaced`() {
        accounts.add("nasa.gov")
        accounts.setFolder("nasa.gov", "Space")
        marks.toggleLike(post("9"))
        marks.toggleLike(post("1").copy(text = "Kept here"))
        mutedWords.addMutedWord("spoiler")
        importText(backup)
        assertEquals("Space", accounts.accounts.value.single().folder)
        assertEquals(listOf("1", "9", "2") to listOf("3"), marks.marks.value.keys())
        assertEquals("Kept here", marks.marks.value.liked.first().text)
        assertEquals(listOf("spoiler", "election"), mutedWords.items.value.map { it.value })
    }

    // An account needs its profile read before it is followed: offline, the rest of the backup still comes.
    @Test
    fun `offline, the posts and the words come and the account is said not reached`() {
        offline = true
        assertEquals("Followed 0 new accounts, in 2 folders, 3 posts, 1 word, 1 not reached", importText(backup))
        assertEquals(listOf("1", "2") to listOf("3"), marks.marks.value.keys())
        assertTrue(accounts.accounts.value.isEmpty())
    }

    @Test
    fun `another app's file, a broken one and one too big are said plainly`() {
        assertEquals("No accounts found in that file", importText("""{"version":3,"tasks":[{"title":"Milk"}]}"""))
        assertEquals("No accounts found in that file", importText("""{"exported_by":"MTGA","subscriptions":[{"screen_name":"NASA","id":"NASA"}],"subscriptionGroups":[{"id":"g","name":"Space"}],"subscriptionGroupMembers":[{"group_id":"g","profile_id":"NASA"}],"mtga":{"version":1,"settings":{"pureBlack":true}}}"""))
        assertEquals("No accounts found in that file", importText("""{"subscriptions":[{"screen_name":"nasa.g"""))
        assertEquals("That file is too big", importText(" ".repeat(SubscriptionCodec.MAX_BYTES.toInt() + 1)))
        assertTrue(accounts.accounts.value.isEmpty())
        assertEquals(listOf(FollowedAccount.MAIN), accounts.folders.value)
        assertNull(settingsViewModel.settingsToImport.value)
    }

    @Test
    fun `what was written is read back from the file picked`() {
        val file = File(context.cacheDir, "yid-backup.json").apply { writeText("an older, longer file ".repeat(50_000)) }
        accounts.add("nasa.gov")
        marks.toggleLike(post("1"))
        mutedWords.addMutedWord("spoiler")
        settings.update { it.copy(leftHanded = true) }
        settingsViewModel.exportAccounts(Uri.fromFile(file))
        for (i in 0 until 500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (settingsViewModel.message.value != null) break
            Thread.sleep(10)
        }
        assertEquals("Backup saved", settingsViewModel.message.value)
        val data = SubscriptionCodec.importFromFile(file.readText())
        assertEquals(listOf("nasa.gov"), data.userSubscriptions.map { it.handle })
        assertEquals(listOf("1") to emptyList<String>(), data.tweets.keys())
        assertEquals(listOf("spoiler"), data.mutedWords.map { it.value })
        assertTrue(SubscriptionCodec.fromMap(Settings(), data.settings).leftHanded)
    }
}
