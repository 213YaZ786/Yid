package com.yid.app.screenshot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.model.ByteSlice
import com.yid.app.core.model.Facet
import com.yid.app.core.model.FacetFeature
import com.yid.app.core.model.Feed
import com.yid.app.core.model.LinkCard
import com.yid.app.core.model.MediaItem
import com.yid.app.core.model.MediaType
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostKind
import com.yid.app.core.model.PostStats
import com.yid.app.core.model.ProfileStats
import com.yid.app.core.model.QuotedPost
import com.yid.app.di.appModule
import com.yid.app.feature.feed.ProfileHeader
import com.yid.app.feature.media.SavedCell
import com.yid.app.feature.media.SavedHeader
import com.yid.app.feature.media.SavedMediaContent
import com.yid.app.feature.media.SavedMediaUiState
import com.yid.app.feature.media.SavedPostBar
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

/**
 * The real composables of points 16, 17, 19 and 21 with fixed data, drawn on ScreenshotBase's capture (phone and tablet,
 * light and dark) and captureEdge (200 % text, 360 dp phone), one composable on several devices and themes as Now in
 * Android's captureMultiDevice
 * https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
 * not ported: captureMultiDevice's Robolectric `@Config` per device and its fontScale loop (ScreenshotBase's capture and
 * captureEdge already do both)
 * Not drawn: the avatar and banner pictures (no network image on Robolectric), a saved picture cell shows its tile only.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class RealScreensScreenshotTest : ScreenshotBase() {

    // The header and the post card read the settings through Koin.
    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private val shortBio = "Walking the same valley every week. Notes and photos from the ridge."

    private val longBio = "Field notes from a decade of walking one valley in every season: the paths, the weather, the people " +
        "met on the way and what the ridge looks like at dawn. I write about trail maintenance, map making and small " +
        "villages. Open to questions, always. Write soon."

    private val longName = "Dr. Alexandra Featherstonehaugh-Mountbatten of the Upper Valleys"

    private val singleWordName = "Pneumonoultramicroscopicsilicovolcano"

    private fun feed(
        name: String,
        bio: String?,
        stats: ProfileStats?,
        joined: String?,
        verified: Boolean?,
        handle: String = "trail.example.com"
    ) = Feed(
        handle = handle,
        displayName = name,
        posts = emptyList(),
        fetchedFromHost = "public.api.bsky.app",
        fetchedAtMillis = FIXED_NOW,
        bio = bio,
        joined = joined,
        stats = stats,
        verified = verified
    )

    private val person = feed(
        "Anna Trail", shortBio, ProfileStats(posts = 1284, following = 312, followers = 15400), "Joined March 2023", true
    )

    @androidx.compose.runtime.Composable
    private fun Header(feed: Feed, name: String?, following: Boolean = false) {
        Column(Modifier.fillMaxSize()) {
            ProfileHeader(
                handle = feed.handle,
                name = name,
                feed = feed,
                isFollowing = following,
                onToggleFollow = {},
                onOpenAvatar = {},
                onOpenBanner = {},
                onOpenSearch = {}
            )
        }
    }

    @Test
    fun profilePerson() = capture("real_profile_person") { Header(person, "Anna Trail") }

    // "Glass effects" off: stock Material 3 (Suite U19), with ScreenshotBase's plain, as Frontr's subPagePlain.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/UserPageScreenshotTest.kt#subPagePlain
    @Test
    fun profilePersonPlain() = capture("real_profile_person", plain = true) { Header(person, "Anna Trail") }

    @Test
    fun profileFollowingPlain() = capture("real_profile_following", plain = true) { Header(person, "Anna Trail", following = true) }

    @Test
    fun profilePersonEdge() = captureEdge("real_profile_person") { Header(person, "Anna Trail") }

    // The longest name of several words, 64 characters, with a bio of 256 characters.
    @Test
    fun profileLong() {
        val long = feed(
            longName, longBio, ProfileStats(posts = 12_345_678, following = 1_999, followers = 2_450_000),
            "Joined December 2024", true, handle = "a-very-long-handle-for-a-trail-trust.bsky.social"
        )
        capture("real_profile_long") { Header(long, longName) }
        captureEdge("real_profile_long") { Header(long, longName) }
    }

    // One word of 40 characters, which no space can break.
    @Test
    fun profileSingleWord() {
        val word = singleWordName.padEnd(40, 'x').take(40)
        val single = feed(word, shortBio, ProfileStats(posts = 3, following = 2, followers = 1), "Joined June 2024", false)
        capture("real_profile_word") { Header(single, word) }
        captureEdge("real_profile_word") { Header(single, word) }
    }

    @Test
    fun profileFollowing() = capture("real_profile_following") { Header(person, "Anna Trail", following = true) }

    @Test
    fun profileEmpty() {
        val empty = feed("Empty", null, ProfileStats(posts = 0, following = 0, followers = 0), null, null)
        capture("real_profile_empty") { Header(empty, "Empty") }
        captureEdge("real_profile_empty") { Header(empty, "Empty") }
    }

    // A verified author, a mention, a tag and a link facet (byte offsets of the text), one picture with its alt text.
    private val tagged: Post
        get() {
            val text = "Walking the ridge with @anna.example for #trailguide, notes at example.org/guide"
            return Post(
                id = "at://did:plc:real/app.bsky.feed.post/3kreal0001",
                authorHandle = "trail.example.com",
                authorName = "Anna Trail",
                text = text,
                publishedAtMillis = FIXED_NOW - 3 * 60 * 60 * 1000,
                permalink = "https://bsky.app/profile/trail.example.com/post/3kreal0001",
                stats = PostStats(replies = 12, reposts = 31, quotes = 2, likes = 540),
                authorVerified = true,
                media = listOf(
                    MediaItem(
                        previewUrl = "https://cdn.example.com/ridge-thumb.jpg",
                        downloadUrl = "https://cdn.example.com/ridge.jpg",
                        type = MediaType.PHOTO,
                        altText = "The ridge at dawn, mist in the valley below"
                    )
                ),
                facets = listOf(
                    Facet(ByteSlice(23, 36), listOf(FacetFeature(did = "did:plc:anna"))),
                    Facet(ByteSlice(41, 52), listOf(FacetFeature(tag = "trailguide"))),
                    Facet(ByteSlice(63, 80), listOf(FacetFeature(uri = "https://example.org/guide")))
                )
            )
        }

    @androidx.compose.runtime.Composable
    private fun Card() {
        Column(Modifier.padding(horizontal = LocalReadableInset.current, vertical = 8.dp)) {
            PostCard(post = tagged, onClick = {}, onOpenLink = {}, onDownload = {})
        }
    }

    @Test
    fun postCard() = capture("real_postcard_verified") { Card() }

    @Test
    fun postCardEdge() = captureEdge("real_postcard_verified") { Card() }

    // Point 55: a post written in Arabic (its text, link card and quote laid out from the right by their first strong
    // letter, its name read from the right), the verified Latin post above from the left, and an Arabic reply whose
    // author has no name, so "@omar.example.com" is its first line; then the same cards in a right-to-left layout (an
    // Arabic phone), where every "@handle" stays whole. The edge pictures draw the two Arabic cards alone.
    // https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/style/TextDirection.kt#Content
    // As Frontr's PostCardScreenshotTest arabic and arabicRtl (its point 85), this class's tagged post reused.
    private val arabicPost = Post(
        id = "at://did:plc:noura/app.bsky.feed.post/3karab0001",
        authorHandle = "noura.example.net",
        authorName = "نورة الحسيني",
        text = "افتتاح مكتبة جديدة في وسط المدينة. تفتح المكتبة أبوابها يوم السبت، مع قاعة للقراءة مفتوحة للجميع.",
        publishedAtMillis = FIXED_NOW - 2 * 60 * 60 * 1000,
        permalink = "https://bsky.app/profile/noura.example.net/post/3karab0001",
        stats = PostStats(replies = 18, reposts = 4, quotes = 1, likes = 640),
        card = LinkCard(
            title = "مكتبة المدينة",
            description = "مواعيد الافتتاح والقاعات.",
            destination = "example.org",
            imageUrl = null,
            url = "https://example.org/library"
        ),
        quoted = QuotedPost(
            handle = "layla.example.org",
            name = "ليلى",
            text = "شكرا على الخبر.",
            permalink = "https://bsky.app/profile/layla.example.org/post/3karab0000"
        )
    )

    private val arabicReply = Post(
        id = "at://did:plc:omar/app.bsky.feed.post/3karab0002",
        authorHandle = "omar.example.com",
        authorName = "",
        text = "شكرا.",
        publishedAtMillis = FIXED_NOW - 60 * 60 * 1000,
        permalink = "https://bsky.app/profile/omar.example.com/post/3karab0002",
        kind = PostKind.REPLY,
        relatedHandle = "noura.example.net",
        stats = PostStats(likes = 12)
    )

    @androidx.compose.runtime.Composable
    private fun ArabicCards(withLatin: Boolean = true) {
        Column(Modifier.padding(horizontal = LocalReadableInset.current, vertical = 8.dp)) {
            PostCard(post = arabicPost, onClick = {}, onOpenLink = {}, onDownload = {})
            if (withLatin) PostCard(post = tagged, onClick = {}, onOpenLink = {}, onDownload = {})
            PostCard(post = arabicReply, onClick = {}, onOpenLink = {}, onDownload = {})
        }
    }

    @androidx.compose.runtime.Composable
    private fun RightToLeft(content: @androidx.compose.runtime.Composable () -> Unit) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { content() }
    }

    @Test
    fun postCardArabic() {
        capture("real_postcard_arabic") { ArabicCards() }
        captureEdge("real_postcard_arabic") { ArabicCards(withLatin = false) }
    }

    @Test
    fun postCardArabicRtl() {
        capture("real_postcard_arabic_rtl") { RightToLeft { ArabicCards() } }
        captureEdge("real_postcard_arabic_rtl") { RightToLeft { ArabicCards(withLatin = false) } }
    }

    // Point 55: a profile written in Arabic, its name and bio read from the right, its "@handle" whole; then in a
    // right-to-left layout. This class's feed() and Header reused.
    private val arabicProfile = feed(
        "نورة الحسيني", "أمشي في الوادي نفسه كل أسبوع. ملاحظات وصور من الحافة.",
        ProfileStats(posts = 412, following = 96, followers = 2300), "Joined March 2023", false, handle = "noura.example.net"
    )

    @Test
    fun profileArabic() {
        capture("real_profile_arabic") { Header(arabicProfile, "نورة الحسيني") }
        capture("real_profile_arabic_rtl") { RightToLeft { Header(arabicProfile, "نورة الحسيني") } }
    }

    private val grid = SavedMediaUiState(
        loading = false,
        rows = listOf(
            SavedHeader("trail.example.com", files = 3, bytes = 4_200_000),
            SavedPostBar("3kreal0001", files = 2, bytes = 3_100_000),
            SavedCell("3kreal0001", 0, thumb = null, video = false),
            SavedCell("3kreal0001", 1, thumb = null, video = true),
            SavedHeader("a-very-long-handle-for-a-trail-trust.bsky.social", files = 1, bytes = 1_100_000),
            SavedPostBar("3kreal0002", files = 1, bytes = 1_100_000),
            SavedCell("3kreal0002", 0, thumb = null, video = true)
        ),
        fileCount = 4,
        totalBytes = 5_300_000
    )

    @androidx.compose.runtime.Composable
    private fun Saved(state: SavedMediaUiState) =
        SavedMediaContent(state = state, onBack = {}, onOpenPost = {}, onDeleteAccount = {}, onDeletePost = {})

    @Test
    fun savedGrid() {
        capture("real_saved_grid") { Saved(grid) }
        captureEdge("real_saved_grid") { Saved(grid) }
    }

    // Point 53: saved media of many accounts, drawn once scrolled by a swipe under a 48 dp status bar
    // (ScreenshotBase's statusBarThenSwipe, after the post page's `scrolled`).
    // Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostPageScreenshotTest.kt#scrolled
    private val manySaved = grid.copy(
        rows = grid.rows + (1..8).flatMap { n ->
            listOf(
                SavedHeader("reader$n.example.org", files = 3, bytes = 2_400_000),
                SavedPostBar("3kmany000$n", files = 3, bytes = 2_400_000),
                SavedCell("3kmany000$n", 0, thumb = null, video = false),
                SavedCell("3kmany000$n", 1, thumb = null, video = false),
                SavedCell("3kmany000$n", 2, thumb = null, video = true)
            )
        },
        fileCount = 28,
        totalBytes = 24_500_000
    )

    @Test
    fun savedScrolled() = capture("real_saved_scrolled", interact = ::statusBarThenSwipe, phoneOnly = true) { Saved(manySaved) }

    @Test
    fun savedEmpty() {
        val empty = SavedMediaUiState(loading = false)
        capture("real_saved_empty") { Saved(empty) }
        captureEdge("real_saved_empty") { Saved(empty) }
    }
}
