package com.yid.app.core.media

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.link.NoPublicAddressException
import com.yid.app.core.link.PublicOnlyDns
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.net.InetAddress

/**
 * requests.md point 31: videos reach the internet only through the public-only DNS. The factory's client carries
 * PublicOnlyDns and its connection guard, and a playlist address whose host resolves to 10.0.0.1 is refused before any
 * byte is read: OkHttpDataSource's open() turns the failed lookup into an HttpDataSourceException
 * (https://raw.githubusercontent.com/androidx/media/release/libraries/datasource_okhttp/src/main/java/androidx/media3/datasource/okhttp/OkHttpDataSource.java#Factory)
 * and the cause is the filter's own refusal, as SMS's test of PublicOnlyDns has the system resolver answered by a stub.
 * not ported: OkHttpDataSource's own tests (the library's), the transfer listener and the cache-control cases; the
 * connection guard on a live socket (it needs a private peer to connect to, the lookup refusal comes first).
 */
@UnstableApi
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class VideoSourceTest {

    @Test
    fun clientResolvesThroughPublicOnlyDns() {
        val client = VideoSource().callFactory as OkHttpClient
        assertTrue(client.dns is PublicOnlyDns)
        assertTrue(client.networkInterceptors.isNotEmpty())
    }

    @Test
    fun aHostResolvingToAPrivateAddressIsRefusedBeforeAnyByte() {
        val privateDns = Dns { listOf(InetAddress.getByAddress("video.example", byteArrayOf(10, 0, 0, 1))) }
        val source = VideoSource(privateDns).createDataSource()
        try {
            source.open(DataSpec(android.net.Uri.parse("https://video.example/playlist.m3u8")))
            fail("a private address was opened")
        } catch (e: HttpDataSource.HttpDataSourceException) {
            var cause: Throwable? = e
            while (cause != null && cause !is NoPublicAddressException) cause = cause.cause
            assertTrue("refused for its address: $e", cause != null)
        }
    }
}
