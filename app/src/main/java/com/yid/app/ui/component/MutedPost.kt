package com.yid.app.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yid.app.core.model.Post
import com.yid.app.data.mute.MutedWord
import com.yid.app.data.mute.mutedWordIn

/**
 * The muted word a post holds, or null: its text and facets' tags ("#tag", so mutedWordIn's tag rule finds them), its
 * images' alt (a gallery's too: both are the post's media), its quote's text, then its quote's author, its link card,
 * its links and its author, the first matches winning (the idea of PostHider, which folds on this match). Moved from
 * Home so every list reads the same fields.
 * https://raw.githubusercontent.com/bluesky-social/atproto/main/packages/api/src/moderation/subjects/post.ts#matchAllMuteWords
 * Bluesky also passes the languages and the actor, which mutedWordIn does not take, and looks into the quoted post's
 * own embeds, which a QuotedPost does not hold.
 */
internal fun matchAllMuteWords(subject: Post, mutedWords: List<MutedWord>): String? {
    if (mutedWords.isEmpty()) return null

    fun matches(text: String?): String? = text?.let { mutedWordIn(mutedWords, listOf(it)) }

    val postAuthor = subject.authorHandle
    val facets = subject.facets.flatMap { facet -> facet.features.mapNotNull { feature -> feature.tag?.let { "#$it" } } }
    // post text, with its tags as the text of one more field
    mutedWordIn(mutedWords, listOf(subject.text) + facets)?.let { return it }

    // post images
    for (image in subject.media) matches(image.altText)?.let { return it }

    // quote post
    val embed = subject.quoted
    if (embed != null) {
        matches(embed.text)?.let { return it }
        matches(embed.handle + " " + embed.name)?.let { return it }
    }

    // link card
    val external = subject.card
    if (external != null) matches(external.title + " " + external.description.orEmpty())?.let { return it }

    for (link in subject.links) matches(link)?.let { return it }
    return matches(postAuthor + " " + subject.authorName)
}

// matchAllMuteWords' own question, asked of what the reader typed instead of a post:
// https://raw.githubusercontent.com/bluesky-social/atproto/main/packages/api/src/moderation/subjects/post.ts#matchAllMuteWords
/** The muted words that still fold a post in Search: one the reader typed is what they are looking for. */
internal fun mutedWordsBeside(text: String, mutedWords: List<MutedWord>): List<MutedWord> =
    mutedWords.filter { matches -> mutedWordIn(listOf(matches), listOf(text)) == null }

/**
 * [content], or in its place the fold "Muted word" when [post] holds one of [mutedWords], until Show is tapped
 * ([revealed], kept by the page for this visit).
 */
// Home's own fold, moved so every list has the same one:
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/timeline/TimelineScreen.kt#TimelineScreen
// not ported: TimelineScreen (in app/src/main/java/com/yid/app/feature/timeline/TimelineScreen.kt#TimelineScreen)
// not ported: showFeed (in app/src/main/java/com/yid/app/feature/timeline/TimelineScreen.kt#showFeed)
@Composable
internal fun MutedPost(
    post: Post,
    mutedWords: List<MutedWord>,
    revealed: Set<String>,
    onReveal: (String) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val mutedWord = remember(post, mutedWords) { matchAllMuteWords(post, mutedWords) }
    if (mutedWord != null && post.id !in revealed) {
        Box(modifier.padding(vertical = 5.dp)) { FoldedPost(mutedWord, onShow = { onReveal(post.id) }) }
    } else {
        content()
    }
}
