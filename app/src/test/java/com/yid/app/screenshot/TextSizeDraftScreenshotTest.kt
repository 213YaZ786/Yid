package com.yid.app.screenshot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.model.LinkCard
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.di.appModule
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.BoldButton
import com.yid.app.ui.component.PostCard
import com.yid.app.ui.component.ZoneSurface
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * DRAFT for the user's yes (requests.md point 37), nothing of app/src/main changes: no small text anywhere. bodySmall
 * takes bodyMedium's size and line height, labelSmall and labelMedium labelLarge's, weights kept (Yiḍ's Type.kt keeps
 * Material's bodySmall and labelMedium at 12 sp and sets labelSmall at 11 sp). text_size_cards_now and _draft: a pinned
 * post (context line, a photo placeholder "Photo, tap to load", a video with its badge, counts) and a link post (host and
 * description); text_size_small_now and _draft: an Activity log entry and a Folders card, as DebugLogScreen and
 * FoldersScreen draw them. Each on phone and tablet, light and dark; the drafts also at 200 % text and 360 dp.
 * Ported from PostMarksYidDraftScreenshotTest (its Koin start, its fixed-clock posts, its Screen's column):
 * https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/screenshot/PostMarksYidDraftScreenshotTest.kt#PostMarksYidDraftScreenshotTest
 * Typography: https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Typography.kt#Typography
 * not ported: PostMarksYidDraftScreenshotTest's MarkedCard, withFacets and the check shapes (the marks are point 17's),
 * Typography's other members (its deprecated styles, the emphasized set, copy's unchanged parameters)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class TextSizeDraftScreenshotTest : ScreenshotBase() {

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private val now = FIXED_NOW

    // A pinned post: the context line, a photo and a video with their placeholders and badge, the counts.
    private val pinned = Post(
        id = "at://did:plc:textsize/app.bsky.feed.post/3ksize0001",
        authorHandle = "ada.bsky.social",
        authorName = "Ada Lindqvist",
        relatedHandle = "bram.example.com",
        isPinned = true,
        text = "Finished the first draft of the trail guide. Photos of the ridge come next week.",
        publishedAtMillis = now - 2 * 60 * 60 * 1000,
        permalink = "https://bsky.app/profile/ada.bsky.social/post/3ksize0001",
        media = listOf(
            MediaItem("https://cdn.bsky.app/img/feed_thumbnail/plain/did:plc:x/a@jpeg", "https://cdn.bsky.app/img/feed_fullsize/plain/did:plc:x/a@jpeg", MediaType.PHOTO),
            MediaItem("https://video.bsky.app/watch/did:plc:x/b/thumbnail.jpg", "https://video.bsky.app/watch/did:plc:x/b/playlist.m3u8", MediaType.VIDEO)
        ),
        stats = PostStats(replies = 12, reposts = 41, quotes = 3, likes = 930)
    )

    // A link post: the card with its host and its description.
    private val linked = Post(
        id = "at://did:plc:textsize/app.bsky.feed.post/3ksize0002",
        authorHandle = "bram.example.com",
        authorName = "Bram Okafor",
        text = "Release notes for the latest build",
        publishedAtMillis = now - 26 * 60 * 60 * 1000,
        permalink = "https://bsky.app/profile/bram.example.com/post/3ksize0002",
        card = LinkCard(
            title = "2026112800 release",
            description = "Security fixes, a new camera mode and the November patches.",
            destination = "grapheneos.org",
            imageUrl = null,
            url = "https://grapheneos.org/releases"
        ),
        stats = PostStats(replies = 4, reposts = 9, quotes = 1, likes = 210)
    )

    @Test
    fun cardsNow() = capture("text_size_cards_now") { Cards() }

    @Test
    fun cardsDraft() = capture("text_size_cards_draft") { Proposed { Cards() } }

    @Test
    fun cardsDraftEdge() = captureEdge("text_size_cards_draft") { Proposed { Cards() } }

    @Test
    fun smallNow() = capture("text_size_small_now") { Small() }

    @Test
    fun smallDraft() = capture("text_size_small_draft") { Proposed { Small() } }

    @Test
    fun smallDraftEdge() = captureEdge("text_size_small_draft") { Proposed { Small() } }

    // The scale with the three small styles raised: size and line height of the one above, weight kept.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Typography.kt#Typography
    @Composable
    private fun Proposed(content: @Composable () -> Unit) {
        val current: Typography = MaterialTheme.typography
        val proposed = current.copy(
            bodySmall = current.bodySmall.copy(fontSize = current.bodyMedium.fontSize, lineHeight = current.bodyMedium.lineHeight),
            labelMedium = current.labelMedium.copy(fontSize = current.labelLarge.fontSize, lineHeight = current.labelLarge.lineHeight),
            labelSmall = current.labelSmall.copy(fontSize = current.labelLarge.fontSize, lineHeight = current.labelLarge.lineHeight)
        )
        MaterialTheme(colorScheme = MaterialTheme.colorScheme, shapes = MaterialTheme.shapes, typography = proposed, content = content)
    }

    @Composable
    private fun Cards() {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = LocalReadableInset.current),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PostCard(post = pinned, onClick = {}, onOpenLink = {}, onDownload = {})
            PostCard(post = linked, onClick = {}, onOpenLink = {}, onDownload = {})
        }
    }

    // An Activity log entry and a Folders card, as DebugLogScreen and FoldersScreen draw them.
    @Composable
    private fun Small() {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp + LocalReadableInset.current),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ZoneSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = ShapeDefaults.Large,
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("12:00:48  PAGE  ok", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "https://public.api.bsky.app/xrpc/app.bsky.feed.getAuthorFeed",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "http 200, 2140ms, 412880 bytes",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("25 posts read", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
            ZoneSurface(shape = ShapeDefaults.ExtraLarge, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("News", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "3 accounts",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BoldButton(onClick = {}) { Text("Rename") }
                    BoldButton(onClick = {}) { Text("Open") }
                }
            }
        }
    }
}
