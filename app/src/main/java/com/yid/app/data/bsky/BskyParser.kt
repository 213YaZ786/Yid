package com.yid.app.data.bsky

import com.yid.app.core.link.BskyLink
import com.yid.app.core.model.Actor
import com.yid.app.core.model.ByteSlice
import com.yid.app.core.model.Conversation
import com.yid.app.core.model.Facet
import com.yid.app.core.model.FacetFeature
import com.yid.app.core.model.Feed
import com.yid.app.core.model.LinkCard
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostKind
import com.yid.app.core.model.PostStats
import com.yid.app.core.model.ProfileStats
import com.yid.app.core.model.AccountPack
import com.yid.app.core.model.QuotedPost
import com.yid.app.core.model.QuotesPage
import com.yid.app.core.model.ReplySort
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.text.BreakIterator
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Turns the public Bluesky API's JSON into Yiḍ's models. Pure, tested on
 * answers saved from public.api.bsky.app (September 2026).
 *
 * Nothing is scraped: the AppView answers structured records, the same ones
 * the official app reads. The only interpretation here is which embed shape
 * becomes a picture, a video, a link card or a quote.
 */
internal object BskyParser {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * A profile and one page of its posts, from getProfile and getAuthorFeed read with [filter]. Bluesky's _filter
     * looks at a page of posts_and_author_threads alone: the author's replies with a picture belong to the media grid.
     */
    fun feed(
        profileJson: String?,
        feedJson: String,
        actor: String,
        nowMillis: Long,
        filter: String = BskyApi.POSTS_AND_AUTHOR_THREADS
    ): Feed {
        val profile = profileJson?.let { obj(it) }
        val page = obj(feedJson) ?: JsonObject(emptyMap())
        val feed = page.array("feed").mapNotNull { it as? JsonObject }
        val posts = (if (filter == BskyApi.POSTS_AND_AUTHOR_THREADS) filter(feed, profile?.text("did")) else feed).mapNotNull(::feedItem)
        // The account's own labels: labelled, or asking for signed-in readers, nothing of it is shown (FeedRepository).
        val account = decideAccount(profile)
        return Feed(
            handle = profile?.text("handle") ?: actor,
            displayName = profile?.text("displayName").orEmpty(),
            posts = posts,
            fetchedFromHost = BskyApi.HOST,
            fetchedAtMillis = nowMillis,
            avatarUrl = profile?.text("avatar"),
            bio = profile?.text("description"),
            nextCursor = page.text("cursor"),
            bannerUrl = profile?.text("banner"),
            joined = profile?.text("createdAt")?.let(::joinedLabel),
            stats = profile?.let {
                ProfileStats(posts = it.long("postsCount"), following = it.long("followsCount"), followers = it.long("followersCount"))
            },
            verified = profile?.let(::isVerified),
            sensitive = account.sensitive,
            signedInOnly = account.signedInOnly
        )
    }

    /**
     * A page of posts and the author's own threads, without a reply to someone else: the server's filter leaves them
     * out, and one that came through anyway stops here. [actor] is the account's did, or null on a page further back,
     * read without the profile: a post's own author then stands for it.
     */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/lib/api/feed/author.ts#AuthorFeedAPI
    // not ported: params (in app/src/main/java/com/yid/app/data/bsky/BskyApi.kt#feed)
    // not ported: peekLatest (platform: no live new posts pill)
    // not ported: fetch (in app/src/main/java/com/yid/app/data/bsky/BskyApi.kt#feed)
    private fun filter(feed: List<JsonObject>, actor: String?): List<JsonObject> {
        val posts = HashMap<String, JsonObject>()
        feed.forEach { post -> post.obj("post")?.text("uri")?.let { uri -> posts.putIfAbsent(uri, post) } }
        return feed.filter { post ->
            val isReply = post.obj("reply") != null || post.obj("post")?.obj("record")?.obj("reply") != null
            val isRepost = post.obj("reason")?.text("\$type") == REASON_REPOST
            val isPin = post.obj("reason")?.text("\$type") == REASON_PIN
            !isReply || isRepost || isPin || isAuthorReplyChain(actor ?: post.obj("post")?.obj("author")?.text("did"), post, posts)
        }
    }

    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/lib/api/feed/author.ts#isAuthorReplyChain
    // Its walk up to the parent is a loop here: an answer from outside must not choose how deep a call goes. The first
    // post of the thread counts too, as feed-manip.ts's areSameAuthor has it.
    private fun isAuthorReplyChain(actor: String?, post: JsonObject, posts: Map<String, JsonObject>): Boolean {
        val seen = HashSet<String>()
        var current = post
        while (true) {
            // current post is by a different user (shouldn't happen)
            if (current.obj("post")?.obj("author")?.text("did") != actor) return false
            // reply parent, or the first post of the thread, is by a different user
            for (key in listOf("parent", "root")) {
                val author = replyAuthor(current, key)
                if (author != null && author != actor) return false
            }
            val replyParent = current.obj("reply")?.obj("parent")?.text("uri") ?: return true
            // A top-level post that matches the parent of the current post. None: the only record is the one checked above.
            val parentPost = posts[replyParent] ?: return true
            if (!seen.add(replyParent)) return true
            // Walk up to parent
            current = parentPost
        }
    }

    // The author named by areSameAuthor for one end of a reply, or the did of its address when the post itself is gone:
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/lib/api/feed-manip.ts#areSameAuthor
    private fun replyAuthor(post: JsonObject, key: String): String? {
        val parentAuthor = post.obj("reply")?.obj(key)?.obj("author")?.text("did")
        if (parentAuthor != null) return parentAuthor
        val uri = post.obj("reply")?.obj(key)?.text("uri") ?: post.obj("post")?.obj("record")?.obj("reply")?.obj(key)?.text("uri")
        return uri?.removePrefix("at://")?.substringBefore('/')?.takeIf { it.startsWith("did:") }
    }

