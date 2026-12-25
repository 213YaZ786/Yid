package com.yid.app.data.repository

import com.yid.app.core.model.FollowedAccount
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostKind

private typealias FeedTunerFn = (slices: List<Post>) -> List<Post>

/**
 * What one followed account shows on Home, its folders and in notifications, after the reader hid its reposts or its
 * quotes (requests.md point 64). The cache and the account's own page keep every post, so a choice undone shows them
 * again without a request.
 */
// Bluesky's FeedTuner, its tuners as they are, over a Post: a post of ours is a slice of one item.
// https://raw.githubusercontent.com/bluesky-social/social-app/main/src/lib/api/feed-manip.ts#FeedTuner
// not ported: removeReplies (in app/src/main/java/com/yid/app/data/bsky/BskyParser.kt#isAuthorReplyChain)
// not ported: removeOrphans, removeMutedThreads, dedupThreads, followedRepliesOnly, preferredLangOnly (point 64)
class FeedTuner(private val tunerFns: List<FeedTunerFn>) {

    // Bluesky's tune then drops the keys it has seen: here the same id twice is settled when the accounts are merged,
    // TimelineRepository's merge.
    fun tune(feed: List<Post>): List<Post> {
        var slices = feed
        // run the custom tuners
        for (tunerFn in tunerFns) slices = tunerFn(slices)
        return slices
    }

    companion object {
        fun removeReposts(slices: List<Post>): List<Post> = slices.filterNot { slice -> slice.isRepost }

        fun removeQuotePosts(slices: List<Post>): List<Post> = slices.filterNot { slice -> slice.isQuotePost }

        /** The tuners the account [handle] asks for, among the [followed] ones. None when it hides nothing. */
        fun of(followed: List<FollowedAccount>, handle: String): FeedTuner {
            val account = followed.firstOrNull { it.handle.equals(handle, ignoreCase = true) }
            val tunerFns = mutableListOf<FeedTunerFn>()
            if (account?.hideReposts == true) tunerFns += ::removeReposts
            if (account?.hideQuotes == true) tunerFns += ::removeQuotePosts
            return FeedTuner(tunerFns)
        }
    }
}

private val Post.isRepost: Boolean get() = kind == PostKind.REPOST
private val Post.isQuotePost: Boolean get() = quoted != null
