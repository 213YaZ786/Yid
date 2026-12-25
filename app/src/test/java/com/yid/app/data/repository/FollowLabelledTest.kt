package com.yid.app.data.repository

import android.net.Uri
import android.os.Looper
import com.yid.app.core.debug.RequestLog
import com.yid.app.core.media.OfflineMedia
import com.yid.app.core.network.HostThrottle
import com.yid.app.data.accounts.AccountStore
import com.yid.app.data.bsky.BskyApi
import com.yid.app.data.cache.FeedCache
import com.yid.app.data.marks.PostMarks
import com.yid.app.data.mute.MutedWordStore
import com.yid.app.data.read.ReadMarks
import com.yid.app.data.settings.SettingsStore
import com.yid.app.feature.accounts.AccountsViewModel
import com.yid.app.feature.settings.SettingsViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.io.File
import java.net.UnknownHostException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A labelled account is never followed (requests.md point 53): a pasted handle and an imported list have each profile
 * read first, through the real FeedRepository and BskyApi over answers an OkHttp interceptor gives instead of the
 * network, and an account labelled or asking for signed-in readers is left out with its line. Set up as this app's
 * SensitivePostsTest (https://github.com/213YaZ786/Yid/blob/main/app/src/test/java/com/yid/app/data/repository/SensitivePostsTest.kt#setUp),
 * the rule as
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/data/repository/FeedRepository.kt#leaveOutSensitive
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36])
class FollowLabelledTest {

    /** getProfile's answer per handle; a handle missing here answers an unlabelled profile. */
    private val profile = mutableMapOf<String, String>()
    private var offline = false
    private val requested = mutableListOf<String>()

    private lateinit var accounts: AccountStore
    private lateinit var cache: FeedCache
    private lateinit var feeds: FeedRepository
    private lateinit var api: BskyApi
    private lateinit var settings: SettingsStore

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        val log = RequestLog()
        // Every request is answered here by its method: the test never reaches a network.
        val client = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    val url = chain.request().url
                    requested += url.toString()
                    if (offline) throw UnknownHostException("public.api.bsky.app")
                    val actor = url.queryParameter("actor").orEmpty()
                    val body = when {
                        "getProfile" in url.toString() -> profile[actor] ?: mock.profileViewBasic(handle = actor)
                        else -> """{"feed":[]}"""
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
        api = BskyApi(client, HostThrottle(), log)
        accounts = AccountStore(context)
        cache = FeedCache(context, log)
        settings = SettingsStore(context)
        feeds = FeedRepository(api, ReadMarks(context), PostMarks(context), OfflineMedia(context))
    }

    /** The main looper run until [done], the network answering on its own threads meanwhile. */
    private fun until(done: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!done()) {
            shadowOf(Looper.getMainLooper()).idle()
            check(System.currentTimeMillis() < end) { "timed out" }
            Thread.sleep(10)
        }
    }

    private fun labelled(handle: String) {
        profile[handle] = mock.profileViewBasic(handle = handle, labels = listOf(mock.label(`val` = "porn", uri = "did:web:$handle")))
    }

    private fun followed() = accounts.accounts.value.map { it.handle }

    @Test
    fun `a labelled account pasted is not followed and says so`() {
        labelled("bad.example.com")
        val model = AccountsViewModel(accounts, cache, settings, api, feeds)
        model.follow("bad.example.com")
        until { model.followRefused.value != null }
        assertEquals("bad.example.com" to "This account is marked sensitive", model.followRefused.value)
        assertTrue(followed().isEmpty())
    }

    @Test
    fun `an account asking for signed-in readers pasted is not followed`() {
        profile["shy.example.com"] = mock.profileViewBasic(
            handle = "shy.example.com",
            labels = listOf(mock.label(`val` = "!no-unauthenticated", uri = "at://did:web:shy.example.com/app.bsky.actor.profile/self", src = "did:web:shy.example.com"))
        )
        val model = AccountsViewModel(accounts, cache, settings, api, feeds)
        model.follow("shy.example.com")
        until { model.followRefused.value != null }
        assertEquals("This account asks readers to sign in", model.followRefused.value?.second)
        assertTrue(followed().isEmpty())
    }

    @Test
    fun `an unlabelled account pasted is followed after its profile is read`() {
        val model = AccountsViewModel(accounts, cache, settings, api, feeds)
        model.follow("good.example.com")
        until { followed().isNotEmpty() }
        assertEquals(listOf("good.example.com"), followed())
        assertTrue(requested.any { "getProfile" in it && "good.example.com" in it })
        assertEquals(null, model.followRefused.value)
    }

    @Test
    fun `offline, the paste says so and follows nothing`() {
        offline = true
        val model = AccountsViewModel(accounts, cache, settings, api, feeds)
        model.follow("good.example.com")
        until { model.followRefused.value != null }
        assertEquals("Can't reach Bluesky", model.followRefused.value?.second)
        assertTrue(followed().isEmpty())
    }

    @Test
    fun `an import of three with one labelled follows two and says one was left out`() {
        labelled("bad.example.com")
        accounts.add("known.example.com")
        val context = RuntimeEnvironment.getApplication()
        val list = File(context.cacheDir, "accounts.txt").apply {
            writeText("one.example.com\nbad.example.com\ntwo.example.com\nknown.example.com\n")
        }
        val model = SettingsViewModel(
            settings, cache, accounts, OfflineMedia(context), context, feeds, PostMarks(context), MutedWordStore(context.filesDir)
        )
        model.importAccounts(Uri.fromFile(list))
        until { model.message.value != null }
        assertEquals(listOf("known.example.com", "one.example.com", "two.example.com"), followed().sorted())
        assertEquals("Followed 2 new accounts, 1 already followed, 1 marked sensitive left out", model.message.value)
        // An account already followed has no profile fetched.
        assertTrue(requested.none { "known.example.com" in it })
    }

    /** The AppView's answers as JSON text, as SensitivePostsTest's mock builds them. */
    // Ported from https://github.com/bluesky-social/atproto/blob/main/packages/api/src/mocker.ts#mock
    // not ported: postView, embedRecordView, actorViewerState, listViewBasic, replyNotification, followNotification
    // (only profiles are read here)
    private object mock {
        fun profileViewBasic(handle: String, displayName: String? = null, labels: List<String> = emptyList()): String =
            """{"did":"did:web:$handle","handle":"$handle"${displayName?.let { ",\"displayName\":\"$it\"" } ?: ""},"labels":[${labels.joinToString(",")}]}"""

        fun label(`val`: String, uri: String, src: String? = null): String =
            """{"src":"${src ?: "did:plc:fake-labeler"}","uri":"$uri","val":"${`val`}","cts":"2026-12-01T10:00:00.000Z"}"""
    }
}
