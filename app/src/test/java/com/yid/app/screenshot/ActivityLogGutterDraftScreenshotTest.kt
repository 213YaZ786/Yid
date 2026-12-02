package com.yid.app.screenshot

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.debug.RequestLog
import com.yid.app.di.appModule
import com.yid.app.feature.debug.DebugLogScreen
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Locks requests.md point 39: one inset for every pane of the Activity log, the top capsule, the Copy all and Save to
 * Downloads row and the entries all starting on PageGutter (set once on the list's contentPadding). Draws the real
 * DebugLogScreen, its RequestLog (Koin's, the app's module) filled with three entries, and the empty log (point 38's
 * "Nothing recorded yet" page).
 * Pictures: activity_log_gutter_draft (the capsule, the row and three entries), phone and tablet, light and dark, with
 * _edge_font200 and _edge_narrow; empty_views_activity_log_draft the same for the empty log.
 * Ported from SettingsTilesSmokeScreenshotTest's way of starting the app's Koin module for a screen that reads its stores
 * and from Frontr's test of the same screen:
 * https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/test/java/com/frontr/app/screenshot/ActivityLogGutterDraftScreenshotTest.kt#ActivityLogGutterDraftScreenshotTest
 * not ported: the earlier draft's copy of the screen (the real screen is drawn now)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class ActivityLogGutterDraftScreenshotTest : ScreenshotBase() {

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    // The bar's height is measured after the first frame: frames are given before the picture.
    private fun settle() {
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        compose.waitForIdle()
    }

    private fun record() {
        val log = GlobalContext.get().get<RequestLog>()
        log.record(
            RequestLog.Entry(
                FIXED_NOW - 95_000, RequestLog.Kind.PAGE, "https://public.api.bsky.app/xrpc/app.bsky.feed.getAuthorFeed?actor=ada.bsky.social",
                httpStatus = 200, bodyBytes = 412_880, durationMillis = 2_140, outcome = "ok", detail = "25 posts read"
            )
        )
        log.record(
            RequestLog.Entry(
                FIXED_NOW - 62_000, RequestLog.Kind.PROFILE, "https://public.api.bsky.app/xrpc/app.bsky.actor.getProfile?actor=bram.example.com",
                httpStatus = 200, bodyBytes = 3_015, durationMillis = 870, outcome = "ok", detail = "avatar found, banner found"
            )
        )
        log.record(
            RequestLog.Entry(
                FIXED_NOW - 12_000, RequestLog.Kind.LIST, "https://public.api.bsky.app/xrpc/app.bsky.feed.getAuthorFeed?actor=cleo.bsky.social",
                httpStatus = 429, durationMillis = 310, outcome = "failed", detail = "Bluesky asked to slow down"
            )
        )
    }

    @Test
    fun gutter() {
        record()
        capture("activity_log_gutter_draft", interact = ::settle) { DebugLogScreen(onBack = {}) }
    }

    @Test
    fun gutterEdge() {
        record()
        captureEdge("activity_log_gutter_draft", interact = ::settle) { DebugLogScreen(onBack = {}) }
    }

    @Test
    fun empty() = capture("empty_views_activity_log_draft", interact = ::settle) { DebugLogScreen(onBack = {}) }

    @Test
    fun emptyEdge() = captureEdge("empty_views_activity_log_draft", interact = ::settle) { DebugLogScreen(onBack = {}) }
}
