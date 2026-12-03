package com.yid.app.screenshot

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.common.AppError
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.ErrorPanel
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every failure of point 48 on the real ErrorPanel (EmptyZone, Try again when trying again helps): the headline in the
 * reader's words, at most one short line, never a host, a code or seconds. One picture set per kind of AppError.
 * As Frontr's error pictures draw its ErrorPanel
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/ErrorPanel.kt#ErrorPanel
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class ErrorPanelScreenshotTest : ScreenshotBase() {

    private val host = "public.api.bsky.app"

    private fun panel(name: String, error: AppError) {
        val body: @androidx.compose.runtime.Composable () -> Unit = {
            Box(Modifier.fillMaxSize().padding(horizontal = LocalReadableInset.current), contentAlignment = Alignment.Center) {
                ErrorPanel(error = error, onRetry = {})
            }
        }
        capture("error_$name", body = body)
        captureEdge("error_$name", body = body)
    }

    @Test
    fun offline() = panel("offline", AppError.Offline)

    @Test
    fun dns() = panel("dns", AppError.DnsFailure(host))

    @Test
    fun tls() = panel("tls", AppError.TlsFailure(host, "handshake failed"))

    @Test
    fun timeout() = panel("timeout", AppError.Timeout(host, 20_000))

    @Test
    fun refused() = panel("refused", AppError.ClientRefused(host, 403))

    @Test
    fun rateLimited() = panel("rate_limited", AppError.RateLimited(host, 30))

    @Test
    fun server() = panel("server", AppError.ServerError(host, 503))

    @Test
    fun accountNotFound() = panel("account_not_found", AppError.AccountNotFound("anna.example.com"))

    @Test
    fun accountUnavailable() = panel("account_unavailable", AppError.AccountUnavailable("anna.example.com", "This account is suspended or deactivated"))

    @Test
    fun postUnavailable() = panel("post_unavailable", AppError.PostUnavailable(host, "This post is gone or hidden from logged out readers"))

    @Test
    fun storage() = panel("storage", AppError.StorageFailure("ENOSPC"))

    @Test
    fun unknown() = panel("unknown", AppError.Unknown("NullPointerException: x"))
}
