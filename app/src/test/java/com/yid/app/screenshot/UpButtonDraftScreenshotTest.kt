package com.yid.app.screenshot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.di.appModule
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.LocalDockPadding
import com.yid.app.ui.component.PostCard
import com.yid.app.ui.component.ScrollUpButton
import com.yid.app.ui.icon.YidIcons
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
 * DRAFT for the user's yes (requests.md point 41), nothing of app/src/main changes: the back to the top button centred
 * at the bottom, above the dock, for either hand. Home scrolled into its posts (the capsule is out of sight, the first
 * card cut at the top), the real ScrollUpButton (TimelineScreen.kt:553) with its arrow alone, then in its extended form
 * "12 new". Today the button is aligned BottomEnd; the draft aligns it BottomCenter, 16 dp over the dock's room.
 * Pictures: up_button_arrow_draft, up_button_new_draft (phone and tablet, light and dark), with _edge_font200 and
 * _edge_narrow. The dock is not drawn (FloatingDock needs the app's navigation): its room is LocalDockPadding's, which
 * is 0 here, so a 72 dp stand-in is added.
 * Ported from TopCapsuleDraftScreenshotTest (its Koin start, its sample posts, its HomeScreen's cards, its capture and
 * captureEdge pairs):
 * https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/screenshot/TopCapsuleDraftScreenshotTest.kt#TopCapsuleDraftScreenshotTest
 * not ported: the capsule, its alert, the Accounts screens and their cards, HomeToday and the empty drafts (not part of
 * this point)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class UpButtonDraftScreenshotTest : ScreenshotBase() {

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

    private val posts = listOf(
        Post(
            id = "at://did:plc:draftada/app.bsky.feed.post/3kdraft0001",
            authorHandle = "ada.bsky.social",
            authorName = "Ada Lindqvist",
            text = "Finished the first draft of the trail guide. Photos of the ridge come next week.",
            publishedAtMillis = now - 2 * 60 * 60 * 1000,
            permalink = "https://bsky.app/profile/ada.bsky.social/post/3kdraft0001",
            stats = PostStats(replies = 12, reposts = 41, quotes = 3, likes = 930)
        ),
        Post(
            id = "at://did:plc:draftbram/app.bsky.feed.post/3kdraft0002",
            authorHandle = "bram.example.com",
            authorName = "Bram Okafor",
            text = "Three things we learned running a small server for a hundred friends.",
            publishedAtMillis = now - 26 * 60 * 60 * 1000,
            permalink = "https://bsky.app/profile/bram.example.com/post/3kdraft0002",
            stats = PostStats(replies = 4, reposts = 9, quotes = 1, likes = 210)
        ),
        Post(
            id = "at://did:plc:draftcleo/app.bsky.feed.post/3kdraft0003",
            authorHandle = "cleo.bsky.social",
            authorName = "Cleo Marsh",
            text = "The ferry timetable changed again. Check before you go, the early boat no longer runs on Sundays.",
            publishedAtMillis = now - 30 * 60 * 60 * 1000,
            permalink = "https://bsky.app/profile/cleo.bsky.social/post/3kdraft0003",
            stats = PostStats(replies = 7, reposts = 2, quotes = 0, likes = 88)
        ),
        Post(
            id = "at://did:plc:draftdara/app.bsky.feed.post/3kdraft0004",
            authorHandle = "dara.example.org",
            authorName = "Dara Whitfield",
            text = "A short note on reading release notes before updating anything.",
            publishedAtMillis = now - 50 * 60 * 60 * 1000,
            permalink = "https://bsky.app/profile/dara.example.org/post/3kdraft0004",
            stats = PostStats(replies = 1, reposts = 0, quotes = 0, likes = 31)
        )
    )

    @Test
    fun arrow() = capture("up_button_arrow_draft") { Scrolled(text = null) }

    @Test
    fun arrowEdge() = captureEdge("up_button_arrow_draft") { Scrolled(text = null) }

    @Test
    fun newPosts() = capture("up_button_new_draft") { Scrolled(text = "12 new") }

    @Test
    fun newPostsEdge() = captureEdge("up_button_new_draft") { Scrolled(text = "12 new") }

    // Home inside its posts, the button over them at the bottom centre.
    @Composable
    private fun Scrolled(text: String?) {
        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier.systemBarsPadding().padding(horizontal = LocalReadableInset.current).offset(y = (-96).dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                posts.forEach { PostCard(post = it, onClick = {}, onOpenLink = {}, onDownload = {}) }
            }
            ScrollUpButton(
                visible = true,
                icon = YidIcons.ArrowUp,
                text = text,
                label = if (text != null) "12 new posts above, back to the top" else "Back to the top",
                onClick = {},
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .systemBarsPadding()
                    .padding(bottom = LocalDockPadding.current + 72.dp + 16.dp)
            )
        }
    }
}
