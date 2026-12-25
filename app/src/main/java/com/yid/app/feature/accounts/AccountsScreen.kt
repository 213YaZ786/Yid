package com.yid.app.feature.accounts

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.yid.app.ui.component.GlassSearchField
import com.yid.app.ui.component.HoldAction
import com.yid.app.ui.component.HoldMenu
import com.yid.app.ui.component.LocalLeftHanded
import com.yid.app.ui.component.OneHandedMode
import com.yid.app.ui.component.QuietButton
import com.yid.app.ui.component.ZoneAlertDialog
import com.yid.app.ui.component.ItemLeadingAvatarSize
import com.yid.app.ui.component.ListCapsule
import com.yid.app.ui.component.WholeText
import com.yid.app.ui.glass.LocalGlass
import com.yid.app.core.link.LinkCleaner
import com.yid.app.ui.component.CleanLinkEffect
import com.yid.app.ui.component.rememberHaptics
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.yid.app.ui.component.AppBarWithSearch
import com.yid.app.ui.component.BoldIconButton
import com.yid.app.ui.component.CapsuleMenuOffset
import com.yid.app.ui.component.DropdownMenuGroup
import com.yid.app.ui.component.DropdownMenuItem
import com.yid.app.ui.component.FolderSwitch
import com.yid.app.ui.component.GlassMenu
import com.yid.app.ui.component.SearchCapsuleField
import com.yid.app.ui.component.SelectableDropdownMenuItem
import androidx.compose.ui.platform.LocalContext
import com.yid.app.core.link.PastedText
import android.widget.Toast
import android.content.ClipboardManager
import com.yid.app.core.model.Actor
import com.yid.app.ui.component.EmptyZone
import com.yid.app.ui.component.PageGutter
import androidx.compose.ui.res.pluralStringResource
import com.yid.app.R
import com.yid.app.ui.component.BoldButton
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.FolderDialog
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.AssistChip
import com.yid.app.ui.component.LocalDockPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yid.app.core.link.BskyLink
import com.yid.app.ui.component.Avatar
import com.yid.app.ui.component.relativeTime
import com.yid.app.ui.icon.YidIcons
import org.koin.androidx.compose.koinViewModel

/**
 * Accounts and search merged. One pill search bar on top: it filters the
 * accounts you follow, searches people on Bluesky by name, and when the text
 * is a handle or a link, a card offers to open that profile or follow it.
 * Typing never follows anyone.
 * Unfollowing is in an account's long press menu, as on its profile, and both ask first.
 */
