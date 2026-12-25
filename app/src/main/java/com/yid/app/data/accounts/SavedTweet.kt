package com.yid.app.data.accounts

import com.yid.app.core.link.BskyLink
import com.yid.app.core.model.ByteSlice
import com.yid.app.core.model.Facet
import com.yid.app.core.model.FacetFeature
import com.yid.app.core.model.FollowedAccount
import com.yid.app.core.model.LinkCard
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.core.model.QuotedPost

/**
 * A liked or archived post as a backup holds it: Fritter's saved tweet, here the whole [Post] this app keeps.
 *
 * https://raw.githubusercontent.com/jonjomckay/fritter/master/lib/database/entities.dart#SavedTweet
 * not ported: toMap (in app/src/main/java/com/yid/app/data/accounts/SubscriptionCodec.kt#export)
 */
internal object SavedTweet {

    private const val MAX_TEXT = 100_000
    private const val MAX_NAME = 200
    private const val MAX_LINKS = 50
    private const val MAX_MEDIA = 20
    private const val TOMORROW = 86_400_000L

    /**
     * A post from a file, null when it cannot be one of Bluesky's or is labelled (such a post reaches no list). Its
     * link is made again from its id, every picture and film comes by https, every text has an end: nothing the file
     * says can open a file of the phone or a site in Bluesky's place.
     * https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/core/model/Post.kt#Post
     * not ported: mergedWith (in app/src/main/java/com/yid/app/core/model/Post.kt#Post)
     */
    fun checked(post: Post): Post? {
        val authorHandle = FollowedAccount.normalise(post.authorHandle) ?: return null
        val permalink = post.id.takeIf { it.startsWith("at://") }?.let(BskyLink::webUrl) ?: return null
        if (post.neverShown) return null
        return post.copy(
            authorHandle = authorHandle,
            authorName = post.authorName.take(MAX_NAME).ifBlank { authorHandle },
            avatarUrl = post.avatarUrl?.takeIf(::isHttps),
            text = post.text.take(MAX_TEXT),
            links = post.links.filter(::isWeb).take(MAX_LINKS),
            // Its author's app writes the date, so one ahead of time is a post all the same.
            publishedAtMillis = post.publishedAtMillis.coerceIn(0, System.currentTimeMillis() + TOMORROW),
            permalink = permalink,
            relatedHandle = post.relatedHandle?.let(FollowedAccount::normalise),
            media = checked(post.media),
            quoted = post.quoted?.let(::checked),
            card = post.card?.let(::checked),
            stats = post.stats?.let(::checked),
            facets = post.facets.take(MAX_LINKS).map(::checked).filter { it.features.isNotEmpty() }
        )
    }

    /** A quoted post Bluesky labels keeps its place, "Hidden post", and nothing else. */
    private fun checked(quoted: QuotedPost): QuotedPost? {
        if (quoted.sensitive) return QuotedPost(handle = "", name = "", text = "", permalink = "", sensitive = true)
        val handle = FollowedAccount.normalise(quoted.handle) ?: return null
        val permalink = (BskyLink.parse(quoted.permalink) as? BskyLink.Post)?.let { BskyLink.webUrl(it.atUri) } ?: return null
        return quoted.copy(handle = handle, name = quoted.name.take(MAX_NAME), text = quoted.text.take(MAX_TEXT), permalink = permalink)
    }

    private fun checked(card: LinkCard): LinkCard = card.copy(
        title = card.title.take(MAX_NAME),
        description = card.description?.take(MAX_TEXT),
        destination = card.destination?.take(MAX_NAME),
        imageUrl = card.imageUrl?.takeIf(::isHttps),
        url = card.url?.takeIf(::isWeb)
    )

    private fun checked(media: List<MediaItem>): List<MediaItem> =
        media.filter { isHttps(it.previewUrl) && isHttps(it.downloadUrl) }.take(MAX_MEDIA)
            .map { item -> item.copy(altText = item.altText?.take(MAX_TEXT)) }

    private fun checked(stats: PostStats): PostStats = PostStats(
        replies = stats.replies?.coerceAtLeast(0),
        reposts = stats.reposts?.coerceAtLeast(0),
        quotes = stats.quotes?.coerceAtLeast(0),
        likes = stats.likes?.coerceAtLeast(0)
    )

    /** Where it is in the text is checked again when it is drawn (PostText.kt's RichText). */
    private fun checked(facet: Facet): Facet = Facet(
        index = ByteSlice(facet.index.byteStart, facet.index.byteEnd),
        features = facet.features.take(MAX_MEDIA).filter { feature: FacetFeature ->
            (feature.uri == null || isWeb(feature.uri)) && (feature.did == null || BskyLink.isActor(feature.did)) &&
                (feature.tag == null || feature.tag.length <= MAX_NAME)
        }
    )

    private fun isHttps(url: String) = url.startsWith("https://")

    private fun isWeb(url: String) = isHttps(url) || url.startsWith("http://")
}
