package com.yid.app.ui.component

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.model.Conversation
import com.yid.app.core.model.Feed
import com.yid.app.core.model.LinkCard
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostKind
import com.yid.app.core.model.QuotedPost
import com.yid.app.di.appModule
import com.yid.app.feature.feed.ProfileHeader
import com.yid.app.feature.post.PostPage
import com.yid.app.feature.post.ThreadState
import com.yid.app.ui.glass.LocalGlass
import com.yid.app.ui.glass.rememberGlassLook
import com.yid.app.ui.theme.YidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
 * Point 55: a post's text, link card and quote, the post page's text, a profile's bio, and the names and handles take
 * the direction of their first strong letter, so an Arabic post is laid out from the right in a left-to-right app, a
 * Latin one from the left in a right-to-left app, and "@handle" stays whole in both.
 * Point 56: a quote's header is Bluesky's PostMeta row, the quoted author's name and handle two Texts, so an Arabic name
 * reads from the right with its "@handle" from the left beside it, the name at most 70 % of the row and the handle
 * shrinking first.
 * https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/style/TextDirection.kt#Content
 * https://github.com/bluesky-social/social-app/blob/main/src/view/com/util/PostMeta.tsx#PostMeta
 * not ported: Ltr, Rtl, ContentOrLtr, ContentOrRtl, Unspecified, valueOf, isSpecified, takeOrElse (the app needs
 * Content only).
 * Each text's direction read as androidx's own test reads it, getParagraphDirection(0):
 * https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-text/src/androidDeviceTest/kotlin/androidx/compose/ui/text/ParagraphIntegrationTextDirectionTest.kt#unspecifiedTextDirection_withRtlLocale_resolvesToRtl
 * not ported: its locale cases (the app sets Content, which the locale does not decide while a strong letter is there)
 * Translated from Frontr's ContentDirectionTest (its point 85, after MTGA's 80 and LinkedOut's 71), set up as this app's
 * PostCardHeaderTapTest (Koin with the app's module, the theme and glass look around the card), each text's
 * TextLayoutResult read through its node's GetTextLayoutResult action. Added to Frontr's: a name left blank, whose
 * "@handle" takes the first line (Bluesky's PostMeta), and the profile's header. The quote's cases, directionOf, boundsOf
 * and rootWidth are Frontr's (its point 86, local commit 99381ae, itself LinkedOut's b8d21a0 and MTGA's f56fa62), with
 * Bluesky's quote: the quoted post's author, display name and handle (QuotedPost).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class ContentDirectionTest {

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

    private val arabic = Post(
        id = "at://did:plc:noura/app.bsky.feed.post/3karab0001",
        authorHandle = "noura.example.net",
        authorName = "نورة الحسيني",
        text = "تغطية مباشرة.",
        publishedAtMillis = 0L,
        permalink = "https://bsky.app/profile/noura.example.net/post/3karab0001",
        card = LinkCard(
            title = "تقرير خاص",
            description = "أرقام العام.",
            destination = "example.org",
            imageUrl = null,
            url = "https://example.org/report"
        ),
        quoted = QuotedPost(
            handle = "layla.example.org",
            name = "ليلى",
            text = "شكرا للفريق.",
            permalink = "https://bsky.app/profile/layla.example.org/post/3karab0000"
        )
    )

    private val latin = Post(
        id = "at://did:plc:anna/app.bsky.feed.post/3klatin001",
        authorHandle = "trail.example.com",
        authorName = "Anna Trail",
        text = "The crew is on it.",
        publishedAtMillis = 0L,
        permalink = "https://bsky.app/profile/trail.example.com/post/3klatin001"
    )

    // A reply whose author has no display name: its "@handle" is the first line.
    private val arabicReply = Post(
        id = "at://did:plc:omar/app.bsky.feed.post/3karab0002",
        authorHandle = "omar.example.com",
        authorName = "",
        text = "شكرا على الخبر.",
        publishedAtMillis = 0L,
        permalink = "https://bsky.app/profile/omar.example.com/post/3karab0002",
        kind = PostKind.REPLY,
        relatedHandle = "noura.example.net"
    )

    // Bluesky's quote: the quoted post's author, an Arabic display name and its handle, and its Arabic text.
    private val quoted = arabic.quoted!!

    private fun show(direction: LayoutDirection = LayoutDirection.Ltr, content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                YidTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true)
                    CompositionLocalProvider(
                        LocalGlass provides look,
                        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                        LocalLayoutDirection provides direction
                    ) {
                        content()
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun card(post: Post, direction: LayoutDirection = LayoutDirection.Ltr) = show(direction) {
        PostCard(post = post, onClick = {}, onOpenLink = {}, onDownload = {})
    }

    private fun layoutOf(text: String): TextLayoutResult {
        val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.single()
    }

    // As Frontr's ContentDirectionTest (its point 86, from LinkedOut's 72): a text's place in the window, the direction it
    // asks for and the window's width.
    // https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/style/TextDirection.kt#Content
    private fun boundsOf(text: String): Rect = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    // The direction a text from the network is laid out in, which it must ask as TextDirection.Content: the node's
    // GetTextLayoutResult lays the text out again with its style unresolved (androidx
    // ParagraphLayoutCache.slowCreateTextLayoutResultOrNull), where a text with no direction reads its first strong letter
    // too, so the paragraph's direction alone would not tell a Content text from one left to the layout's direction.
    private fun directionOf(text: String): ResolvedTextDirection {
        val layout = layoutOf(text)
        assertEquals("$text asks its own direction", TextDirection.Content, layout.layoutInput.style.textDirection)
        return layout.getParagraphDirection(0)
    }

    private fun rootWidth() = compose.onRoot().fetchSemanticsNode().boundsInRoot.width

    // One short line on its own width: it ends at the right edge and leaves room on the left.
    private fun assertFromTheRight(layout: TextLayoutResult) {
        assertEquals(ResolvedTextDirection.Rtl, layout.getParagraphDirection(0))
        assertEquals(1, layout.lineCount)
        assertEquals(layout.size.width.toFloat(), layout.getLineRight(0), 1f)
        assertTrue("the line starts at ${layout.getLineLeft(0)} px", layout.getLineLeft(0) > 0f)
    }

    // One short line on its own width: it starts at the left edge and leaves room on the right.
    private fun assertFromTheLeft(layout: TextLayoutResult) {
        assertEquals(ResolvedTextDirection.Ltr, layout.getParagraphDirection(0))
        assertEquals(1, layout.lineCount)
        assertEquals(0f, layout.getLineLeft(0), 1f)
        assertTrue("the line ends at ${layout.getLineRight(0)} px", layout.getLineRight(0) < layout.size.width)
    }

    @Test
    fun anArabicPostIsLaidOutFromTheRight() {
        card(arabic)
        val card = arabic.card!!
        assertFromTheRight(layoutOf(arabic.text))
        assertFromTheRight(layoutOf(card.title))
        assertFromTheRight(layoutOf(card.description!!))
        assertFromTheRight(layoutOf(arabic.quoted!!.text))
        assertEquals(ResolvedTextDirection.Rtl, layoutOf(arabic.authorName).getParagraphDirection(0))
    }

    @Test
    fun aLatinPostIsLaidOutFromTheLeft() {
        card(latin)
        assertFromTheLeft(layoutOf(latin.text))
        assertEquals(ResolvedTextDirection.Ltr, layoutOf("@trail.example.com").getParagraphDirection(0))
    }

    // An Arabic phone: the layout is right to left, a Latin post still reads from the left, an Arabic one from the
    // right, and the handle keeps its "@" in front ("@name", never "name@"). One setContent per test, as the rule
    // allows. Each written as androidx's
    // https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-text/src/androidDeviceTest/kotlin/androidx/compose/ui/text/ParagraphIntegrationTextDirectionTest.kt#unspecifiedTextDirection_withRtlLocale_resolvesToRtl
    @Test
    fun inARightToLeftLayoutALatinPostKeepsItsDirection() {
        card(latin, LayoutDirection.Rtl)
        assertFromTheLeft(layoutOf(latin.text))
        assertEquals(ResolvedTextDirection.Ltr, layoutOf("@trail.example.com").getParagraphDirection(0))
        assertEquals(ResolvedTextDirection.Ltr, layoutOf("Anna Trail").getParagraphDirection(0))
    }

    @Test
    fun inARightToLeftLayoutAnArabicPostKeepsItsHandleWhole() {
        card(arabic, LayoutDirection.Rtl)
        assertFromTheRight(layoutOf(arabic.text))
        assertEquals(ResolvedTextDirection.Ltr, layoutOf("@noura.example.net").getParagraphDirection(0))
    }

    // A name left blank: the "@handle" on the first line stays whole in a right-to-left layout, its Arabic text from
    // the right.
    @Test
    fun aHandleInPlaceOfTheNameStaysWholeInARightToLeftLayout() {
        card(arabicReply, LayoutDirection.Rtl)
        assertEquals(ResolvedTextDirection.Ltr, layoutOf("@omar.example.com").getParagraphDirection(0))
        assertFromTheRight(layoutOf(arabicReply.text))
    }

    // Point 56, Frontr's aQuotesNameAndHandleTakeTheirOwnDirections: the quote's name and handle are two Texts (one Text
    // "name  @handle" would not be found by either alone), the Arabic name from the right, the handle from the left,
    // after the name on the layout's end side.
    // https://github.com/bluesky-social/social-app/blob/main/src/view/com/util/PostMeta.tsx#PostMeta
    @Test
    fun aQuotesNameAndHandleTakeTheirOwnDirections() {
        card(arabic)
        val handle = "@${quoted.handle}"
        assertEquals(ResolvedTextDirection.Rtl, directionOf(quoted.name))
        assertEquals(ResolvedTextDirection.Ltr, directionOf(handle))
        assertTrue("the handle sits right of the name", boundsOf(handle).left >= boundsOf(quoted.name).right)
        assertFromTheRight(layoutOf(quoted.text))
    }

    @Test
    fun inARightToLeftLayoutAQuotesHandleFollowsItsNameOnTheLeft() {
        card(arabic, LayoutDirection.Rtl)
        val handle = "@${quoted.handle}"
        assertEquals(ResolvedTextDirection.Rtl, directionOf(quoted.name))
        assertEquals(ResolvedTextDirection.Ltr, directionOf(handle))
        assertTrue("the handle sits left of the name", boundsOf(handle).right <= boundsOf(quoted.name).left)
        assertFromTheRight(layoutOf(quoted.text))
    }

    // PostMeta's maxWidth: '70%' and flexShrink: 10: a long display name stops at 70 % of the row on one line, the
    // handle takes the rest and is cut first (a Bluesky display name runs to 64 letters, a handle to 253).
    @Test
    fun aLongQuoteNameTakesAtMostSeventyPercent() {
        val long = quoted.copy(
            name = "معرض الخط العربي السنوي في المكتبة الوطنية بالرباط",
            handle = "arabiccalligraphyart.bsky.social"
        )
        card(arabic.copy(quoted = long))
        val handle = "@${long.handle}"
        val name = boundsOf(long.name)
        val row = boundsOf(handle).right - name.left
        assertEquals(0.7f * row, name.width, 2f)
        assertEquals(1, layoutOf(long.name).lineCount)
        assertTrue(layoutOf(long.name).isLineEllipsized(0))
        assertEquals(1, layoutOf(handle).lineCount)
        assertTrue(layoutOf(handle).isLineEllipsized(0))
    }

    // PostMeta writes the handle as the name when there is none, then again; here the handle shows once, alone, whole
    // in a right-to-left layout (a quoted author who set no display name).
    @Test
    fun aQuoteWithoutANameShowsItsHandleOnce() {
        card(arabic.copy(quoted = quoted.copy(name = "")), LayoutDirection.Rtl)
        val handle = "@${quoted.handle}"
        assertEquals(1, compose.onAllNodesWithText(handle, useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(ResolvedTextDirection.Ltr, directionOf(handle))
        assertTrue("the handle starts on the right", boundsOf(handle).right > rootWidth() / 2)
    }

    // The post's own page: its text and author, a reply's text and its "@handle".
    @Test
    fun thePostPageLaysOutArabicFromTheRight() {
        show {
            PostPage(
                listState = rememberLazyListState(),
                post = arabic,
                thread = ThreadState.Ready(
                    Conversation(ancestors = emptyList(), main = arabic, continuation = emptyList(), replies = listOf(listOf(arabicReply)), host = "public.api.bsky.app")
                ),
                onOpenProfile = {},
                onOpenPost = {},
                onRetry = {},
                shareLink = arabic.permalink
            )
        }
        assertFromTheRight(layoutOf(arabic.text))
        assertEquals(ResolvedTextDirection.Rtl, layoutOf(arabic.authorName).getParagraphDirection(0))
        assertFromTheRight(layoutOf(arabicReply.text))
        assertEquals(ResolvedTextDirection.Ltr, layoutOf("@omar.example.com").getParagraphDirection(0))
    }

    // A profile in a right-to-left layout: its Arabic bio from the right on the page's width, its "@handle" whole.
    @Test
    fun aProfileLaysOutItsBioByItsOwnDirection() {
        val bio = "أمشي في الوادي كل أسبوع."
        val feed = Feed(
            handle = "noura.example.net",
            displayName = arabic.authorName,
            posts = emptyList(),
            fetchedFromHost = "public.api.bsky.app",
            fetchedAtMillis = 0L,
            bio = bio
        )
        show(LayoutDirection.Rtl) {
            ProfileHeader(
                handle = feed.handle,
                name = feed.displayName,
                feed = feed,
                isFollowing = false,
                onToggleFollow = null,
                onOpenAvatar = {},
                onOpenBanner = {}
            )
        }
        assertFromTheRight(layoutOf(bio))
        assertEquals(ResolvedTextDirection.Ltr, layoutOf("@noura.example.net").getParagraphDirection(0))
        assertEquals(ResolvedTextDirection.Rtl, layoutOf(arabic.authorName).getParagraphDirection(0))
    }
}
