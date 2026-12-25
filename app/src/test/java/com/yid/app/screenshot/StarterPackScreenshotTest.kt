package com.yid.app.screenshot

import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.YidSurface
import com.yid.app.core.common.AppError
import com.yid.app.core.link.BskyLink
import com.yid.app.core.model.AccountPack
import com.yid.app.core.model.Actor
import com.yid.app.data.settings.Settings
import com.yid.app.di.appModule
import com.yid.app.feature.accounts.AccountsScreen
import com.yid.app.feature.accounts.StarterPackScreenLoaded
import com.yid.app.feature.accounts.StarterPackUiState
import com.yid.app.ui.component.LocalLeftHanded
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The page of a starter pack or a list (requests.md point 69) as the app draws it, over fixed data: accounts ticked,
 * one already followed and one with a very long name, its folder's menu open, all followed, empty, gone, refused and
 * labelled, then left-handed. As Folders' pictures:
 * https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/screenshot/FoldersScreenshotTest.kt#FoldersScreenshotTest
 * not ported: holdNight, settle (platform: this page has no long press menu and no button that places itself)
 * not ported: openEdge, three, threeEdge, menu (in app/src/test/java/com/yid/app/screenshot/FoldersScreenshotTest.kt#FoldersScreenshotTest)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class StarterPackScreenshotTest : ScreenshotBase() {

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private fun actor(handle: String, name: String?) = Actor(handle = handle, displayName = name, avatarUrl = null, description = null)

    private val accounts = listOf(
        actor("ana.bsky.social", "Ana"),
        actor("noura.example.net", "نورة الحسيني"),
        actor("a-very-long-handle-for-a-trail-trust.bsky.social", "Dr. Alexandra Featherstonehaugh-Mountbatten of the Upper Valleys"),
        actor("stars.example.org", null),
        actor("ridge.example.org", "Ridge Weather"),
        actor("maps.example.org", "Mountain Maps"),
        actor("huts.example.org", "Huts and Shelters"),
        actor("rescue.example.org", "Valley Rescue"),
        actor("dawn.example.org", "First Light")
    )

    private val link = BskyLink.StarterPack("ana.bsky.social", "rkey")
    private val starterPack = AccountPack(
        displayName = "Night skies and high valleys",
        creator = accounts.first(),
        bio = "People who look up: observatories, clear nights, and the paths that lead to them.",
        list = "at://did:plc:abc/app.bsky.graph.list/rkey",
        accounts = accounts,
        leftOut = 2
    )
    private val folders = listOf("Main", "News", "Weather")
    private val loaded = StarterPackUiState(link = link, loading = false, starterPack = starterPack, removed = setOf("noura.example.net"))
    private val followed = setOf("stars.example.org")

    private val done = mutableListOf<String>()

    @Composable
    private fun Page(state: StarterPackUiState, shown: Set<String> = followed) = StarterPackScreenLoaded(
        state = state,
        followed = shown,
        folders = folders,
        onRetry = {},
        onOpenFeed = { done += "open $it" },
        onPress = { done += "press ${it.handle}" },
        onFolder = { done += "folder $it" },
        onFollowAll = { done += "follow" }
    )

    // The list scrolled to its last account: the room under it leaves the line of those left out clear of the buttons.
    private fun scrolledToEnd() {
        compose.onNode(hasScrollAction()).performScrollToIndex(accounts.size + 1)
        compose.mainClock.advanceTimeBy(2000)
        compose.waitForIdle()
    }

    @Test
    fun open() {
        capture("starter_pack") { Page(loaded) }
        captureEdge("starter_pack", smallest = true) { Page(loaded) }
    }

    @Test
    fun scrolled() {
        capture("starter_pack_end", interact = ::scrolledToEnd, phoneOnly = true) { Page(loaded) }
        captureEdge("starter_pack_end", interact = ::scrolledToEnd, smallest = true) { Page(loaded) }
    }

    @Test
    fun allFollowed() = capture("starter_pack_followed", interact = {
        // Nothing left to follow: no button and no folder to choose.
        compose.onAllNodesWithContentDescription("Fol", substring = true).assertCountEquals(0)
    }){ Page(loaded, accounts.map { it.handle }.toSet()) }

    @Test
    fun folderMenu() {
        capture("starter_pack_folders", interact = {
            compose.onNodeWithContentDescription("Folder, Night skies and high valleys").performClick()
            compose.waitForIdle()
        }, window = true, phoneOnly = true) { Page(loaded) }
        compose.onNodeWithText("Weather").performClick()
        compose.waitForIdle()
        assertEquals(listOf("folder Weather"), done)
    }

    @Test
    fun leftHanded() = capture("starter_pack_left_handed", phoneOnly = true) {
        CompositionLocalProvider(LocalLeftHanded provides true) { Page(loaded.copy(folder = "News")) }
    }

    @Test
    fun empty() {
        val none = loaded.copy(starterPack = starterPack.copy(accounts = emptyList()))
        capture("starter_pack_empty") { Page(none) }
        captureEdge("starter_pack_empty", smallest = true) { Page(none) }
    }

    @Test
    fun gone() {
        val gone = StarterPackUiState(link = BskyLink.AccountList("ana.bsky.social", "rkey"), loading = false, error = AppError.AccountNotFound(""))
        capture("starter_pack_gone") { Page(gone) }
        captureEdge("starter_pack_gone", smallest = true) { Page(gone) }
    }

    @Test
    fun failed() = capture("starter_pack_failed", phoneOnly = true) {
        Page(StarterPackUiState(link = link, loading = false, error = AppError.Offline))
    }

    @Test
    fun labelled() = capture("starter_pack_labelled", phoneOnly = true) {
        Page(StarterPackUiState(link = link, loading = false, starterPack = starterPack.copy(accounts = emptyList(), sensitive = true)))
    }

    private fun show(qualifiers: String, left: Boolean, state: StarterPackUiState) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        compose.activity.setContent {
            YidSurface(Settings(leftHanded = left), dynamicColor = false) { Page(state) }
        }
        compose.waitForIdle()
    }

    private fun button() = compose.onNodeWithContentDescription("Follow 7 accounts")
    private fun SemanticsNodeInteraction.middle() = getBoundsInRoot().let { (it.left + it.right).value / 2 to (it.top + it.bottom).value / 2 }

    // Beside the pill, on the thumb's side, or under it when the window is narrow, for each hand.
    @Test
    fun theButtonStandsOnTheThumbsSideAndUnderThePillWhenNarrow() {
        val news = loaded.copy(folder = "News")
        listOf(false, true).forEach { left ->
            show("w411dp-h914dp-420dpi", left, news)
            val pill = compose.onNodeWithContentDescription("Folder, News").middle()
            assertEquals(left, button().middle().first < pill.first)
            assertEquals(pill.second, button().middle().second, 1f)

            show("w320dp-h640dp-xhdpi", left, loaded)
            val above = compose.onNodeWithContentDescription("Folder, Night skies and high valleys").middle()
            assertTrue(above.second < button().middle().second)
        }
    }

    @Test
    fun everyPartOfThePageDoesWhatItSays() {
        show("w411dp-h914dp-420dpi", false, loaded)
        compose.onNodeWithContentDescription("Follow @ana.bsky.social").assertIsOn().performClick()
        compose.onNodeWithContentDescription("Follow @noura.example.net").assertIsOff()
        compose.onNodeWithContentDescription("Follow @stars.example.org").assertDoesNotExist()
        compose.onNodeWithText("Followed").assertExists()
        compose.onNodeWithText("By @ana.bsky.social").performClick()
        compose.onNodeWithText("نورة الحسيني").performClick()
        button().performClick()
        compose.waitForIdle()
        assertEquals(listOf("press ana.bsky.social", "open ana.bsky.social", "open noura.example.net", "follow"), done)
    }

    // The link typed in Accounts' field: its card, never "No one found", opens the pack's page.
    @Test
    fun typedInAccounts() {
        var opened: BskyLink.Pack? = null
        capture("accounts_pack_link", phoneOnly = true, interact = {
            compose.onNode(hasSetTextAction()).performTextInput("bsky.app/starter-pack/ana.bsky.social/rkey")
            compose.waitForIdle()
        }) { AccountsScreen(onOpenFeed = {}, onOpenPack = { opened = it }, onOpenFolders = {}) }
        compose.onNodeWithText("No one found").assertDoesNotExist()
        compose.onNodeWithText("Starter pack").performClick()
        compose.waitForIdle()
        assertEquals(link, opened)
    }
}
