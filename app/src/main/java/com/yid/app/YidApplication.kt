package com.yid.app

import com.yid.app.core.security.SafeCoilDecoder
import coil3.SingletonImageLoader
import coil3.ImageLoader
import android.app.Application
import com.yid.app.core.media.OfflineMedia
import com.yid.app.data.cache.FeedCache
import com.yid.app.data.read.ReadMarks
import com.yid.app.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.core.qualifier.named
import com.yid.app.di.appModule
import com.yid.app.sync.SyncWorker
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.logger.Level

class YidApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // The isolated picture decoder is a process of this app with no
        // rights at all: nothing of the app starts there.
        if (android.os.Process.isIsolated()) return
        // The links kit's catalogs (ClearURLs rules, public suffixes) from the assets, for LinkCleaner and the link sheet.
        com.yid.app.core.link.ClearUrls.attach(this)
        // The saves that finished while the app was not running get their post address in the media store.
        kotlin.concurrent.thread(name = "save-origin") { com.yid.app.core.media.SaveOrigin.settle(this) }
        // Every picture decoded in the isolated decoder, never in the app.
        SingletonImageLoader.setSafe { context ->
            // The network side first, pictures capped in bytes before the decoder.
            ImageLoader.Builder(context).components {
                add(SafeCoilDecoder.network())
                add(SafeCoilDecoder.Factory(context))
            }.build()
        }
        startKoin {
            androidLogger(if (BuildConfig.DEBUG) Level.DEBUG else Level.NONE)
            androidContext(this@YidApplication)
            modules(appModule)
        }

        // WorkManager survives reboots, but re-applying on launch keeps the
        // schedule honest after an app update or a settings change made while
        // the worker was cancelled.
        val koin = org.koin.core.context.GlobalContext.get()
        // Before any activity reads the cache: done once, on the main thread, so Home's first read can never see a
        // post stored before the labels were read. Later starts only read the flag.
        if (!koin.get<SettingsStore>().current.storedPostsSwept) {
            kotlinx.coroutines.runBlocking { sweepStoredPosts(koin.get(), koin.get()) }
        }
        // Old posts go at launch, not only when their account is next fetched,
        // and their saved media goes with them. One retention, one sweep.
        koin.get<CoroutineScope>(named("appScope")).launch {
            val cache = koin.get<FeedCache>()
            cache.applyRetention()
            val kept = cache.storedPostIds()
            koin.get<OfflineMedia>().keepOnly(kept)
            // What was published before the previous visit is not new.
            // Without this a reader coming back after a week would face a
            // dot on two hundred posts they had already seen.
            val marks = koin.get<ReadMarks>()
            marks.load()
            marks.markReadBeforeLastVisit(cache.storedPostTimes())
        }

        val settings = koin.get<SettingsStore>()
        if (settings.current.backgroundSync) {
            SyncWorker.schedule(
                this,
                settings.current.syncIntervalMinutes,
                settings.current.syncOnWifiOnly
            )
        }
    }

    companion object {
        // Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/FrontrApplication.kt#sweepStoredPosts
        // (cache.clear(), then the store's update of a flag, as its setters write theirs).
        // not ported: FrontrApplication's onCreate and its other start work (Yiḍ's own above).
        /**
         * Once per install: every stored post goes (FeedCache.clear), then the flag is set, so a post kept by a
         * version that did not read Bluesky's labels is never shown; the next read stores posts with their labels.
         * Liked and Archived (marks.json) and the read marks keep their own files.
         */
        internal suspend fun sweepStoredPosts(store: SettingsStore, cache: FeedCache) {
            if (store.current.storedPostsSwept) return
            cache.clear()
            store.update { it.copy(storedPostsSwept = true) }
        }
    }
}