    /**
     * A post with the posts it answers, its author's own thread and the replies in the order [sort], from
     * getPostThreadV2: a flat list whose depth is under 0 above the post, 0 for it and over 0 below. Null when the
     * answer has not that shape. A post gone or blocked has no main; one whose author asks for signed-in readers says so.
     */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/usePostThread/traversal.ts#sortAndAnnotateThreadItems
    // A flat list becomes the groups of a Conversation, in one pass over at most MAX_THREAD_ITEMS items.
    // not ported: buildThread (in app/src/main/java/com/yid/app/feature/post/PostDetailScreen.kt#PostPage)
    fun conversationV2(threadJson: String, sort: ReplySort): Conversation? {
        val data = obj(threadJson) ?: return null
        val all = (data["thread"] as? JsonArray ?: return null).mapNotNull { it as? JsonObject }
        val thread = all.take(MAX_THREAD_ITEMS)
        val anchor = thread.indexOfFirst { it.int("depth") == 0 }
        if (anchor < 0) return null
        val empty = Conversation(emptyList(), null, emptyList(), emptyList(), BskyApi.HOST, sort = sort)
        when (thread[anchor].obj("value")?.text("\$type")) {
            THREAD_ITEM_NO_UNAUTHENTICATED -> return empty.copy(signedInOnly = true)
            THREAD_ITEM_NOT_FOUND, THREAD_ITEM_BLOCKED -> return empty
        }
        val main = threadPost(thread[anchor]) ?: return null
        val author = authorDid(thread[anchor])
        val seen = hashSetOf(main.id)

        val ancestors = ArrayDeque<Post>()
        // Parents are ignored until we find the anchor post, then we walk _up_ from there, to the first one missing.
        for (pi in anchor - 1 downTo 0) {
            val parent = threadPost(thread[pi]) ?: break
            if (seen.add(parent.id)) ancestors.addFirst(parent)
        }

        val continuation = mutableListOf<Post>()
        val replies = mutableListOf<MutableList<Post>>()
        var moreReplies = all.size > thread.size || data.flag("hasOtherReplies") || thread[anchor].moreReplies()
        // The depth the last reply without a parent on screen stands at; 0 until there is one.
        var branchDepth = 0
        var i = anchor + 1
        while (i < thread.size) {
            val item = thread[i]
            val depth = item.int("depth") ?: 1
            val post = threadPost(item)
            val hidden = item.obj("value")?.flag("hiddenByThreadgate") == true
            if (post == null || hidden) {
                // Unavailable or hidden by the author: it goes with what answers it.
                if (hidden) moreReplies = true
                i = getBranch(thread, i, depth) + 1
                continue
            }
            if (item.moreReplies()) moreReplies = true
            if (seen.add(post.id)) {
                if (item.obj("value")?.flag("opThread") == true && authorDid(item) == author) {
                    continuation += post
                    branchDepth = 0
                } else if (branchDepth == 0 || depth <= branchDepth) {
                    replies += mutableListOf(post)
                    branchDepth = depth
                } else {
                    replies.last() += post
                }
            }
            i++
        }
        return empty.copy(ancestors = ancestors.toList(), main = main, continuation = continuation, replies = replies, moreReplies = moreReplies)
    }

    /** The post of a thread item, null when it is missing, blocked or kept for signed-in readers. */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/usePostThread/traversal.ts#sortAndAnnotateThreadItems
    private fun threadPost(item: JsonObject): Post? =
        item.obj("value")?.takeIf { it.text("\$type") == THREAD_ITEM_POST }?.obj("post")?.let(::postView)

    private fun authorDid(item: JsonObject): String? = item.obj("value")?.obj("post")?.obj("author")?.text("did")

    private fun JsonObject.moreReplies(): Boolean = (obj("value")?.int("moreReplies") ?: 0) > 0

    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/usePostThread/traversal.ts#getBranch
    /** The last index of the "branch" of a thread that starts at [branchStartIndex]: a parent and its children, not siblings. */
    private fun getBranch(thread: List<JsonObject>, branchStartIndex: Int, branchStartDepth: Int): Int {
        var end = branchStartIndex
        for (ci in branchStartIndex + 1 until thread.size) {
            val next = thread[ci]
            if ((next.int("depth") ?: 1) > branchStartDepth) end = ci else break
        }
        return end
    }

    /** A post with the posts it answers and the replies under it, from getPostThread. */
    fun conversation(threadJson: String): Conversation? {
        val thread = obj(threadJson)?.obj("thread") ?: return null
        if (thread.text("\$type") != THREAD_POST) return null
        val main = postView(thread.obj("post") ?: return null) ?: return null
        val ancestors = ArrayDeque<Post>()
        var parent = thread.obj("parent")
        while (parent != null && parent.text("\$type") == THREAD_POST) {
            parent.obj("post")?.let(::postView)?.let { ancestors.addFirst(it) }
            parent = parent.obj("parent")
        }
        val replies = thread.array("replies").mapNotNull { it as? JsonObject }
            .filter { it.text("\$type") == THREAD_POST }
        // The author answering themselves right under the post is the rest of
        // the post, as a thread reads, and goes before the other replies.
        val continuation = mutableListOf<Post>()
        var own = replies.firstOrNull { it.obj("post")?.obj("author")?.text("did") == thread.obj("post")?.obj("author")?.text("did") }
        while (own != null) {
            own.obj("post")?.let(::postView)?.let(continuation::add)
            val author = own.obj("post")?.obj("author")?.text("did")
            own = own.array("replies").mapNotNull { it as? JsonObject }
                .firstOrNull { it.text("\$type") == THREAD_POST && it.obj("post")?.obj("author")?.text("did") == author }
        }
        val continuationIds = continuation.map { it.id }.toSet()
        val chains = replies
            .filter { it.obj("post")?.text("uri") !in continuationIds }
            .map { reply ->
                // One reply and the first answer to it, the way a thread is
                // shown in small chains rather than as a full tree.
                buildList {
                    reply.obj("post")?.let(::postView)?.let(::add)
                    reply.array("replies").mapNotNull { it as? JsonObject }
                        .firstOrNull { it.text("\$type") == THREAD_POST }
                        ?.obj("post")?.let(::postView)?.let(::add)
                }
            }
            .filter { it.isNotEmpty() }
        return Conversation(
            ancestors = ancestors.toList(),
            main = main,
            continuation = continuation,
            replies = chains,
            host = BskyApi.HOST,
            // This call says nothing of what it leaves out: the way to the rest stays offered.
            moreReplies = true
        )
    }

