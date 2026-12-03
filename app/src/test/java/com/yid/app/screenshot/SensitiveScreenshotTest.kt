package com.yid.app.screenshot

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.model.Conversation
import com.yid.app.core.model.LinkCard
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostKind
import com.yid.app.core.model.PostStats
import com.yid.app.core.model.QuotedPost
import com.yid.app.di.appModule
import com.yid.app.feature.feed.SensitiveAccount
import com.yid.app.feature.post.PostPage
import com.yid.app.feature.post.SensitivePost
import com.yid.app.feature.post.ThreadState
import com.yid.app.ui.component.PostCard
import com.yid.app.ui.glass.LocalGlass
import com.yid.app.ui.glass.rememberGlassLook
import com.yid.app.ui.theme.YidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What Bluesky's labels change on screen (requests.md point 50), drawn by the real composables over fixed data, neutral
 * words only: a !warn card closed and shown, its post page closed, a card whose quote is hidden, the page of a labelled
 * post, and the pages of an account labelled or asking for signed-in readers (followed: with Unfollow). Each on a phone
 * and a tablet by day and by night, then at 200 % text and on a 360 dp phone; then Show tapped on the real card.
 * Set up as Frontr's SpoilerScreenshotTest
 * (https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SpoilerScreenshotTest.kt):
 * Koin with the app's module, the capture ScreenshotBase's, the page as PostPageStatesScreenshotTest draws it.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class SensitiveScreenshotTest : ScreenshotBase() {

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    // A post labelled !warn: its text, then a picture and a link card that wait under the pane.
    private val warned = Post(
        id = "at://did:plc:warn/app.bsky.feed.post/w1",
        authorHandle = "field.example.org",
        authorName = "Field Notes",
        text = "Photos from the flooded valley road this morning",
        publishedAtMillis = FIXED_NOW - 2 * 60 * 60 * 1000L,
        permalink = "https://bsky.app/profile/field.example.org/post/w1",
        media = listOf(MediaItem("https://cdn.bsky.app/img/feed_thumbnail/plain/w1", "https://cdn.bsky.app/img/feed_fullsize/plain/w1", MediaType.PHOTO)),
        card = LinkCard(title = "Road closures this week", description = null, destination = "example.org", imageUrl = null, url = "https://example.org/roads"),
        stats = PostStats(replies = 4, reposts = 9, likes = 61),
        warned = true
    )

    // A post quoting one Bluesky labels: the parser kept nothing of the quote.
    private val quoting = Post(
        id = "at://did:plc:quote/app.bsky.feed.post/q1",
        authorHandle = "trail.example.com",
        authorName = "Anna Trail",
        text = "Not what I meant to share, sorry",
        publishedAtMillis = FIXED_NOW - 3 * 60 * 60 * 1000L,
        permalink = "https://bsky.app/profile/trail.example.com/post/q1",
        kind = PostKind.QUOTE,
        quoted = QuotedPost(handle = "", name = "", text = "", permalink = "", sensitive = true),
        stats = PostStats(replies = 1, likes = 3)
    )

    private val plain = Post(
        id = "at://did:plc:plain/app.bsky.feed.post/p1",
        authorHandle = "valley.example.org",
        authorName = "Valley Rangers",
        text = "The ridge path is open again",
        publishedAtMillis = FIXED_NOW - 4 * 60 * 60 * 1000L,
        permalink = "https://bsky.app/profile/valley.example.org/post/p1",
        stats = PostStats(likes = 12)
    )

    @Composable
    private fun Cards() {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Spacer(Modifier.height(8.dp))
            PostCard(post = warned, onClick = {}, onOpenLink = {}, onDownload = {})
            PostCard(post = quoting, onClick = {}, onOpenLink = {}, onDownload = {})
            PostCard(post = plain, onClick = {}, onOpenLink = {}, onDownload = {})
        }
    }

    @Composable
    private fun Page() {
        PostPage(
            listState = rememberLazyListState(),
            post = warned,
            thread = ThreadState.Ready(Conversation(emptyList(), warned, emptyList(), emptyList(), "public.api.bsky.app")),
            onOpenProfile = {},
            onOpenPost = {},
            onRetry = {},
            shareLink = warned.permalink
        )
    }

    // Show on the first card, as the reader taps it.
    private val showFirst = {
        compose.onNodeWithTag("sensitive-${warned.id}").performClick()
        compose.waitForIdle()
    }

    @Test
    fun cardClosed() = capture("sensitive_card_closed") { Cards() }

    @Test
    fun cardClosedEdge() = captureEdge("sensitive_card_closed") { Cards() }

    @Test
    fun cardShown() = capture("sensitive_card_shown", interact = showFirst) { Cards() }

    @Test
    fun cardShownEdge() = captureEdge("sensitive_card_shown", interact = showFirst) { Cards() }

    @Test
    fun pageClosed() = capture("sensitive_page_closed") { Page() }

    @Test
    fun pageClosedEdge() = captureEdge("sensitive_page_closed") { Page() }

    @Test
    fun sensitivePost() = capture("sensitive_post") { SensitivePost(modifier = Modifier.fillMaxSize()) }

    @Test
    fun sensitivePostEdge() = captureEdge("sensitive_post") { SensitivePost(modifier = Modifier.fillMaxSize()) }

    @Test
    fun sensitiveAccount() = capture("sensitive_account") {
        SensitiveAccount(signedInOnly = false, isFollowing = false, onAction = {}, modifier = Modifier.fillMaxSize())
    }

    @Test
    fun sensitiveAccountEdge() = captureEdge("sensitive_account") {
        SensitiveAccount(signedInOnly = false, isFollowing = false, onAction = {}, modifier = Modifier.fillMaxSize())
    }

    // Already followed: its one action is Unfollow.
    @Test
    fun sensitiveAccountFollowed() = capture("sensitive_account_followed") {
        SensitiveAccount(signedInOnly = false, isFollowing = true, onAction = {}, modifier = Modifier.fillMaxSize())
    }

    @Test
    fun sensitiveAccountFollowedEdge() = captureEdge("sensitive_account_followed") {
        SensitiveAccount(signedInOnly = false, isFollowing = true, onAction = {}, modifier = Modifier.fillMaxSize())
    }

    @Test
    fun signInAccount() = capture("signin_account") {
        SensitiveAccount(signedInOnly = true, isFollowing = false, onAction = {}, modifier = Modifier.fillMaxSize())
    }

    @Test
    fun signInAccountEdge() = captureEdge("signin_account") {
        SensitiveAccount(signedInOnly = true, isFollowing = false, onAction = {}, modifier = Modifier.fillMaxSize())
    }

    @Test
    fun signInAccountFollowed() = capture("signin_account_followed") {
        SensitiveAccount(signedInOnly = true, isFollowing = true, onAction = {}, modifier = Modifier.fillMaxSize())
    }

    @Test
    fun signInAccountFollowedEdge() = captureEdge("signin_account_followed") {
        SensitiveAccount(signedInOnly = true, isFollowing = true, onAction = {}, modifier = Modifier.fillMaxSize())
    }

    // Show on the real card: before it, neither the picture's save button nor the link card is in the tree (nothing of
    // them is composed, so nothing is requested); TalkBack reads the pane and the button; after it, both are there. The
    // hidden quote is one line, not a button.
    @Test
    fun showOnTheRealCard() {
        compose.activity.setContent {
            YidTheme(darkTheme = false, dynamicColor = false) {
                val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true)
                CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                    Cards()
                }
            }
        }
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodes(hasContentDescription("Save to Downloads")).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodes(hasText("Road closures this week")).fetchSemanticsNodes().size)
        compose.onNodeWithText("Photos from the flooded valley road this morning").assertIsDisplayed()
        compose.onNodeWithText("Hidden post").assertIsDisplayed()
        assertEquals(1, compose.onAllNodes(hasContentDescription("Sensitive, hidden")).fetchSemanticsNodes().size)
        compose.onNodeWithContentDescription("Show").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Save to Downloads").assertIsDisplayed()
        compose.onNodeWithText("Road closures this week").assertIsDisplayed()
        assertEquals(0, compose.onAllNodes(hasContentDescription("Sensitive, hidden")).fetchSemanticsNodes().size)
    }
}
