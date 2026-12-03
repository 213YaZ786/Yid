package com.yid.app.screenshot

import android.os.Looper
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.material3.Text
import com.yid.app.core.common.AppError
import com.yid.app.core.link.LinkSheet
import com.yid.app.data.mute.MutedWordStore
import com.yid.app.feature.settings.SettingsIcons
import com.yid.app.navigation.ReadableScroll
import com.yid.app.ui.component.BoldButton
import com.yid.app.ui.component.DialogNameField
import com.yid.app.ui.component.FailureDialog
import com.yid.app.ui.component.MutedWordsDialog
import com.yid.app.ui.component.QuietButton
import com.yid.app.ui.component.ZoneAlertDialog
import com.yid.app.ui.component.rememberDialogNameState
import com.yid.app.ui.glass.LocalGlass
import com.yid.app.ui.glass.glassGround
import com.yid.app.ui.glass.rememberGlassLook
import com.yid.app.ui.theme.YidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A dialog must rest once drawn: no measure, layout or draw left to do while nothing changes (requests.md point 47,
 * MTGA's muted words dialog never idled at 200 % text). Each case draws the real dialog in the app's frame, waits for
 * the UI to become idle within [timeoutMillis] of wall clock (a test that fails, never one that hangs), then counts the
 * layout passes of every dialog window over one second of the main clock: at rest there is none.
 *
 * The wait is Compose's own waitForIdle, bounded as waitUntil bounds its condition: "timeoutMillis The time after which
 * this method throws an exception if the given condition is not satisfied. This observes wall clock time, not test clock
 * time", the failure a ComposeTimeoutException.
 * https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/ComposeUiTest.kt#waitForIdle
 * https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/ComposeUiTest.kt#waitUntil
 * not ported: the rest of ComposeUiTest (setContent, runOnUiThread, runWithoutImplicitWait, awaitIdle, hasPendingWork,
 * the idling resources and the waitUntil node variants: the compose rule gives them as they are)
 *
 * The windows are sized as a phone sizes them. A phone's window manager gives a dialog's WRAP_CONTENT window the size
 * ViewRootImpl asks for (its measured width, 320 dp from measureHierarchy's config_prefDialogWidth), while Robolectric's
 * window session gives it the whole display unless robolectric.windowManager.useRequestedSize is set
 * (ShadowWindowManagerGlobal's configureWindowFrames). With the whole display, every traversal measures the dialog at
 * 320 dp and again at the display's width: the muted words field's label wraps at one width and not at the other,
 * OutlinedTextField keeps its label's measured size in a state, and the two writes ask for the next traversal, for ever.
 * That loop is the JVM's alone, so the test runs with the phone's sizing.
 * https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowWindowManagerGlobal.java#configureWindowFrames
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class DialogRestTest : ScreenshotBase() {

    private val timeoutMillis = 20_000L

    @Before
    fun useRequestedSize() {
        System.setProperty(USE_REQUESTED_SIZE, "true")
    }

    @After
    fun dropRequestedSize() {
        System.clearProperty(USE_REQUESTED_SIZE)
    }

    @Test
    @Config(qualifiers = "w411dp-h914dp-420dpi", fontScale = 2f)
    fun mutedWordsRestsAt200() = assertRests("muted words, 200 %") { MutedWords() }

    @Test
    @Config(qualifiers = "w360dp-h760dp-xhdpi", fontScale = 2f)
    fun mutedWordsRestsNarrowAt200() = assertRests("muted words, 360 dp at 200 %") { MutedWords() }

    @Test
    @Config(qualifiers = "w360dp-h760dp-xhdpi")
    fun mutedWordsRestsNarrow() = assertRests("muted words, 360 dp") { MutedWords() }

    @Test
    @Config(qualifiers = "w411dp-h914dp-420dpi", fontScale = 2f)
    fun alertRestsAt200() = assertRests("alert, 200 %") { Alert() }

    @Test
    @Config(qualifiers = "w411dp-h914dp-420dpi", fontScale = 2f)
    fun failureRestsAt200() = assertRests("failure, 200 %") {
        FailureDialog(
            failed = listOf(AppError.Timeout("public.api.bsky.app", 10_000L), AppError.Timeout("public.api.bsky.app", 10_000L)),
            followed = 12,
            silentDownloads = true,
            site = "Bluesky",
            onRetry = {},
            onDismiss = {}
        )
    }

    @Test
    @Config(qualifiers = "w411dp-h914dp-420dpi", fontScale = 2f)
    fun folderNameRestsAt200() = assertRests("folder name, 200 %") { FolderName() }

    @Test
    @Config(qualifiers = "w411dp-h914dp-420dpi", fontScale = 2f)
    fun linkSheetRestsAt200() = assertRests("link sheet, 200 %") {
        LinkSheet(url = "https://www.example.com/article?utm_source=feed", onDismiss = {}, onOpen = {})
    }

    // A dangerous confirmation as Folders asks it: a text and two buttons.
    @Composable
    private fun Alert() = ZoneAlertDialog(
        onDismissRequest = {},
        title = { Text("Delete folder?") },
        text = { Text("Its accounts stay followed, in All.") },
        confirmButton = { BoldButton(onClick = {}, filled = true) { Text("Delete") } },
        dismissButton = { QuietButton(onClick = {}) { Text("Cancel") } },
        refuseObscuredTaps = true
    )

    // Folders' NameDialog (private to FoldersScreen): the kit's DialogNameField in ZoneAlertDialog's text slot.
    // https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/accounts/FoldersScreen.kt#NameDialog
    @Composable
    private fun FolderName() {
        val state = rememberDialogNameState()
        ZoneAlertDialog(
            onDismissRequest = {},
            title = { Text("New folder") },
            text = { DialogNameField(state, "Folder name", onDone = {}) },
            confirmButton = { BoldButton(onClick = {}, filled = true) { Text("Create") } },
            dismissButton = { QuietButton(onClick = {}) { Text("Cancel") } }
        )
    }

    // The real dialog as Settings opens it, over a store of its own with three words.
    @Composable
    private fun MutedWords() {
        val context = androidx.compose.ui.platform.LocalContext.current
        val store = androidx.compose.runtime.remember {
            val dir = File(context.filesDir, "muted-rest").apply { deleteRecursively(); mkdirs() }
            MutedWordStore(dir).apply {
                addMutedWord("crypto")
                addMutedWord("spoiler alert", FIXED_NOW + 6 * 24 * 60 * 60 * 1000L)
                addMutedWord("election")
            }
        }
        MutedWordsDialog(store = store, timerIcon = SettingsIcons.Timer, onDismiss = {})
    }

    /**
     * Draws [content] in MainActivity's frame (the theme, the quiet glass and its ground), waits for idle with the clock
     * running, then holds the clock, moves it one second and counts the dialog windows' layouts: [conditionDescription]
     * names the case in a failure.
     */
    private fun assertRests(conditionDescription: String, content: @Composable () -> Unit) {
        compose.activity.setContent {
            YidTheme(darkTheme = false, dynamicColor = false) {
                val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true)
                CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                    Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) {
                        ReadableScroll { content() }
                    }
                }
            }
        }
        // The dialog's window is added once the screen composes, in one of the main thread's next tasks: they run one by
        // one until it is there, so its counter is on before the wait that may never end.
        var dialogs = emptyList<View>()
        val looper = shadowOf(Looper.getMainLooper())
        repeat(500) {
            if (dialogs.isEmpty()) {
                looper.runOneTask()
                dialogs = windowRoots().filter { it !== compose.activity.window.decorView }
            }
        }
        check(dialogs.isNotEmpty()) { "$conditionDescription: no dialog window" }
        val frames = FrameCount()
        dialogs.forEach { frames.observe(it) }
        waitForIdle(conditionDescription, frames)

        // At rest: the clock held, then moved one second; a blinking cursor may draw, nothing may measure or lay out.
        compose.mainClock.autoAdvance = false
        try {
            frames.layout = 0
            frames.draw = 0
            compose.mainClock.advanceTimeBy(1_000L)
            waitForIdle(conditionDescription, frames)
            println("DialogRestTest $conditionDescription: ${frames.layout} layouts, ${frames.draw} draws in one second at rest")
            assertEquals("$conditionDescription: layout passes in one second at rest", 0, frames.layout)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    /**
     * The compose rule's waitForIdle within [timeoutMillis] of wall clock. A UI that never idles keeps the main thread in
     * its traversals, so the bound is checked there: a watch thread raises a flag once the time is up, and the next
     * layout or draw of a dialog throws ComposeTimeoutException out of the wait.
     */
    private fun waitForIdle(conditionDescription: String, frames: FrameCount) {
        val done = CountDownLatch(1)
        val watch = Thread {
            if (!done.await(timeoutMillis, TimeUnit.MILLISECONDS)) frames.timedOut = true
        }
        frames.timedOut = false
        frames.conditionDescription = conditionDescription
        watch.start()
        try {
            compose.waitForIdle()
        } finally {
            done.countDown()
            watch.join()
        }
    }

    /** Every window's root view, as WindowManagerGlobal keeps them (the activity's and each dialog's). */
    @Suppress("UNCHECKED_CAST")
    private fun windowRoots(): List<View> {
        val global = Class.forName("android.view.WindowManagerGlobal")
        val instance = global.getMethod("getInstance").invoke(null)
        val views = global.getDeclaredField("mViews").apply { isAccessible = true }.get(instance) as List<View>
        return views.toList()
    }

    /** The layouts and draws of the windows it observes, and the time bound that fails the wait. */
    private inner class FrameCount : ViewTreeObserver.OnGlobalLayoutListener, ViewTreeObserver.OnPreDrawListener {
        @Volatile var timedOut = false
        var conditionDescription = ""
        var layout = 0
        var draw = 0

        fun observe(view: View) {
            view.viewTreeObserver.addOnGlobalLayoutListener(this)
            view.viewTreeObserver.addOnPreDrawListener(this)
        }

        override fun onGlobalLayout() {
            layout++
            checkTime()
        }

        override fun onPreDraw(): Boolean {
            draw++
            checkTime()
            return true
        }

        private fun checkTime() {
            if (timedOut) {
                throw ComposeTimeoutException(
                    "$conditionDescription: never idle in $timeoutMillis ms, $layout layouts and $draw draws"
                )
            }
        }
    }
}

// ShadowWindowManagerGlobal's switch: a window gets the size it asks for, as on a phone.
private const val USE_REQUESTED_SIZE = "robolectric.windowManager.useRequestedSize"
