package com.yid.app.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.data.mute.MutedWord
import com.yid.app.di.appModule
import com.yid.app.feature.settings.SettingsIcons
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.DropdownMenuGroup
import com.yid.app.ui.component.FoldedPost
import com.yid.app.ui.component.LocalDockPadding
import com.yid.app.ui.component.MuteDuration
import com.yid.app.ui.component.MutedWordsPane
import com.yid.app.ui.component.PostCard
import com.yid.app.ui.component.SelectableDropdownMenuItem
import com.yid.app.ui.component.SettingsActionTile
import com.yid.app.ui.component.SettingsSectionTitle
import com.yid.app.ui.component.SettingsTileGrid
import com.yid.app.ui.glass.LocalGlass
import com.yid.app.ui.glass.LocalGlassBackdrop
import com.yid.app.ui.glass.glassSource
import com.yid.app.ui.glass.rememberGlassBackdrop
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
 * DRAFT for the user's yes (requests.md point 34), nothing of app/src/main changes: muted words.
 * muted_post_draft is Home's list with the second post folded by the kit's FoldedPost("crypto") (Bluesky's PostHider:
 * the cause's name and Show in one row); muted_words_dialog_draft is the kit's MutedWordsPane with three words (Bluesky's
 * MutedWordsInner: the field and Add, "For" and the duration, the list with each word's time left, Done);
 * muted_words_dialog_empty_draft has no word; muted_words_duration_draft has the duration menu open (Forever, 24 hours,
 * 7 days, 30 days: Bluesky's "forever", "24_hours", "7_days", "30_days"), drawn inline over a scrim as Robolectric draws
 * no Popup (HideReadDraftScreenshotTest does the same); muted_words_tile_draft is Settings' Reading grid with the tile
 * "Muted words".
 *
 * Ports:
 * https://raw.githubusercontent.com/bluesky-social/social-app/main/src/components/moderation/PostHider.tsx#PostHider
 * https://raw.githubusercontent.com/bluesky-social/social-app/main/src/components/dialogs/MutedWords.tsx#MutedWordsInner
 * not ported: PostHider's Link, cause icon, learn more tap, ModerationDetailsDialog, LayoutAnimation, the Hide label and
 * the profile cache (the draft draws the folded row only, the kit's FoldedPost)
 * not ported: MutedWordsInner's explanation texts, targets toggles, "exclude following" toggle, error box, pending
 * loader and Divider (the kit's pane leaves them out); MutedWordRow's renew menu and prompt (an expired word is
 * removed and added again); the preferences' loading state
 * not ported: MutedWordsInner's onSubmit and addMutedWord (a draft holds fixed words, the store adds them)
 *
 * The tile icon is Material Symbols Rounded visibility_off, Apache License 2.0
 * https://raw.githubusercontent.com/google/material-design-icons/master/symbols/web/visibility_off/materialsymbolsrounded/visibility_off_24px.svg
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class MutedWordsDraftScreenshotTest : ScreenshotBase() {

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

    private fun post(n: Int, text: String, handle: String, name: String) = Post(
        id = "at://did:plc:muted/app.bsky.feed.post/3kmute000$n",
        authorHandle = handle,
        authorName = name,
        text = text,
        publishedAtMillis = FIXED_NOW - n * 40 * 60 * 1000L,
        permalink = "https://bsky.app/profile/$handle/post/3kmute000$n",
        stats = PostStats(replies = 3 * n, reposts = 5 * n, quotes = n, likes = 40 * n)
    )

    private val posts = listOf(
        post(1, "Fog in the lower valley, the ridge path is clear above the second bridge.", "trail.example.com", "Anna Trail"),
        post(2, "Everything about crypto prices this week, in one long thread.", "coin.example.com", "Coin Daily"),
        post(3, "Spring water is back in the fountain at the old mill. Bring a bottle.", "mill.example.com", "Old Mill"),
        post(4, "Notes from the Tuesday walk: eleven people, one dog, no rain at all.", "walk.example.org", "Tuesday Walkers")
    )

    // TimelineScreen's list on the glass ground, the second post folded as the feed shows a post with a muted word.
    @Composable
    private fun Feed() {
        val look = LocalGlass.current
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop.takeIf { look != null }) {
            Box(Modifier.fillMaxSize().then(if (look != null) Modifier.glassSource(backdrop, look) else Modifier)) {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = LocalReadableInset.current,
                        end = LocalReadableInset.current,
                        top = 48.dp,
                        bottom = LocalDockPadding.current
                    )
                ) {
                    itemsIndexed(posts, key = { _, post -> post.id }) { index, post ->
                        if (index == 1) {
                            // PostCard's own outer padding is 16 dp on the sides (FoldedPost has the same) and 5 dp
                            // above and below (PostCard.kt, `Box(modifier)`): Home passes the card nothing more.
                            Box(Modifier.padding(vertical = 5.dp)) { PostHider("crypto") }
                        } else {
                            PostCard(post = post, onClick = {}, onOpenLink = {}, onDownload = {})
                        }
                    }
                }
            }
        }
    }

    // The folded row of the kit: PostHider's name, here FoldedPost.
    @Composable
    private fun PostHider(word: String) = FoldedPost(word = word, onShow = {})

    @Test
    fun postDraft() = capture("muted_post_draft") { Feed() }

    @Test
    fun postDraftEdge() = captureEdge("muted_post_draft") { Feed() }

    // Three words as the store keeps them: for ever, a phrase, and one that ends in six days.
    private val mutedWords = listOf(
        MutedWord("crypto"),
        MutedWord("spoiler alert"),
        MutedWord("election", expiresAt = FIXED_NOW + 5 * 24 * 60 * 60 * 1000L + 12 * 60 * 60 * 1000L)
    )

    // MutedWordsInner as the dialog shows it: the pane in a window's width, centred on the screen. [menu] draws the
    // duration menu inline under the pill.
    @Composable
    private fun MutedWordsInner(words: List<MutedWord>, menu: Boolean = false) {
        var anchor by remember { mutableStateOf(IntOffset.Zero) }
        var origin by remember { mutableStateOf(IntOffset.Zero) }
        val density = LocalDensity.current
        Box(
            Modifier.fillMaxSize().onGloballyPositioned {
                val at = it.positionInRoot()
                origin = IntOffset(at.x.toInt(), at.y.toInt())
            },
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.fillMaxWidth().widthIn(max = 560.dp).padding(horizontal = 16.dp)) {
                MutedWordsPane(
                    words = words,
                    now = FIXED_NOW,
                    timerIcon = SettingsIcons.Timer,
                    onAdd = { _, _ -> true },
                    onRemove = {},
                    onDone = {},
                    pillModifier = Modifier.onGloballyPositioned {
                        val at = it.positionInRoot()
                        anchor = IntOffset(at.x.toInt(), (at.y + it.size.height).toInt())
                    }
                )
            }
            if (menu) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)))
                val gap = with(density) { 4.dp.roundToPx() }
                CompositionLocalProvider(LocalGlassBackdrop provides null) {
                    Column(
                        Modifier.align(Alignment.TopStart).offset { IntOffset(anchor.x - origin.x, anchor.y - origin.y + gap) }.width(200.dp)
                    ) {
                        DropdownMenuGroup(index = 0, count = 1) {
                            MuteDuration.entries.forEach { duration ->
                                SelectableDropdownMenuItem(
                                    selected = duration == MuteDuration.Forever,
                                    onClick = {},
                                    text = duration.label
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun dialogDraft() = capture("muted_words_dialog_draft") { MutedWordsInner(mutedWords) }

    @Test
    fun dialogDraftEdge() = captureEdge("muted_words_dialog_draft") { MutedWordsInner(mutedWords) }

    @Test
    fun dialogEmptyDraft() = capture("muted_words_dialog_empty_draft") { MutedWordsInner(emptyList()) }

    @Test
    fun durationDraft() = capture("muted_words_duration_draft") { MutedWordsInner(mutedWords, menu = true) }

    // The Reading section as SettingsScreen builds it, "Muted words" added with its count.
    private val reading = listOf(
        SettingsActionTile(
            id = "startTab", name = "Start on", title = "Start on", icon = YidIcons.Home,
            value = "Home", summary = "Home", onClick = {}
        ),
        SettingsActionTile(
            id = "refreshLaunch", name = "Refresh at launch", title = "Refresh at launch", icon = SettingsIcons.Timer,
            value = "Once a day", summary = "Once a day", onClick = {}
        ),
        SettingsActionTile(
            id = "mutedWords", name = "Muted words", title = "Muted words", icon = YidIcons.VisibilityOff,
            value = "3 words", summary = "3 words", onClick = {}
        ),
        SettingsActionTile(
            id = "blueskyLinks", name = "Bluesky links", title = "Open Bluesky links in Yiḍ", icon = DraftIcons.Link,
            value = "Off",
            summary = "Off. Turn on \"Open supported links\" and add the bsky.app link. Sharing a link to Yiḍ works either way.",
            onClick = {}
        )
    )

    @Composable
    private fun Reading() {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = LocalReadableInset.current, vertical = 48.dp)
        ) {
            SettingsSectionTitle("Reading")
            SettingsTileGrid(reading) {}
        }
    }

    @Test
    fun tileDraft() = capture("muted_words_tile_draft") { Reading() }

    @Test
    fun tileDraftEdge() = captureEdge("muted_words_tile_draft") { Reading() }
}
