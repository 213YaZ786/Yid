package com.yid.app.screenshot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBarsPadding
import com.yid.app.core.model.PostStats
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.model.Post
import com.yid.app.di.appModule
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.Avatar
import com.yid.app.ui.component.PostCard
import com.yid.app.ui.component.ZoneSurface
import com.yid.app.ui.component.relativeTime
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
 * DRAFT for the user's yes (requests.md point 35), nothing of app/src/main changes: a long handle cuts the time.
 * time_line_now is today's PostCard (ui/component/PostCard.kt:216-222, one Text "@handle, time" ellipsized as a whole);
 * time_line_draft draws the card the same way PostCard does, its line as Bluesky's PostMeta lays it out: the handle
 * shrinks to one line with an ellipsis, the time never does
 * https://raw.githubusercontent.com/bluesky-social/social-app/main/src/view/com/util/PostMeta.tsx#PostMeta
 * (a row, the handle in a flex_shrink view, the timestamp beside it outside the shrinking part).
 * not ported: PostMeta's avatar, profile hover card, links and navigation caches, live status, the verification badge
 * and the moderation labels (the draft changes the line only; the card's name row is PostCard's own)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class TimeLineDraftScreenshotTest : ScreenshotBase() {

    // The post card reads the settings through Koin.
    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private val body = "Fog in the lower valley, the ridge path is clear above the second bridge."

    private fun post(n: Int, handle: String, name: String, minutes: Long) = Post(
        id = "at://did:plc:time/app.bsky.feed.post/3ktime000$n",
        authorHandle = handle,
        authorName = name,
        text = body,
        publishedAtMillis = FIXED_NOW - minutes * 60 * 1000L,
        permalink = "https://bsky.app/profile/$handle/post/3ktime000$n"
    )

    private val posts = listOf(
        post(1, "ana.bsky.social", "Ana", 120),
        post(2, "the.longest.handle.anyone.ever.picked.bsky.social", "The Longest", 40),
        post(3, "reporter-desk-international.example.org", "Reporter Desk", 180)
    )

    @Composable
    private fun Feed(draft: Boolean) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = LocalReadableInset.current,
                end = LocalReadableInset.current,
                top = 48.dp,
                bottom = 24.dp
            )
        ) {
            itemsIndexed(posts, key = { _, post -> post.id }) { _, post ->
                val spacing = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                PostCard(
                    post = post,
                    onClick = {},
                    onOpenLink = {},
                    onDownload = {},
                    modifier = spacing
                )
            }
        }
    }

    @Test
    fun now() = capture("time_line_now") { Feed(draft = false) }

    @Test
    fun draft() = capture("time_line_draft") { Feed(draft = true) }

    @Test
    fun nowEdge() = captureEdge("time_line_now") { Feed(draft = false) }

    @Test
    fun draftEdge() = captureEdge("time_line_draft") { Feed(draft = true) }

    // Point 52 (2): a post already read under one not read, as Home lays them out; the read one's text in
    // onSurfaceVariant, its name line, counts and time unchanged, "Read" in its state for TalkBack.
    // Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostCardScreenshotTest.kt#cards
    // (a Column under the system bars, a Spacer, the real cards with fixed data, the first unread).
    // not ported: cards' ScreenBanner (Home's top is not this picture's subject) and its comment card (Reddit's).
    private val unread = post(4, "ana.bsky.social", "Ana", 20).copy(stats = PostStats(replies = 3, reposts = 1, likes = 12))
    private val textPost = post(5, "the.longest.handle.anyone.ever.picked.bsky.social", "The Longest", 90)
        .copy(text = "$body\n\nThe hut at the top is open until the first snow.", stats = PostStats(replies = 8, reposts = 2, likes = 40))

    @Composable
    private fun cards() {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Spacer(Modifier.height(8.dp))
            PostCard(post = unread, onClick = {}, onOpenLink = {}, onDownload = {}, unread = true)
            PostCard(post = textPost, onClick = {}, onOpenLink = {}, onDownload = {}, read = true)
        }
    }

    @Test
    fun read() = capture("home_read", interact = {
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Read")).assertExists()
    }) { cards() }

    @Test
    fun readEdge() = captureEdge("home_read") { cards() }
}
