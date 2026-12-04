package com.yid.app.feature.feed

import androidx.activity.ComponentActivity
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.data.accounts.AccountStore
import com.yid.app.di.appModule
import com.yid.app.ui.glass.LocalGlass
import com.yid.app.ui.glass.rememberGlassLook
import com.yid.app.ui.theme.YidTheme
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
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
 * A profile offers Follow only once it is read (its labels known), never while it loads or after a failed load; an
 * account already followed keeps Following (its Unfollow) in every state. FeedScreen with its own view model from the
 * app's Koin module, the app's HttpClient answered by an interceptor that holds, fails or answers, as
 * SensitivePostsTest answers it (https://github.com/213YaZ786/Yid/blob/main/app/src/test/java/com/yid/app/data/repository/SensitivePostsTest.kt#setUp).
 * The rule as https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/feed/FeedScreen.kt#FeedScreen
 * (no Follow it cannot honour); set up as this app's PostCardHeaderTapTest
 * (https://github.com/213YaZ786/Yid/blob/main/app/src/test/java/com/yid/app/ui/component/PostCardHeaderTapTest.kt#show).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class FollowOfferTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private enum class Network { HOLD, FAIL, ANSWER }

    private var network = Network.ANSWER
    private val held = CountDownLatch(1)

    private val answers = module {
        single<HttpClient> {
            HttpClient(OkHttp) {
                engine {
                    addInterceptor { chain ->
                        when (network) {
                            Network.HOLD -> held.await(20, TimeUnit.SECONDS)
                            Network.FAIL -> throw UnknownHostException("public.api.bsky.app")
                            Network.ANSWER -> Unit
                        }
                        val url = chain.request().url.toString()
                        val body = if ("getProfile" in url) {
                            """{"did":"did:web:$HANDLE","handle":"$HANDLE","displayName":"Anna Trail","labels":[]}"""
                        } else {
                            """{"feed":[]}"""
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
    fun stopKoinAgain() {
        held.countDown()
        stopKoin()
    }

    private fun show(followed: Boolean, mode: Network) {
        network = mode
        if (followed) GlobalContext.get().get<AccountStore>().add(HANDLE)
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                YidTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true)
                    CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        FeedScreen(handle = HANDLE, onBack = {}, onOpenPost = {}, onOpenFeed = {})
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun count(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun waitFor(text: String) = compose.waitUntil(timeoutMillis = 15_000) { count(text) > 0 }

    @Test
    fun noFollowWhileLoading() {
        show(followed = false, mode = Network.HOLD)
        assertEquals(0, count("Follow"))
    }

    @Test
    fun noFollowAfterAFailedLoad() {
        show(followed = false, mode = Network.FAIL)
        waitFor("Can't reach Bluesky")
        assertEquals(0, count("Follow"))
    }

    @Test
    fun followOnceAnUnlabelledProfileIsRead() {
        show(followed = false, mode = Network.ANSWER)
        waitFor("Follow")
        assertEquals(1, count("Follow"))
    }

    @Test
    fun followingWhileLoading() {
        show(followed = true, mode = Network.HOLD)
        assertEquals(1, count("Following"))
    }

    @Test
    fun followingAfterAFailedLoad() {
        show(followed = true, mode = Network.FAIL)
        waitFor("Can't reach Bluesky")
        assertEquals(1, count("Following"))
    }

    @Test
    fun followingOnceRead() {
        show(followed = true, mode = Network.ANSWER)
        waitFor("No posts yet")
        assertEquals(1, count("Following"))
    }

    private companion object {
        const val HANDLE = "trail.example.com"
    }
}
