package com.yid.app.feature.debug

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.Alignment
import androidx.compose.foundation.lazy.rememberLazyListState
import com.yid.app.ui.component.navigationBarBottom
import androidx.compose.foundation.shape.RoundedCornerShape
import com.yid.app.ui.component.ZoneSurface
import com.yid.app.ui.component.rememberHaptics
import com.yid.app.ui.component.BoldButton
import com.yid.app.ui.component.FloatingFrame
import com.yid.app.ui.component.FloatingTop
import com.yid.app.navigation.LocalReadableInset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.yid.app.ui.component.EmptyZone
import com.yid.app.ui.component.PageGutter
import com.yid.app.ui.glass.LocalGlass
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.yid.app.core.debug.LogExporter
import com.yid.app.core.debug.RequestLog
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Every request and its result, exportable as a text file.
 *
 * The point is that a bug report can carry evidence rather than a description.
 * Nothing here leaves the device unless you export it and send it yourself.
 *
 * [onBack] stays for YidApp's route: the system back leaves the page, nothing on screen calls it.
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/debug/DebugLogScreen.kt#DebugLogScreen
 */
@Composable
fun DebugLogScreen(@Suppress("UNUSED_PARAMETER") onBack: () -> Unit) {
    val log: RequestLog = koinInject()
    val exporter: LogExporter = koinInject()
    val entries by log.entries.collectAsState()
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val snackbar = remember { SnackbarHostState() }
    DebugLogContent(
        entries = entries,
        snackbar = snackbar,
        onCopy = {
            clipboard.setText(AnnotatedString(log.render()))
            haptics.done()
            scope.launch { snackbar.showSnackbar("Log copied") }
        },
        onSave = {
            scope.launch {
                val name = "yid-log-${System.currentTimeMillis()}.txt"
                exporter.exportText(name, log.render())
                    .onSuccess { snackbar.showSnackbar("Saved to Downloads") }
                    .onFailure { snackbar.showSnackbar("Could not save the file") }
            }
        },
        onClear = log::clear
    )
}

/**
 * [DebugLogScreen] without its log, exporter and clipboard, so the screenshot test draws the real page (the hoisting
 * of Frontr's SearchContent). "Activity log" bare and pinned in FloatingFrame's top, as Search's title; the entries
 * scroll under it and fade out. No bar, no back arrow: the system back leaves the page. The bar's Clear is the last of
 * the page's first row, in the error colour, shown only with entries, as Frontr's DebugLogScreen.kt:86-150 (its point
 * 74); the snackbar moves to the frame's overlay.
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/debug/DebugLogScreen.kt#DebugLogScreen
 * not ported: Frontr's stable keys of the entries (point 18, the animations) and its heading of the export (Yiḍ's
 * RequestLog.render takes none).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DebugLogContent(
    entries: List<RequestLog.Entry>,
    snackbar: SnackbarHostState,
    onCopy: () -> Unit,
    onSave: () -> Unit,
    onClear: () -> Unit
) {
    val stamp = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    val listState = rememberLazyListState()
    FloatingFrame(
        bottom = navigationBarBottom(),
        scroll = listState,
        softEdge = true,
        top = { FloatingTop("Activity log") },
        // The snackbar floats over the page's foot, as Scaffold placed it.
        overlay = {
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
        }
    ) { padding ->
        // Nothing recorded: the state alone under the title, one title and one fact (requests.md point 38); no Clear,
        // there is nothing to clear.
        if (entries.isEmpty()) {
            EmptyZone(
                title = "Nothing recorded yet",
                message = "Open a profile",
                modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = LocalReadableInset.current)
            )
            return@FloatingFrame
        }
        // The whole page is one list, the actions its first row. One side gutter, PageGutter, set once here: the
        // title, the row and the entries start on the same line (requests.md point 39).
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = PageGutter + LocalReadableInset.current,
                end = PageGutter + LocalReadableInset.current,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 12.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "actions") {
                // The three actions wrap onto a second line rather than cut a word at 200 % text or on a narrow phone.
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BoldButton(onClick = onCopy) { Text("Copy all") }
                    BoldButton(onClick = onSave) { Text("Save to Downloads") }
                    // Clear empties the log, so it reads in the error colour, last of the row.
                    BoldButton(onClick = onClear) { Text("Clear", color = LocalGlass.current?.errorTint ?: MaterialTheme.colorScheme.error) }
                }
            }

            items(entries.reversed()) { entry ->
                ZoneSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            "${stamp.format(Date(entry.atMillis))}  ${entry.kind}  ${entry.outcome}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            entry.url,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val meta = buildList {
                            entry.httpStatus?.let { add("http $it") }
                            entry.durationMillis?.let { add("${it}ms") }
                            entry.bodyBytes?.let { add("$it bytes") }
                        }
                        if (meta.isNotEmpty()) {
                            // The details joined with a comma, never a dot or a dash (the readers' plain text rule).
                            Text(
                                meta.joinToString(", "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        entry.detail?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
