package com.yid.app.core.network

import com.yid.app.core.common.AppError
import com.yid.app.core.common.ErrorPresentation
import com.yid.app.core.common.present
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * ErrorMapper.fromStatus and fromThrowable, then what present() shows: never the host, the status code, a number of
 * seconds, an exception's text or a handle that may be a host, and at most one short line without a final period.
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/core/network/ErrorMapperTest.kt#ErrorMapperTest
 * not ported: Frontr's PageNotFound and PageUnavailable cases (Yiḍ's mapper keeps AccountNotFound and
 * AccountUnavailable for a call with no handle, and present() names no account at all).
 */
class ErrorMapperTest {

    private val host = "public.api.bsky.app"

    private fun assertNothingTechnical(shown: ErrorPresentation, code: Int) {
        val words = shown.headline + " " + shown.explanation
        assertFalse(words, "bsky.app" in words)
        assertFalse(words, "bsky.social" in words)
        assertFalse(words, code.toString() in words)
        assertFalse(words, "second" in words.lowercase())
        assertFalse(words, "Exception" in words)
        assertFalse(words, "activity log" in words.lowercase())
        assertFalse(words, words.trimEnd().endsWith("."))
    }

    @Test
    fun `a usable answer is no error`() {
        assertNull(ErrorMapper.fromStatus(host, 200, null))
        assertNull(ErrorMapper.fromStatus(host, 204, null, handle = "anna.example.com"))
    }

    @Test
    fun `an account gone is named as an account, never by its handle or the host`() {
        listOf(404, 410).forEach { code ->
            listOf("anna.example.com", null).forEach { handle ->
                val error = ErrorMapper.fromStatus(host, code, null, handle = handle)
                assertEquals(AppError.AccountNotFound(handle ?: host), error)
                val shown = error!!.present()
                assertEquals("This account is not there", shown.headline)
                assertNothingTechnical(shown, code)
                assertFalse(shown.headline, "anna" in shown.headline + shown.explanation)
            }
        }
        val fromBody = ErrorMapper.fromStatus(host, 400, null, body = "{\"message\":\"Profile not found\"}", handle = "anna.example.com")
        assertEquals(AppError.AccountNotFound("anna.example.com"), fromBody)
    }

    @Test
    fun `a suspended account keeps the service's reason out of the reader's words`() {
        val error = ErrorMapper.fromStatus(host, 400, null, body = "{\"error\":\"AccountTakedown\"}", handle = "anna.example.com")
        assertEquals(AppError.AccountUnavailable("anna.example.com", "This account is suspended or deactivated"), error)
        val shown = error!!.present()
        assertEquals("This account can't be shown", shown.headline)
        assertEquals("", shown.explanation)
        assertNothingTechnical(shown, 400)
    }

    @Test
    fun `other refusals stay the service's, with nothing technical shown`() {
        val rate = ErrorMapper.fromStatus(host, 429, 30, handle = "anna.example.com")
        assertEquals(AppError.RateLimited(host, 30), rate)
        assertEquals("Asked to slow down", rate!!.present().headline)
        assertNothingTechnical(rate.present(), 30)
        val server = ErrorMapper.fromStatus(host, 503, null)
        assertEquals(AppError.ServerError(host, 503), server)
        assertEquals("Bluesky is having trouble", server!!.present().headline)
        assertNothingTechnical(server.present(), 503)
        val refused = ErrorMapper.fromStatus(host, 403, null)
        assertEquals(AppError.ClientRefused(host, 403), refused)
        assertEquals("Bluesky refused the request", refused!!.present().headline)
        assertNothingTechnical(refused.present(), 403)
    }

    @Test
    fun `an exception's text never reaches the reader`() {
        listOf(
            java.net.UnknownHostException("public.api.bsky.app: no address"),
            javax.net.ssl.SSLException("public.api.bsky.app certificate expired"),
            java.net.SocketTimeoutException("timeout after 20 seconds"),
            java.net.ConnectException("public.api.bsky.app refused"),
            IllegalStateException("Exception at offset 7")
        ).forEach { thrown ->
            val shown = ErrorMapper.fromThrowable(host, thrown).present()
            assertNothingTechnical(shown, 7)
            assertFalse(shown.headline, thrown.message!! in shown.headline + shown.explanation)
        }
    }

    @Test
    fun `every case is a title and at most one short line`() {
        listOf(
            AppError.Offline to "You are offline",
            AppError.DnsFailure(host) to "Can't reach Bluesky",
            AppError.TlsFailure(host, "handshake failed") to "The connection is not secure",
            AppError.Timeout(host, 20_000) to "Bluesky is slow to answer",
            AppError.ClientRefused(host, 400) to "Bluesky refused the request",
            AppError.RateLimited(host, null) to "Asked to slow down",
            AppError.ServerError(host, 502) to "Bluesky is having trouble",
            AppError.AccountNotFound(host) to "This account is not there",
            AppError.AccountUnavailable("anna.example.com", "This account is suspended or deactivated") to "This account can't be shown",
            AppError.PostUnavailable(host, "This post is gone or hidden from logged out readers") to "This post can't be shown",
            AppError.StorageFailure("ENOSPC") to "Saved posts couldn't be used",
            AppError.Unknown("NullPointerException: x") to "Something unexpected happened"
        ).forEach { (error, headline) ->
            val shown = error.present()
            assertEquals(headline, shown.headline)
            assertNothingTechnical(shown, 20)
            assertFalse(shown.explanation, ". " in shown.headline + shown.explanation)
            assertFalse(shown.explanation, "ENOSPC" in shown.explanation || "hidden" in shown.explanation || "suspended" in shown.explanation)
        }
    }
}
