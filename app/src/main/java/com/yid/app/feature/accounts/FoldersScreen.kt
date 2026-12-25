package com.yid.app.feature.accounts

import com.yid.app.ui.component.ZoneAlertDialog
import com.yid.app.ui.component.ZoneSurface
import com.yid.app.ui.component.WholeText
import androidx.compose.ui.graphics.Color
import com.yid.app.ui.component.rememberHaptics
import com.yid.app.ui.component.BoldButton
import com.yid.app.ui.component.BarTitle
import com.yid.app.ui.component.DialogNameField
import com.yid.app.ui.component.HoldAction
import com.yid.app.ui.component.HoldMenu
import com.yid.app.ui.component.MovableAction
import com.yid.app.ui.component.TopActionSize
import com.yid.app.ui.component.navigationBarBottom
import com.yid.app.ui.component.rememberDialogNameState
import com.yid.app.ui.component.statusBarTop
import com.yid.app.ui.glass.LocalGlass
import com.yid.app.ui.glass.LocalGlassBackdrop
import com.yid.app.ui.glass.glassSource
import com.yid.app.ui.glass.rememberGlassBackdrop
import com.yid.app.data.settings.SettingsStore
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Box
import org.koin.compose.koinInject
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.heightIn
import com.yid.app.ui.component.QuietButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yid.app.core.model.FollowedAccount
import com.yid.app.navigation.LocalReadableInset
import com.yid.app.ui.component.Avatar
import com.yid.app.ui.icon.YidIcons
import org.koin.androidx.compose.koinViewModel

/**
 * Folders, and what is in them.
 *
 * A folder exists as soon as it is created, empty, and Home can show it at
 * once. One folder holds an account, never two, so filing is moving: opening
 * a folder lists every account you follow, a tap moves one in, a second tap
 * sends it back to Main. Main is where an account lands when it has been put
 * nowhere, so it can be neither renamed nor deleted.
 */
// Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/accounts/FoldersScreen.kt#FoldersScreen
// (point 52): the page split into FoldersScreen (view model, dialogs, store) and FoldersContent (the page drawn from what
// it is given), the delete dialog DeleteFolderDialog, the row a whole tap target with a long press menu.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("UNUSED_PARAMETER")
fun FoldersScreen(
    // Kept for the caller: the system back gesture does the going back now, the arrow is gone.
    onBack: () -> Unit,
    viewModel: AccountsViewModel = koinViewModel(),
    store: SettingsStore = koinInject()
) {
    val rows by viewModel.rows.collectAsState()
    val folders by viewModel.folders.collectAsState()
    var open by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    val haptics = rememberHaptics()

    if (creating) {
        NameDialog(
            title = "New folder",
            initial = "",
            confirm = "Create",
            onConfirm = { name ->
                creating = false
                // Written now, empty, so Home can offer it before anything is
                // filed in it, and opened so filing can start right away.
                open = viewModel.createFolder(name)
            },
            onDismiss = { creating = false }
        )
    }

    renaming?.let { from ->
        NameDialog(
            title = "Rename $from",
            initial = from,
            confirm = "Rename",
            onConfirm = { name ->
                // The store answers with the name the folder really has now,
                // which after a merge is the other folder's spelling. LinkedOut
                // kept the typed name open and showed a folder that no longer
                // existed.
                val renamed = viewModel.renameFolder(from, name)
                if (open == from && renamed != null) open = renamed
                renaming = null
            },
            onDismiss = { renaming = null }
        )
    }

    deleting?.let { name ->
        DeleteFolderDialog(
            name = name,
            count = rows.count { it.folder == name },
            onDelete = {
                haptics.done()
                viewModel.deleteFolder(name)
                if (open == name) open = null
                deleting = null
            },
            onDismiss = { deleting = null }
        )
    }

    // No bar and no arrow, the title first in the list, a movable New folder over the page. The system gesture goes
    // back. The page's ground is painted under the whole app, see MainActivity.
    val settings by store.settings.collectAsState()
    FoldersContent(
        rows = rows,
        folders = folders,
        open = open,
        snapFraction = settings.foldersButtonSnap,
        onSnapFraction = { fraction -> store.update { it.copy(foldersButtonSnap = fraction) } },
        onToggle = { name -> open = if (open == name) null else name },
        onRename = { renaming = it },
        onDelete = { deleting = it },
        onFile = { row, name ->
            // Filing is moving, so it answers like something taken.
            haptics.firm()
            viewModel.setFolder(row.handle, if (row.folder == name) FollowedAccount.MAIN else name)
        },
        onCreate = { creating = true }
    )
}

/**
 * The page of [FoldersScreen] without its view model, dialogs or store: the same list and the same button, drawn from
 * what it is given, so the screenshot test draws the real page. State hoisting, as
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/accounts/FoldersScreen.kt#FoldersContent
 * Yiḍ keeps its list recorded as the glass backdrop (point 13), so the button bends the folders it floats over.
 */
