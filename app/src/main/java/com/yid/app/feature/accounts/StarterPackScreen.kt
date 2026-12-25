package com.yid.app.feature.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.yid.app.R
import com.yid.app.core.common.AppError
import com.yid.app.core.link.BskyLink
import com.yid.app.core.model.Actor
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.DropdownMenuGroup
import com.yid.app.ui.component.EmptyZone
import com.yid.app.ui.component.ErrorPanel
import com.yid.app.ui.component.FloatingPane
import com.yid.app.ui.component.GlassCheck
import com.yid.app.ui.component.GlassMenu
import com.yid.app.ui.component.LoadingMark
import com.yid.app.ui.component.LocalLeftHanded
import com.yid.app.ui.component.QuietButton
import com.yid.app.ui.component.RejectOnFailure
import com.yid.app.ui.component.SelectableDropdownMenuItem
import com.yid.app.ui.component.WholeText
import com.yid.app.ui.component.navigationBarBottom
import com.yid.app.ui.component.rememberHaptics
import com.yid.app.ui.component.statusBarTop
import com.yid.app.ui.glass.ElevationTokens
import com.yid.app.ui.glass.LocalGlass
import com.yid.app.ui.glass.LocalGlassBackdrop
import com.yid.app.ui.glass.glassSource
import com.yid.app.ui.glass.rememberGlassBackdrop
import com.yid.app.ui.icon.YidIcons
import org.koin.androidx.compose.koinViewModel

/** The accounts of the starter pack or the list [uri] names, to follow at once. */
// https://raw.githubusercontent.com/bluesky-social/social-app/main/src/screens/StarterPack/StarterPackScreen.tsx#StarterPackScreen
// The page's People tab alone: Yiḍ follows accounts, a pack's feeds, posts, sharing and sign up are Bluesky's.
@Composable
fun StarterPackScreen(
    uri: String,
    onOpenFeed: (String) -> Unit,
    viewModel: StarterPackViewModel = koinViewModel()
) {
    val state by viewModel.state.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val folders by viewModel.folders.collectAsState()
    val haptics = rememberHaptics()
    RejectOnFailure(state.error)

    LaunchedEffect(uri) { viewModel.load(uri) }

    StarterPackScreenLoaded(
        state = state,
        followed = remember(accounts) { accounts.mapTo(HashSet()) { it.handle.lowercase() } },
        folders = folders,
        onRetry = viewModel::retry,
        onOpenFeed = onOpenFeed,
        onPress = viewModel::onPress,
        onFolder = viewModel::setFolder,
        onFollowAll = {
            haptics.done()
            viewModel.onFollowAll()
        }
    )
}