    /** People found by searchActors: handle, name, avatar, bio. */
    fun actors(searchJson: String): List<Actor> =
        obj(searchJson)?.array("actors").orEmpty().mapNotNull { element ->
            val actor = element as? JsonObject ?: return@mapNotNull null
            val handle = actor.text("handle") ?: return@mapNotNull null
            val account = decideAccount(actor)
            Actor(
                handle = handle, displayName = actor.text("displayName"), avatarUrl = actor.text("avatar")?.let(::thumbnail),
                description = actor.text("description"), verified = isVerified(actor),
                sensitive = account.sensitive, signedInOnly = account.signedInOnly
            )
        }

    private fun feedItem(item: JsonObject): Post? {
        val post = postView(item.obj("post") ?: return null) ?: return null
        val reason = item.obj("reason")
        return when (reason?.text("\$type")) {
            REASON_REPOST -> post.copy(kind = PostKind.REPOST, relatedHandle = reason.obj("by")?.text("handle"))
            REASON_PIN -> post.copy(isPinned = true)
            // The feed names who a reply answers, the post record only links to it. A parent labelled, or of an author
            // labelled or asking for signed-in readers, is not named: the reply stays, its parent shows nothing.
            else -> if (post.kind == PostKind.REPLY) {
                val parent = item.obj("reply")?.obj("parent")
                val hidden = parent?.text("uri") != null && decidePost(parent).let { it.sensitive || it.signedInOnly }
                post.copy(relatedHandle = if (hidden) null else parent?.obj("author")?.text("handle"))
            } else {
                post
            }
        }
    }

    private fun postView(view: JsonObject): Post? {
        val uri = view.text("uri") ?: return null
        val author = view.obj("author") ?: return null
        val handle = author.text("handle") ?: return null
        val record = view.obj("record") ?: return null
        val embed = view.obj("embed")
        val quoted = quote(embed)
        val (text, links) = textAndLinks(record)
        // Its labels, its record's own and its author's (a repost's post keeps its own author, so its labels count).
        val moderation = decidePost(view)
        return Post(
            id = uri,
            authorHandle = handle,
            authorName = author.text("displayName")?.takeIf { it.isNotBlank() } ?: handle,
            avatarUrl = author.text("avatar")?.let(::thumbnail),
            text = text,
            links = links,
            publishedAtMillis = record.text("createdAt")?.let(::millis) ?: view.text("indexedAt")?.let(::millis) ?: 0L,
            permalink = BskyLink.webUrl(uri) ?: uri,
            kind = when {
                record.obj("reply") != null -> PostKind.REPLY
                quoted != null -> PostKind.QUOTE
                else -> PostKind.ORIGINAL
            },
            media = media(embed),
            quoted = quoted,
            card = card(embed),
            stats = PostStats(
                replies = view.int("replyCount"),
                reposts = view.int("repostCount"),
                quotes = view.int("quoteCount"),
                likes = view.int("likeCount")
            ),
            authorVerified = isVerified(author),
            facets = facets(record),
            sensitive = moderation.sensitive,
            warned = moderation.warned,
            signedInOnly = moderation.signedInOnly
        )
    }

    /**
     * The text as written, and the full addresses of its links. Bluesky
     * shortens a link in the text ("example.com/some/pa...") and keeps the
     * real address in a facet, which is exactly the pair the post text
     * renderer expects.
     */
    private fun textAndLinks(record: JsonObject): Pair<String, List<String>> {
        val text = record.text("text").orEmpty()
        val links = record.array("facets").mapNotNull { it as? JsonObject }
            .flatMap { it.array("features") }
            .mapNotNull { it as? JsonObject }
            .filter { it.text("\$type") == FACET_LINK }
            .mapNotNull { it.text("uri") }
            .distinct()
        return text to links
    }

    private fun media(embed: JsonObject?): List<MediaItem> = when (embed?.text("\$type")) {
        EMBED_IMAGES -> embed.array("images").mapNotNull { element ->
            val image = element as? JsonObject ?: return@mapNotNull null
            val full = image.text("fullsize") ?: return@mapNotNull null
            // https://raw.githubusercontent.com/bluesky-social/atproto/main/packages/api/lexicons/app/bsky/embed/images.json#alt
            // `alt` is required in images#view; an empty one says nothing, so it is null here.
            MediaItem(
                previewUrl = image.text("thumb") ?: full,
                downloadUrl = full,
                type = MediaType.PHOTO,
                altText = image.text("alt")?.takeIf { it.isNotBlank() }
            )
        }
        EMBED_VIDEO -> embed.text("playlist")?.let { playlist ->
            val type = if (embed.text("presentation") == "gif") MediaType.GIF else MediaType.VIDEO
            listOf(
                MediaItem(
                    previewUrl = embed.text("thumbnail") ?: playlist,
                    downloadUrl = playlist,
                    type = type,
                    altText = embed.text("alt")?.takeIf { it.isNotBlank() }
                )
            )
        }.orEmpty()
        // A gallery's pictures are the same list as images#view's, an item of another kind left out.
        // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/components/Post/Embed/ImageEmbed.tsx#L35-L45
        // https://raw.githubusercontent.com/bluesky-social/atproto/main/packages/api/lexicons/app/bsky/embed/gallery.json
        EMBED_GALLERY -> embed.array("items")
            .mapNotNull { it as? JsonObject }
            .filter { item -> item.text("\$type") == GALLERY_VIEW_IMAGE }
            .mapNotNull { item ->
                val fullsize = item.text("fullsize") ?: return@mapNotNull null
                MediaItem(
                    previewUrl = item.text("thumbnail") ?: fullsize,
                    downloadUrl = fullsize,
                    type = MediaType.PHOTO,
                    altText = item.text("alt")?.takeIf { it.isNotBlank() }
                )
            }
            .take(GALLERY_MAX_LENGTH)
        EMBED_RECORD_WITH_MEDIA -> media(embed.obj("media"))
        else -> emptyList()
    }

