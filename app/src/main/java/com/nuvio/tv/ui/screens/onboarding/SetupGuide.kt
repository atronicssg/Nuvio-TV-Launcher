package com.nuvio.tv.ui.screens.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme

/** What a step's second button does: nothing, add the TMDB key, or open Settings. */
enum class SetupGuideAction { NONE, TMDB_KEY, SETTINGS }

private data class SetupStep(
    val title: Int,
    val body: Int,
    val action: SetupGuideAction,
    val actionLabel: Int
)

private val steps = listOf(
    SetupStep(R.string.guide_welcome_title, R.string.guide_welcome_body, SetupGuideAction.NONE, R.string.guide_next),
    SetupStep(R.string.guide_tmdb_title, R.string.guide_tmdb_body, SetupGuideAction.TMDB_KEY, R.string.guide_tmdb_action),
    SetupStep(R.string.guide_subs_title, R.string.guide_subs_body, SetupGuideAction.SETTINGS, R.string.guide_open_settings),
    SetupStep(R.string.guide_home_title, R.string.guide_home_body, SetupGuideAction.SETTINGS, R.string.guide_open_settings),
    SetupStep(R.string.guide_speed_title, R.string.guide_speed_body, SetupGuideAction.SETTINGS, R.string.guide_open_settings)
)

/**
 * One-time, skippable tour of the few settings worth touching on a new TV. It reads and writes
 * nothing itself: [onAction] opens the right Settings page and the guide closes, [onDone] marks it
 * seen. Back skips from any step.
 */
@Composable
fun SetupGuide(
    onAction: (SetupGuideAction) -> Unit,
    onDone: () -> Unit
) {
    var index by remember { mutableIntStateOf(0) }
    val step = steps[index]
    val last = index == steps.lastIndex
    val primary = remember { FocusRequester() }
    LaunchedEffect(index) { primary.requestFocus() }
    BackHandler(onBack = onDone)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .padding(horizontal = 96.dp, vertical = 64.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = stringResource(R.string.guide_step_of, index + 1, steps.size),
            style = MaterialTheme.typography.labelLarge,
            color = NuvioTheme.colors.TextSecondary
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(step.title),
            style = MaterialTheme.typography.displaySmall,
            color = NuvioTheme.colors.TextPrimary
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(step.body),
            style = MaterialTheme.typography.bodyLarge,
            color = NuvioTheme.colors.TextPrimary,
            modifier = Modifier.widthIn(max = 760.dp)
        )
        Spacer(Modifier.height(40.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { if (last) onDone() else index += 1 },
                modifier = Modifier.focusRequester(primary)
            ) {
                Text(stringResource(if (last) R.string.guide_done else R.string.guide_next))
            }
            if (step.action != SetupGuideAction.NONE) {
                Button(onClick = { onAction(step.action) }) {
                    Text(stringResource(step.actionLabel))
                }
            }
            Button(onClick = onDone) { Text(stringResource(R.string.guide_skip)) }
        }
    }
}
