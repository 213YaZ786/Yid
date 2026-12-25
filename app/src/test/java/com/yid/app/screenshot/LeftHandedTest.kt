package com.yid.app.screenshot

import androidx.activity.compose.setContent
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.YidSurface
import com.yid.app.core.model.Conversation
import com.yid.app.core.model.Feed
import com.yid.app.core.model.FollowedAccount
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.core.model.ReplySort
import com.yid.app.data.accounts.AccountStore
import com.yid.app.data.cache.FeedCache
import com.yid.app.data.settings.Settings
import com.yid.app.data.settings.SettingsStore
import com.yid.app.di.appModule
import com.yid.app.feature.accounts.AccountRow
import com.yid.app.feature.accounts.FoldersContent
import com.yid.app.feature.post.PostPage
import com.yid.app.feature.post.ThreadState
import com.yid.app.feature.settings.SettingsScreen
import com.yid.app.feature.timeline.TimelineScreen
import com.yid.app.feature.welcome.rememberSetupTiles
import com.yid.app.ui.component.LocalLeftHanded
import com.yid.app.ui.component.SetupTile
import com.yid.app.ui.component.SyncFrequency
import com.yid.app.ui.component.ZoneAlertDialog
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Point 66, the behaviour of Left-handed: the frame gives LocalLeftHanded from the setting, the Settings switch and the
 * guide's tile flip it, a kit dialog lays its buttons the other way round, Folders' Add stays at the bottom centre, and
 * the post page's own rows swap their buttons while the heading's text and the counts stay readable. Home is drawn with it.
 * LinkedOut's test over Yiḍ's screens:
 * https://raw.githubusercontent.com/213YaZ786/LinkedOut/main/app/src/test/java/com/linkedout/app/screenshot/LeftHandedTest.kt#LeftHandedTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class LeftHandedTest : ScreenshotBase() {

    @Before
    fun start() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stop() = stopKoin()

    private fun store() = GlobalContext.get().get<SettingsStore>()

    private fun show(settings: Settings = Settings(), body: @Composable () -> Unit) {
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                YidSurface(settings, dynamicColor = false) { body() }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun theFrameGivesTheSettingBothWays() {
        listOf(false, true).forEach { left ->
            var seen: Boolean? = null
            show(Settings(leftHanded = left)) { seen = LocalLeftHanded.current }
            assertEquals(left, seen)
        }
    }

    @Test
    fun theSwitchFlipsTheSetting() {
        assertFalse(store().settings.value.leftHanded)
        show { SettingsScreen(onOpenDebugLog = {}, onOpenWelcome = {}, onOpenSavedMedia = {}) }
        compose.onAllNodesWithText("Appearance").onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Left-handed"))
        compose.onNodeWithText("Left-handed").performClick()
        compose.waitForIdle()
        assertTrue(store().settings.value.leftHanded)
        compose.onNodeWithText("Left-handed").performClick()
        compose.waitForIdle()
        assertFalse(store().settings.value.leftHanded)
    }

    @Test
    fun theGuideTileFlipsTheSettingAndIsNeverAStepLeft() {
        var tile: SetupTile? = null
        show { tile = rememberSetupTiles().first { it.id == "leftHanded" } }
        assertEquals("Off", tile!!.state)
        assertTrue(tile!!.done)
        assertFalse(tile!!.required)
        compose.runOnIdle { tile!!.onClick() }
        compose.waitForIdle()
        assertTrue(store().settings.value.leftHanded)
        assertEquals("On", tile!!.state)
    }

    // A dialog's confirm button sits on the thumb's side: the right by default, the left when it is on.
    @Test
    fun aKitDialogSwapsItsButtons() {
        listOf(false, true).forEach { left ->
            show(Settings(leftHanded = left)) {
                ZoneAlertDialog(
                    onDismissRequest = {},
                    confirmButton = { Text("Confirm") },
                    dismissButton = { Text("Dismiss") }
                )
            }
            val confirm = compose.onNodeWithText("Confirm", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val dismiss = compose.onNodeWithText("Dismiss", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertEquals("confirm after dismiss unless left-handed", !left, confirm.left > dismiss.left)
        }
    }

    // The button's place is set once when it is first drawn, so each way gets its own activity (its own test).
    private fun foldersAddCentreAndWidth(left: Boolean): Pair<Float, Float> {
        show(Settings(leftHanded = left)) {
            FoldersContent(
                rows = emptyList<AccountRow>(),
                folders = listOf(FollowedAccount.MAIN),
                open = null,
                snapFraction = null,
                onSnapFraction = {},
                onToggle = {},
                onRename = {},
                onDelete = {},
                onFile = { _, _ -> },
                onCreate = {}
            )
        }
        val centre = compose.onNodeWithText("New folder", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.x
        return centre to compose.onRoot().fetchSemanticsNode().boundsInRoot.width
    }

    @Test
    fun foldersAddStartsAtTheBottomCentreByDefault() {
        val (centre, width) = foldersAddCentreAndWidth(left = false)
        assertTrue("$centre of $width", kotlin.math.abs(centre - width / 2) < width / 10)
    }

    @Test
    fun foldersAddStaysAtTheBottomCentreWhenLeftHandedIsOn() {
        // The bottom centre serves both hands, so Add stays there with the setting on.
        val (centre, width) = foldersAddCentreAndWidth(left = true)
        assertTrue("$centre of $width", kotlin.math.abs(centre - width / 2) < width / 10)
    }

    private fun post(rkey: String, text: String, minutes: Int = 60) = Post(
        id = "at://did:plc:$rkey/app.bsky.feed.post/$rkey", authorHandle = "trail.example.com", authorName = "Anna Trail",
        text = text, publishedAtMillis = FIXED_NOW - minutes * 60_000L,
        permalink = "https://bsky.app/profile/trail.example.com/post/$rkey",
        stats = PostStats(replies = 1, reposts = 2, quotes = 0, likes = 17)
    )

    // The post page's two rows of Yiḍ's own: the replies' order beside their heading, the actions beside the counts.
    @Test
    fun thePostPageSwapsItsButtons() {
        val main = post("main", "The ridge path is open again.")
        val thread = ThreadState.Ready(
            Conversation(emptyList(), main, emptyList(), listOf(listOf(post("r1", "Thanks."))), "public.api.bsky.app", sort = ReplySort.TOP)
        )
        listOf(false, true).forEach { left ->
            show(Settings(leftHanded = left)) {
                PostPage(
                    listState = rememberLazyListState(), post = main, thread = thread, onOpenProfile = {}, onOpenPost = {},
                    onRetry = {}, shareLink = main.permalink
                )
            }
            val order = compose.onNodeWithText("Most liked", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val heading = compose.onNodeWithText("Replies", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertEquals("the order after the heading unless left-handed", !left, order.left > heading.left)
            val copy = compose.onNodeWithContentDescription("Copy link").fetchSemanticsNode().boundsInRoot
            val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
            assertEquals("the actions on the right unless left-handed", !left, copy.center.x > width / 2)
        }
    }

    // Home as the app draws it, its folder pill and Search the other way round.
    @Test
    fun home() {
        val koin = GlobalContext.get()
        store().update { it.copy(welcomeSeen = true, launchRefresh = SyncFrequency.NEVER, storedPostsSwept = true) }
        koin.get<AccountStore>().add("trail.example.com")
        val posts = listOf(
            post("a", "The ridge path is open again after the storm.", 60),
            post("b", "Two trees still lie across the lower bend.", 90),
            post("c", "Bring water, the spring above the hut is dry.", 200)
        )
        runBlocking { koin.get<FeedCache>().write(Feed("trail.example.com", "Anna Trail", posts, "public.api.bsky.app", FIXED_NOW)) }
        capture("home_left_handed", phoneOnly = true, interact = {
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText(posts.first().text)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            val folder = compose.onAllNodes(hasContentDescription("All")).onFirst().fetchSemanticsNode().boundsInRoot
            val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
            assertTrue("the folder switch at $folder of $width", folder.center.x > width / 2)
        }) {
            CompositionLocalProvider(LocalLeftHanded provides true) {
                TimelineScreen(onOpenAccounts = {}, onOpenPost = {}, onOpenSearch = {}, onOpenFolders = {}, onOpenFeed = {})
            }
        }
    }
}