    private fun card(embed: JsonObject?): LinkCard? {
        val external = when (embed?.text("\$type")) {
            EMBED_EXTERNAL -> embed.obj("external")
            EMBED_RECORD_WITH_MEDIA -> embed.obj("media")?.takeIf { it.text("\$type") == EMBED_EXTERNAL }?.obj("external")
            else -> null
        } ?: return null
        val uri = external.text("uri") ?: return null
        val thumb = external.text("thumb")
        return LinkCard(
            title = external.text("title")?.takeIf { it.isNotBlank() } ?: uri,
            description = external.text("description")?.takeIf { it.isNotBlank() },
            destination = uri.substringAfter("://").substringBefore('/').removePrefix("www."),
            imageUrl = thumb,
            url = uri
        )
    }

    /**
     * The post a post quotes. A quote of a feed, a list or a post that is
     * gone or hidden from logged out readers carries no text to show, and is
     * left out rather than drawn as an empty box.
     */
    private fun quote(embed: JsonObject?): QuotedPost? {
        val holder = when (embed?.text("\$type")) {
            EMBED_RECORD -> embed.obj("record")
            EMBED_RECORD_WITH_MEDIA -> embed.obj("record")?.obj("record")
            else -> null
        } ?: return null
        if (holder.text("\$type") != VIEW_RECORD) return null
        val uri = holder.text("uri") ?: return null
        val author = holder.obj("author") ?: return null
        val handle = author.text("handle") ?: return null
        val moderation = decideQuotedPost(holder)
        // A quoted post labelled, or of an author labelled or asking for signed-in readers: nothing of it is kept, not
        // its name, text or address, and the card draws "Hidden post" in its place.
        if (moderation.sensitive || moderation.signedInOnly) {
            return QuotedPost(handle = "", name = "", text = "", permalink = "", sensitive = true)
        }
        return QuotedPost(
            handle = handle,
            name = author.text("displayName")?.takeIf { it.isNotBlank() } ?: handle,
            text = holder.obj("value")?.text("text").orEmpty(),
            permalink = BskyLink.webUrl(uri) ?: uri,
            warned = moderation.warned
        )
    }

    /**
     * The small version of an avatar. The API names the original, around 80 KB
     * for a picture drawn 40 dp wide on a card; the CDN serves a 5 KB one under
     * avatar_thumbnail (checked 2026-09-28). The profile header keeps the
     * original.
     */
    internal fun thumbnail(avatar: String): String = avatar.replace("/img/avatar/plain/", "/img/avatar_thumbnail/plain/")

    private fun millis(iso: String): Long? = runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()

    private fun joinedLabel(iso: String): String? = millis(iso)?.let {
        "Joined " + JOINED.format(Instant.ofEpochMilli(it))
    }

    /**
     * Whether a profile (a getProfile answer, a post's author or a search result) carries Bluesky's check: its
     * verification state, app.bsky.actor.defs#verificationState (https://github.com/bluesky-social/atproto/blob/main/packages/api/lexicons/app/bsky/actor/defs.json#verificationState),
     * reads "valid" as a verified user or as a trusted verifier, both with the one mark. "invalid", "none" and a missing
     * `verification` are not verified.
     * https://github.com/bluesky-social/social-app/blob/main/src/components/verification/index.ts#useSimpleVerificationState
     * not ported: useFullVerificationState (the viewer's own state, a reader has no account)
     * not ported: role, showBadge and the hideBadges preference (a verifier shows the same mark, there is no account preference)
     */
    internal fun isVerified(profile: JsonObject): Boolean {
        val verification = profile.obj("verification") ?: return false
        val verifiedStatus = verification.text("verifiedStatus")
        val trustedVerifierStatus = verification.text("trustedVerifierStatus")
        val isVerifiedUser = verifiedStatus == "valid" || verifiedStatus == "invalid"
        val isVerifierUser = trustedVerifierStatus == "valid" || trustedVerifierStatus == "invalid"
        return (isVerifiedUser && verifiedStatus == "valid") || (isVerifierUser && trustedVerifierStatus == "valid")
    }

