package com.nuvio.tv.ui.screens.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.system.AdbLocal
import com.nuvio.tv.core.system.AppOptimizer
import com.nuvio.tv.core.system.MemoryStats
import com.nuvio.tv.ui.components.PanelEyebrow
import com.nuvio.tv.ui.components.marquee.MarqueeGlassTextButton
import com.nuvio.tv.ui.components.marquee.MarqueeSidePanelDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_ROWS = 10

/** "Memory": free RAM, the apps using the most, and a button that closes background apps. */
@Composable
internal fun MemoryDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var freed by remember { mutableStateOf<Long?>(null) }
    val stats by produceState<MemoryStats.Stats?>(null, reload) {
        busy = true
        value = withContext(Dispatchers.IO) { MemoryStats.load(context, force = true) }
        busy = false
    }
    var optStatus by remember { mutableStateOf<String?>(null) }
    var optMessage by remember { mutableStateOf<Int?>(null) }
    var optBusy by remember { mutableStateOf(false) }
    LaunchedEffect(reload) { optStatus = withContext(Dispatchers.IO) { AppOptimizer.status(context) } }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val marquee = NuvioTheme.marquee

    MarqueeSidePanelDialog(
        onDismissRequest = onDismiss,
        width = 460.dp,
        insetVertical = marquee.collections.sidePanelInset,
        initialFocus = first,
        fillHeight = false
    ) {
        PanelEyebrow(text = stringResource(R.string.memory_eyebrow))
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val s = stats
            if (s == null) {
                Text(stringResource(R.string.memory_loading), style = NuvioTheme.textStyles.settingsNote, color = marquee.onImage2)
            } else {
                Text(
                    stringResource(R.string.memory_free, MemoryStats.format(s.availKb), MemoryStats.format(s.totalKb)),
                    style = NuvioTheme.textStyles.caption,
                    color = marquee.onImage2
                )
                s.apps.take(MAX_ROWS).forEach { app ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            app.label,
                            style = NuvioTheme.textStyles.settingsNote,
                            color = marquee.onImage2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(MemoryStats.format(app.kb), style = NuvioTheme.textStyles.settingsNote, color = marquee.onImage2)
                    }
                }
                if (!s.detailAvailable) {
                    Text(
                        stringResource(
                            if (AdbLocal.state == AdbLocal.State.OFF) R.string.memory_adb_off else R.string.memory_adb_allow
                        ),
                        style = NuvioTheme.textStyles.settingsNote,
                        color = marquee.onImage2
                    )
                }
            }
            Text(
                stringResource(
                    when {
                        optStatus == null -> R.string.speedup_unknown
                        AppOptimizer.isCompiled(optStatus) -> R.string.speedup_done
                        else -> R.string.speedup_not_done
                    }
                ),
                style = NuvioTheme.textStyles.settingsNote,
                color = marquee.onImage2
            )
            optMessage?.let { Text(stringResource(it), style = NuvioTheme.textStyles.caption, color = marquee.onImage2) }
            freed?.let {
                Text(
                    stringResource(R.string.memory_freed, MemoryStats.format(it)),
                    style = NuvioTheme.textStyles.caption,
                    color = marquee.onImage2
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MarqueeGlassTextButton(
                    label = stringResource(if (busy) R.string.memory_working else R.string.memory_free_up),
                    onClick = {
                        if (!busy) scope.launch {
                            busy = true
                            freed = withContext(Dispatchers.IO) { MemoryStats.freeUp(context) }
                            reload++
                        }
                    },
                    modifier = Modifier.focusRequester(first)
                )
                MarqueeGlassTextButton(
                    label = stringResource(R.string.memory_refresh),
                    onClick = { if (!busy) { freed = null; optMessage = null; reload++ } }
                )
            }
            MarqueeGlassTextButton(
                label = stringResource(if (optBusy) R.string.memory_working else R.string.speedup_button),
                onClick = {
                    if (!optBusy) scope.launch {
                        optBusy = true
                        val started = withContext(Dispatchers.IO) { AppOptimizer.start(context) }
                        optMessage = if (started) R.string.speedup_started else R.string.speedup_failed
                        optBusy = false
                    }
                }
            )
        }
    }
}
