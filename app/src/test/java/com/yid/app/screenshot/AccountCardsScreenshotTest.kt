package com.yid.app.screenshot

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.YidSurface
import com.yid.app.data.accounts.AccountStore
import com.yid.app.data.settings.Settings
import com.yid.app.di.appModule
import com.yid.app.feature.accounts.AccountCard
import com.yid.app.feature.accounts.AccountRow
import com.yid.app.feature.accounts.AccountsScreen
import org.junit.After
import org.junit.Assert.assertEquals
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
 * The hold menu of an account (requests.md point 64): the real card, its menu opened, each of its actions told, then
 * Unfollow asked on the real Accounts screen, refused and accepted.
 * Set up as FoldersScreenshotTest, the long press sent as Compose's own longClick:
 * https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/screenshot/FoldersScreenshotTest.kt#FoldersScreenshotTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class AccountCardsScreenshotTest : ScreenshotBase() {

    // Avatar and the haptics read the settings through Koin.
    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private val hour = 60 * 60 * 1000L
    private val rows = listOf(
        AccountRow("ridge.bsky.social", "Ridge Weather", null, FIXED_NOW - hour, "News"),
        AccountRow(
            "international-desk.example.org", "The International Mountain and Valley Weather Reporting Desk",
            null, FIXED_NOW - 26 * hour, "Mountain weather"
        ),
        AccountRow("maktaba.bsky.social", "مكتبة المدينة", null, FIXED_NOW - 72 * hour, "News")
    )

    private val done = mutableListOf<String>()

    @Composable
    private fun Cards(shown: List<AccountRow> = rows) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(vertical = 48.dp, horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            shown.forEach { row ->
                AccountCard(
                    row = row,
                    onClick = { done += "open" },
                    onFile = { done += "file" },
                    onUnfollow = { done += "unfollow" },
                    onHideReposts = { done += "reposts" },
                    onHideQuotes = { done += "quotes" }
                )
            }
        }
    }

    private fun hold(name: String) {
        compose.onAllNodesWithText(name).onFirst().performTouchInput { longClick() }
        compose.waitForIdle()
    }

    private fun tap(text: String) {
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    @Test
    fun held() = capture("accounts_hold", interact = { hold("Ridge Weather") }, window = true, phoneOnly = true) { Cards() }

    @Test
    fun everyActionOfTheHoldMenuIsTold() {
        capture("accounts_hold_hidden", interact = {
            done.clear()
            listOf("Open", "File", "Show reposts", "Hide quotes", "Unfollow").forEach { action ->
                hold("Ridge Weather")
                tap(action)
            }
            assertEquals(listOf("open", "file", "reposts", "quotes", "unfollow"), done)
            hold("Ridge Weather")
        }, window = true, phoneOnly = true) { Cards(listOf(rows.first().copy(hideReposts = true))) }
    }

    @Test
    fun unfollowAsksFirst() {
        val accounts = GlobalContext.get().get<AccountStore>()
        accounts.accounts.value.forEach { accounts.remove(it.handle) }
        accounts.add("ridge.bsky.social")
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            YidSurface(Settings(), dynamicColor = false) { AccountsScreen(onOpenFeed = {}, onOpenPack = {}, onOpenFolders = {}) }
        }
        compose.waitForIdle()

        hold("@ridge.bsky.social")
        tap("Hide reposts")
        assertTrue(accounts.accounts.value.single().hideReposts)

        hold("@ridge.bsky.social")
        tap("Unfollow")
        compose.onNodeWithText("Unfollow @ridge.bsky.social?").assertExists()
        assertEquals(1, accounts.accounts.value.size)
        tap("Cancel")
        assertEquals(1, accounts.accounts.value.size)

        hold("@ridge.bsky.social")
        tap("Unfollow")
        tap("Unfollow")
        compose.onAllNodesWithText("Unfollow @ridge.bsky.social?").assertCountEquals(0)
        assertTrue(accounts.accounts.value.isEmpty())
    }
}
