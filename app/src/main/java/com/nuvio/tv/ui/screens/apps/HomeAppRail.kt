package com.nuvio.tv.ui.screens.apps

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.tv.R
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val RAIL_WIDTH = 124.dp
private val TILE_WIDTH = 92.dp
private val TILE_HEIGHT = 52.dp

/** The last list read, so returning to Home shows the strip at once while it is read again. */
private var lastApps: List<InstalledApp> = emptyList()

private suspend fun readApps(context: Context): List<InstalledApp> =
    withContext(Dispatchers.IO) { loadInstalledApps(context) }.also { lastApps = it }

/**
 * Home with the installed apps in a vertical strip on its leading side. Left from the first card of
 * a row enters the strip, Right returns to the row. The strip keeps its width while the list loads,
 * so Home is not laid out twice. The apps (in the person's order, minus hidden ones) are shared with
 * the content through [LocalAppsState]; holding OK on one opens its menu: move up or down, or hide.
 */
@Composable
fun HomeWithApps(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var generation by remember { mutableIntStateOf(0) }
    var prefsVersion by remember { mutableIntStateOf(0) }
    // Apps get installed and removed while we are in the background.
    LifecycleResumeEffect(Unit) {
        generation++
        onPauseOrDispose { }
    }
    val all by produceState(lastApps, generation) { value = readApps(context) }
    val controller = remember { AppsController(context) { prefsVersion++ } }
    val state = remember(all, prefsVersion) {
        val hidden = controller.hidden()
        val arranged = controller.arrange(all)
        val visible = arranged.filter { it.packageName !in hidden }
        val byPackage = visible.associateBy { it.packageName }
        AppsState(
            visible = visible,
            recent = controller.recent().mapNotNull { byPackage[it] }.take(8),
            hiddenCount = arranged.size - visible.size,
            controller = controller
        )
    }
    CompositionLocalProvider(LocalAppsState provides state) {
        Row(Modifier.fillMaxSize()) {
            AppRail()
            Box(Modifier.weight(1f).fillMaxHeight()) { content() }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AppRail() {
    val context = LocalContext.current
    val state = LocalAppsState.current
    val controller = state.controller
    var menuFor by remember { mutableStateOf<InstalledApp?>(null) }
    val rows = LocalContentFocusRequester.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val enterDirection = if (rtl) FocusDirection.Right else FocusDirection.Left
    val backKey = if (rtl) Key.DirectionLeft else Key.DirectionRight

    LazyColumn(
        modifier = Modifier
            .width(RAIL_WIDTH)
            .fillMaxHeight()
            .padding(top = NuvioTheme.marquee.topBar.contentTop)
            // A key handler, as the top bar's Down: spatial search could pick a tab instead of a row.
            .onPreviewKeyEvent { event ->
                event.type == KeyEventType.KeyDown &&
                    event.key == backKey &&
                    runCatching { rows.requestFocus() }.getOrDefault(false)
            }
            // Only a move toward the strip enters it: Up, Down and Home's own focus requests do not.
            .focusProperties {
                onEnter = {
                    if (requestedFocusDirection != enterDirection) cancelFocusChange()
                }
            }
            .focusGroup(),
        contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(state.visible, key = { it.packageName }) { app ->
            AppCard(
                app = app,
                onClick = {
                    controller?.opened(app)
                    open(context, app.launch)
                },
                onLongClick = { if (controller != null) menuFor = app },
                labelOnFocusOnly = true
            )
        }
        if (state.hiddenCount > 0 && controller != null) {
            item(key = "show_hidden") {
                Card(onClick = controller::showAll, modifier = Modifier.size(TILE_WIDTH, TILE_HEIGHT)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.apps_show_hidden, state.hiddenCount),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    val target = menuFor
    if (target != null && controller != null) {
        val index = state.visible.indexOfFirst { it.packageName == target.packageName }
        AppMenu(
            app = target,
            canMoveUp = index > 0,
            canMoveDown = index in 0 until state.visible.lastIndex,
            onMoveUp = { controller.move(target, -1, state.visible) },
            onMoveDown = { controller.move(target, 1, state.visible) },
            onHide = { controller.hide(target); menuFor = null },
            onDismiss = { menuFor = null }
        )
    }
}

/** An app's banner or icon over its name; [onLongClick] (hold OK) opens the rail's menu. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun AppCard(
    app: InstalledApp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    labelOnFocusOnly: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Card(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = Modifier.size(TILE_WIDTH, TILE_HEIGHT).onFocusChanged { focused = it.isFocused }
        ) {
            Image(
                bitmap = app.art,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
        Text(
            text = app.label,
            style = MaterialTheme.typography.labelSmall,
            // In the rail the name appears only on the focused app; its space is kept so nothing shifts.
            color = if (labelOnFocusOnly && !focused) androidx.compose.ui.graphics.Color.Transparent else NuvioTheme.colors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(TILE_WIDTH).padding(top = 4.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AppMenu(
    app: InstalledApp,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onHide: () -> Unit,
    onDismiss: () -> Unit
) {
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .background(NuvioTheme.colors.BackgroundElevated, RoundedCornerShape(16.dp))
                .padding(24.dp)
                .width(300.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(app.label, style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
            // Disabled moves are left out, so focus never lands on a button that does nothing.
            if (canMoveUp) MenuButton(stringResource(R.string.apps_move_up), onMoveUp, Modifier.focusRequester(first))
            if (canMoveDown) {
                MenuButton(
                    stringResource(R.string.apps_move_down),
                    onMoveDown,
                    if (canMoveUp) Modifier else Modifier.focusRequester(first)
                )
            }
            MenuButton(
                stringResource(R.string.apps_hide),
                onHide,
                if (canMoveUp || canMoveDown) Modifier else Modifier.focusRequester(first)
            )
            MenuButton(stringResource(R.string.apps_done), onDismiss)
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MenuButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(onClick = onClick, modifier = modifier.fillMaxWidth()) { Text(label) }
}
