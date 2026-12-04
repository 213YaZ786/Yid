package com.yid.app.screenshot

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.debug.RequestLog
import com.yid.app.feature.debug.DebugLogContent
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Activity log of point 49 as the app draws it (DebugLogContent, the real page without its log and exporter):
 * "Activity log" bare and pinned, no arrow, the bar's Clear last of the page's first row in the error colour; empty, the
 * state alone and no Clear.
 * Drawn as Frontr's DebugLogScreenshotTest draws its page
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/DebugLogTopDraftScreenshotTest.kt#DebugLogTopDraftScreenshotTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class DebugLogScreenshotTest : ScreenshotBase() {

    private val entries = listOf(
        RequestLog.Entry(
            atMillis = FIXED_NOW - 120_000, kind = RequestLog.Kind.PROFILE,
            url = "https://public.api.bsky.app/xrpc/app.bsky.actor.getProfile?actor=trail.example.com",
            httpStatus = 200, bodyBytes = 2_431, durationMillis = 212, outcome = "ok"
        ),
        RequestLog.Entry(
            atMillis = FIXED_NOW - 90_000, kind = RequestLog.Kind.PAGE,
            url = "https://public.api.bsky.app/xrpc/app.bsky.feed.getAuthorFeed?actor=trail.example.com&filter=posts_no_replies",
            httpStatus = 200, bodyBytes = 48_022, durationMillis = 388, outcome = "30 posts"
        ),
        RequestLog.Entry(
            atMillis = FIXED_NOW - 30_000, kind = RequestLog.Kind.THREAD,
            url = "https://public.api.bsky.app/xrpc/app.bsky.feed.getPostThread?uri=at://did:plc:abc/app.bsky.feed.post/main",
            httpStatus = 502, durationMillis = 1_204, outcome = "failed", detail = "ServerError(host=public.api.bsky.app, status=502)"
        )
    )

    @Composable
    private fun Log(shown: List<RequestLog.Entry>) {
        DebugLogContent(
            entries = shown,
            snackbar = remember { SnackbarHostState() },
            onCopy = {},
            onSave = {},
            onClear = {}
        )
    }

    @Test
    fun withEntries() {
        capture("debug_log_entries") { Log(entries) }
        captureEdge("debug_log_entries") { Log(entries) }
    }

    // Point 53: a long log, drawn once scrolled by a swipe under a 48 dp status bar (ScreenshotBase's
    // statusBarThenSwipe, after the post page's `scrolled`).
    // Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostPageScreenshotTest.kt#scrolled
    private val manyEntries = entries + (1..20).map { n ->
        RequestLog.Entry(
            atMillis = FIXED_NOW - 20_000 + n * 500L, kind = RequestLog.Kind.PROFILE,
            url = "https://public.api.bsky.app/xrpc/app.bsky.actor.getProfile?actor=reader$n.example.org",
            httpStatus = 200, bodyBytes = 2_000 + n, durationMillis = 200L + n, outcome = "ok"
        )
    }

    @Test
    fun scrolled() = capture("debug_log_scrolled", interact = ::statusBarThenSwipe, phoneOnly = true) { Log(manyEntries) }

    @Test
    fun empty() {
        capture("debug_log_empty") { Log(emptyList()) }
        captureEdge("debug_log_empty") { Log(emptyList()) }
    }
}