    /**
     * The facets of a post record, app.bsky.richtext.facet#main (https://github.com/bluesky-social/atproto/blob/main/packages/api/lexicons/app/bsky/richtext/facet.json#main):
     * each one's index (byteStart, byteEnd) and its features, the mention, link and tag kinds; a feature of another kind
     * is left out and a facet with none is dropped. As RichText's constructor keeps them: the facets that are not
     * negative-length (facetFilter), sorted by where they start (facetSort). The indices stay UTF-8 byte offsets of the
     * text, as Bluesky keeps them: the slice is decoded by RichText.segments (feature/post/PostText.kt).
     * https://github.com/bluesky-social/atproto/blob/main/packages/api/src/rich-text/rich-text.ts#L157-L169
     * https://github.com/bluesky-social/atproto/blob/main/packages/api/src/rich-text/rich-text.ts#L379-L383
     * not ported: props.entities, entitiesToFacets and cleanNewlines (the deprecated entities and the sanitizing of
     * a text to be written, a reader only reads records the AppView already holds)
     */
    internal fun facets(record: JsonObject): List<Facet> {
        val facets = record.array("facets").mapNotNull { currFacet ->
            val facet = currFacet as? JsonObject ?: return@mapNotNull null
            val index = facet.obj("index") ?: return@mapNotNull null
            val byteStart = index.int("byteStart") ?: return@mapNotNull null
            val byteEnd = index.int("byteEnd") ?: return@mapNotNull null
            val features = facet.array("features").mapNotNull { feature ->
                val link = feature as? JsonObject ?: return@mapNotNull null
                when (link.text("\$type")) {
                    FACET_MENTION -> link.text("did")?.let { FacetFeature(did = it) }
                    FACET_LINK -> link.text("uri")?.let { FacetFeature(uri = it) }
                    FACET_TAG -> link.text("tag")?.let { FacetFeature(tag = it) }
                    else -> null
                }
            }
            if (features.isEmpty()) null else Facet(ByteSlice(byteStart, byteEnd), features)
        }
        return facets.filter(::facetFilter).sortedWith(::facetSort)
    }

    private fun facetSort(a: Facet, b: Facet) = a.index.byteStart - b.index.byteStart

    // Discard negative-length facets. Zero-length facets are valid.
    private fun facetFilter(facet: Facet) = facet.index.byteStart <= facet.index.byteEnd

    /**
     * com.atproto.label.defs#label as the parser keeps it: who set it ([src]), what it is on ([uri]), its value, and
     * whether it withdraws one.
     */
    internal class Label(val src: String, val uri: String, val `val`: String, val neg: Boolean)

    /** What a decision is told about the reader: social-app's DEFAULT_LOGGED_OUT_PREFERENCES for a reader with no account. */
    internal class ModerationPrefs(val adultContentEnabled: Boolean, val labels: Map<String, String>)

    internal class ModerationOpts(val userDid: String?, val prefs: ModerationPrefs)

    /**
     * What the labels on one subject (a post, its author, a quoted post, a profile) mean for a reader without an
     * account, as Bluesky's ModerationDecision.addLabel decides it. A label that leads to hide makes the subject
     * [sensitive], to warn [warned]; an 'unauthed' label (!no-unauthenticated), hidden for a reader without an account,
     * is kept apart as [signedInOnly] so the account's page can say why.
     */
    // Ported from https://github.com/bluesky-social/atproto/blob/main/packages/api/src/moderation/decision.ts#addLabel
    // (with setDid, the decision's did that tells a self-label).
    // not ported: the labeler lookup (opts.prefs.labelers, labeler.labels): a reader has no labeler subscriptions, and
    // every label the AppView serves counts, whoever its source, which is stricter than Bluesky's own app
    // not ported: CUSTOM_LABEL_VALUE_RE and opts.labelDefs (a labeler's own values need its definitions, read nowhere:
    // ignored as labels not understood), priority, the causes and their ModerationCause (only hide or warn is kept),
    // measureModerationBehaviorSeverity (it sets priority only), target (the whole post or account is hidden or
    // covered, whatever the target), setIsMe (no account, no "me"), ui, merge, downgrade and the other add methods
    // (addHidden, addMuted, addMutedWord, addBlocking and the rest: muted words fold a post in FoldedPost, a reader
    // has no hidden posts, blocks or mutes)
    // not ported: the label's exp (a label kept after its expiry hides more, never less, and the parser stays pure)
    internal class ModerationDecision {
        var did = ""
            private set
        var sensitive = false
            private set
        var warned = false
            private set
        var signedInOnly = false
            private set

        fun setDid(did: String) {
            this.did = did
        }

        fun addLabel(target: String, label: Label, opts: ModerationOpts) {
            // A negation withdraws the label (com.atproto.label.defs#label, neg): it does not count.
            if (label.neg) return
            // look up the label definition
            val labelDef = LABELS[label.`val`]
            if (labelDef == null) {
                // ignore labels we don't understand
                return
            }

            // look up the label preference
            val isSelf = label.src == this.did
            if (isSelf && labelDef.flags.contains("no-self")) {
                return // skip self-labels that aren't supported
            }

            // establish the label preference for interpretation
            var labelPref = labelDef.defaultSetting ?: "ignore"
            if (!labelDef.configurable) {
                labelPref = labelDef.defaultSetting ?: "hide"
            } else if (labelDef.flags.contains("adult") && !opts.prefs.adultContentEnabled) {
                labelPref = "hide"
            } else if (opts.prefs.labels[labelDef.identifier] != null) {
                labelPref = opts.prefs.labels.getValue(labelDef.identifier)
            }

            // ignore labels the user has asked to ignore
            if (labelPref == "ignore") {
                return
            }

            // ignore 'unauthed' labels when the user is authed
            if (labelDef.flags.contains("unauthed") && opts.userDid != null) {
                return
            }

            when {
                labelDef.flags.contains("unauthed") -> signedInOnly = true
                labelPref == "hide" -> sensitive = true
                labelPref == "warn" -> warned = true
            }
        }
    }

    /** One entry of labels.json: a label value Bluesky defines, how a client treats it, and its old names. */
    internal data class InterpretedLabelValueDefinition(
        val identifier: String,
        val configurable: Boolean,
        val defaultSetting: String?,
        val flags: List<String>,
        val severity: String,
        val blurs: String,
        val alias: List<String> = emptyList()
    )

