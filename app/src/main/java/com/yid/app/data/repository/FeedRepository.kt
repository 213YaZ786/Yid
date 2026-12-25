package com.yid.app.data.repository

import com.yid.app.core.common.Outcome
import com.yid.app.core.media.OfflineMedia
import com.yid.app.core.link.BskyLink
import com.yid.app.core.model.AccountPack
import com.yid.app.core.model.Conversation
import com.yid.app.core.model.Feed
import com.yid.app.core.model.QuotesPage
import com.yid.app.core.model.QuotesSort
import com.yid.app.core.model.ReplySort
import com.yid.app.data.bsky.BskyApi
import com.yid.app.data.marks.PostMarks
import com.yid.app.data.read.ReadMarks

/**
 * Where an account's posts and a post's conversation come from. One source:
 * Bluesky's public API, which pages back through history for real, so there
 * is no choice of server to make and no fallback to try.
 */
class FeedRepository(
    private val api: BskyApi,
    private val marks: ReadMarks,
    private val postMarks: PostMarks,
    private val offline: OfflineMedia
) {

    /**
     * Every page and refresh of Home and of a profile comes through here, so
     * what was published before the previous visit is marked read as it
     * arrives: an older page or a profile read again shows no NewDot. A folder
     * switch reads from disk and never reaches this. LinkedOut calls
     * markReadIfOld in its TimelineViewModel after the same two reads:
     * https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/timeline/TimelineViewModel.kt
     * What Bluesky labels sensitive, or asks for signed-in readers, never leaves this function (leaveOutSensitive).
     */
    // not ported: refresh, showFolder, reconcile, followedKeys, onFolders, filedIn, loadMore, fetch (LinkedOut's
    // TimelineViewModel is cited for markReadIfOld alone: these are its screen's work, Yiḍ's TimelineViewModel has its own)
    suspend fun loadFeed(handle: String, cursor: String? = null): Outcome<Feed> =
        leaveOutSensitive(api.feed(handle, cursor)).also { outcome ->
            if (outcome is Outcome.Success) {
                marks.markReadIfOld(outcome.value.posts.map { it.id to it.publishedAtMillis })
                forgetLeftOut(outcome.value.leftOut, if (outcome.value.neverShown) outcome.value.handle else null)
            }
        }

    // Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/data/repository/FeedRepository.kt#FeedRepository
    // (its leaveOutSensitive, Feed.leftOut and loadConversation's empty answer), for Bluesky's labels as BskyParser's
    // ModerationDecision reads them, and a blur with noOverride as
    // https://github.com/bluesky-social/social-app/blob/main/src/components/moderation/ContentHider.tsx#ContentHider
    // has it: content no tap can show. It never leaves this repository, so no list, Coil, the player, a save or a
    // notification ever sees it. There is no setting to show it.
    // not ported: readFeed, followOn, spelling, EXTRA_PAGES (Reddit's paging: Bluesky's cursor pages for real)
    // not ported: loadMoreComments (a Bluesky thread arrives whole)
    // not ported: ContentHider, labelName, ModerationDetailsDialog (the !warn pane is PostCard's ContentHider; a
    // labelled post has nothing to explain)
    /**
     * A feed read, without what is labelled. An account labelled, or asking for signed-in readers, comes back marked,
     * with no post, avatar, banner, bio, counts or further page, so its page says so alone and nothing of it is drawn.
     * A post labelled, or of an author labelled or asking for signed-in readers (a repost's post keeps its own author),
     * is left out, and its id rides along ([Feed.leftOut]) so FeedCache.append drops a copy stored before the label
     * was read.
     */
    private fun leaveOutSensitive(outcome: Outcome<Feed>): Outcome<Feed> {
        if (outcome !is Outcome.Success) return outcome
        val feed = outcome.value
        if (feed.neverShown) {
            return Outcome.Success(
                feed.copy(
                    posts = emptyList(), nextCursor = null, avatarUrl = null, bannerUrl = null, bio = null, stats = null,
                    joined = null, verified = null, leftOut = feed.posts.mapTo(HashSet()) { it.id }
                )
            )
        }
        val blur = feed.posts.filter { it.neverShown }.mapTo(HashSet()) { it.id }
        if (blur.isEmpty()) return outcome
        return Outcome.Success(feed.copy(posts = feed.posts.filterNot { it.id in blur }, leftOut = blur))
    }

    /**
     * Liked and Archived keep their own copy of each post, and the media saved for offline reading its own files:
     * a copy made before a label was read goes with the stored one ([leftOut]), and every copy of an account
     * labelled ([account]). Frontr leaves these copies; they would show in Liked, Archived and Saved media.
     */
    private suspend fun forgetLeftOut(leftOut: Set<String>, account: String?) {
        if (leftOut.isEmpty() && account == null) return
        fun gone(id: String, author: String) = id in leftOut || (account != null && author.equals(account, ignoreCase = true))
        val current = postMarks.marks.value
        current.liked.filter { gone(it.id, it.authorHandle) }.forEach(postMarks::toggleLike)
        current.archived.filter { gone(it.id, it.authorHandle) }.forEach(postMarks::toggleArchive)
        offline.entries().filter { gone(it.postId, it.handle) }.forEach { offline.delete(it.file) }
    }

    /**
     * A page of the posts that quote [atUri], in the order [sort]. Never cached, as a conversation. A quote labelled, or of
     * an author labelled or asking for signed-in readers, is left out as leaveOutSensitive does, its stored copies too.
     */
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/data/repository/FeedRepository.kt#leaveOutSensitive
    // not ported: leaveOutSensitive (in app/src/main/java/com/yid/app/data/repository/FeedRepository.kt#leaveOutSensitive)
    suspend fun loadQuotes(atUri: String, sort: QuotesSort, cursor: String? = null): Outcome<QuotesPage> {
        val outcome = api.quotes(atUri, sort, cursor)
        if (outcome !is Outcome.Success) return outcome
        val feed = outcome.value
        val blur = feed.posts.filter { it.neverShown }.mapTo(HashSet()) { it.id }
        if (blur.isEmpty()) return outcome
        forgetLeftOut(blur, null)
        return Outcome.Success(feed.copy(posts = feed.posts.filterNot { it.id in blur }))
    }

    /**
     * A page of the posts of [handle] that carry a media, for its grid. Never cached, so the posts kept stay the ones of
     * its page: what is labelled is left out as loadFeed leaves it out, its stored copies too.
     */
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/data/repository/FeedRepository.kt#loadFeed
    suspend fun loadMedia(handle: String, cursor: String? = null): Outcome<Feed> =
        leaveOutSensitive(api.feed(handle, cursor, BskyApi.POSTS_WITH_MEDIA)).also { outcome ->
            if (outcome is Outcome.Success) forgetLeftOut(outcome.value.leftOut, null)
        }

    /**
     * A starter pack or a list with the accounts it offers. Never cached: whoever made it changes it when they like. One
     * labelled, or of a creator labelled or asking for signed-in readers, comes back marked, without a word or a name.
     */
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/data/repository/FeedRepository.kt#leaveOutSensitive
    suspend fun loadPack(link: BskyLink.Pack): Outcome<AccountPack> {
        val outcome = api.pack(link)
        if (outcome !is Outcome.Success) return outcome
        val feed = outcome.value
        if (feed.neverShown) return Outcome.Success(feed.copy(displayName = "", creator = null, bio = null, accounts = emptyList(), leftOut = 0))
        return outcome
    }

    /**
     * A post's conversation. Never cached: replies change all the time. A post labelled, or of an author labelled or
     * asking for signed-in readers, comes back as an empty conversation that says why ([Conversation.sensitive],
     * [Conversation.signedInOnly]): no post, reply or address of its media reaches the screen. In a conversation shown,
     * every post labelled so is left out, the posts around it stay.
     */
    suspend fun loadConversation(atUri: String, sort: ReplySort? = null): Outcome<Conversation> {
        val outcome = api.thread(atUri, sort)
        if (outcome !is Outcome.Success) return outcome
        val conversation = outcome.value
        val main = conversation.main
        // The answer holds no post at all: only its address names the copies to forget.
        if (main == null && conversation.signedInOnly) {
            forgetLeftOut(setOf(atUri), null)
            return outcome
        }
        if (main != null && main.neverShown) {
            forgetLeftOut(setOf(main.id), null)
            return Outcome.Success(
                Conversation(
                    ancestors = emptyList(), main = null, continuation = emptyList(), replies = emptyList(),
                    host = conversation.host, sensitive = main.sensitive, signedInOnly = !main.sensitive && main.signedInOnly
                )
            )
        }
        return Outcome.Success(
            conversation.copy(
                ancestors = conversation.ancestors.filterNot { it.neverShown },
                continuation = conversation.continuation.filterNot { it.neverShown },
                replies = conversation.replies.map { chain -> chain.filterNot { it.neverShown } }.filter { it.isNotEmpty() }
            )
        )
    }
}
