package com.yid.app.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.di.appModule
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.AppBarWithSearch
import com.yid.app.ui.component.CapsuleMenuOffset
import com.yid.app.feature.timeline.AllReadState
import com.yid.app.feature.timeline.HideReadGroup
import com.yid.app.ui.component.DropdownMenuGroup
import com.yid.app.ui.component.FolderSwitch
import com.yid.app.ui.component.PostCard
import com.yid.app.ui.component.SearchCapsuleHint
import com.yid.app.ui.component.SelectableDropdownMenuItem
import com.yid.app.ui.glass.LocalGlassBackdrop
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
 * DRAFT for the user's yes (requests.md point 33), nothing of app/src/main changes: "Hide read" in Home's feed menu.
 * hide_read_menu_now is today's menu (TimelineScreen's feedMenu: All with its count and the folders, then Liked and
 * Archived); hide_read_menu_draft adds a third group holding a checked CheckableDropdownMenuItem "Hide read", the filter
 * kept per feed as NetNewsWire keeps readFiltered; hide_read_empty_draft is Home's own EmptyZone when every post is read,
 * with the action "Show read".
 * The menu is drawn inline over a scrim (Robolectric draws no Popup), as MenuUnderCapsuleDraftScreenshotTest does.
 *
 * Ports:
 * https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/ui/component/GlassMenu.kt#CheckableDropdownMenuItem
 * https://raw.githubusercontent.com/Ranchero-Software/NetNewsWire/main/Modules/Account/Sources/Account/SidebarItem.swift#readFiltered
 * not ported: readFiltered's table of identifiers and its storage (a draft draws the checked state only)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class HideReadDraftScreenshotTest : ScreenshotBase() {

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private val posts = listOf(
        Post(
            id = "at://did:plc:hide/app.bsky.feed.post/3khide0001",
            authorHandle = "ada.bsky.social",
            authorName = "Ada Lindqvist",
            text = "Finished the first draft of the trail guide. Photos of the ridge come next week.",
            publishedAtMillis = FIXED_NOW - 2 * 60 * 60 * 1000,
            permalink = "https://bsky.app/profile/ada.bsky.social/post/3khide0001",
            stats = PostStats(replies = 12, reposts = 41, quotes = 3, likes = 930)
        ),
        Post(
            id = "at://did:plc:hide/app.bsky.feed.post/3khide0002",
            authorHandle = "bram.example.com",
            authorName = "Bram Okafor",
            text = "Three things we learned running a small server for a hundred friends.",
            publishedAtMillis = FIXED_NOW - 26 * 60 * 60 * 1000,
            permalink = "https://bsky.app/profile/bram.example.com/post/3khide0002",
            stats = PostStats(replies = 4, reposts = 9, quotes = 1, likes = 210)
        )
    )

    private val folders = listOf("Friends" to 2, "News" to 1)

    @Test
    fun menuNow() = capture("hide_read_menu_now") { FeedMenu(hideRead = false) }

    @Test
    fun menuDraft() = capture("hide_read_menu_draft") { FeedMenu(hideRead = true) }

    @Test
    fun menuDraftEdge() = captureEdge("hide_read_menu_draft") { FeedMenu(hideRead = true) }

    @Test
    fun emptyDraft() = capture("hide_read_empty_draft") { EmptyHome() }

    @Test
    fun emptyDraftEdge() = captureEdge("hide_read_empty_draft") { EmptyHome() }

    // The capsule of Home, its FolderSwitch pill and the feed menu open under it.
    @Composable
    private fun FeedMenu(hideRead: Boolean) {
        var anchor by remember { mutableStateOf(IntOffset.Zero) }
        var origin by remember { mutableStateOf(IntOffset.Zero) }
        var width by remember { mutableStateOf(0) }
        val density = LocalDensity.current
        Box(
            Modifier.fillMaxSize().onGloballyPositioned {
                val at = it.positionInRoot()
                origin = IntOffset(at.x.toInt(), at.y.toInt())
                width = it.size.width
            }
        ) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = LocalReadableInset.current)) {
                Capsule(onPill = { anchor = it })
                posts.forEachIndexed { i, post ->
                    PostCard(post = post, onClick = {}, onOpenLink = {}, onDownload = {}, unread = i == 0)
                }
            }
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)))
            val menuWidth = with(density) { 280.dp.roundToPx() }
            val margin = with(density) { 12.dp.roundToPx() }
            val below = with(density) { CapsuleMenuOffset.y.roundToPx() }
            val x = (anchor.x - origin.x - menuWidth / 2).coerceIn(margin, (width - menuWidth - margin).coerceAtLeast(margin))
            val groups = if (hideRead) 3 else 2
            CompositionLocalProvider(LocalGlassBackdrop provides null) {
                Column(
                    Modifier.offset { IntOffset(x, anchor.y - origin.y + below) }.width(280.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Groups(groups, hideRead)
                }
            }
        }
    }

    @Composable
    private fun ColumnScope.Groups(count: Int, hideRead: Boolean) {
        DropdownMenuGroup(index = 0, count = count) {
            SelectableDropdownMenuItem(selected = true, onClick = {}, text = "All", count = 3)
            folders.forEach { (name, n) -> SelectableDropdownMenuItem(selected = false, onClick = {}, text = name, count = n) }
        }
        DropdownMenuGroup(index = 1, count = count) {
            listOf("Liked", "Archived").forEach { SelectableDropdownMenuItem(selected = false, onClick = {}, text = it) }
        }
        if (hideRead) {
            HideReadGroup(checked = true, onCheckedChange = {})
        }
    }

    @Composable
    private fun Capsule(onPill: (IntOffset) -> Unit) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            AppBarWithSearch(
                inputField = { SearchCapsuleHint(YidIcons.Search, listOf("Search saved posts"), onClick = {}) },
                navigationIcon = {
                    Box(Modifier.semantics { heading(); contentDescription = "Home" }) {
                        FolderSwitch(
                            icon = YidIcons.Folder,
                            trailingIcon = DraftIcons.ExpandMore,
                            label = "All",
                            expanded = true,
                            onClick = {},
                            modifier = Modifier.onGloballyPositioned {
                                val at = it.positionInRoot()
                                onPill(IntOffset((at.x + it.size.width / 2).toInt(), (at.y + it.size.height).toInt()))
                            }
                        )
                    }
                }
            )
        }
    }

    // TimelineScreen's EmptyState: EmptyZone filling the space under the capsule.
    @Composable
    private fun EmptyHome() {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = LocalReadableInset.current)) {
            Capsule(onPill = {})
            AllReadState(onShowRead = {}, modifier = Modifier.weight(1f))
        }
    }
}
