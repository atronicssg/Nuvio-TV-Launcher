package com.nuvio.tv.ui.screens.apps

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val COLUMNS = 5

/** Launcher: every installed app, then the device settings tiles. */
@Composable
fun AppsScreen() {
    val context = LocalContext.current
    // Re-read on every resume: apps get installed and removed while we are in the background.
    var generation by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        generation++
        onPauseOrDispose { }
    }
    val apps by produceState(emptyList<InstalledApp>(), generation) {
        value = withContext(Dispatchers.IO) { loadInstalledApps(context) }
    }
    val firstTile = LocalContentFocusRequester.current
    val side = NuvioTheme.layout.tvSafeHorizontal

    LazyVerticalGrid(
        columns = GridCells.Fixed(COLUMNS),
        modifier = Modifier
            .fillMaxSize()
            .padding(top = NuvioTheme.marquee.topBar.contentTop),
        contentPadding = PaddingValues(start = side, end = side, top = 16.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(apps, key = { it.packageName }) { app ->
            val image = remember(app) { app.art.toBitmap(320, artHeight(app)).asImageBitmap() }
            AppTile(
                label = app.label,
                onClick = { open(context, app.launch) },
                modifier = if (app == apps.firstOrNull()) Modifier.focusRequester(firstTile) else Modifier
            ) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        item(key = "device_settings") {
            val label = stringResource(R.string.apps_device_settings)
            AppTile(label, onClick = { open(context, Intent(Settings.ACTION_SETTINGS)) }) {
                Text(label, textAlign = TextAlign.Center)
            }
        }
        item(key = "set_home") {
            val label = stringResource(R.string.apps_set_home)
            AppTile(label, onClick = { open(context, Intent(Settings.ACTION_HOME_SETTINGS)) }) {
                Text(label, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Banners are 16:9; square icons stay square so they are not stretched. */
private fun artHeight(app: InstalledApp): Int =
    if (app.art.intrinsicWidth > app.art.intrinsicHeight) 180 else 320

@Composable
private fun AppTile(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Card(onClick = onClick, modifier = modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = NuvioTheme.colors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

private fun open(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, R.string.apps_open_failed, Toast.LENGTH_SHORT).show()
    }
}