@Composable
internal fun FoldersContent(
    rows: List<AccountRow>,
    folders: List<String>,
    open: String?,
    snapFraction: Float?,
    onSnapFraction: (Float) -> Unit,
    onToggle: (String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: (String) -> Unit,
    onFile: (AccountRow, String) -> Unit,
    onCreate: () -> Unit
) {
    val density = LocalDensity.current
    val statusTop = statusBarTop()
    val navigationBottom = navigationBarBottom()
    // The extended button's measured height (200 % text makes it taller): the room left under the last folder follows it.
    var buttonHeight by remember { mutableStateOf(with(density) { TopActionSize.roundToPx() }) }
    val look = LocalGlass.current
    val motion = MaterialTheme.motionScheme
    val backdrop = rememberGlassBackdrop()
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop.takeIf { look != null }) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().then(if (look != null) Modifier.glassSource(backdrop, look) else Modifier),
            contentPadding = PaddingValues(
                start = 16.dp + LocalReadableInset.current,
                end = 16.dp + LocalReadableInset.current,
                top = 0.dp,
                // The button's measured height (200 % text makes it taller), its 16 dp margin and a 16 dp gap.
                bottom = navigationBottom + 16.dp + with(density) { buttonHeight.toDp() } + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // The title on the page, no zone, first in the list: it scrolls away with it.
            item(key = "title") {
                Box(
                    Modifier.fillMaxWidth().padding(top = statusTop + 16.dp, bottom = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) { BarTitle("Folders") }
                }
            }
            items(folders, key = { it }) { name ->
                FolderZone(
                    name = name,
                    rows = rows,
                    open = open == name,
                    modifier = Modifier.animateItem(motion.defaultEffectsSpec(), motion.defaultSpatialSpec(), motion.defaultEffectsSpec()),
                    onToggle = { onToggle(name) },
                    onRename = { onRename(name) },
                    onDelete = { onDelete(name) },
                    onFile = { row -> onFile(row, name) }
                )
            }
        }
        MovableAction(
            extended = true,
            onHeight = { buttonHeight = it },
            icon = YidIcons.Add,
            label = "New folder",
            snapFraction = snapFraction,
            onSnapFraction = onSnapFraction,
            onClick = onCreate,
            // Never moved, it starts at the bottom centre (the bottom edge's middle), within both thumbs' reach.
            startFraction = 2.5f
        )
    }
    }
}

// The folder as one row, as https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/accounts/FoldersScreen.kt#FolderZone
// The long press menu is HoldMenu as PostActionsOverlay opens it: a flag, the row's bounds, the row drawn again as `held`.
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderZone(
    name: String,
    rows: List<AccountRow>,
    open: Boolean,
    onToggle: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onFile: (AccountRow) -> Unit,
    modifier: Modifier = Modifier
) {
    val editable = name != FollowedAccount.MAIN
    var bounds by remember { mutableStateOf(Rect.Zero) }
    var menuOpen by remember { mutableStateOf(false) }
    if (menuOpen && editable) {
        val widthDp = with(LocalDensity.current) { bounds.width.toDp() }
        HoldMenu(
            bounds = bounds,
            actions = listOf(
                HoldAction(YidIcons.Edit, "Rename", run = onRename),
                HoldAction(YidIcons.Delete, "Delete", danger = true, run = onDelete)
            ),
            onDismiss = { menuOpen = false }
        ) {
            Box(Modifier.width(widthDp)) { FolderBody(name, rows, open, editable, {}, {}, {}, {}, {}) }
        }
    }
    Box(
        modifier
            .onGloballyPositioned { bounds = it.boundsInWindow() }
            .graphicsLayer { alpha = if (menuOpen) 0f else 1f }
    ) {
        FolderBody(name, rows, open, editable, onToggle, { menuOpen = editable }, onRename, onDelete, onFile)
    }
}

// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/accounts/FoldersScreen.kt#FolderBody
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderBody(
    name: String,
    rows: List<AccountRow>,
    open: Boolean,
    editable: Boolean,
    onToggle: () -> Unit,
    onHold: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onFile: (AccountRow) -> Unit
) {
    val count = rows.count { it.folder == name }
    val motion = MaterialTheme.motionScheme
    val turn by animateFloatAsState(if (open) 180f else 0f, motion.fastSpatialSpec(), label = "chevron")
    ZoneSurface(
        shape = ShapeDefaults.ExtraLarge,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth()) {
            // A transparent tap target inside the zone: a tap opens or closes it, a long press holds it.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "$name, ${if (open) "open" else "closed"}" }
                    .combinedClickable(role = Role.Button, onClick = onToggle, onLongClick = onHold)
                    .heightIn(min = 64.dp)
                    .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    WholeText(name, style = MaterialTheme.typography.titleMedium)
                    AnimatedContent(targetState = count, transitionSpec = fadeThrough(MaterialTheme.motionScheme), label = "folderCount") { shown ->
                        Text(
                            when (shown) {
                                0 -> "Empty"
                                1 -> "1 account"
                                else -> "$shown accounts"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    YidIcons.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.padding(start = 12.dp).size(24.dp).graphicsLayer { rotationZ = turn }
                )
            }

            AnimatedVisibility(
                visible = open,
                enter = fadeIn(motion.defaultEffectsSpec()) + expandVertically(motion.defaultSpatialSpec()),
                exit = fadeOut(motion.fastEffectsSpec()) + shrinkVertically(motion.defaultSpatialSpec())
            ) {
                Column(Modifier.padding(bottom = 8.dp)) {
                    if (rows.isEmpty()) {
                        Text(
                            "No account followed",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(16.dp)
                        )
                    }
                    rows.forEach { row ->
                        val here = row.folder == name
                        // A row inside the folder's zone: androidx Surface(onClick), transparent, in
                        // TextButton's shape and height, never a second glass zone.
                        Surface(
                            onClick = { onFile(row) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                            // Large (16 dp), not TextButton's pill: a row of several lines is taller than wide at its
                            // ends, and a pill's half height radius clipped the avatar at its top left corner.
                            shape = ShapeDefaults.Large,
                            color = Color.Transparent,
                            // A name reads in the text's own colour: the accent fell under 4.5 to 1 on the zone by day.
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = ButtonDefaults.MinHeight)
                                    .padding(ButtonDefaults.TextButtonContentPadding),
                                horizontalArrangement = Arrangement.Center,
                                // Top: the avatar stays at the first line when the text wraps; its box keeps 28 dp
                                // whatever the text column asks (a Row shrinks an unweighted child it cannot fit).
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(Modifier.size(28.dp).align(Alignment.Top)) {
                                    Avatar(url = row.avatarUrl, name = row.name ?: row.handle, size = 28.dp)
                                }
                                // The account's name, and under it the folder it is filed in when that is another one.
                                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                    WholeText(row.name ?: "@${row.handle}", style = MaterialTheme.typography.bodyMedium)
                                    if (!here) {
                                        Text(
                                            row.folder,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (here) {
                                    Icon(
                                        YidIcons.Check,
                                        contentDescription = "Filed here",
                                        modifier = Modifier.padding(start = 8.dp).size(18.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                    if (editable) {
                        // Centred at the zone's bottom; the two buttons wrap under each other when they do not fit.
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            BoldButton(onClick = onRename) { Text("Rename") }
                            BoldButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
}

// A swap through nothing: the old content out on the theme's fast effects spring, the new one in on its default effects
// spring (Suite U19, 2026-12-03), never clipped while the size changes (SizeTransform). Material 3's fade through, as
// AnimatedContent's sample swaps its states:
// https://github.com/213YaZ786/LinkedOut/blob/main/app/src/main/java/com/linkedout/app/feature/accounts/FoldersScreen.kt#fadeThrough
// https://github.com/androidx/androidx/blob/androidx-main/compose/animation/animation/samples/src/main/java/androidx/compose/animation/samples/AnimatedContentSamples.kt#SimpleAnimatedContentSample
// https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#MotionScheme
// not ported: SimpleAnimatedContentSample's ContentState, Foo, Bar, Baz and their boxes (the state is the count)
// not ported: expressive, standard (MotionScheme's own schemes: the theme picks one, this reads the one it is given)
private fun <S> fadeThrough(motionScheme: MotionScheme): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
    (fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec())).using(SizeTransform(clip = false, sizeAnimationSpec = { _, _ -> motionScheme.defaultSpatialSpec() }))
}

/**
 * Delete a folder: the title, the count of its accounts going back to Main as the one line (none for an empty
 * folder), Delete and Cancel. Drops touches while another app's window covers it.
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/accounts/FoldersScreen.kt#DeleteFolderDialog
 */
@Composable
internal fun DeleteFolderDialog(name: String, count: Int, onDelete: () -> Unit, onDismiss: () -> Unit) {
    ZoneAlertDialog(
        onDismissRequest = onDismiss,
        refuseObscuredTaps = true,
        title = { Text("Delete $name?") },
        text = if (count == 0) null else {
            { Text("$count ${if (count == 1) "account goes" else "accounts go"} back to ${FollowedAccount.MAIN}") }
        },
        confirmButton = { BoldButton(filled = true, onClick = onDelete) { Text("Delete") } },
        dismissButton = { QuietButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// New folder and Rename take the kit's DialogNameField (Android Files' New folder field): label that rises, cursor at the
// start, Rename selects the whole name, Done creates when not blank.
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/accounts/FoldersScreen.kt#NameDialog
@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirm: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberDialogNameState(initial, selectAll = initial.isNotEmpty())
    val name = state.text.toString()
    ZoneAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            DialogNameField(state, "Folder name", onDone = { if (name.isNotBlank()) onConfirm(name) })
        },
        confirmButton = {
            BoldButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank(), filled = true) { Text(confirm) }
        },
        dismissButton = { QuietButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
