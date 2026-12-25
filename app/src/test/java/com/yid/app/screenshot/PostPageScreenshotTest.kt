package com.yid.app.screenshot

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.di.appModule
import com.yid.app.feature.post.PostDetailScreen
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
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A post's page as the app draws it (PostDetailScreen, its view model and the parser), the thread answered on this
 * machine: the app's Koin module with its HttpClient replaced by one whose OkHttp engine answers every call with a fixed
 * thread and never opens a connection, as OkHttp's interceptors short-circuit a call.
 * https://square.github.io/okhttp/features/interceptors/
 * The thread is the reduced shape of the parser's own test fixture (neutral content, no avatar: no picture is fetched).
 * https://github.com/213YaZ786/Yid/blob/main/app/src/test/java/com/yid/app/data/bsky/BskyParserTest.kt#THREAD
 * Its plain picture is "Glass effects" off (Suite U19), as Frontr's withCommentsPlain.
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostPageScreenshotTest.kt#withCommentsPlain
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class PostPageScreenshotTest : ScreenshotBase() {

    private val t = "\$type"

    private fun author(did: String, handle: String, name: String) =
        """{"did":"$did","handle":"$handle","displayName":"$name"}"""

    private fun post(rkey: String, did: String, handle: String, name: String, text: String, likes: Int) = """
        {"uri":"at://$did/app.bsky.feed.post/$rkey","cid":"c$rkey","author":${author(did, handle, name)},
         "record":{"$t":"app.bsky.feed.post","createdAt":"2026-10-30T09:20:00.000Z","text":"$text"},
         "replyCount":1,"repostCount":2,"quoteCount":0,"likeCount":$likes,"indexedAt":"2026-10-30T09:20:01.000Z"}
    """.trimIndent()

    private fun threadPost(post: String, replies: String = "[]") =
        """{"$t":"app.bsky.feed.defs#threadViewPost","post":$post,"replies":$replies}"""

    private val mainText = "The ridge path is open again after the storm. Two trees still lie across the lower bend."

    private val thread = """{"thread":${threadPost(
        post("main", "did:plc:abc", "trail.example.com", "Anna Trail", mainText, 48),
        replies = "[${threadPost(post("r1", "did:plc:xyz", "ben.example.org", "Ben Marsh", "Thanks, walking it on Sunday.", 3))}]"
    )}}"""

    private val fixedAnswers = module {
        single<HttpClient> {
            HttpClient(OkHttp) {
                expectSuccess = false
                engine {
                    addInterceptor { chain ->
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(thread.toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                }
            }
        }
    }

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            allowOverride(true)
            modules(appModule, fixedAnswers)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    // The thread is read on Dispatchers.IO: the picture waits for its reply to be drawn.
    @OptIn(ExperimentalTestApi::class)
    private fun settled() {
        compose.waitUntilAtLeastOneExists(hasText("Thanks, walking it on Sunday."), timeoutMillis = 10_000)
        compose.waitForIdle()
    }

    private fun page(name: String, plain: Boolean) = capture(name, interact = ::settled, plain = plain) {
        PostDetailScreen(
            id = "at://did:plc:abc/app.bsky.feed.post/main",
            from = null,
            onBack = {},
            onOpenProfile = {},
            onOpenPost = {},
            onOpenQuotes = {}
        )
    }

    @Test
    fun withReply() = page("post_page", plain = false)

    @Test
    fun withReplyPlain() = page("post_page", plain = true)
}