/** [StarterPackScreen] over data handed in, so the screenshot test draws the real page. [followed] is in lower case. */
// The Folders page's own frame: no bar and no arrow, the title first in the list, the action floating at the bottom centre.
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/feature/accounts/FoldersScreen.kt#FoldersContent
// not ported: FoldersContent (in app/src/main/java/com/yid/app/feature/accounts/FoldersScreen.kt#FoldersContent)
@Composable
internal fun StarterPackScreenLoaded(
    state: StarterPackUiState,
    followed: Set<String>,
    folders: List<String>,
    onRetry: () -> Unit,
    onOpenFeed: (String) -> Unit,
    onPress: (Actor) -> Unit,
    onFolder: (String?) -> Unit,
    onFollowAll: () -> Unit
) {
    val density = LocalDensity.current
    val statusTop = statusBarTop()
    val navigationBottom = navigationBarBottom()
    val starterPack = state.starterPack
    val count = state.listItems(followed).size
    // The buttons' measured height (200 % text makes them taller, a narrow window stacks them): the room left under the
    // last account follows it.
    var buttonHeight by remember { mutableStateOf(0) }
    val look = LocalGlass.current
    val backdrop = rememberGlassBackdrop()
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop.takeIf { look != null }) {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().then(if (look != null) Modifier.glassSource(backdrop, look) else Modifier),
                contentPadding = PaddingValues(
                    start = 16.dp + LocalReadableInset.current,
                    end = 16.dp + LocalReadableInset.current,
                    top = statusTop,
                    bottom = navigationBottom + 16.dp + if (count > 0) with(density) { buttonHeight.toDp() } + 16.dp else 0.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when {
                    state.loading -> item(key = "loading") {
                        Box(Modifier.fillParentMaxHeight(0.8f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            LoadingMark(size = 72.dp)
                        }
                    }
                    state.error is AppError.AccountNotFound -> item(key = "gone") {
                        EmptyZone(
                            title = if (state.link is BskyLink.AccountList) "This list is gone" else "This starter pack is gone",
                            message = "",
                            modifier = Modifier.fillParentMaxHeight(0.8f)
                        )
                    }
                    state.error != null -> item(key = "error") {
                        ErrorPanel(error = state.error, onRetry = onRetry, modifier = Modifier.fillParentMaxHeight(0.8f))
                    }
                    starterPack == null -> Unit
                    starterPack.neverShown -> item(key = "hidden") {
                        val kind = if (state.link is BskyLink.AccountList) "This list" else "This starter pack"
                        EmptyZone(
                            title = if (starterPack.sensitive) "$kind is marked sensitive" else "$kind asks readers to sign in",
                            message = "",
                            modifier = Modifier.fillParentMaxHeight(0.8f)
                        )
                    }
                    else -> {
                        item(key = "title") { Header(starterPack.displayName, starterPack.creator, starterPack.bio, onOpenFeed) }
                        items(starterPack.accounts, key = { it.handle }) { profile ->
                            WizardProfileCard(
                                profile = profile,
                                included = state.included(profile),
                                followed = profile.handle.lowercase() in followed,
                                onOpen = { onOpenFeed(profile.handle) },
                                onPress = { onPress(profile) }
                            )
                        }
                        if (starterPack.accounts.isEmpty()) item(key = "empty") {
                            EmptyZone(title = "No accounts", message = "", modifier = Modifier.fillParentMaxHeight(0.5f))
                        }
                        if (starterPack.leftOut > 0) item(key = "left-out") {
                            Hint(pluralStringResource(R.plurals.accounts_not_shown, starterPack.leftOut, starterPack.leftOut))
                        }
                    }
                }
            }
            if (count > 0) FollowAll(
                count = count,
                folder = state.targetFolder(folders),
                packFolder = state.packFolder(folders),
                folders = folders,
                onFolder = onFolder,
                onFollowAll = onFollowAll,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp + LocalReadableInset.current)
                    .padding(bottom = navigationBottom + 16.dp)
                    .onSizeChanged { buttonHeight = it.height }
            )
        }
    }
}