    /** labels.json's entries, as https://github.com/bluesky-social/atproto/blob/main/packages/api/definitions/labels.json declares them. */
    private val labelsDef = listOf(
        InterpretedLabelValueDefinition(identifier = "!hide", configurable = false, defaultSetting = "hide", flags = listOf("no-override", "no-self"), severity = "alert", blurs = "content"),
        InterpretedLabelValueDefinition(identifier = "!warn", configurable = false, defaultSetting = "warn", flags = listOf("no-self"), severity = "none", blurs = "content"),
        InterpretedLabelValueDefinition(identifier = "!no-unauthenticated", configurable = false, defaultSetting = "hide", flags = listOf("no-override", "unauthed"), severity = "none", blurs = "content"),
        InterpretedLabelValueDefinition(identifier = "porn", configurable = true, defaultSetting = "hide", flags = listOf("adult"), severity = "none", blurs = "media"),
        InterpretedLabelValueDefinition(identifier = "sexual", configurable = true, defaultSetting = "warn", flags = listOf("adult"), severity = "none", blurs = "media"),
        InterpretedLabelValueDefinition(identifier = "nudity", configurable = true, defaultSetting = "ignore", flags = emptyList(), severity = "none", blurs = "media"),
        InterpretedLabelValueDefinition(identifier = "graphic-media", configurable = true, defaultSetting = "warn", flags = listOf("adult"), severity = "none", blurs = "media", alias = listOf("gore"))
    )

    /**
     * The label values by identifier, each alias under its own name with the same definition: what labels.js generates
     * into LABELS, here at class load.
     */
    // Ported from https://github.com/bluesky-social/atproto/blob/main/packages/api/scripts/code/labels.js#gen
    // not ported: labels (it writes the generated file), prettier and the comment of a deprecated alias (no file is
    // written), KnownLabelValue (a type), behaviors and locales (each label hides or covers the whole subject here, and
    // Yiḍ names a label nowhere)
    internal val LABELS: Map<String, InterpretedLabelValueDefinition> = run {
        val knownValues = LinkedHashSet<String>()
        val flattenedLabelDefs = mutableListOf<Pair<String, InterpretedLabelValueDefinition>>()
        for (label in labelsDef) {
            val aliases = label.alias
            knownValues.add(label.identifier)
            flattenedLabelDefs.add(label.identifier to label.copy(alias = emptyList()))
            for (alias in aliases) {
                knownValues.add(alias)
                flattenedLabelDefs.add(alias to label.copy(identifier = alias, alias = emptyList()))
            }
        }
        flattenedLabelDefs.toMap()
    }

    /** labels.js's DEFAULT_LABEL_SETTINGS: each configurable label's default. */
    private val DEFAULT_LABEL_SETTINGS: Map<String, String?> =
        labelsDef.filter { label -> label.configurable }.associate { label -> label.identifier to label.defaultSetting }

    /**
     * social-app's DEFAULT_LOGGED_OUT_LABEL_PREFERENCES (src/state/queries/preferences/const.ts): every key of
     * DEFAULT_LABEL_SETTINGS on hide, nudity included. A reader of Yiḍ has no account, so these are its preferences.
     */
    private val DEFAULT_LOGGED_OUT_LABEL_PREFERENCES: Map<String, String> = DEFAULT_LABEL_SETTINGS.mapValues { "hide" }

    /** social-app's DEFAULT_LOGGED_OUT_PREFERENCES moderationPrefs: adult content off, no viewer. */
    private val LOGGED_OUT_OPTS = ModerationOpts(
        userDid = null,
        prefs = ModerationPrefs(adultContentEnabled = false, labels = DEFAULT_LOGGED_OUT_LABEL_PREFERENCES)
    )

    /**
     * A post's labels and its author's, as one decision: the post (a postView) is [Post.sensitive], [Post.warned] or
     * [Post.signedInOnly] from it. Its quote is decided apart (decideQuotedPost), so a quote of a labelled post hides the
     * quote alone, as decidePost downgrades decideEmbed.
     */
    // Ported from https://github.com/bluesky-social/atproto/blob/main/packages/api/src/moderation/subjects/post.ts#decidePost
    // (with decideSubject, and decideQuotedPost for a quote: viewRecord's labels, its value's own labels and its author).
    // not ported: ModerationDecision.merge (one subject and its author fill one decision), decideEmbed's downgrade (the
    // quote is its own [QuotedPost.sensitive]), decideBlockedQuotedPost (a blocked quote is no viewRecord and is not
    // drawn), checkHiddenPost and matchAllMuteWords (no hidden posts without an account, muted words fold a post in
    // FoldedPost), setIsMe
    internal fun decidePost(subject: JsonObject, opts: ModerationOpts = LOGGED_OUT_OPTS): ModerationDecision =
        decideAccount(subject.obj("author"), decideSubject(subject, opts), opts)

    private fun decideSubject(subject: JsonObject, opts: ModerationOpts): ModerationDecision {
        val acc = ModerationDecision()
        val did = subject.obj("author")?.text("did").orEmpty()
        acc.setDid(did)
        val labels = labelsOf(subject) + selfLabelsOf(subject.obj("record"), did, subject.text("uri").orEmpty())
        for (label in labels) {
            acc.addLabel("content", label, opts)
        }
        return acc
    }

    /** A quoted post (embed.record#viewRecord): its labels, its record's own (under value) and its author's. */
    internal fun decideQuotedPost(subject: JsonObject, opts: ModerationOpts = LOGGED_OUT_OPTS): ModerationDecision {
        val acc = ModerationDecision()
        val did = subject.obj("author")?.text("did").orEmpty()
        acc.setDid(did)
        val labels = labelsOf(subject) + selfLabelsOf(subject.obj("value"), did, subject.text("uri").orEmpty())
        for (label in labels) {
            acc.addLabel("content", label, opts)
        }
        return decideAccount(subject.obj("author"), acc, opts)
    }

