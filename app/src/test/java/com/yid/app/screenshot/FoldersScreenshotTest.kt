package com.yid.app.screenshot

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.feature.accounts.AccountRow
import com.yid.app.feature.accounts.FoldersContent
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The real Folders screen (point 52): FoldersContent, the stateless page FoldersScreen calls, over fixed folders: Main,
 * Night, a folder with a very long name, and none but Main. New folder shows at the bottom centre (MovableAction's
 * startFraction). Pictures folders_screen_three, _open, _menu and _empty, each on a phone and a tablet by day and by
 * night, then _edge_font200 and _edge_narrow.
 * Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/FoldersScreenshotTest.kt#FoldersScreenshotTest
 * not ported: the view model, the store, the new folder, rename and delete dialogs
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class FoldersScreenshotTest : ScreenshotBase() {

    // MovableAction places itself after the first frame: frames are given before the picture.
    private fun settle() {
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        compose.waitForIdle()
    }

    private val longName = "Night skies, observatories and the people who photograph the stars from the high valleys"
    private val folders = listOf("Main", "Night", longName)
    private val rows = listOf(
        AccountRow("ana.bsky.social", "Ana", null, FIXED_NOW),
        AccountRow("noura.example.net", "نورة الحسيني", null, FIXED_NOW, folder = "Night"),
        AccountRow(
            "a-very-long-handle-for-a-trail-trust.bsky.social",
            "Dr. Alexandra Featherstonehaugh-Mountbatten of the Upper Valleys", null, FIXED_NOW, folder = "Night"
        ),
        AccountRow("stars.example.org", null, null, FIXED_NOW, folder = longName)
    )

    // A long press on Night's row, as a finger does: the real HoldMenu opens, frames let it lift, with Compose's own
    // longClick, https://developer.android.com/reference/kotlin/androidx/compose/ui/test/package-summary#(androidx.compose.ui.test.TouchInjectionScope).longClick(androidx.compose.ui.geometry.Offset,kotlin.Long)
    private fun holdNight() {
        compose.onNodeWithContentDescription("Night, closed").performTouchInput { longClick() }
        repeat(30) { compose.mainClock.advanceTimeByFrame() }
        compose.waitForIdle()
    }

    @Test
    fun open() = capture("folders_screen_open", interact = ::settle) { Page(folders, rows, "Night") }

    @Test
    fun menu() = capture("folders_screen_menu", interact = ::holdNight, window = true) { Page(folders, rows) }

    @Test
    fun openEdge() = captureEdge("folders_screen_open", interact = ::scrolledToEnd) { Page(folders, rows, "Night") }

    // The list scrolled to its last folder: the bottom padding leaves it clear of New folder. Compose's own
    // performScrollToIndex on the scrollable node, as in
    // https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation/integration-tests/lazy-tests/src/androidTest/kotlin/androidx/compose/foundation/lazy/LazyListTest.kt
    private fun scrolledToEnd() {
        settle()
        compose.onNode(hasScrollAction()).performScrollToIndex(folders.size)
        compose.mainClock.advanceTimeBy(2000)
        compose.waitForIdle()
    }

    // As FoldersScreen calls it, the ground of ScreenshotBase behind it.
    @Composable
    private fun Page(names: List<String>, shown: List<AccountRow>, opened: String? = null) {
        FoldersContent(
            rows = shown,
            folders = names,
            open = opened,
            snapFraction = null,
            onSnapFraction = {},
            onToggle = {},
            onRename = {},
            onDelete = {},
            onFile = { _, _ -> },
            onCreate = {}
        )
    }

    // Point 53: many folders, Night open with many accounts (the page opens one folder at a time), drawn once scrolled
    // by a swipe under a 48 dp status bar (ScreenshotBase's statusBarThenSwipe, after the post page's `scrolled`).
    // Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostPageScreenshotTest.kt#scrolled
    private val manyFolders = folders + listOf("Valleys", "Huts", "Weather", "Rescue", "Maps", "Photos")
    private val manyRows = rows + (1..10).map { n ->
        AccountRow("reader$n.example.org", "Reader $n", null, FIXED_NOW, folder = "Night")
    }

    @Test
    fun scrolled() = capture("folders_screen_scrolled", interact = {
        settle()
        statusBarThenSwipe()
    }, phoneOnly = true) { Page(manyFolders, manyRows, "Night") }

    @Test
    fun three() = capture("folders_screen_three", interact = ::settle) { Page(folders, rows) }

    @Test
    fun empty() = capture("folders_screen_empty", interact = ::settle) { Page(listOf("Main"), emptyList()) }

    @Test
    fun threeEdge() = captureEdge("folders_screen_three", interact = ::settle) { Page(folders, rows) }

    @Test
    fun emptyEdge() = captureEdge("folders_screen_empty", interact = ::settle) { Page(listOf("Main"), emptyList()) }
}
