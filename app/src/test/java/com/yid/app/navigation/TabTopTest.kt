package com.yid.app.navigation

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.debug.RequestLog
import com.yid.app.core.model.Feed
import com.yid.app.core.model.Post
import com.yid.app.core.network.HostThrottle
import com.yid.app.data.accounts.AccountStore
import com.yid.app.data.bsky.BskyApi
import com.yid.app.data.cache.FeedCache
import com.yid.app.data.settings.SettingsStore
import com.yid.app.di.appModule
import com.yid.app.ui.component.SyncFrequency
import com.yid.app.ui.glass.LocalGlass
import com.yid.app.ui.glass.rememberGlassLook
import com.yid.app.ui.theme.YidTheme
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * Point 51 (3): a tap on the dock's tab already shown brings that tab's list to its top, as Jerboa's bottom bar does
 * (https://github.com/LemmyNet/jerboa/blob/main/app/src/main/java/com/jerboa/ui/components/home/BottomNavScreen.kt#BottomNavScreen),
 * on the real YidApp, for Home and for Accounts. Written as Frontr's TabTopTest, itself as KeptPlaceTest drives a real
 * list with the compose rule
 * (https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/ui/component/KeptPlaceTest.kt#KeptPlaceTest)
 * and as YidBackTest starts the app (Koin's module, a fake answer, the guide seen); the list's place is read from
 * its VerticalScrollAxisRange, 0 at the top. The clock steps as Roborazzi's RoboVideoRecording delays
 * (https://github.com/takahirom/roborazzi/blob/main/roborazzi/src/main/java/com/github/takahirom/roborazzi/RoboVideoRecording.kt#delay).
 * not ported: KeptPlaceTest's kept places (the kit's own test), Jerboa's NavHost, drawer and login check.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class TabTopTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun start() {
        val context = compose.activity.applicationContext
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        // No request leaves the test; with the launch's refresh off, none is made.
        val answered = module {
            single {
                val client = HttpClient(OkHttp) {
                    engine {
                        addInterceptor { chain ->
                            Response.Builder()
                                .request(chain.request())
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .body("{}".toResponseBody("application/json".toMediaType()))
                                .build()
                        }
                    }
                }
                BskyApi(client, HostThrottle(), get<RequestLog>())
            }
        }
        startKoin {
            androidContext(context)
            modules(appModule, answered)
        }
        val koin = GlobalContext.get()
        koin.get<SettingsStore>().update {
            it.copy(welcomeSeen = true, launchRefresh = SyncFrequency.NEVER, storedPostsSwept = true)
        }
        // Forty accounts followed, forty posts stored for the first: both lists run far past one screen.
        val accounts = koin.get<AccountStore>()
        repeat(ACCOUNTS) { accounts.add("user%02d.example.com".format(it)) }
        val now = System.currentTimeMillis()
        val posts = List(POSTS) { i ->
            Post(
                id = "at://did:web:user00.example.com/app.bsky.feed.post/p%02d".format(i),
                authorHandle = "user00.example.com", authorName = "User 00",
                text = "Post p%02d".format(i),
                publishedAtMillis = now - (i + 1) * 60_000L,
                permalink = "https://bsky.app/profile/user00.example.com/post/p%02d".format(i)
            )
        }
        runBlocking { koin.get<FeedCache>().write(Feed("user00.example.com", "User 00", posts, "public.api.bsky.app", now)) }
        compose.setContent {
            YidTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(LocalGlass provides rememberGlassLook(MaterialTheme.colorScheme, false, quiet = true)) {
                    YidApp()
                }
            }
        }
        compose.mainClock.autoAdvance = false
        waitUntil("Home's dock") { onScreen(dockTab) }
    }

    @After
    fun stop() {
        compose.mainClock.autoAdvance = true
        stopKoin()
    }

    @Test
    fun `Home's tab tapped while Home is shown brings its list to the top`() {
        waitUntil("Home's posts") { onScreen(hasText("Post p00")) }
        val list = listHolding(hasText("Post p00"))
        compose.onNode(list, useUnmergedTree = true).performScrollToIndex(POSTS - 5)
        settle(500)
        assertTrue("the list left its top", place(list) > 0f)

        tapTab("Home")
        settle(2_000)
        assertEquals("back at the top", 0f, place(list))
        assertTrue("Home's first post shown again", onScreen(hasText("Post p00")))
    }

    @Test
    fun `Accounts' tab tapped again brings its list to the top, the first tap only opens it`() {
        tapTab("Accounts")
        settle(1_500)
        waitUntil("the followed accounts") { onScreen(hasContentDescription("Paste a link or a handle")) }
        val list = listHolding(hasContentDescription("Paste a link or a handle"))
        assertEquals("opened at its top", 0f, place(list))
        compose.onNode(list, useUnmergedTree = true).performScrollToIndex(ACCOUNTS)
        settle(500)
        assertTrue("the list left its top", place(list) > 0f)

        tapTab("Accounts")
        settle(2_000)
        assertEquals("back at the top", 0f, place(list))
        assertTrue("still on Accounts", onScreen(hasContentDescription("Paste a link or a handle")))
    }

    private val dockTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun tapTab(label: String) {
        compose.onNode(dockTab and hasAnyDescendant(hasContentDescription(label)), useUnmergedTree = true).performClick()
    }

    // The vertical list holding [inside] now, matched afterwards by its node's id, as its rows come and go.
    private fun listHolding(inside: SemanticsMatcher): SemanticsMatcher {
        val node = compose.onNode(
            hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
                hasAnyDescendant(inside),
            useUnmergedTree = true
        ).fetchSemanticsNode()
        val id = node.id
        return SemanticsMatcher("the list $id") { it.id == id }
    }

    private fun place(list: SemanticsMatcher): Float =
        compose.onNode(list, useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun onScreen(matcher: SemanticsMatcher): Boolean =
        compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    // The Compose clock and the main looper stepped together, as YidBackTest.
    private fun settle(durationMillis: Long) {
        var remainingMillis = durationMillis
        while (remainingMillis > 0) {
            val stepMillis = minOf(STEP_MILLIS, remainingMillis)
            compose.mainClock.advanceTimeBy(stepMillis)
            ShadowLooper.idleMainLooper(stepMillis, TimeUnit.MILLISECONDS)
            compose.waitForIdle()
            remainingMillis -= stepMillis
        }
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val until = System.nanoTime() + READ_TIMEOUT * 1_000_000
        while (!condition()) {
            check(System.nanoTime() < until) { "Timed out waiting for $what" }
            settle(STEP_MILLIS)
            Thread.sleep(STEP_MILLIS)
        }
        settle(500)
    }

    private companion object {
        const val ACCOUNTS = 40
        const val POSTS = 40
        const val STEP_MILLIS = 50L
        const val READ_TIMEOUT = 30_000L
    }
}
