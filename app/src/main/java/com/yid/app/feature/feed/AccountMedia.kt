package com.yid.app.feature.feed

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yid.app.core.media.rememberMediaSource
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.data.mute.MutedWord
import com.yid.app.ui.component.EmptyZone
import com.yid.app.ui.component.ErrorPanel
import com.yid.app.ui.component.FeedFooter
import com.yid.app.ui.component.ListFooter
import com.yid.app.ui.component.LoadingMark
import com.yid.app.ui.component.MediaGridCell
import com.yid.app.ui.component.MediaGridTile
import com.yid.app.ui.component.matchAllMuteWords
import com.yid.app.ui.component.mediaGrid
import com.yid.app.ui.component.rememberMediaPolicy
import com.yid.app.ui.icon.YidIcons

/**
 * One media of a post, with its place in it, for the account's grid (requests.md point 71).
 * https://raw.githubusercontent.com/Teskann/QuaX/master/lib/profile/media_grid/media_grid_items/media_grid_item.dart#MediaGridItem
 * not ported: toWidget (in app/src/main/java/com/yid/app/ui/component/MediaGrid.kt#MediaGridTile)
 */
internal class MediaGridItem(val post: Post, val mediaIndex: Int, val media: MediaItem) {
    val key: String get() = "${post.id} $mediaIndex"
}

/**
 * Every media of the posts read, in their order. A post labelled never reaches here (FeedRepository.loadMedia), and one
 * would be left out again, as a post folded on a muted word is until it is shown on the page.
 * https://raw.githubusercontent.com/Teskann/QuaX/master/lib/profile/media_grid/media_grid_items/media_grid_item.dart#mediaItemsFromChains
 */
internal fun mediaItemsFromChains(tweets: List<Post>, mutedWords: List<MutedWord>, revealed: Set<String>): List<MediaGridItem> {
    val out = mutableListOf<MediaGridItem>()
    for (tweet in tweets) {
        val medias = tweet.media
        if (medias.isEmpty() || tweet.neverShown) continue
        if (tweet.id !in revealed && matchAllMuteWords(tweet, mutedWords) != null) continue
        for (i in medias.indices) out.add(MediaGridItem(tweet, i, medias[i]))
    }
    return out
}

/**
 * The grid and what stands around it, items of the page's own list under its header: the mark of its first page, a
 * failure, its empty state, and the footer that reads the next page. No media while a page still waits (each one read so
 * far folded on a muted word) is not an empty account, the footer's button goes on.
 * https://raw.githubusercontent.com/Teskann/QuaX/master/lib/profile/media_grid/media_grid.dart#L61-L103
 * Each state is drawn as the profile's posts draw theirs:
 * https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/feed/FeedScreen.kt#FeedScreen
 * not ported: FeedScreen (in app/src/main/java/com/yid/app/feature/feed/FeedScreen.kt#FeedScreen)
 */
internal fun LazyListScope.pagedMediaGrid(
    state: MediaUiState,
    items: List<MediaGridItem>,
    columns: Int,
    modifier: Modifier,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    itemBuilder: @Composable (MediaGridItem) -> Unit
) {
    val loading = state.posts == null && state.error == null
    val canMore = state.canLoadMore
    if (loading) item(key = "media loading") {
        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { LoadingMark(size = 72.dp) }
    }
    state.error?.let {
        item(key = "media error") {
            ErrorPanel(
                modifier = (if (items.isEmpty()) Modifier.fillParentMaxHeight(0.5f) else Modifier).then(modifier).padding(vertical = 16.dp),
                error = it,
                onRetry = onRefresh
            )
        }
    }
    mediaGrid(items, columns, key = { it.key }, modifier = modifier, itemBuilder = itemBuilder)
    if (items.isEmpty() && !loading && state.error == null && !canMore) item(key = "no media") {
        EmptyZone(
            title = "No media yet",
            message = "Pull down to refresh",
            modifier = Modifier.fillParentMaxHeight(0.4f).then(modifier)
        )
    }
    if (state.posts != null) item(key = "footer") {
        ListFooter(
            footer = when {
                state.loadingMore -> FeedFooter.Loading
                canMore -> if (state.pagingFailed) FeedFooter.Retry else FeedFooter.More
                else -> FeedFooter.End
            },
            more = "Load older posts",
            failed = "Older posts did not load",
            onLoadMore = onLoadMore,
            modifier = modifier
        )
    }
}

/**
 * A cell of the grid by the card's own rule: the media of a post Bluesky warns about are not drawn, nor fetched. Their
 * cell leads to the post, where the card's pane has its Show.
 * https://raw.githubusercontent.com/Teskann/QuaX/master/lib/profile/media_grid/media_grid.dart#_MediaGridTile
 * not ported: _GifGridCell (platform: one player at a time in these lists)
 * https://github.com/bluesky-social/social-app/blob/main/src/components/moderation/ContentHider.tsx#ContentHider
 * not ported: ContentHider (in app/src/main/java/com/yid/app/ui/component/PostCard.kt#ContentHider)
 */
@Composable
internal fun AccountMediaTile(item: MediaGridItem, onTap: () -> Unit, onOpenPost: () -> Unit) {
    val media = item.media
    if (item.post.warned) {
        MediaGridCell(semanticLabel = "Sensitive, hidden", onClickLabel = "Open post", onTap = onOpenPost) {
            Icon(YidIcons.VisibilityOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val typeLabel = mediaTypeLabel(media)
    MediaGridTile(
        thumbnailUrl = rememberMediaSource(item.post.id, item.mediaIndex, media).preview,
        semanticLabel = media.altText ?: typeLabel ?: "Photo",
        typeLabel = typeLabel,
        held = rememberMediaPolicy().hold,
        onTap = onTap
    )
}

/** A film's or a GIF's kind, Bluesky giving no length; nothing on a photo. */
private fun mediaTypeLabel(media: MediaItem): String? = when (media.type) {
    MediaType.PHOTO -> null
    MediaType.GIF -> "GIF"
    MediaType.VIDEO -> "Video"
}
