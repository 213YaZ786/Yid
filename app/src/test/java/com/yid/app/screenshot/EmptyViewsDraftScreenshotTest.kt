package com.yid.app.screenshot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yid.app.core.model.Post
import com.yid.app.core.model.PostStats
import com.yid.app.di.appModule
import com.yid.app.feature.BarAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.yid.app.feature.accounts.AccountsScreen
import com.yid.app.feature.media.SavedMediaContent
import com.yid.app.feature.media.SavedMediaUiState
import com.yid.app.feature.search.SearchScreen
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.AppBarWithSearch
import com.yid.app.ui.component.BarTitle
import com.yid.app.ui.component.BoldButton
import com.yid.app.ui.component.EmptyZone
import com.yid.app.ui.component.FloatingTopBar
import com.yid.app.ui.component.FolderSwitch
import com.yid.app.ui.component.GlassSearchField
import com.yid.app.ui.component.PostCard
import com.yid.app.ui.component.ScreenBanner
import com.yid.app.ui.component.SearchCapsuleField
import com.yid.app.ui.component.SearchCapsuleHint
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
 * DRAFT for the user's yes (requests.md point 38), nothing of app/src/main changes: every view's empty page says that
 * view's own words and nothing else, each state alone under its screen's top with no list footer. Drawn with the real
 * EmptyZone, Home's capsule (TopCapsuleDraftScreenshotTest's A2Capsule: AppBarWithSearch, FolderSwitch, SearchCapsuleHint),
 * PostCard, FloatingTopBar, GlassSearchField and ScreenBanner; only the words are the proposal.
 * Pictures: empty_views_liked_draft, _archived_, _folder_no_accounts_, _folder_no_posts_, _all_none_, _older_failed_ (Home),
 * _accounts_none_, _accounts_folder_ (Accounts), _search_none_, _search_ready_, _search_nomatch_ (Search), _saved_media_,
 * _activity_log_, _profile_; each with its _edge_font200 and _edge_narrow.
 * Ported from HideReadDraftScreenshotTest (its Koin start, its capsule over EmptyZone, its capture and captureEdge pairs):
 * https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/test/java/com/yid/app/screenshot/HideReadDraftScreenshotTest.kt#HideReadDraftScreenshotTest
 * not ported: FeedMenu, Groups and their scrim (no menu opens in these pictures), the "now" picture (today's words are
 * told by requests.md point 38), HideReadGroup and AllReadState (point 33's own state). A profile's header is stood for by
 * ScreenBanner.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class EmptyViewsDraftScreenshotTest : ScreenshotBase() {

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule, answers)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    // The app's HttpClient answered here, as SensitivePostsTest answers it, so no picture's request leaves the test:
    // the people search finds nobody, every profile read is labelled (point 53's refusal), no account has posts.
    // https://github.com/213YaZ786/Yid/blob/main/app/src/test/java/com/yid/app/data/repository/SensitivePostsTest.kt#setUp
    private val answers = org.koin.dsl.module {
        single<io.ktor.client.HttpClient> {
            io.ktor.client.HttpClient(io.ktor.client.engine.okhttp.OkHttp) {
                engine {
                    addInterceptor { chain ->
                        val url = chain.request().url
                        val actor = url.queryParameter("actor").orEmpty()
                        val body = when {
                            "searchActors" in url.toString() -> """{"actors":[]}"""
                            "getProfile" in url.toString() ->
                                """{"did":"did:web:$actor","handle":"$actor","labels":[{"src":"did:plc:fake-labeler",""" +
                                    """"uri":"did:web:$actor","val":"porn","cts":"2026-11-08T10:00:00.000Z"}]}"""
                            else -> """{"feed":[]}"""
                        }
                        okhttp3.Response.Builder()
                            .request(chain.request())
                            .protocol(okhttp3.Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(body.toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                }
            }
        }
    }

    // Point 53: a labelled account pasted and its Follow tapped: its profile is read, the line its profile page says
    // takes the card's place. The real AccountsScreen as accountsNone draws it, the handle typed into its field.
    @Test
    fun accountsRefused() = capture("accounts_refused", interact = {
        awaiting("No accounts yet")()
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("bad.example.com")
        awaiting("Follow")()
        compose.onAllNodesWithText("Follow").onFirst().performClick()
        awaiting("This account is marked sensitive")()
    }, phoneOnly = true) {
        AccountsScreen(onOpenFeed = {}, onOpenPack = {}, onOpenFolders = {})
    }

    private val last = Post(
        id = "at://did:plc:empty/app.bsky.feed.post/3kempty0001",
        authorHandle = "bram.example.com",
        authorName = "Bram Okafor",
        text = "Three things we learned running a small server for a hundred friends.",
        publishedAtMillis = FIXED_NOW - 26 * 60 * 60 * 1000,
        permalink = "https://bsky.app/profile/bram.example.com/post/3kempty0001",
        stats = PostStats(replies = 4, reposts = 9, quotes = 1, likes = 210)
    )

    @Test
    fun liked() = capture("empty_views_liked_draft") { HomeEmpty("Liked", "No liked posts", "Hold a post, then tap Like.") }

    @Test
    fun likedEdge() = captureEdge("empty_views_liked_draft") { HomeEmpty("Liked", "No liked posts", "Hold a post, then tap Like.") }

    @Test
    fun archived() = capture("empty_views_archived_draft") { HomeEmpty("Archived", "No archived posts", "Hold a post, then tap Archive.") }

    @Test
    fun archivedEdge() = captureEdge("empty_views_archived_draft") { HomeEmpty("Archived", "No archived posts", "Hold a post, then tap Archive.") }

    @Test
    fun folderNoAccounts() = capture("empty_views_folder_no_accounts_draft") { HomeEmpty("News", "Nothing in News", "File accounts here in Folders.", "Open Folders") }

    @Test
    fun folderNoAccountsEdge() = captureEdge("empty_views_folder_no_accounts_draft") { HomeEmpty("News", "Nothing in News", "File accounts here in Folders.", "Open Folders") }

    @Test
    fun folderNoPosts() = capture("empty_views_folder_no_posts_draft") { HomeEmpty("News", "No posts in News", "Pull down to refresh.") }

    @Test
    fun folderNoPostsEdge() = captureEdge("empty_views_folder_no_posts_draft") { HomeEmpty("News", "No posts in News", "Pull down to refresh.") }

    @Test
    fun allNone() = capture("empty_views_all_none_draft") { HomeEmpty("All", "No posts yet", "Pull down to refresh.") }

    @Test
    fun allNoneEdge() = captureEdge("empty_views_all_none_draft") { HomeEmpty("All", "No posts yet", "Pull down to refresh.") }

    @Test
    fun olderFailed() = capture("empty_views_older_failed_draft") { OlderFailed() }

    @Test
    fun olderFailedEdge() = captureEdge("empty_views_older_failed_draft") { OlderFailed() }

    // The real screens, with the app's Koin module and empty stores: Accounts with nobody followed, Search with nothing
    // saved, Saved media with nothing saved. The state is read from disk off the main thread: the picture waits for its
    // words, as the Compose testing guide's waitUntil does
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/ComposeUiTest.kt#waitUntil
    private fun awaiting(text: String): () -> Unit = {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    @Test
    fun accountsNone() = capture("empty_views_accounts_none_draft", interact = awaiting("No accounts yet")) {
        AccountsScreen(onOpenFeed = {}, onOpenPack = {}, onOpenFolders = {})
    }

    @Test
    fun accountsNoneEdge() = captureEdge("empty_views_accounts_none_draft", interact = awaiting("No accounts yet")) {
        AccountsScreen(onOpenFeed = {}, onOpenPack = {}, onOpenFolders = {})
    }

    @Test
    fun accountsFolder() = capture("empty_views_accounts_folder_draft") { AccountsEmpty("News", "Nothing in News", "File accounts here in Folders.", "Open Folders") }

    @Test
    fun accountsFolderEdge() = captureEdge("empty_views_accounts_folder_draft") { AccountsEmpty("News", "Nothing in News", "File accounts here in Folders.", "Open Folders") }

    @Test
    fun searchNone() = capture("empty_views_search_none_draft", interact = awaiting("Nothing saved yet")) {
        SearchScreen(onBack = {}, onOpenPost = {}, onOpenFeed = {})
    }

    @Test
    fun searchNoneEdge() = captureEdge("empty_views_search_none_draft", interact = awaiting("Nothing saved yet")) {
        SearchScreen(onBack = {}, onOpenPost = {}, onOpenFeed = {})
    }

    @Test
    fun searchReady() = capture("empty_views_search_ready_draft") { SearchEmpty(typed = "", placeholder = "Search 1,204 saved posts", line = null) }

    @Test
    fun searchReadyEdge() = captureEdge("empty_views_search_ready_draft") { SearchEmpty(typed = "", placeholder = "Search 1,204 saved posts", line = null) }

    @Test
    fun searchNoMatch() = capture("empty_views_search_nomatch_draft") { SearchEmpty(typed = "zzzq", placeholder = "Search 1,204 saved posts", line = "No saved post matches") }

    @Test
    fun searchNoMatchEdge() = captureEdge("empty_views_search_nomatch_draft") { SearchEmpty(typed = "zzzq", placeholder = "Search 1,204 saved posts", line = "No saved post matches") }

    // Saved media's own content with fixed state (the screen reads its folder off the main thread): the empty grid.
    @Test
    fun savedMedia() = capture("empty_views_saved_media_draft") {
        SavedMediaContent(SavedMediaUiState(loading = false), onBack = {}, onOpenPost = {}, onDeleteAccount = {}, onDeletePost = {})
    }

    @Test
    fun savedMediaEdge() = captureEdge("empty_views_saved_media_draft") {
        SavedMediaContent(SavedMediaUiState(loading = false), onBack = {}, onOpenPost = {}, onDeleteAccount = {}, onDeletePost = {})
    }

    // The Activity log's empty page is drawn by ActivityLogGutterDraftScreenshotTest with the real screen.

    @Test
    fun profile() = capture("empty_views_profile_draft") { Profile() }

    @Test
    fun profileEdge() = captureEdge("empty_views_profile_draft") { Profile() }

    // The wrapper is the screen's heading for TalkBack; the switch inside stays its own button.
    @Composable
    private fun HomeCapsule(folder: String) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            AppBarWithSearch(
                inputField = { SearchCapsuleHint(YidIcons.Search, listOf("Search saved posts"), onClick = {}) },
                navigationIcon = {
                    Box(Modifier.semantics { heading(); contentDescription = "Home" }) {
                        FolderSwitch(icon = YidIcons.Folder, trailingIcon = DraftIcons.ExpandMore, label = folder, expanded = false, onClick = {})
                    }
                }
            )
        }
    }

    // Home on a feed with nothing to show: the capsule with the feed's name, then the state alone.
    @Composable
    private fun HomeEmpty(feed: String, title: String, message: String, action: String? = null) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = LocalReadableInset.current)) {
            HomeCapsule(feed)
            EmptyZone(title = title, message = message, actionLabel = action, onAction = action?.let { {} }, modifier = Modifier.weight(1f))
        }
    }

    // The last card, then the one line and its button, centred, in place of the footer.
    @Composable
    private fun OlderFailed() {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = LocalReadableInset.current)) {
            HomeCapsule("All")
            PostCard(post = last, onClick = {}, onOpenLink = {}, onDownload = {})
            Column(
                Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Older posts did not load",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                BoldButton(onClick = {}) { Text("Try again") }
            }
        }
    }

    // Accounts: nobody followed has the field alone; a folder adds its switch in the capsule. Then the state.
    @Composable
    private fun AccountsEmpty(folder: String?, title: String, message: String, action: String? = null) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = LocalReadableInset.current)) {
            if (folder == null) {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    GlassSearchField(
                        value = "",
                        onValueChange = {},
                        placeholder = "Search a name or paste a link",
                        onCard = false,
                        leadingIcon = { Icon(YidIcons.Search, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions.Default,
                        modifier = Modifier.fillMaxWidth().padding(top = 7.dp).semantics { heading(); contentDescription = "Accounts" }
                    )
                }
            } else {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    AppBarWithSearch(
                        inputField = {
                            SearchCapsuleField(
                                searchIcon = YidIcons.Search,
                                value = "",
                                onValueChange = {},
                                hints = listOf("Search or open a handle", "Search"),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions.Default
                            )
                        },
                        navigationIcon = {
                            Box(Modifier.semantics { heading(); contentDescription = "Accounts" }) {
                                FolderSwitch(icon = YidIcons.Folder, trailingIcon = DraftIcons.ExpandMore, label = folder, expanded = false, onClick = {})
                            }
                        }
                    )
                }
            }
            EmptyZone(title = title, message = message, actionLabel = action, onAction = action?.let { {} }, modifier = Modifier.weight(1f))
        }
    }

    // Search: the capsule with Back, the glass field, and under it one centred line when there is one.
    @Composable
    private fun SearchEmpty(typed: String, placeholder: String, line: String?) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            FloatingTopBar(title = { BarTitle("Search") }, navigationIcon = { BarAction(YidIcons.ArrowBack, "Back", {}) })
            Column(Modifier.padding(horizontal = 16.dp + LocalReadableInset.current), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                GlassSearchField(
                    value = typed,
                    onValueChange = {},
                    placeholder = placeholder,
                    onCard = false,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
                )
                if (line != null) {
                    Text(
                        line,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    // Saved media and Activity log: the floating capsule with Back, then the state.
    @Composable
    private fun BarPage(bar: String, title: String, message: String) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            FloatingTopBar(title = { BarTitle(bar) }, navigationIcon = { BarAction(YidIcons.ArrowBack, "Back", {}) })
            EmptyZone(title = title, message = message, modifier = Modifier.weight(1f))
        }
    }

    // A profile: its header, then the state under it.
    @Composable
    private fun Profile() {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            ScreenBanner(title = "Ada Lindqvist", subtitle = "ada.bsky.social")
            EmptyZone(title = "No posts yet", message = "Pull down to refresh.", modifier = Modifier.weight(1f))
        }
    }
}
