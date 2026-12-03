package com.yid.app.core.media

import com.yid.app.core.debug.RequestLog
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.core.network.ConnectivityMonitor
import com.yid.app.data.settings.AutoDownload
import com.yid.app.data.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Saves the media of posts that have just arrived, without being asked, so
 * they can be read with no network.
 *
 * Into the app's own folder through [OfflineMedia], never into Downloads: the
 * point is offline reading, not filling the reader's drawer.
 *
 * A video is saved with its still (its cover), so the post shows its picture offline too.
 * https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/core/media/AutoMediaDownloader.kt#AutoMediaDownloader
 * not ported: the catch-up pass (catchUp, Want, autoDownloadCandidates, dropDownloaded, episodeSpaceLeft, deviceCharging,
 * powerAllows: AntennaPod's second pass over the stored posts, with SaveAttempts, FeedCache and the power gate it needs;
 * requests.md point 25 asks for the still and the profile's queue only, so the older pages' media waits for it)
 * not ported: allows (Yiḍ's consider keeps its own inline test of the mode, AutoDownload.OFF, UNMETERED and ANY)
 * not ported: VideoSources and the context, cache, clock and attempts parameters (LinkedIn's signed addresses)
 *
 * Driven by a refresh of Home or of a profile, an older page of a profile, and by nothing else. There is no service, no
 * scheduled job and no work manager task behind this: with the app off screen
 * nothing downloads, which is the app's own rule and is stated here so the
 * next reader of this file does not go looking for the missing worker.
 *
 * What it saves is bounded three ways. A watermark, so only what is newer
 * than the moment the option was switched on is ever considered and the
 * stored backlog is never dumped into Downloads. A cap per pass, so one
 * refresh after a week away does not queue a thousand files at once, the rest
 * following on later refreshes. And the network rule the reader chose.
 */
class AutoMediaDownloader(
    private val downloader: MediaDownloader,
    private val store: OfflineMedia,
    private val settings: SettingsStore,
    private val connectivity: ConnectivityMonitor,
    private val log: RequestLog,
    private val notice: MediaSavingNotice
) {

    /**
     * Returns how many files were queued, for the log. [posts] is the whole
     * timeline, newest first, exactly as the repository returns it.
     */
    suspend fun consider(posts: List<Post>): Int = withContext(Dispatchers.Main) {
        val current = settings.current
        val mode = current.autoDownloadMedia
        if (mode == AutoDownload.OFF) return@withContext 0
        // DownloadManager finishes in its own time, so the files the last
        // pass queued are only on disk now. Re-read before deciding anything.
        store.refresh()
        if (mode == AutoDownload.UNMETERED && connectivity.metered.value) {
            note("skipped", "Wi-Fi only and this network is metered")
            return@withContext 0
        }

        val since = current.autoDownloadedUntilMillis
        val fresh = selectFresh(posts, since, MAX_POSTS_PER_PASS)
        if (fresh.isEmpty()) {
            note(
                "nothing to save",
                "mode: $mode | posts seen: ${posts.size}" +
                    " | with media: ${posts.count { it.media.isNotEmpty() }}" +
                    " | watermark: ${if (since == 0L) "first pass" else since.toString()}"
            )
            return@withContext 0
        }

        val ids = mutableListOf<Long>()
        fresh.forEach { post ->
            post.media.forEachIndexed { index, item -> queue(post, index, item, ids) }
        }
        val queued = ids.size
        // Returns at once: the batch outlives this call, and the timeline must
        // not wait for the files to land before it shows what it read.
        notice.track(ids)
        val watermark = fresh.maxOf { it.publishedAtMillis }
        settings.update { it.copy(autoDownloadedUntilMillis = watermark) }
        note(
            "queued $queued files",
            "mode: $mode | posts: ${fresh.size}" +
                " | oldest: ${fresh.first().id} | newest: ${fresh.last().id}" +
                " | watermark now: $watermark"
        )
        queued
    }

    /**
     * The still of a video, then the video itself, each when it is not on disk yet.
     * https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/core/media/AutoMediaDownloader.kt#queue
     * The still is fetched with the item's previewUrl as its address, so [MediaDownloader.cache] takes the item
     * with that address in place of the video's.
     * not ported: the metered flag of cache and the names list (SaveAttempts, point 25 does not ask for it)
     * not ported: addressOf (LinkedIn's profile page names a video without its address, a Bluesky video always has its playlist)
     */
    private suspend fun queue(post: Post, index: Int, item: MediaItem, ids: MutableList<Long>) {
        if (item.type != MediaType.PHOTO && item.previewUrl.isNotBlank()) {
            val still = store.stillFor(post.id, post.authorHandle, index, item)
            downloader.cache(still, item.copy(downloadUrl = item.previewUrl))?.let { ids += it }
        }
        val target = store.fileFor(post.id, post.authorHandle, index, item)
        downloader.cache(target, item)?.let { ids += it }
    }

    /**
     * Every pass says what it did, including the passes that did nothing.
     * "It does not download" is otherwise unanswerable from the device, and
     * the reasons it can do nothing are all invisible: wrong network, nothing
     * newer than the watermark, no media on what arrived.
     */
    private fun note(outcome: String, detail: String) = log.record(
        kind = RequestLog.Kind.MEDIA,
        url = "auto-download",
        outcome = outcome,
        detail = detail
    )

    companion object {
        /** One refresh after a long absence should not queue the whole gap. */
        const val MAX_POSTS_PER_PASS = 25

        /**
         * The posts of [posts] whose media is still to save, oldest first and
         * at most [max] of them.
         *
         * Oldest first so that a capped pass leaves the newest for the next
         * one and the watermark can move to exactly what was handled. Newest
         * first would strand the middle of the gap forever. A pin rides at the
         * top of a timeline whatever its age, so it is never something that
         * arrived and is skipped.
         *
         * [since] of zero is the first pass after the option was switched on.
         * It takes the newest [max] instead of the oldest, so switching the
         * option on saves what is on screen now rather than nothing at all
         * until the next post happens to be published. Stamping the watermark
         * with the current instant, which is what this used to do, meant the
         * reader turned the option on, pulled to refresh, and correctly got
         * nothing, which reads exactly like a broken feature.
         *
         * A watermark newer than every post is read as a first pass too. A
         * real pass can only leave the watermark on a post it handled, so it
         * is never ahead of the feed. Ahead means it came from the clock,
         * which is the stamp the version before this one wrote, and a reader
         * updating from it would otherwise keep getting nothing with no way
         * to tell why short of switching the option off and on again.
         */
        internal fun selectFresh(posts: List<Post>, since: Long, max: Int): List<Post> {
            // A !warn post's media waits for the reader's Show, a labelled post's is never fetched (FeedRepository
            // leaves it out before it gets here; this is the downloader's own guard).
            val candidates = posts.filter { !it.isPinned && it.media.isNotEmpty() && !it.warned && !it.neverShown }
            val newest = candidates.maxOfOrNull { it.publishedAtMillis } ?: return emptyList()
            if (since == 0L || since > newest) {
                return candidates.sortedByDescending { it.publishedAtMillis }
                    .take(max)
                    .sortedBy { it.publishedAtMillis }
            }
            return candidates
                .filter { it.publishedAtMillis > since }
                .sortedBy { it.publishedAtMillis }
                .take(max)
        }
    }
}
