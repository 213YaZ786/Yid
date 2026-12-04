package com.yid.app.ui.component

import androidx.activity.ComponentActivity
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.model.Post
import com.yid.app.di.appModule
import com.yid.app.ui.glass.LocalGlass
import com.yid.app.ui.glass.rememberGlassLook
import com.yid.app.ui.theme.YidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A tap on a post card's name row or avatar opens the author's profile with the author's handle, the rest of the card
 * opens the post. Set up as Frontr's PostCardHeaderTapTest (Koin with the app's module, the theme and glass look around
 * the card), then one click on the name or the text, what was called counted. Behaviour of Bluesky's own app:
 * https://raw.githubusercontent.com/bluesky-social/social-app/main/src/view/com/util/PostMeta.tsx#PostMeta
 * Ported from
 * https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/test/java/com/frontr/app/ui/component/PostCardHeaderTapTest.kt#PostCardHeaderTapTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class PostCardHeaderTapTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private val post = Post(
        id = "at://did:plc:abc/app.bsky.feed.post/3kabc",
        authorHandle = "ada.example.com",
        authorName = "Ada Lindqvist",
        text = "The body of the post.",
        publishedAtMillis = 0L,
        permalink = "https://bsky.app/profile/ada.example.com/post/3kabc"
    )

    private val opened = mutableListOf<String>()
    private var clicks = 0

    private fun show(card: Post, withProfile: Boolean) {
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                YidTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true)
                    CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        PostCard(
                            post = card,
                            onClick = { clicks++ },
                            onOpenLink = {},
                            onDownload = {},
                            onOpenProfile = if (withProfile) { handle -> opened += handle } else null
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun tap(text: String) {
        compose.onNodeWithText(text, useUnmergedTree = true).performClick()
        compose.waitForIdle()
    }

    @Test
    fun nameTapOpensTheProfileAndNotThePost() {
        show(post, withProfile = true)
        tap("Ada Lindqvist")
        assertEquals(listOf("ada.example.com"), opened)
        assertEquals(0, clicks)
    }

    @Test
    fun handleLineTapOpensTheProfile() {
        show(post, withProfile = true)
        // The comma starts the time's Text since point 52, outside the handle's.
        tap("@ada.example.com")
        assertEquals(listOf("ada.example.com"), opened)
        assertEquals(0, clicks)
    }

    @Test
    fun headerButtonIsNamedForTalkBack() {
        show(post, withProfile = true)
        compose.onNodeWithContentDescription("Open Ada Lindqvist").performClick()
        assertEquals(listOf("ada.example.com"), opened)
    }

    @Test
    fun textTapOpensThePost() {
        show(post, withProfile = true)
        tap("The body of the post.")
        assertEquals(emptyList<String>(), opened)
        assertEquals(1, clicks)
    }

    @Test
    fun withoutProfileTheHeaderOpensThePost() {
        show(post, withProfile = false)
        tap("Ada Lindqvist")
        assertEquals(emptyList<String>(), opened)
        assertEquals(1, clicks)
    }
}
