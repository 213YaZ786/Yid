package com.yid.app.data.bsky

import com.yid.app.core.common.AppError
import com.yid.app.core.common.Outcome
import com.yid.app.core.debug.RequestLog
import com.yid.app.core.link.BskyLink
import com.yid.app.core.model.AccountPack
import com.yid.app.core.model.Actor
import com.yid.app.core.model.Conversation
import com.yid.app.core.model.Feed
import com.yid.app.core.model.QuotesPage
import com.yid.app.core.model.QuotesSort
import com.yid.app.core.model.ReplySort
import com.yid.app.core.network.ErrorMapper
import com.yid.app.core.network.HostThrottle
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.coroutines.cancellation.CancellationException

/**
 * Bluesky's public AppView, which answers logged out readers with the same
 * records the official app shows. Checked on 2026-09-28: profiles, author
 * feeds with real paging, threads and people search answer 200 without an
 * account. Post search does not (403), so Yiḍ only searches the posts it
 * has saved.
 *
 * One host, one throttle. The AppView is generous, but a Home refresh asks
 * for every followed account at once and politeness is cheaper than a ban.
 */
class BskyApi(
    private val client: HttpClient,
    private val throttle: HostThrottle,
    private val log: RequestLog
) {

    /**
     * An account's profile and a page of its posts, pinned post included on
     * the first page. [cursor] continues further back, and the page says
     * where the next one starts. [filter] is the server's own: a page of
     * [POSTS_WITH_MEDIA] reads no profile, the page it opens on has it.
     */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/lib/api/feed/author.ts#AuthorFeedAPI
    // not ported: fetch (in app/src/main/java/com/yid/app/data/bsky/BskyApi.kt#feed)
    // not ported: params (in app/src/main/java/com/yid/app/data/bsky/BskyApi.kt#feed)
    // not ported: _filter (in app/src/main/java/com/yid/app/data/bsky/BskyParser.kt#filter)
    // not ported: peekLatest (platform: no live new posts pill)
    suspend fun feed(actor: String, cursor: String? = null, filter: String = POSTS_AND_AUTHOR_THREADS): Outcome<Feed> {
        val includePins = filter == POSTS_AND_AUTHOR_THREADS
        // The profile only on the first page: a page further back only adds posts.
        val profile = if (cursor == null && includePins) {
            when (val read = get("app.bsky.actor.getProfile?actor=${enc(actor)}", RequestLog.Kind.PROFILE, actor)) {
                is Outcome.Success -> read.value
                is Outcome.Failure -> return read
            }
        } else {
            null
        }
        val path = buildString {
            append("app.bsky.feed.getAuthorFeed?actor=").append(enc(actor))
            append("&limit=").append(PAGE_SIZE)
            // Replies to others are conversations, not the account's timeline.
            // The rest of a thread the author wrote is (requests.md point 61).
            append("&filter=").append(filter)
            if (cursor != null) append("&cursor=").append(enc(cursor)) else if (includePins) append("&includePins=true")
        }
        return when (val page = get(path, if (profile != null) RequestLog.Kind.PROFILE else RequestLog.Kind.PAGE, actor)) {
            is Outcome.Success -> Outcome.Success(BskyParser.feed(profile, page.value, actor, System.currentTimeMillis(), filter))
            is Outcome.Failure -> page
        }
    }

    /**
     * The conversation around the post [anchor], from getPostThreadV2. That call is still "unspecced": when it alone
     * fails (an HTTP error, an answer of another shape), the older getPostThread answers in its place, without an order.
     * A dead network or a rate limit would refuse that one too, so it is not asked. [sort] asks for one order: the
     * request then stands or falls alone, since no other call knows one.
     */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/usePostThread/index.ts#usePostThread
    // not ported: usePostThread (in app/src/main/java/com/yid/app/data/bsky/BskyApi.kt#thread)
    // not ported: placeholderData (in app/src/main/java/com/yid/app/feature/post/PostDetailViewModel.kt#load)
    // not ported: mutator, additionalItemsQuery, getPostThreadOtherV2 (point 62)
    suspend fun thread(anchor: String, sort: ReplySort? = null): Outcome<Conversation> {
        val view = sort ?: ReplySort.TOP
        val below = LINEAR_VIEW_BELOW
        val branchingFactor = LINEAR_VIEW_BF
        val query = get(
            "app.bsky.unspecced.getPostThreadV2?anchor=${enc(anchor)}&above=true&below=$below&branchingFactor=$branchingFactor&sort=${view.query}",
            RequestLog.Kind.THREAD
        )
        val data = (query as? Outcome.Success)?.let { BskyParser.conversationV2(it.value, view) }
        if (data != null) {
            return if (data.main != null || data.signedInOnly) Outcome.Success(data) else Outcome.Failure(AppError.PostUnavailable(HOST, GONE))
        }
        val error = (query as? Outcome.Failure)?.error
        val enabled = error == null || error is AppError.ClientRefused || error is AppError.ServerError ||
            error is AppError.AccountNotFound || error is AppError.AccountUnavailable
        if (sort != null || !enabled) return Outcome.Failure(error ?: AppError.ServerError(HOST, 0))
        return when (val read = get("app.bsky.feed.getPostThread?uri=${enc(anchor)}&depth=$THREAD_DEPTH&parentHeight=$THREAD_PARENTS", RequestLog.Kind.THREAD)) {
            is Outcome.Success -> BskyParser.conversation(read.value)?.let { Outcome.Success(it) }
                ?: Outcome.Failure(AppError.PostUnavailable(HOST, GONE))
            is Outcome.Failure -> read
        }
    }

    /** People whose name or handle matches [query]. */
    suspend fun searchActors(query: String): Outcome<List<Actor>> =
        when (val read = get("app.bsky.actor.searchActors?q=${enc(query)}&limit=$SEARCH_SIZE", RequestLog.Kind.LIST)) {
            is Outcome.Success -> Outcome.Success(BskyParser.actors(read.value))
            is Outcome.Failure -> read
        }

    /**
     * A page of the posts that quote the post [resolvedUri], in the order [quoteSort]. The address must name its author
     * by DID, as every post id does: with a handle the service answers an empty list (checked 2026-12-24).
     */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/post-quotes.ts#L66-L73
    suspend fun quotes(resolvedUri: String, quoteSort: QuotesSort, cursor: String? = null): Outcome<QuotesPage> {
        val query = buildString {
            append("app.bsky.feed.getQuotes?uri=").append(enc(resolvedUri)).append("&limit=").append(PAGE_SIZE)
            append("&sort=").append(quoteSort.query)
            if (cursor != null) append("&cursor=").append(enc(cursor))
        }
        return when (val data = get(query, RequestLog.Kind.THREAD)) {
            is Outcome.Success -> BskyParser.selectPostQuotes(data.value)?.let { Outcome.Success(it) }
                ?: Outcome.Failure(AppError.ServerError(HOST, 0))
            is Outcome.Failure -> data
        }
    }

    /**
     * A starter pack or a list with its accounts, at most [STARTER_PACK_MAX_SIZE] of them, those the app never shows
     * left out and counted. A pack labelled, or of a creator labelled or asking for signed-in readers, comes back
     * without its accounts, which are then never asked for.
     */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/screens/StarterPack/StarterPackScreen.tsx#L133-L160
    suspend fun pack(link: BskyLink.Pack): Outcome<AccountPack> {
        val starterPack = when (link) {
            is BskyLink.StarterPack -> when (val read = get("app.bsky.graph.getStarterPack?starterPack=${enc(link.atUri)}", RequestLog.Kind.LIST)) {
                is Outcome.Success -> BskyParser.starterPack(read.value) ?: return Outcome.Failure(AppError.ServerError(HOST, 0))
                is Outcome.Failure -> return read
            }
            is BskyLink.AccountList -> null
        }
        if (starterPack != null && starterPack.neverShown) return Outcome.Success(starterPack)
        // The address of the list comes from the answer: it is asked for only when it names a list.
        val list = if (starterPack == null) link else BskyLink.packFromAtUri(starterPack.list) as? BskyLink.AccountList
            ?: return Outcome.Failure(AppError.ServerError(HOST, 0))
        val did = when (val resolved = resolveDid(list.name)) {
            is Outcome.Success -> resolved.value
            is Outcome.Failure -> return resolved
        }
        val members = when (val read = getAllListMembers(BskyLink.AccountList(did, list.rkey).atUri)) {
            is Outcome.Success -> read.value
            is Outcome.Failure -> return read
        }
        if (members.list.neverShown) return Outcome.Success(members.list)
        // The newest account of a list comes first: turned round, they stand in the order they were chosen.
        val accounts = members.items.filterNotNull().asReversed().distinctBy { it.handle.lowercase() }
        return Outcome.Success((starterPack ?: members.list).copy(accounts = accounts, leftOut = members.items.count { it == null }))
    }

    /** The DID of a handle, which getList needs: with a handle it answers an error of its own (checked 2026-12-24). */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/resolve-uri.ts#L26-L42
    private suspend fun resolveDid(didOrHandle: String): Outcome<String> {
        // Just return the did if it's already one
        if (didOrHandle.startsWith("did:")) return Outcome.Success(didOrHandle)
        return when (val data = get("com.atproto.identity.resolveHandle?handle=${enc(didOrHandle)}", RequestLog.Kind.LIST, didOrHandle)) {
            is Outcome.Success -> BskyParser.resolvedDid(data.value)?.let { Outcome.Success(it) }
                ?: Outcome.Failure(AppError.ServerError(HOST, 0))
            // A handle nobody has is refused as a bad request: its pack is gone with it.
            is Outcome.Failure -> if (data.error is AppError.ClientRefused) Outcome.Failure(AppError.AccountNotFound(didOrHandle)) else data
        }
    }

    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/list-members.ts#getAllListMembers
    // A cursor seen before is an error as there, and so is a list still going on after [MAX_LIST_PAGES] pages: an answer
    // from outside never chooses how many requests are made.
    private suspend fun getAllListMembers(uri: String): Outcome<BskyParser.ListMembers> {
        var cursor: String? = null
        var list: AccountPack? = null
        val listItems = mutableListOf<Actor?>()
        val seenCursors = HashSet<String>()
        do {
            val remaining = STARTER_PACK_MAX_SIZE - listItems.size
            val query = "app.bsky.graph.getList?list=${enc(uri)}&limit=${minOf(100, remaining)}" + cursor?.let { "&cursor=${enc(it)}" }.orEmpty()
            val res = when (val read = get(query, RequestLog.Kind.LIST)) {
                is Outcome.Success -> BskyParser.getListMembers(read.value, remaining) ?: return Outcome.Failure(AppError.ServerError(HOST, 0))
                is Outcome.Failure -> return read
            }
            val first = list ?: res.list.also { list = it }
            if (first.neverShown) return Outcome.Success(BskyParser.ListMembers(first, emptyList(), null))
            listItems += res.items
            cursor = res.cursor
            if (cursor != null && listItems.size < STARTER_PACK_MAX_SIZE && (!seenCursors.add(cursor) || seenCursors.size >= MAX_LIST_PAGES)) {
                return Outcome.Failure(AppError.ServerError(HOST, 0))
            }
        } while (cursor != null && listItems.size < STARTER_PACK_MAX_SIZE)
        return list?.let { Outcome.Success(BskyParser.ListMembers(it, listItems, null)) } ?: Outcome.Failure(AppError.ServerError(HOST, 0))
    }

    private suspend fun get(path: String, kind: RequestLog.Kind, handle: String? = null): Outcome<String> =
        withContext(Dispatchers.IO) {
            val url = "https://$HOST/xrpc/$path"
            if (!throttle.acquire(HOST)) {
                return@withContext Outcome.Failure(AppError.RateLimited(HOST, throttle.cooldownRemainingMs(HOST) / 1000))
            }
            val started = System.currentTimeMillis()
            try {
                val response = client.get(url)
                val body = response.bodyAsText()
                val status = response.status.value
                log.record(
                    kind = kind,
                    url = url,
                    outcome = if (status == 200) "ok" else "http $status",
                    httpStatus = status,
                    bodyBytes = body.length,
                    durationMillis = System.currentTimeMillis() - started
                )
                if (status == 429) throttle.penalise(HOST, response.headers["Retry-After"]?.toLongOrNull())
                ErrorMapper.fromStatus(HOST, status, response.headers["Retry-After"]?.toLongOrNull(), body, handle)
                    ?.let { Outcome.Failure(it) }
                    ?: Outcome.Success(body)
            } catch (failure: Throwable) {
                if (failure is CancellationException) throw failure
                log.record(kind, url, "transport failure", durationMillis = System.currentTimeMillis() - started, detail = failure.message)
                Outcome.Failure(ErrorMapper.fromThrowable(HOST, failure))
            }
        }

    private fun enc(value: String) = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    companion object {
        const val HOST = "public.api.bsky.app"

        /** getAuthorFeed's filters: a profile's posts, and the posts of its media grid. */
        const val POSTS_AND_AUTHOR_THREADS = "posts_and_author_threads"
        const val POSTS_WITH_MEDIA = "posts_with_media"
        private const val PAGE_SIZE = 30
        private const val SEARCH_SIZE = 12

        // The most accounts Bluesky puts in a starter pack, kept for a list too, and the pages they may come in.
        // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/list-members.ts#STARTER_PACK_MAX_SIZE
        private const val STARTER_PACK_MAX_SIZE = 150
        private const val MAX_LIST_PAGES = 10
        private const val GONE = "This post is gone or hidden from logged out readers"

        // Bluesky's linear view: ten levels under the post, one answer to each reply.
        // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/usePostThread/const.ts#LINEAR_VIEW_BELOW
        private const val LINEAR_VIEW_BELOW = 10
        private const val LINEAR_VIEW_BF = 1
        private const val THREAD_DEPTH = 3
        private const val THREAD_PARENTS = 10
    }
}
