package com.yid.app.screenshot

import androidx.compose.ui.test.hasText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.data.accounts.AccountStore
import com.yid.app.di.appModule
import com.yid.app.feature.feed.FeedScreen
import com.yid.app.feature.timeline.TimelineScreen
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Home and a profile's page as the app draws them (TimelineScreen and FeedScreen with their own view models from the
 * app's Koin module), each drawn once scrolled by a swipe under a 48 dp status bar (point 53), phone by day and by
 * night. The network is the app's own HttpClient answered by an OkHttp interceptor, as SensitivePostsTest answers it
 * (https://github.com/213YaZ786/Yid/blob/main/app/src/test/java/com/yid/app/data/repository/SensitivePostsTest.kt#setUp):
 * no request leaves the test. The scroll as the post page's
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostPageScreenshotTest.kt#scrolled
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class ScrolledPagesScreenshotTest : ScreenshotBase() {

    // Every request is answered here by its method: getProfile a profile, getAuthorFeed fifteen posts of the account.
    private val answers = module {
        single<HttpClient> {
            HttpClient(OkHttp) {
                engine {
                    addInterceptor { chain ->
                        val url = chain.request().url
                        val actor = url.queryParameter("actor").orEmpty()
                        val body = when {
                            "getProfile" in url.toString() -> mock.profileViewDetailed(actor)
                            "getAuthorFeed" in url.toString() && url.queryParameter("cursor") == null ->
                                """{"feed":[${(1..15).joinToString(",") { n -> """{"post":${mock.postView(actor, n)}}""" }}]}"""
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
        }
    }

    @Before
    fun startKoinOnce() {
        RuntimeEnvironment.getApplication().filesDir.listFiles()?.forEach { it.deleteRecursively() }
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule, answers)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    // The page is read from the answers above, then swiped.
    private fun readThenSwipe(text: String) {
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        statusBarThenSwipe()
    }

    @Test
    fun home() {
        val accounts = GlobalContext.get().get<AccountStore>()
        accounts.add("trail.example.com")
        accounts.add("noura.example.net")
        capture("home_scrolled", interact = { readThenSwipe("ridge path") }, phoneOnly = true) {
            TimelineScreen(onOpenAccounts = {}, onOpenPost = {}, onOpenSearch = {}, onOpenFolders = {}, onOpenFeed = {})
        }
    }

    @Test
    fun profile() = capture("profile_scrolled", interact = { readThenSwipe("ridge path") }, phoneOnly = true) {
        FeedScreen(handle = "trail.example.com", onBack = {}, onOpenPost = {}, onOpenFeed = {})
    }

    /**
     * The AppView's answers as JSON text, as SensitivePostsTest's mock builds them, dated before the pictures' clock.
     */
    // Ported from https://github.com/bluesky-social/atproto/blob/main/packages/api/src/mocker.ts#mock
    // (postView, profileViewDetailed) not ported: embedRecordView, label, actorViewerState, listViewBasic,
    // replyNotification, followNotification (plain posts of plain accounts)
    private object mock {
        fun profileViewBasic(handle: String): String =
            """{"did":"did:web:$handle","handle":"$handle","displayName":"${nameOf(handle)}","labels":[]}"""

        fun profileViewDetailed(handle: String): String =
            """{"did":"did:web:$handle","handle":"$handle","displayName":"${nameOf(handle)}",""" +
                """"description":"Paths, huts and weather of the upper valleys.","followersCount":1284,"followsCount":210,""" +
                """"postsCount":3120,"createdAt":"2023-03-14T09:00:00.000Z","labels":[]}"""

        // [n] times 40 minutes back from FIXED_NOW, so the cards read past times, newest first.
        fun postView(handle: String, n: Int): String {
            val rkey = "3k${handle.take(4)}$n"
            val createdAt = java.time.Instant.ofEpochMilli(FIXED_NOW - n * 40L * 60_000).toString()
            val record = """{"${'$'}type":"app.bsky.feed.post","text":"Fog in the lower valley, the ridge path is clear above the second bridge, number $n.",""" +
                """"langs":["en"],"createdAt":"$createdAt"}"""
            return """{"uri":"at://did:web:$handle/app.bsky.feed.post/$rkey","cid":"c$rkey","author":${profileViewBasic(handle)},""" +
                """"record":$record,"replyCount":2,"repostCount":5,"likeCount":40,"indexedAt":"2026-11-08T00:00:01.000Z","labels":[]}"""
        }

        private fun nameOf(handle: String) = if (handle.startsWith("noura")) "نورة الحسيني" else "Anna Trail"
    }
}