    /**
     * An account's labels as one decision: getProfile, searchActors, a post's author or a quoted post's author. Its
     * account labels and its profile labels both count, as decidePost merges decideAccount and decideProfile.
     */
    // Ported from https://github.com/bluesky-social/atproto/blob/main/packages/api/src/moderation/subjects/account.ts#decideAccount
    // (with filterAccountLabels, and decideProfile's filterProfileLabels from subjects/profile.ts, added to the same
    // decision: one subject, one did, so their merge is one list of labels).
    // not ported: setIsMe, the viewer's muted, mutedByList, blocking, blockingByList and blockedBy (a reader has no
    // account, the AppView sends no viewer state)
    internal fun decideAccount(subject: JsonObject?, acc: ModerationDecision = ModerationDecision(), opts: ModerationOpts = LOGGED_OUT_OPTS): ModerationDecision {
        if (subject == null) return acc
        subject.text("did")?.let(acc::setDid)
        for (label in filterAccountLabels(labelsOf(subject)) + filterProfileLabels(labelsOf(subject))) {
            acc.addLabel("account", label, opts)
        }
        return acc
    }

    private fun filterAccountLabels(labels: List<Label>): List<Label> =
        labels.filter { label -> !label.uri.endsWith("/app.bsky.actor.profile/self") || label.`val` == "!no-unauthenticated" }

    private fun filterProfileLabels(labels: List<Label>): List<Label> =
        labels.filter { label -> label.uri.endsWith("/app.bsky.actor.profile/self") }

    /** A view's labels[], each com.atproto.label.defs#label; one without src, uri or val is left out. */
    private fun labelsOf(view: JsonObject): List<Label> = view.array("labels").mapNotNull { element ->
        val label = element as? JsonObject ?: return@mapNotNull null
        Label(
            src = label.text("src") ?: return@mapNotNull null,
            uri = label.text("uri") ?: return@mapNotNull null,
            `val` = label.text("val") ?: return@mapNotNull null,
            neg = (label["neg"] as? JsonPrimitive)?.content == "true"
        )
    }

    /**
     * A record's own labels (com.atproto.label.defs#selfLabels, values[] of {val}): set by its author, on the record
     * itself, so their src is the author and their uri the record's.
     */
    private fun selfLabelsOf(record: JsonObject?, did: String, uri: String): List<Label> =
        record?.obj("labels")?.array("values").orEmpty().mapNotNull { element ->
            val value = (element as? JsonObject)?.text("val") ?: return@mapNotNull null
            Label(src = did, uri = uri, `val` = value, neg = false)
        }

    /** One page of the posts that quote a post, from getQuotes. Null when the answer has not that shape. */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/post-quotes.ts#selectPostQuotes
    // A quote its author's post was detached from no longer shows the post it quotes, so it is not one of its quotes.
    // removeDuplicateQuotes runs over every page read so far, in the page's own state.
    fun selectPostQuotes(quotesJson: String): QuotesPage? {
        val data = obj(quotesJson) ?: return null
        val page = data["posts"] as? JsonArray ?: return null
        val posts = page.take(MAX_QUOTES).mapNotNull { it as? JsonObject }.filter { post ->
            val embed = post.obj("embed")
            !(embed?.text("\$type") == EMBED_RECORD && embed.obj("record")?.text("\$type") == VIEW_DETACHED)
        }
        return QuotesPage(posts.mapNotNull(::postView), data.cursor())
    }

    /** A starter pack without its accounts, from getStarterPack. Null when it has no name or no list of accounts. */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/screens/StarterPack/StarterPackScreen.tsx#L150-L160
    fun starterPack(packJson: String): AccountPack? {
        val starterPack = obj(packJson)?.obj("starterPack") ?: return null
        val record = starterPack.obj("record") ?: return null
        val list = starterPack.obj("list")?.text("uri") ?: return null
        return accountPack(starterPack, record.text("name"), record.text("description"), list, record)
    }

    /** One page of a list, from getList: the list itself, its accounts in its own order, null for each one left out. */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/list-members.ts#getAllListMembers
    // not ported: getAllListMembers (platform: the walk over the pages is BskyApi's, a parser reads one)
    internal class ListMembers(val list: AccountPack, val items: List<Actor?>, val cursor: String?)

    fun getListMembers(listJson: String, remaining: Int): ListMembers? {
        val res = obj(listJson) ?: return null
        val list = res.obj("list") ?: return null
        val items = res["items"] as? JsonArray ?: return null
        val uri = list.text("uri") ?: return null
        val pack = accountPack(list, list.text("name"), list.text("description"), uri, null) ?: return null
        val listItems = items.take(remaining).map { p -> (p as? JsonObject)?.let(::listItem) }
        return ListMembers(pack, listItems, res.cursor())
    }

    /** The answer of resolveHandle, null when it holds no DID. */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/state/queries/resolve-uri.ts#L34-L42
    fun resolvedDid(resolveJson: String): String? =
        obj(resolveJson)?.text("did")?.takeIf { did -> did.startsWith("did:") && BskyLink.isActor(did) }

    /**
     * An account of a list, or null when it is not one to offer: labelled, asking for signed-in readers, out of the pack
     * by its own choice, a labeler and not a person, or without a handle that leads to it.
     */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/components/StarterPack/Main/ProfilesList.tsx#L54-L58
    private fun listItem(p: JsonObject): Actor? {
        val subject = p.obj("subject") ?: return null
        if (p.flag("subjectOptedOut") || subject.obj("associated")?.flag("labeler") == true) return null
        return actor(subject)?.takeUnless { it.sensitive || it.signedInOnly }
    }