@Composable
fun AccountsScreen(
    onOpenFeed: (String) -> Unit,
    onOpenPack: (BskyLink.Pack) -> Unit,
    onOpenFolders: () -> Unit,
    /** Raised by a tap on this tab while it is shown: the list goes back to its top (YidApp's go). */
    scrollToTop: Int = 0,
    viewModel: AccountsViewModel = koinViewModel()
) {
    val listState = rememberLazyListState()
    // Jerboa's lazyListState.animateScrollToItem(0) on its tab tapped again (YidApp's go cites it).
    LaunchedEffect(scrollToTop) { if (scrollToTop > 0) listState.animateScrollToItem(0) }
    val rows by viewModel.rows.collectAsState()
    val folders by viewModel.folders.collectAsState()
    var filing by remember { mutableStateOf<AccountRow?>(null) }

    filing?.let { row ->
        FolderDialog(
            title = "File @${row.handle}",
            folders = folders,
            selected = row.folder,
            everything = null,
            onSelect = { name ->
                viewModel.setFolder(row.handle, name.orEmpty())
                filing = null
            },
            onDismiss = { filing = null }
        )
    }
    var query by rememberSaveable { mutableStateOf("") }
    // The folder chosen in the capsule's menu, null for All. A folder deleted since is All again.
    var chosenFolder by rememberSaveable { mutableStateOf<String?>(null) }
    val folder = chosenFolder?.takeIf { it in folders }
    var foldersOpen by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val haptics = rememberHaptics()

    val people by viewModel.people.collectAsState()
    val followRefused by viewModel.followRefused.collectAsState()

    // The profile's own question, named with the account: a list has several.
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/feed/FeedScreen.kt#FeedScreen
    var confirmUnfollow by remember { mutableStateOf<AccountRow?>(null) }
    confirmUnfollow?.let { row ->
        ZoneAlertDialog(
            onDismissRequest = { confirmUnfollow = null },
            refuseObscuredTaps = true,
            title = { Text("Unfollow ${row.name ?: "@${row.handle}"}?") },
            confirmButton = {
                QuietButton(onClick = {
                    confirmUnfollow = null
                    haptics.done()
                    viewModel.unfollow(row.handle)
                }) { Text("Unfollow") }
            },
            dismissButton = { QuietButton(onClick = { confirmUnfollow = null }) { Text("Cancel") } }
        )
    }

    // Coming back from a profile may have brought new posts or an avatar.
    LaunchedEffect(Unit) { viewModel.refresh() }
    LaunchedEffect(query) { viewModel.searchPeople(query) }

    val candidate = AccountsViewModel.asHandle(query)
    // A pasted link filters by the handle it names, so a link to an account
    // already followed finds that account instead of matching nothing.
    val trimmed = if ('/' in query) candidate.orEmpty() else query.trim().removePrefix("@")
    val alreadyFollowed = candidate != null &&
        rows.any { it.handle.equals(candidate, ignoreCase = true) }
    val inFolder = if (folder == null) rows else rows.filter { it.folder == folder }
    val visible = if (trimmed.isEmpty()) {
        inFolder
    } else {
        inFolder.filter {
            it.handle.contains(trimmed, ignoreCase = true) ||
                it.name?.contains(trimmed, ignoreCase = true) == true
        }
    }

    fun open(handle: String) {
        focus.clearFocus()
        onOpenFeed(handle)
    }

    // A link to a starter pack or a list opens its page, as open above does for a profile:
    // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/accounts/AccountsScreen.kt#open
    val pack = AccountsViewModel.asPack(query)
    fun open(link: BskyLink.Pack) {
        focus.clearFocus()
        onOpenPack(link)
    }

    // A detour link in the field, from a search engine or another site,
    // becomes the address it stands for; a pasted one then opens like any
    // other paste.
    var openWhenClean by remember { mutableStateOf(false) }
    CleanLinkEffect(
        text = query,
        onClean = { clean ->
            query = clean
            if (openWhenClean) {
                openWhenClean = false
                AccountsViewModel.asHandle(clean)?.let { open(it) }
                AccountsViewModel.asPack(clean)?.let { open(it) }
            }
        },
        onUnreadable = {
            openWhenClean = false
            haptics.reject()
            Toast.makeText(context, "Open the link, then copy the page's address", Toast.LENGTH_SHORT).show()
        }
    )

    /**
     * One tap: read the clipboard, put what it holds in the field, and open
     * the profile it names. A shared sentence goes through PastedText first,
     * so the link inside it is what lands in the field.
     */
    fun paste() {
        val clip = context.getSystemService(ClipboardManager::class.java)
            ?.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(context)
            ?.toString()
            .orEmpty()
        val text = PastedText.query(clip) { "bsky.app/" in it }
        if (text.isEmpty()) {
            haptics.reject()
            Toast.makeText(context, "Nothing to paste", Toast.LENGTH_SHORT).show()
            return
        }
        query = text
        if (LinkCleaner.needsResolving(text)) {
            // Opened once Google has said where it leads, see CleanLinkEffect.
            openWhenClean = true
            focus.clearFocus()
            return
        }
        AccountsViewModel.asHandle(text)?.let { open(it) }
            ?: AccountsViewModel.asPack(text)?.let { open(it) }
            ?: focus.clearFocus()
    }

    // The field's keyboard action and its two buttons, shared by the capsule's field and the lone field.
    // https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/accounts/AccountsScreen.kt#AccountsScreen
    // not ported: AccountsScreen (the screen itself is this file's, only its capsule with the folder switch and menu is
    // rebuilt here)
    // not ported: AccountKind, QueryKind, classify, explain, notice (LinkedIn's address kinds and the line under the field;
    // Bluesky has handles and the search of people, kept below)
    // not ported: animateItem on the rows, the notice and the candidate (point 18, not now)
    // not ported: paste (LinkedOut's reads LinkedIn addresses; this file's own paste() above reads Bluesky links and stays)
    // not ported: open (LinkedOut's takes a kind too; Bluesky has one kind of account)
    val searchActions = KeyboardActions(onSearch = {
        when {
            pack != null -> open(pack)
            candidate != null && !alreadyFollowed -> open(candidate)
            visible.size == 1 -> open(visible.first().handle)
            else -> focus.clearFocus()
        }
    })
    // The Clear icon grows in and out with the field's end, so the field does not jump when the first letter is typed.
    // https://github.com/androidx/androidx/blob/androidx-main/compose/animation/animation/samples/src/main/java/androidx/compose/animation/samples/AnimatedVisibilitySamples.kt#AnimatedVisibilityWithBooleanVisibleParamNoReceiver
    // not ported: AnimatedVisibilityWithBooleanVisibleParamNoReceiver's clickable Box toggling `visible`, its Alignment.Center
    // and its corner radius animated by `transition.animateDp` (the Clear icon is shown by the query, and has no corner)
    // The fade reads the theme's default effects spring, the room its default spatial spring (Suite U19, 2026-12-03).
    // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#MotionScheme
    val fieldActions: @Composable () -> Unit = {
        val motionScheme = MaterialTheme.motionScheme
        AnimatedVisibility(
            visible = query.isNotEmpty(),
            enter = fadeIn(motionScheme.defaultEffectsSpec()) + expandHorizontally(motionScheme.defaultSpatialSpec()),
            exit = fadeOut(motionScheme.defaultEffectsSpec()) + shrinkHorizontally(motionScheme.defaultSpatialSpec())
        ) {
            BoldIconButton(onClick = { query = "" }) {
                Icon(YidIcons.Close, contentDescription = "Clear")
            }
        }
        // Always there, and the clipboard is read only on a tap: reading it to decide whether to show the button would be
        // a read too, and Android raises its notice on every one.
        BoldIconButton(onClick = { paste() }) {
            Icon(YidIcons.Paste, contentDescription = "Paste a link or a handle")
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            // The capsule is the first row of the list, so the whole screen scrolls, under the status bar too.
            contentPadding = PaddingValues(
                start = PageGutter + LocalReadableInset.current,
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                end = PageGutter + LocalReadableInset.current,
                bottom = 16.dp + LocalDockPadding.current
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // The capsule is the first row of the list. Nobody followed: the field alone is the first row, 8 dp under the
            // status bar as the capsule is. The folder choice is the capsule's navigation icon: a menu under it with the
            // folders and their counts, then Manage folders last (Gmail's Manage labels), the shown folder checked; the real
            // search field in its middle.
            // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/SearchBar.kt#AppBarWithSearch
            // not ported: AppBarWithSearch (the app's AppBarWithSearch in ui/component/FeedBanner.kt is its port, used as it is)
            // not ported: DropdownMenuGroup (the app's ui/component/GlassMenu.kt is its port, used as it is)
            if (rows.isNotEmpty()) item(key = "header") {
                Box(Modifier.padding(top = 8.dp)) {
                    AppBarWithSearch(
                        inputField = {
                            SearchCapsuleField(
                                searchIcon = YidIcons.Search,
                                value = query,
                                onValueChange = { query = it },
                                // The folder shown is what is counted; an empty one never says "Search 0 accounts".
                                // https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/accounts/AccountsScreen.kt#AccountsScreen
                                hints = if (inFolder.isEmpty()) listOf("Search or open a handle", "Search") else listOf(
                                    pluralStringResource(R.plurals.search_accounts_or_handle, inFolder.size, inFolder.size),
                                    pluralStringResource(R.plurals.search_accounts, inFolder.size, inFolder.size),
                                    "Search"
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = searchActions
                            )
                        },
                        actions = { fieldActions() },
                        navigationIcon = {
                            // The wrapper is the screen's heading for TalkBack, the switch inside stays its own button.
                            Box(Modifier.semantics { heading(); contentDescription = "Accounts" }) {
                                Box {
                                    FolderSwitch(
                                        icon = YidIcons.Folder,
                                        trailingIcon = YidIcons.ExpandMore,
                                        label = folder ?: "All",
                                        expanded = foldersOpen,
                                        onClick = { foldersOpen = true }
                                    )
                                    GlassMenu(expanded = foldersOpen, onDismissRequest = { foldersOpen = false }, contentOffset = CapsuleMenuOffset) {
                                        DropdownMenuGroup(index = 0, count = 2) {
                                            SelectableDropdownMenuItem(
                                                selected = folder == null,
                                                onClick = { chosenFolder = null; foldersOpen = false },
                                                text = "All",
                                                count = rows.size
                                            )
                                            // With Main alone the folder row would repeat All, so folders come with the first
                                            // one the reader makes, as the filing chip does.
                                            if (folders.size > 1) {
                                                folders.forEach { name ->
                                                    SelectableDropdownMenuItem(
                                                        selected = folder == name,
                                                        onClick = { chosenFolder = name; foldersOpen = false },
                                                        text = name,
                                                        count = rows.count { it.folder == name }
                                                    )
                                                }
                                            }
                                        }
                                        DropdownMenuGroup(index = 1, count = 2) {
                                            DropdownMenuItem(
                                                text = "Manage folders",
                                                onClick = { foldersOpen = false; onOpenFolders() },
                                                leadingIcon = {
                                                    Icon(YidIcons.Tune, contentDescription = null, modifier = Modifier.size(24.dp))
                                                },
                                                trailingIcon = {
                                                    Icon(
                                                        YidIcons.ChevronRight,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(20.dp),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    )
                }
            }
            // The capsule and the bare field are two items with two keys: one leaves while the other arrives at the same
            // place, so neither takes animateItem (the two would overlap and the rows below jump twice). Left as it is.
            if (rows.isEmpty()) item(key = "search") {
                // Nothing to see, but TalkBack still finds the screen's name (the old banner row's Box): 1 dp here, 7 dp of
                // padding below, so the field stays 8 dp down.
                Box(Modifier.size(1.dp).semantics { heading(); contentDescription = "Accounts" })
                val sign: @Composable () -> Unit = { Icon(YidIcons.Search, contentDescription = null) }
                val buttons: @Composable () -> Unit = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(YidIcons.Close, contentDescription = "Clear")
                            }
                        }
                        IconButton(onClick = { paste() }) {
                            Icon(YidIcons.Paste, contentDescription = "Paste a link or a handle")
                        }
                    }
                }
                // Left-handed, the field's buttons are laid first, as the capsule's are (ui/component/OneHanded.kt).
                val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
                GlassSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search people or paste a link",
                    onCard = false,
                    leadingIcon = if (oneHandedMode == OneHandedMode.START) buttons else sign,
                    trailingIcon = if (oneHandedMode == OneHandedMode.START) sign else buttons,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = searchActions,
                    modifier = Modifier.fillMaxWidth().padding(top = 7.dp)
                )
            }
            // The people search found the typed account labelled, or asking for signed-in readers: never offered to
            // follow, one line says why in its place (Frontr's AccountsScreen does the same for a sub marked sensitive).
            val candidateHidden = candidate?.let { typed -> people.firstOrNull { it.handle.equals(typed, ignoreCase = true) } }
                ?.takeIf { it.sensitive || it.signedInOnly }
            // A pasted account whose profile, read at the Follow tap, is labelled, asks for signed-in readers, or could
            // not be read: its line takes the card's place (AccountsViewModel.follow).
            val refusedLine = followRefused?.takeIf { it.first.equals(candidate, ignoreCase = true) }?.second
            if (pack != null) item(key = "pack") { PackCard(link = pack, onOpen = { open(pack) }) }
            if (candidate != null && !alreadyFollowed && (candidateHidden != null || refusedLine != null)) {
                item(key = "candidate-hidden") {
                    Hint(
                        refusedLine
                            ?: if (candidateHidden?.sensitive == true) "This account is marked sensitive" else "This account asks readers to sign in"
                    )
                }
            } else if (candidate != null && !alreadyFollowed) {
                item(key = "candidate") {
                    CandidateCard(
                        handle = candidate,
                        onOpen = { open(candidate) },
                        onFollow = { haptics.done(); viewModel.follow(candidate) }
                    )
                }
            } else if (trimmed.isNotEmpty() && candidate == null && visible.isEmpty() && people.isEmpty()) {
                item(key = "invalid") {
                    Hint("No one found")
                }
            }

            items(visible, key = { it.handle }) { row ->
                AccountCard(
                    row = row,
                    onClick = { open(row.handle) },
                    // Only once the reader has made a folder. With Main alone
                    // the chip would name the one place everything is.
                    onFile = if (folders.size > 1) ({ filing = row }) else null,
                    onUnfollow = { confirmUnfollow = row },
                    onHideReposts = { viewModel.setHideReposts(row.handle, !row.hideReposts) },
                    onHideQuotes = { viewModel.setHideQuotes(row.handle, !row.hideQuotes) }
                )
            }

            // People from the search, those already followed left out: they
            // are in the list above.
            val found = people.filterNot { actor -> rows.any { it.handle.equals(actor.handle, ignoreCase = true) } }
            // People Bluesky labels, or who ask for signed-in readers, are not offered: no card, no avatar fetched.
            // One line in their place says how many and why; the typed account's own line is above.
            val newPeople = found.filterNot { it.sensitive || it.signedInOnly }
            val leftOut = found.filter { (it.sensitive || it.signedInOnly) && !it.handle.equals(candidate, ignoreCase = true) }
            if (newPeople.isNotEmpty()) {
                item(key = "people-title") {
                    Text(
                        "People on Bluesky",
                        style = MaterialTheme.typography.titleMedium,
                        color = LocalGlass.current?.headingTint ?: MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
                items(newPeople, key = { "person-${it.handle}" }) { actor ->
                    PersonCard(actor = actor, onOpen = { open(actor.handle) }, onFollow = { viewModel.follow(actor.handle) })
                }
            }
            if (leftOut.isNotEmpty()) {
                item(key = "people-left-out") {
                    val sensitive = leftOut.count { it.sensitive }
                    val signIn = leftOut.size - sensitive
                    Hint(
                        when {
                            signIn == 0 -> if (sensitive == 1) "1 account marked sensitive" else "$sensitive accounts marked sensitive"
                            sensitive == 0 -> if (signIn == 1) "1 account asks readers to sign in" else "$signIn accounts ask readers to sign in"
                            else -> "${leftOut.size} accounts not shown"
                        }
                    )
                }
            }

            if (pack == null && rows.isEmpty() && trimmed.isEmpty()) {
                item(key = "empty") { EmptyState(Modifier.fillParentMaxHeight(0.7f)) }
            } else if (folder != null && inFolder.isEmpty() && trimmed.isEmpty()) {
                // Each state says its own words (requests.md point 38): a folder with no account.
                item(key = "folder-empty") {
                    EmptyZone(
                        title = "Nothing in $folder",
                        message = "File accounts here in Folders",
                        actionLabel = "Open Folders",
                        onAction = onOpenFolders,
                        modifier = Modifier.fillParentMaxHeight(0.7f)
                    )
                }
            }
        }
    }
}

/**
 * One followed account on the kit's ListCapsule, Dialer's Recents card. A tap opens the account, a long press the suite's
 * HoldMenu (Open, File, what it hides, Unfollow), the capsule drawn twice (in the list and lifted) and the menu opened as
 * the post card does, no swipe because the tabs swipe sideways.
 * https://raw.githubusercontent.com/213YaZ786/LinkedOut/main/app/src/main/java/com/linkedout/app/feature/accounts/AccountsScreen.kt#AccountCard
 * Yiḍ keeps its folder's chip where LinkedOut has the unread count, and its menu gains the two choices of point 64.
 */
@Composable
internal fun AccountCard(
    row: AccountRow,
    onClick: () -> Unit,
    onFile: (() -> Unit)?,
    onUnfollow: () -> Unit,
    onHideReposts: () -> Unit,
    onHideQuotes: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberHaptics()
    var menuOpen by remember { mutableStateOf(false) }
    // The zone's place in its window, which HoldMenu lifts the copy from.
    var bounds by remember { mutableStateOf(Rect.Zero) }
    // The lifted copy takes no tap: its clicks are null.
    val zone: @Composable (Modifier, (() -> Unit)?, (() -> Unit)?) -> Unit = { outer, onTap, onLongClick ->
        ListCapsule(
            onClick = onTap,
            onLongClick = onLongClick,
            modifier = outer.fillMaxWidth(),
            face = { Avatar(url = row.avatarUrl, name = row.name ?: row.handle, size = ItemLeadingAvatarSize) },
            end = {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        // Labelled by Bluesky, or asking for signed-in readers: none of its posts is shown, the row says why.
                        when {
                            row.sensitive -> "Marked sensitive"
                            row.signedInOnly -> "Asks readers to sign in"
                            else -> row.lastPostMillis?.let(::relativeTime) ?: "Not read yet"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // The folder is a control, not a label: tapping the card opens
                    // the account, tapping this files it.
                    if (onFile != null) {
                        AssistChip(
                            onClick = { if (onTap != null) onFile() },
                            label = { WholeText(row.folder, style = MaterialTheme.typography.labelLarge) },
                            leadingIcon = { Icon(YidIcons.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.widthIn(max = 140.dp)
                        )
                    }
                }
            }
        ) {
            // The name whole on the lines it needs, as CallLine's.
            WholeText(row.name ?: "@${row.handle}", style = MaterialTheme.typography.titleMedium)
            if (row.name != null) {
                Text(
                    "@${row.handle}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
    Box(modifier) {
        zone(
            Modifier
                .onGloballyPositioned { bounds = it.boundsInWindow() }
                .graphicsLayer { alpha = if (menuOpen) 0f else 1f },
            onClick,
            { haptics.firm(); menuOpen = true }
        )
        if (menuOpen) {
            HoldMenu(
                bounds = bounds,
                actions = listOfNotNull(
                    HoldAction(YidIcons.Person, "Open", run = onClick),
                    onFile?.let { HoldAction(YidIcons.Folder, "File", run = it) },
                    HoldAction(YidIcons.Repost, if (row.hideReposts) "Show reposts" else "Hide reposts", run = onHideReposts),
                    HoldAction(YidIcons.Quote, if (row.hideQuotes) "Show quotes" else "Hide quotes", run = onHideQuotes),
                    HoldAction(YidIcons.Delete, "Unfollow", danger = true, run = onUnfollow)
                ),
                onDismiss = { menuOpen = false }
            ) { zone(Modifier, null, null) }
        }
    }
}

@Composable
internal fun CandidateCard(handle: String, onOpen: () -> Unit, onFollow: () -> Unit) {
    ListCapsule(
        onClick = onOpen,
        accent = true,
        modifier = Modifier.fillMaxWidth(),
        face = { Avatar(url = null, name = handle, size = ItemLeadingAvatarSize) },
        end = { BoldButton(onClick = onFollow, filled = true) { Text("Follow") } }
    ) {
        // The handle alone: the card is the tap target, its zone says so (no "Tap to" line, point 48) and gives the
        // text its colour.
        WholeText("@$handle", style = MaterialTheme.typography.titleMedium)
    }
}

/** A link to a starter pack or a list in the field: a tap opens its page. */
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/accounts/AccountsScreen.kt#CandidateCard
// not ported: CandidateCard (in app/src/main/java/com/yid/app/feature/accounts/AccountsScreen.kt#CandidateCard)
@Composable
internal fun PackCard(link: BskyLink.Pack, onOpen: () -> Unit) {
    ListCapsule(
        onClick = onOpen,
        accent = true,
        modifier = Modifier.fillMaxWidth(),
        end = { Icon(YidIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(24.dp)) }
    ) {
        WholeText(if (link is BskyLink.StarterPack) "Starter pack" else "List", style = MaterialTheme.typography.titleMedium)
        // A DID says nothing to a reader.
        if (!link.name.startsWith("did:")) WholeText("@${link.name}", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun PersonCard(
    actor: Actor,
    onOpen: () -> Unit,
    onFollow: () -> Unit,
    /** What stands at the card's end: the follow button, or on a pack's page the account's check. */
    end: @Composable () -> Unit = { BoldButton(onClick = onFollow) { Text("Follow") } }
) {
    ListCapsule(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        face = { Avatar(url = actor.avatarUrl, name = actor.displayName ?: actor.handle, size = ItemLeadingAvatarSize) },
        end = end
    ) {
        val name = actor.displayName?.takeIf { it.isNotBlank() }
        WholeText(name ?: "@${actor.handle}", style = MaterialTheme.typography.titleMedium)
        // Without a name the handle is the title, said once, as AccountCard above.
        if (name != null) Text(
            "@${actor.handle}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(24.dp)
    )
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    EmptyZone(
        title = "No accounts yet",
        message = "Search a name or paste a profile link",
        modifier = modifier
    )
}
