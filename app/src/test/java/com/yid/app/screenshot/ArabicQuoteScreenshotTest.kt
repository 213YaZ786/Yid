package com.yid.app.screenshot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.core.model.QuotedPost
import com.yid.app.di.appModule
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.PostCard
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// Test protocol: Roborazzi (https://github.com/takahirom/roborazzi) on Robolectric, as Now in Android's
// core/screenshot-testing and this app's ScreenshotBase; ported from Frontr's ArabicQuoteScreenshotTest (its point 86,
// local commit 99381ae, itself LinkedOut's b8d21a0 and MTGA's f56fa62), the cards drawn as this app's
// RealScreensScreenshotTest draws its Arabic cards (ArabicCards, LocalReadableInset), the right-to-left layout as its
// RightToLeft provides LocalLayoutDirection.
// https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostCardScreenshotTest.kt#PostCardScreenshotTest
// The posts are dated from ScreenshotBase's FIXED_NOW, as RealScreensScreenshotTest dates its Arabic post, so the times
// read "2h", "3h" and "5h".
/**
 * Point 56: quotes as Bluesky gives them (record#view's viewRecord: the quoted post's author, display name and handle,
 * and its text), drawn by the real PostCard over fixed data, in a left-to-right layout (post_card_arabic_quote) and in a
 * right-to-left one, an Arabic phone (post_card_arabic_quote_rtl): an Arabic post quoting an Arabic author, a Latin post
 * quoting an author with a long Arabic display name and a long handle (the name stops at 70 % of the row, the handle is
 * cut first), and a Latin post quoting an author who set no display name (its handle alone). Every "@handle" reads from
 * the left in both layouts. Each on a phone and a tablet by day and by night, then at 200 % text and on a 360 dp phone.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class ArabicQuoteScreenshotTest : ScreenshotBase() {

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    // A post as the parser reads it: its author, its text, and the post it quotes (record#view).
    private fun post(
        rkey: String,
        handle: String,
        name: String,
        text: String,
        hoursAgo: Int,
        quoted: QuotedPost
    ): Post = Post(
        id = "at://did:plc:${handle.substringBefore('.')}/app.bsky.feed.post/$rkey",
        authorHandle = handle,
        authorName = name,
        text = text,
        publishedAtMillis = FIXED_NOW - hoursAgo * 60 * 60 * 1000L,
        permalink = "https://bsky.app/profile/$handle/post/$rkey",
        quoted = quoted,
        stats = PostStats(likes = 12)
    )

    private fun quote(handle: String, name: String, text: String, rkey: String) = QuotedPost(
        handle = handle,
        name = name,
        text = text,
        permalink = "https://bsky.app/profile/$handle/post/$rkey"
    )

    private val arabicQuotingArabic = post(
        "3kqara0001", "noura.example.net", "نورة الحسيني",
        "شكرا على الخبر، سأكون هناك يوم السبت مع أصدقائي.", 2,
        quote("layla.example.org", "ليلى", "افتتاح مكتبة جديدة في وسط المدينة.", "3kqara0000")
    )

    private val latinQuotingLongArabic = post(
        "3kqlat0001", "anna.example.com", "Anna Trail",
        "Beautiful work, the third panel is my favourite.", 3,
        quote(
            "arabic-calligraphy-art.example.org",
            "معرض الخط العربي السنوي في المكتبة الوطنية بالرباط",
            "المعرض يفتح أبوابه للزوار هذا الأسبوع.",
            "3kqcal0000"
        )
    )

    private val latinQuotingNoName = post(
        "3kqnmn0001", "omar.example.com", "Omar",
        "Read this before the weekend.", 5,
        quote("nourawrites.example.net", "", "A short guide to the valley paths.", "3kqnmn0000")
    )

    @Composable
    private fun Cards() {
        Column(Modifier.padding(horizontal = LocalReadableInset.current, vertical = 8.dp)) {
            listOf(arabicQuotingArabic, latinQuotingLongArabic, latinQuotingNoName).forEach {
                PostCard(post = it, onClick = {}, onOpenLink = {}, onDownload = {})
            }
        }
    }

    @Composable
    private fun RightToLeft(content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { content() }
    }

    @Test
    fun arabicQuote() = capture("post_card_arabic_quote") { Cards() }

    @Test
    fun arabicQuoteEdge() = captureEdge("post_card_arabic_quote") { Cards() }

    @Test
    fun arabicQuoteRtl() = capture("post_card_arabic_quote_rtl") { RightToLeft { Cards() } }

    @Test
    fun arabicQuoteRtlEdge() = captureEdge("post_card_arabic_quote_rtl") { RightToLeft { Cards() } }
}