    /** [actors] for one profile, its handle passing BskyLink's rule for one since it is stored and asked for again. */
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/data/bsky/BskyParser.kt#actors
    // not ported: actors (in app/src/main/java/com/yid/app/data/bsky/BskyParser.kt#actors)
    private fun actor(actor: JsonObject): Actor? {
        val handle = actor.text("handle") ?: return null
        if (handle == HANDLE_INVALID || handle.startsWith("did:") || !BskyLink.isActor(handle)) return null
        val account = decideAccount(actor)
        return Actor(
            handle = handle, displayName = actor.text("displayName")?.let { oneLine(it) }, avatarUrl = actor.text("avatar")?.let(::thumbnail),
            description = null, verified = isVerified(actor),
            sensitive = account.sensitive, signedInOnly = account.signedInOnly
        )
    }

    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/screens/StarterPack/StarterPackScreen.tsx#L397-L428
    private fun accountPack(starterPack: JsonObject, name: String?, description: String?, list: String, record: JsonObject?): AccountPack? {
        val title = name?.let { oneLine(it) } ?: return null
        val creator = starterPack.obj("creator")?.let(::actor)
        val richText = description?.trim()?.takeIf { it.isNotEmpty() }?.let { enforceLen(it, MAX_PACK_DESCRIPTION) }
        val moderation = decideUserList(starterPack, record)
        return AccountPack(
            displayName = title, creator = creator, bio = richText, list = list,
            sensitive = moderation.sensitive, signedInOnly = moderation.signedInOnly
        )
    }

    /** The labels on a list or a starter pack, its record's own, and its creator's, as one decision. */
    // https://raw.githubusercontent.com/bluesky-social/atproto/main/packages/api/src/moderation/subjects/user-list.ts#decideUserList
    // decideAccount above reads the creator's profile labels too, and setIsMe has no one to name: a reader has no account.
    private fun decideUserList(subject: JsonObject, record: JsonObject?, opts: ModerationOpts = LOGGED_OUT_OPTS): ModerationDecision {
        val acc = ModerationDecision()
        val creator = subject.obj("creator")
        val uri = subject.text("uri").orEmpty()
        val creatorDid = creator?.text("did") ?: uri.removePrefix("at://").substringBefore('/')
        acc.setDid(creatorDid)
        for (label in labelsOf(subject) + selfLabelsOf(record, creatorDid, uri)) {
            acc.addLabel("content", label, opts)
        }
        return decideAccount(creator, acc, opts)
    }

    private fun oneLine(str: String): String? = enforceLen(str.replace(BLANKS, " ").trim(), MAX_PACK_NAME).takeIf { it.isNotEmpty() }

    /** [str] cut at [len] characters as a reader counts them, so an emoji or an accent is never cut in two. */
    // https://raw.githubusercontent.com/bluesky-social/social-app/main/src/lib/strings/helpers.ts#enforceLen
    // Its ellipsis is never asked for here, so its two ends are not told apart.
    internal fun enforceLen(str: String, len: Int): String {
        if (str.length <= len) return str
        // One character on screen can hold many: the text looked at is capped too.
        val slice = str.take(len * 10)
        val boundary = BreakIterator.getCharacterInstance(Locale.ROOT)
        boundary.setText(slice)
        val end = boundary.next(len)
        return if (end == BreakIterator.DONE) slice else slice.substring(0, end)
    }

    private fun JsonObject.cursor(): String? = text("cursor")?.takeIf { it.length <= MAX_CURSOR }

    private fun obj(text: String): JsonObject? = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.array(key: String): List<JsonElement> = (this[key] as? JsonArray).orEmpty()
    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() }
    // https://raw.githubusercontent.com/Kotlin/kotlinx.serialization/master/formats/json/commonMain/src/kotlinx/serialization/json/JsonElement.kt#booleanOrNull
    private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.content?.toLongOrNull()
    private fun JsonObject.int(key: String): Int? = long(key)?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()

    private val JOINED = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH).withZone(ZoneOffset.UTC)

    private const val THREAD_POST = "app.bsky.feed.defs#threadViewPost"
    private const val THREAD_ITEM_POST = "app.bsky.unspecced.defs#threadItemPost"
    private const val THREAD_ITEM_NO_UNAUTHENTICATED = "app.bsky.unspecced.defs#threadItemNoUnauthenticated"
    private const val THREAD_ITEM_NOT_FOUND = "app.bsky.unspecced.defs#threadItemNotFound"
    private const val THREAD_ITEM_BLOCKED = "app.bsky.unspecced.defs#threadItemBlocked"

    /** The most items read from one thread: more than ten levels of the page's own requests hold, never a list without end. */
    private const val MAX_THREAD_ITEMS = 500
    /** The most posts read from one page of quotes, over the 30 asked for: never a list without end. */
    private const val MAX_QUOTES = 100

    /** Longer than any cursor the service gives: a longer one is not sent back. */
    private const val MAX_CURSOR = 2_048

    /** A pack's name on one line, and its description, no longer than Bluesky lets them be written. */
    private const val MAX_PACK_NAME = 64
    private const val MAX_PACK_DESCRIPTION = 300

    /** What a handle that no longer leads to its account reads as. */
    private const val HANDLE_INVALID = "handle.invalid"
    private val BLANKS = Regex("\\s+")
    private const val VIEW_DETACHED = "app.bsky.embed.record#viewDetached"
    private const val REASON_REPOST = "app.bsky.feed.defs#reasonRepost"
    private const val REASON_PIN = "app.bsky.feed.defs#reasonPin"
    private const val FACET_LINK = "app.bsky.richtext.facet#link"
    private const val FACET_MENTION = "app.bsky.richtext.facet#mention"
    private const val FACET_TAG = "app.bsky.richtext.facet#tag"
    private const val EMBED_IMAGES = "app.bsky.embed.images#view"
    private const val EMBED_GALLERY = "app.bsky.embed.gallery#view"
    private const val GALLERY_VIEW_IMAGE = "app.bsky.embed.gallery#viewImage"
    // The lexicon's maxLength of a gallery's items.
    private const val GALLERY_MAX_LENGTH = 20
    private const val EMBED_VIDEO = "app.bsky.embed.video#view"
    private const val EMBED_EXTERNAL = "app.bsky.embed.external#view"
    private const val EMBED_RECORD = "app.bsky.embed.record#view"
    private const val EMBED_RECORD_WITH_MEDIA = "app.bsky.embed.recordWithMedia#view"
    private const val VIEW_RECORD = "app.bsky.embed.record#viewRecord"
}
