package com.yid.app.core.media

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.yid.app.core.link.PublicOnlyDns
import okhttp3.Call
import okhttp3.Dns
import okhttp3.OkHttpClient

/**
 * Where a video's playlist and segments are read from: the data source factory of OkHttpDataSource on a [callFactory] that
 * resolves hosts through PublicOnlyDns and connects only to the public answer it checked (its connectionGuard as a network
 * interceptor), so a post's video address never reaches this phone or the home network. Media3's own DefaultHttpDataSource
 * resolves hosts itself, so the player takes this factory (SafePlayer.build's dataSourceFactory). Built once in the Koin
 * module; createDataSource gives each player's source, as OkHttpDataSource.Factory's does.
 *
 * https://raw.githubusercontent.com/androidx/media/release/libraries/datasource_okhttp/src/main/java/androidx/media3/datasource/okhttp/OkHttpDataSource.java#Factory
 * not ported: setUserAgent and userAgent (the client sends OkHttp's own agent, no app name leaves with a read)
 * not ported: setContentTypePredicate and contentTypePredicate (every content type is played, the player's extractors judge it)
 * not ported: setCacheControl, setDefaultRequestProperties, setTransferListener (the library's own, none is set here)
 */
@androidx.annotation.OptIn(UnstableApi::class)
class VideoSource(delegate: Dns = Dns.SYSTEM) : DataSource.Factory {

    // The delegate is the system's resolver; a test hands another to see a private answer refused.
    val callFactory: Call.Factory = OkHttpClient.Builder()
        .dns(PublicOnlyDns(delegate))
        .addNetworkInterceptor(PublicOnlyDns.connectionGuard())
        .build()

    private val factory = OkHttpDataSource.Factory(callFactory)

    override fun createDataSource(): DataSource = factory.createDataSource()
}
