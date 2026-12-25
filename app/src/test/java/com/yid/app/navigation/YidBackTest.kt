package com.yid.app.navigation

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.debug.RequestLog
import com.yid.app.core.link.LinkRouter
import com.yid.app.core.network.HostThrottle
import com.yid.app.data.bsky.BskyApi
import com.yid.app.data.settings.SettingsStore
import com.yid.app.di.appModule
import com.yid.app.ui.component.SyncFrequency
import com.yid.app.ui.glass.LocalGlass
import com.yid.app.ui.glass.rememberGlassLook
import com.yid.app.ui.theme.YidTheme
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.io.File
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Point 54, predictive back off. The manifest opts out (enableOnBackInvokedCallback), and on the real YidApp PlainBack
 * (enabled while the back stack holds more than one entry) takes back on a post's page and pops to the feed; on
 * Home's first tab no handler of the app is enabled, so the system takes the gesture. Written as Frontr's FrontrBackTest, itself as KeptPlaceTest drives a real
 * list with the compose rule:
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/ui/component/KeptPlaceTest.kt#KeptPlaceTest
 * and reading where back leads as NavHost decides it:
 * https://github.com/androidx/androidx/blob/androidx-main/navigation/navigation-compose/src/commonMain/kotlin/androidx/navigation/compose/NavHost.kt#NavHost
 * not ported: NavHost's transitions and seeking (the app's own NavHost runs them, this test reads where back leads),
 * KeptPlaceTest's list positions (TabTopTest's part). The post's thread is answered by an OkHttp interceptor, as
 * SensitivePostsTest answers its reads: no request leaves the test.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class YidBackTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    // The post a link opens, as getPostThread answers it (SensitivePostsTest's mock postView, no picture).
    private val thread =
        """{"thread":{"${'$'}type":"app.bsky.feed.defs#threadViewPost","post":{"uri":"at://did:web:example.com/app.bsky.feed.post/abc1",""" +
            """"cid":"cabc1","author":{"did":"did:web:example.com","handle":"example.com","displayName":"Example","labels":[]},""" +
            """"record":{"${'$'}type":"app.bsky.feed.post","text":"Post abc1","langs":["en"],"createdAt":"2026-12-01T09:01:00.000Z"},""" +
            """"indexedAt":"2026-12-01T09:01:01.000Z","labels":[]},"replies":[]}}"""

    @Before
    fun start() {
        val context = compose.activity.applicationContext
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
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
                                .body(thread.toResponseBody("application/json".toMediaType()))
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
        // Someone who closed the guide: Home opens on its first tab with nothing over it.
        GlobalContext.get().get<SettingsStore>().update { it.copy(welcomeSeen = true, launchRefresh = SyncFrequency.NEVER) }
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
    fun `the manifest keeps predictive back off`() {
        val manifest = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))
        val application = manifest.getElementsByTagName("application").item(0) as org.w3c.dom.Element
        assertEquals("false",application.getAttributeNS(ANDROID, "enableOnBackInvokedCallback"))
    }

    @Test
    fun `back from a post's page returns to the feed`() {
        assertFalse("nothing holds back on Home", hasEnabledBack())
        openPost()
        assertFalse("the dock left with Home", onScreen(dockTab))
        assertTrue("PlainBack takes back on the page", hasEnabledBack())

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle(1_500)
        assertTrue("Home is back with its dock", onScreen(dockTab))
        assertFalse("the post's page left", onScreen(hasText("Post abc1", substring = true)))
        assertFalse(hasEnabledBack())
    }

    @Test
    fun `on Home's first tab no back handler is enabled, the system takes the gesture`() {
        assertFalse(hasEnabledBack())
        // Also after another tab and back.
        compose.onNode(dockTab and hasAnyDescendant(hasContentDescription("Settings")), useUnmergedTree = true).performClick()
        settle(1_500)
        assertTrue("the tabs' handler brings Home back", hasEnabledBack())
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle(1_500)
        assertFalse(hasEnabledBack())
    }

    // A post link dropped off as the activity drops one (LinkRouter.offer), opened by YidApp on its own route.
    private fun openPost() {
        val links = GlobalContext.get().get<LinkRouter>()
        compose.runOnUiThread {
            links.offer(Intent(Intent.ACTION_VIEW, Uri.parse("https://bsky.app/profile/example.com/post/abc1")))
        }
        waitUntil("the post's page") { onScreen(hasText("Post abc1", substring = true)) }
        settle(1_500)
    }

    // Point 69: a starter pack's link and a list's lead to their page, shared as text or viewed. The one answer of this
    // test is a thread, not a pack: the page says it could not read it, which is enough to know it opened.
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/navigation/YidBackTest.kt#openPost
    // not ported: openPost (in app/src/test/java/com/yid/app/navigation/YidBackTest.kt#openPost)
    @Test
    fun `a starter pack's link opens its page, back returns to the feed`() {
        val links = GlobalContext.get().get<LinkRouter>()
        listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://bsky.app/starter-pack/did:web:example.com/abc1")),
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "Look: https://bsky.app/profile/did:web:example.com/lists/abc1")
        ).forEach { intent ->
            compose.runOnUiThread { assertTrue(links.offer(intent)) }
            waitUntil("the pack's page") { onScreen(hasText("Try again")) }
            settle(1_500)
            assertFalse("the dock left with Home", onScreen(dockTab))

            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            settle(1_500)
            assertTrue("Home is back with its dock", onScreen(dockTab))
        }
    }

    private val dockTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun hasEnabledBack(): Boolean {
        var enabled = false
        compose.runOnUiThread { enabled = compose.activity.onBackPressedDispatcher.hasEnabledCallbacks() }
        return enabled
    }

    private fun onScreen(matcher: SemanticsMatcher): Boolean =
        compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    // The Compose clock and the main looper stepped together, as Roborazzi's RoboVideoRecording delays.
    // https://github.com/takahirom/roborazzi/blob/main/roborazzi/src/main/java/com/github/takahirom/roborazzi/RoboVideoRecording.kt#delay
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

    // A wait on what is read on IO threads in real time, capped.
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
        const val ANDROID = "http://schemas.android.com/apk/res/android"
        const val STEP_MILLIS = 50L
        const val READ_TIMEOUT = 30_000L
    }
}
