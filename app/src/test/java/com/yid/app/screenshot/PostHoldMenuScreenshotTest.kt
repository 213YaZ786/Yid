package com.yid.app.screenshot

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.link.SignedPackages
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostKind
import com.yid.app.core.model.PostStats
import com.yid.app.di.appModule
import com.yid.app.ui.component.PostCard
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Point 70, "Translate" in a post's long press: the real card, its menu opened, the post's words sent to Language and to
 * no one else. Language is installed as a debug sister signed as this app is, as Frontr's OurReadersCheckTest does:
 * https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/test/java/com/frontr/app/core/link/OurReadersCheckTest.kt#OurReadersCheckTest
 * The hold as AccountCardsScreenshotTest's:
 * https://github.com/213YaZ786/Yid/blob/main/app/src/test/java/com/yid/app/screenshot/AccountCardsScreenshotTest.kt#hold
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class PostHoldMenuScreenshotTest : ScreenshotBase() {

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
        id = "at://did:web:trail.example.com/app.bsky.feed.post/3khold", authorHandle = "trail.example.com", authorName = "Anna Trail",
        text = "Le sentier de la crête est ouvert après l'orage, prenez le virage du haut.",
        publishedAtMillis = FIXED_NOW - 2L * 60 * 60 * 1000, permalink = "https://bsky.app/profile/did:web:trail.example.com/post/3khold",
        stats = PostStats(replies = 2, reposts = 5, likes = 40)
    )

    @Composable
    private fun Card(post: Post) = Column(Modifier.padding(vertical = 160.dp)) {
        PostCard(post = post, onClick = {}, onOpenLink = {}, onDownload = {})
    }

    private fun hold(text: String) {
        compose.onAllNodesWithText(text).onFirst().performTouchInput { longClick() }
        compose.waitForIdle()
    }

    private fun installLanguage() {
        SignedPackages.signThisApp(compose.activity, SignedPackages.OURS)
        SignedPackages.install("com.yaz.language.debug", SignedPackages.OURS)
        SignedPackages.addProcessText("com.yaz.language.debug")
    }

    /** The words Language was started with. */
    private fun sent(): String {
        val intent = shadowOf(compose.activity.application).nextStartedActivity
        assertEquals(Intent.ACTION_PROCESS_TEXT, intent.action)
        assertEquals("com.yaz.language.debug", intent.component!!.packageName)
        return intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT).toString()
    }

    @Test
    fun translate() {
        installLanguage()
        capture("post_hold_translate", interact = {
            hold(post.text)
            compose.onNodeWithText("Translate").performClick()
            compose.waitForIdle()
            assertEquals(post.text, sent())
            hold(post.text)
        }, window = true, phoneOnly = true) { Card(post) }
    }

    // A reply is the same card, in the profile's list and under an opened post.
    @Test
    fun translateAReply() {
        installLanguage()
        val reply = post.copy(id = post.id + "r", text = "Merci, on part demain.", kind = PostKind.REPLY, relatedHandle = "hut.example.com")
        capture("post_hold_translate_reply", interact = {
            hold(reply.text)
            compose.onNodeWithText("Translate").performClick()
            compose.waitForIdle()
            assertEquals(reply.text, sent())
            hold(reply.text)
        }, window = true, phoneOnly = true) { Card(reply) }
    }

    @Test
    fun noLanguageNoTranslate() = capture("post_hold", interact = {
        hold(post.text)
        compose.onNodeWithText("Copy link").assertExists()
        compose.onAllNodesWithText("Translate").assertCountEquals(0)
    }, window = true, phoneOnly = true) { Card(post) }

    @Test
    fun noWordsNoTranslate() {
        installLanguage()
        capture("post_hold_no_words", interact = {
            hold("Anna Trail")
            compose.onNodeWithText("Copy link").assertExists()
            compose.onAllNodesWithText("Translate").assertCountEquals(0)
        }, window = true, phoneOnly = true) { Card(post.copy(text = "")) }
    }
}
