package com.yid.app.ui.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// The footer's states, the profile's own, moved here with it.
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/feed/FeedScreen.kt#FeedFooter
internal enum class FeedFooter { Loading, Retry, More, End }

/**
 * The end of a list read from the network, shared by a profile and a post's replies: the mark while it reads, "Try
 * again" after a failure (under [failed], one line, when there is one), [more] when a page waits, nothing at the end.
 */
// Moved whole from the profile's own footer:
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/feed/FeedScreen.kt#FeedScreen
// The footer's states (mark, button, text) fade through one another: animateContentSize is the one animator of the
// height, so AnimatedContent's own size change snaps. The fades read the theme's expressive effects springs (Suite U19).
// not ported: FeedScreen (in app/src/main/java/com/yid/app/feature/feed/FeedScreen.kt#FeedScreen)
// not ported: SensitiveAccount (in app/src/main/java/com/yid/app/feature/feed/FeedScreen.kt#SensitiveAccount)
// not ported: simpleAnimatedContentSample, foo, bar, baz (platform: the sample's own demo functions)
@Composable
internal fun ListFooter(footer: FeedFooter, more: String, failed: String?, onLoadMore: () -> Unit, modifier: Modifier = Modifier) {
    val motionScheme = MaterialTheme.motionScheme
    Box(
        modifier = modifier.fillMaxWidth().animateContentSize(motionScheme.defaultSpatialSpec()).padding(vertical = if (footer == FeedFooter.End) 0.dp else 24.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = footer,
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/samples/src/main/java/androidx/compose/animation/samples/AnimatedContentSamples.kt#SimpleAnimatedContentSample
            transitionSpec = {
                (fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec()))
                    .using(SizeTransform(clip = false) { _, _ -> snap() })
            },
            label = "feedFooter"
        ) { shown ->
            when (shown) {
                FeedFooter.Loading -> LoadingMark(size = 28.dp)
                FeedFooter.Retry -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (failed != null) Text(
                        failed,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    BoldButton(onClick = onLoadMore) { Text("Try again") }
                }
                FeedFooter.More -> BoldButton(onClick = onLoadMore) {
                    Text(more)
                }
                // The end of a list says nothing (requests.md point 38).
                FeedFooter.End -> Spacer(Modifier.height(0.dp))
            }
        }
    }
}
