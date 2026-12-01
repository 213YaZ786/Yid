package com.yid.app.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.model.PostStats
import com.yid.app.feature.post.StatsLine
import com.yid.app.ui.component.BoldButton
import com.yid.app.ui.component.compactCount
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * DRAFT for requests.md point 28, nothing of app/src/main changes: the counts of an open post.
 * counts_post_now is today's block of feature/post/PostDetailScreen.kt (date line, divider, StatsLine, divider, the actions
 * row), counts_post_draft has no divider and StatsLine as a FlowRow of one item per count (number bold, word beside it,
 * singular for 1, never cut), counts_post_draft_ones the draft with every count at 1.
 * https://github.com/bluesky-social/social-app/blob/main/src/screens/PostThread/components/ThreadItemAnchor.tsx#ThreadItemAnchor
 * not ported: ThreadItemAnchor's avatar, name, text, embeds, view count, bookmark count, post controls, translation and
 * moderation, its border line (the draft has none), its Plural macro (the real build uses plurals), the hiding of a zero count
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class CountsDraftScreenshotTest : ScreenshotBase() {

    // replyCount, repostCount, quoteCount, likeCount
    private val manyCounts = listOf(12, 340, 5, 2400)
    private val onesCounts = listOf(1, 1, 1, 1)

    @Test
    fun now() = capture("counts_post_now") { Block(draft = false, counts = manyCounts) }

    @Test
    fun draft() = capture("counts_post_draft") { Block(draft = true, counts = manyCounts) }

    @Test
    fun draftEdge() = captureEdge("counts_post_draft") { Block(draft = true, counts = manyCounts) }

    @Test
    fun draftOnes() = capture("counts_post_draft_ones") { Block(draft = true, counts = onesCounts) }

    // PostDetailScreen's column: 12 dp between its blocks, the date line, the counts, the actions row.
    @Composable
    private fun Block(draft: Boolean, counts: List<Int>) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Nov 24, 2026, 9:41 PM",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (draft) {
                StatsLine(PostStats(counts[0], counts[1], counts[2], counts[3]))
            } else {
                HorizontalDivider()
                StatsLine(counts)
                HorizontalDivider()
            }
            Actions()
        }
    }

    // PostDetailScreen's StatsLine as today: fixed words joined in one Text.
    @Composable
    private fun StatsLine(counts: List<Int>) {
        val words = listOf("replies", "reposts", "quotes", "likes")
        Text(
            counts.indices.joinToString("   ") { "${compactCount(counts[it])} ${words[it]}" },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }

    // The actions row as the screen draws it.
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Actions() {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BoldButton(onClick = {}, filled = true) { Text("Open on Bluesky") }
            BoldButton(onClick = {}) { Text("Share") }
            BoldButton(onClick = {}) { Text("Copy link") }
        }
    }
}
