package com.yid.app.screenshot

import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.data.accounts.SubscriptionCodec
import com.yid.app.data.settings.Settings
import com.yid.app.data.settings.SettingsStore
import com.yid.app.di.appModule
import com.yid.app.feature.settings.RefreshDialog
import com.yid.app.feature.settings.SettingsScreen
import com.yid.app.feature.settings.SettingsViewModel
import com.yid.app.ui.component.SyncFrequency
import java.io.File
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.compose.koinViewModel
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Settings as drawn on a phone and a tablet, by day and by night, with the settings a first run has: as it opens (the
 * sections folded on a phone, the first one's page beside the list on a tablet), then sections opened by a tap on their
 * row, as Compose's testing guide taps a node found by its text (https://developer.android.com/develop/ui/compose/testing/interactions).
 * Ported from Frontr's SettingsScreenshotTest, Yiḍ's sections and names in place of Frontr's:
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt#SettingsScreenshotTest
 * The screen reads its settings through a view model, so Koin is started with the app's own module, as the app starts
 * it: the stores are read from an empty files folder, which gives the defaults.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class SettingsScreenshotTest : ScreenshotBase() {

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    // A row is found by its text: on a tablet the open section's name is on its row and on its page, so the first.
    private fun ComposeTestRule.tap(text: String) {
        onAllNodesWithText(text).onFirst().performClick()
        waitForIdle()
    }

    private fun screen(name: String, open: String? = null, plain: Boolean = false) = capture(name, interact = {
        if (open != null) compose.tap(open)
    }, plain = plain) {
        SettingsScreen(onOpenDebugLog = {}, onOpenWelcome = {}, onOpenSavedMedia = {})
    }

    @Test
    fun folded() = screen("settings")

    @Test
    fun appearance() = screen("settings_appearance", open = "Appearance")

    // "Glass effects" off: stock Material 3 (Suite U19); appearance with ScreenshotBase's plain.
    @Test
    fun appearancePlain() = screen("settings_appearance", open = "Appearance", plain = true)

    // A dialog with "Glass effects" off: Reading's Refresh at launch, the app's own RefreshDialog in its window, as
    // Frontr's deleteFolderPlain takes its dialog.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/DialogLinesScreenshotTest.kt#deleteFolderPlain
    @Test
    fun refreshDialogPlain() = capture("settings_refresh_dialog", window = true, plain = true) {
        RefreshDialog(selected = SyncFrequency.EVERY_1_HOURS, onPick = {}, onDismiss = {})
    }

    @Test
    fun refreshDialog() = capture("settings_refresh_dialog", window = true) {
        RefreshDialog(selected = SyncFrequency.EVERY_1_HOURS, onPick = {}, onDismiss = {})
    }

    @Test
    fun media() = screen("settings_media", open = "Media")

    @Test
    fun reading() = screen("settings_reading", open = "Reading")

    @Test
    fun storage() = screen("settings_storage", open = "Storage")

    @Test
    fun accountsFile() = screen("settings_accounts_file", open = "Backup")

    // Point 73: a file with other settings than the phone's asks before it uses them, drawn over the real page. The
    // file is picked by its address, as this app's own import test does:
    // https://github.com/213YaZ786/Yid/blob/main/app/src/test/java/com/yid/app/data/repository/FollowLabelledTest.kt#FollowLabelledTest
    @Test
    fun restoreDialog() {
        val file = File(compose.activity.cacheDir, "backup.json")
        file.writeText(SubscriptionCodec.export(emptyList(), emptyList(), settings = Settings(pureBlack = true, glass = false)))
        lateinit var model: SettingsViewModel
        capture("settings_restore_dialog", window = true, interact = {
            model.importAccounts(Uri.fromFile(file))
            compose.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idle()
                model.settingsToImport.value != null
            }
            compose.waitForIdle()
            compose.onNodeWithText("Use this file's settings?").assertExists()
        }) {
            model = koinViewModel()
            SettingsScreen(onOpenDebugLog = {}, onOpenWelcome = {}, onOpenSavedMedia = {}, viewModel = model)
        }
    }

    @Test
    fun about() = screen("settings_about", open = "About")

    @Test
    fun troubleshooting() = screen("settings_troubleshooting", open = "Troubleshooting")

    // About at 200 % and on a 360 dp phone: its tiles, then the version and Thanks as the page's text, the page scrolled
    // to Thanks through its scroll action as Compose's testing guide scrolls to a node.
    @Test
    fun aboutEdge() = captureEdge("settings_about", interact = {
        compose.tap("About")
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Thanks"))
        compose.waitForIdle()
    }) {
        SettingsScreen(onOpenDebugLog = {}, onOpenWelcome = {}, onOpenSavedMedia = {})
    }

    // Point 53: a section open (Appearance, the longest), drawn once scrolled by a swipe under a 48 dp status bar
    // (ScreenshotBase's statusBarThenSwipe, after the post page's `scrolled`).
    // Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostPageScreenshotTest.kt#scrolled
    @Test
    fun scrolled() = capture("settings_scrolled", interact = {
        compose.tap("Appearance")
        statusBarThenSwipe()
    }, phoneOnly = true) {
        SettingsScreen(onOpenDebugLog = {}, onOpenWelcome = {}, onOpenSavedMedia = {})
    }

    // Background updates with Check for new posts off, a first run's: Frequency, Wi-Fi only and Notify are not there.
    @Test
    fun background() = screen("settings_background", open = "Background updates")

    // The same with Check for new posts on: its four tiles. Written to the app's own SettingsStore (from Koin, as the
    // screen's view model gets it) as the switch writes it, without the tap, so no worker is scheduled and no battery
    // page asked for; put back after.
    @Test
    fun backgroundOn() = withBackgroundSync {
        screen("settings_background_on", open = "Background updates")
    }

    @Test
    fun backgroundOnEdge() = withBackgroundSync {
        captureEdge("settings_background_on", interact = { compose.tap("Background updates") }) {
            SettingsScreen(onOpenDebugLog = {}, onOpenWelcome = {}, onOpenSavedMedia = {})
        }
    }

    private fun withBackgroundSync(block: () -> Unit) {
        val store = GlobalContext.get().get<SettingsStore>()
        store.update { it.copy(backgroundSync = true) }
        try {
            block()
        } finally {
            store.update { it.copy(backgroundSync = false) }
        }
    }
}
