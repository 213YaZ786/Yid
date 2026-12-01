package com.yid.app.screenshot

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import com.yid.app.ui.component.SettingsActionTile
import com.yid.app.ui.component.SettingsSectionTitle
import com.yid.app.ui.component.SettingsSwitchTile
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
 * DRAFT for the user's yes (requests.md point 29), nothing of app/src/main changes: the feed that opens where it was left,
 * the new posts above counted on the way back. keep_place_now is today's button, a bare arrow (TimelineScreen.kt's
 * ScrollUpButton, bottom right, end 16 dp + the readable inset, bottom 12 dp + the dock); keep_place_draft and
 * keep_place_draft_one are the kit's ScrollUpButton(text, label): the arrow and "12 new" (or "1 new") in one extended
 * round button, as ExtendedFloatingActionButton lays out its icon and its text
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/FloatingActionButton.kt#ExtendedFloatingActionButton
 * keep_place_settings_draft is Settings' Reading section (the section of the reading choices: Start on, Refresh at launch,
 * Bluesky links) with one switch tile more, "Keep my place".
 * not ported: ExtendedFloatingActionButton's elevation, expand and collapse animation and shape choice (the button is the
 * kit's own, in glass: ui/component/ScrollUpButton.kt draws it), the list's state and its read marks, the folder capsule
 * and the dock
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class KeepPlaceDraftScreenshotTest : ScreenshotBase() {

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
        id = "at://did:plc:keep/app.bsky.feed.post/3kkeep000$n",
        authorHandle = handle,
        authorName = name,
        text = text,
        publishedAtMillis = FIXED_NOW - n * 40 * 60 * 1000L,
        permalink = "https://bsky.app/profile/$handle/post/3kkeep000$n",
        stats = PostStats(replies = 3 * n, reposts = 5 * n, quotes = n, likes = 40 * n)
    )

    // Four posts, the first two arrived since the last visit (unread).
    private val posts = listOf(
        post(1, "Fog in the lower valley, the ridge path is clear above the second bridge.", "trail.example.com", "Anna Trail"),
        post(2, "The new map sheet of the north slope is printed. Free copies at the hut this weekend.", "maps.example.com", "Ridge Maps"),
        post(3, "Spring water is back in the fountain at the old mill. Bring a bottle.", "mill.example.com", "Old Mill"),
        post(4, "Notes from the Tuesday walk: eleven people, one dog, no rain at all.", "walk.example.org", "Tuesday Walkers")
    )

    // TimelineScreen's list on the glass ground, with the button at BottomEnd and its padding.
    @Composable
    private fun Feed(text: String?, label: String = "Back to the top") {
        val look = LocalGlass.current
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop.takeIf { look != null }) {
            Box(Modifier.fillMaxSize()) {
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
                            PostCard(
                                post = post,
                                onClick = {},
                                onOpenLink = {},
                                onDownload = {},
                                unread = index < 2,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                ScrollUpButton(
                    visible = true,
                    icon = YidIcons.ArrowUp,
                    onClick = {},
                    text = text,
                    label = label,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp + LocalReadableInset.current, bottom = 12.dp + LocalDockPadding.current)
                )
            }
        }
    }

    @Test
    fun now() = capture("keep_place_now") { Feed(text = null) }

    @Test
    fun draft() = capture("keep_place_draft") { Feed("12 new", "12 new posts above, back to the top") }

    @Test
    fun draftOne() = capture("keep_place_draft_one") { Feed("1 new", "1 new post above, back to the top") }

    @Test
    fun draftEdge() = captureEdge("keep_place_draft") { Feed("12 new", "12 new posts above, back to the top") }

    // The Reading section as SettingsScreen builds it (READING's tiles, fixed values), "Keep my place" added.
    private val reading = listOf(
        SettingsActionTile(
            id = "startTab", name = "Start on", title = "Start on", icon = YidIcons.Home,
            value = "Home", summary = "Home", onClick = {}
        ),
        SettingsSwitchTile(
            id = "keepPlace", name = "Keep my place", title = "Keep my place", icon = YidIcons.Bookmark,
            summary = "Home opens where you left it.", checked = true, onChange = {}
        ),
        SettingsActionTile(
            id = "refreshLaunch", name = "Refresh at launch", title = "Refresh at launch", icon = DraftIcons.Timer,
            value = "Once a day", summary = "Once a day", onClick = {}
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
    fun settingsDraft() = capture("keep_place_settings_draft") { Reading() }

    @Test
    fun settingsDraftEdge() = captureEdge("keep_place_settings_draft") { Reading() }
}