/** The pack's name, who made it, a tap on it opening the profile, and its words as they were written. */
// https://raw.githubusercontent.com/bluesky-social/social-app/main/src/screens/StarterPack/StarterPackScreen.tsx#L409-L505
@Composable
private fun Header(title: String, creator: Actor?, richText: String?, onOpenFeed: (String) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        WholeText(
            title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, textDirection = TextDirection.Content),
            color = LocalGlass.current?.headingTint ?: MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        if (creator != null) QuietButton(onClick = { onOpenFeed(creator.handle) }) {
            WholeText("By @${creator.handle}", style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
        if (richText != null) Text(
            richText,
            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

/** An account of the pack on the Accounts page's card, its check at the end, or the word for one already followed. */
// https://raw.githubusercontent.com/bluesky-social/social-app/main/src/components/StarterPack/Wizard/WizardListCard.tsx#WizardProfileCard
// not ported: onPress (in app/src/main/java/com/yid/app/feature/accounts/StarterPackViewModel.kt#onPress)
// Its feed cards, its remove button and its profile limit belong to making a pack, which needs an account.
@Composable
private fun WizardProfileCard(profile: Actor, included: Boolean, followed: Boolean, onOpen: () -> Unit, onPress: () -> Unit) {
    PersonCard(
        actor = profile,
        onOpen = onOpen,
        onFollow = onPress,
        end = {
            if (followed) {
                Text("Followed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                GlassCheck(
                    checked = included,
                    onCheckedChange = { onPress() },
                    modifier = Modifier.semantics { contentDescription = "Follow @${profile.handle}" }
                )
            }
        }
    )
}

/**
 * The folder pill then the button, side by side at the bottom centre, the pill above when the window is too narrow for
 * both. For a left hand they trade sides and the pill stays above: Material's own row of dialog buttons, which flips the
 * direction of the row alone.
 */
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AlertDialog.kt#AlertDialogFlowRow
// not ported: AlertDialogFlowRow (in app/src/main/java/com/yid/app/ui/component/ZoneDialog.kt#AlertDialogFlowRow)
@Composable
private fun FollowAll(
    count: Int,
    folder: String,
    packFolder: String,
    folders: List<String>,
    onFolder: (String?) -> Unit,
    onFollowAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val originalLayoutDirection = LocalLayoutDirection.current
    val mainAxis = if (LocalLeftHanded.current) originalLayoutDirection.flip() else originalLayoutDirection
    CompositionLocalProvider(LocalLayoutDirection provides mainAxis) {
        FlowRow(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides originalLayoutDirection) {
                FolderPill(folder = folder, packFolder = packFolder, folders = folders, onFolder = onFolder)
                ExtendedAction(count = count, onClick = onFollowAll)
            }
        }
    }
}

// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AlertDialog.kt#flip
private fun LayoutDirection.flip(): LayoutDirection =
    when (this) {
        LayoutDirection.Ltr -> LayoutDirection.Rtl
        LayoutDirection.Rtl -> LayoutDirection.Ltr
    }

/** Where the accounts go: a new folder named after the pack, or any folder there is, picked in the kit's menu. */
// The kit's MenuPill over a list that scrolls under it, so it takes the page's backdrop, and its name is never cut:
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/ui/component/GlassMenu.kt#MenuPill
// not ported: MenuPill (in app/src/main/java/com/yid/app/ui/component/GlassMenu.kt#MenuPill)
@Composable
private fun FolderPill(folder: String, packFolder: String, folders: List<String>, onFolder: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val isNew = packFolder !in folders
    Box {
        FloatingPane(
            shape = CircleShape,
            onClick = { expanded = true },
            shadowElevation = ElevationTokens.Level3,
            modifier = Modifier.semantics {
                contentDescription = "Folder, $folder"
                stateDescription = if (expanded) "Expanded" else "Collapsed"
            }
        ) {
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(YidIcons.Folder, contentDescription = null, modifier = Modifier.size(20.dp))
                WholeText(folder, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f, fill = false))
                Icon(YidIcons.ExpandMore, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
        GlassMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (isNew) DropdownMenuGroup(index = 0, count = 2) {
                SelectableDropdownMenuItem(
                    selected = folder == packFolder,
                    onClick = { onFolder(null); expanded = false },
                    text = "New folder, $packFolder"
                )
            }
            DropdownMenuGroup(index = if (isNew) 1 else 0, count = if (isNew) 2 else 1) {
                folders.forEach { name ->
                    SelectableDropdownMenuItem(
                        selected = folder == name,
                        onClick = { onFolder(name); expanded = false },
                        text = name
                    )
                }
            }
        }
    }
}

/** The kit's extended button as Folders has it, standing still beside the pill, its words never cut at 200 %. */
// https://raw.githubusercontent.com/213YaZ786/Yid/main/app/src/main/java/com/yid/app/ui/component/MovableAction.kt#ExtendedAction
@Composable
private fun ExtendedAction(count: Int, onClick: () -> Unit) {
    val label = pluralStringResource(R.plurals.follow_accounts_label, count, count)
    FloatingPane(
        shape = ShapeDefaults.ExtraLarge,
        accent = true,
        onClick = onClick,
        shadowElevation = ElevationTokens.Level3,
        modifier = Modifier.semantics { contentDescription = label }
    ) {
        Row(
            Modifier.heightIn(min = 80.dp).padding(start = 26.dp, end = 26.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(YidIcons.PersonAdd, contentDescription = null, modifier = Modifier.size(28.dp), tint = LocalContentColor.current)
            Spacer(Modifier.width(12.dp))
            WholeText("Follow $count", style = MaterialTheme.typography.titleLarge, color = LocalContentColor.current)
        }
    }
}
