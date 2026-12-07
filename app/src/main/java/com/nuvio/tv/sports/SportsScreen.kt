package com.nuvio.tv.sports

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.marquee.MarqueeGlassTextButton
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.requestFocusAfterFrames
import java.util.Date

/** League row, then that league's games; OK on a game lists its channels, OK on a channel plays it. */
@Composable
fun SportsScreen(
    onPlayChannel: (String) -> Unit,
    onPlayStream: (url: String, title: String, headers: Map<String, String>) -> Unit,
    viewModel: SportsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshIfStale()
        onPauseOrDispose { }
    }
    var openId by remember(state.league) { mutableStateOf<String?>(null) }
    val open = state.games.firstOrNull { it.game.id == openId }
    val leagueFocus = LocalContentFocusRequester.current
    val channelFocus = remember { FocusRequester() }
    val side = NuvioTheme.layout.tvSafeHorizontal

    BackHandler(enabled = open != null) { openId = null }
    LaunchedEffect(open?.game?.id) {
        val g = open?.game
        if (g != null) viewModel.openGame(g) else viewModel.closeGame()
    }
    // The focused card leaves composition when a game opens or closes, so focus is placed by hand.
    LaunchedEffect(openId) {
        if (openId != null) channelFocus.requestFocusAfterFrames() else leagueFocus.requestFocusAfterFrames()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = NuvioTheme.marquee.topBar.contentTop)
    ) {
        if (open == null) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = side, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(LEAGUES, key = { it.path }) { league ->
                    MarqueeGlassTextButton(
                        label = league.label,
                        logoUrl = league.logo(onLight = false),
                        lightLogoUrl = league.logo(onLight = true),
                        highlighted = league == state.league,
                        onClick = { viewModel.select(league) },
                        modifier = if (league == state.league) Modifier.focusRequester(leagueFocus) else Modifier
                    )
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = side, end = side, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (open != null) {
                item { GameCard(open, Modifier.focusRequester(channelFocus), onClick = { openId = null }) }
                val addon = state.addon.takeIf { it.gameId == open.game.id }
                if (open.channels.isEmpty() && addon?.loading == false && addon.streams.isEmpty()) {
                    item { Note(stringResource(R.string.sports_no_channels)) }
                }
                if (addon?.loading == true) {
                    item { Note(stringResource(R.string.sports_addons_loading)) }
                }
                items(addon?.streams.orEmpty(), key = { "addon:" + it.addonName + it.url }) { stream ->
                    SportsRow(
                        title = stream.title,
                        detail = stringResource(R.string.sports_from_addon, stream.addonName),
                        onClick = {
                            onPlayStream(stream.url, open.game.home.name + " v " + open.game.away.name, stream.headers)
                        }
                    )
                }
                items(open.channels, key = { it.key }) { match ->
                    val label = if (match.confidence == Confidence.SHOWING) R.string.sports_showing else R.string.sports_maybe
                    SportsRow(
                        title = match.name,
                        detail = stringResource(label) + "  ·  " + match.reason,
                        onClick = { onPlayChannel(match.key) }
                    )
                }
            } else {
                when {
                    state.loading -> item { Note(stringResource(R.string.sports_loading)) }
                    state.failed -> item {
                        SportsRow(
                            stringResource(R.string.sports_failed),
                            stringResource(R.string.sports_retry) + (state.error?.let { "  ·  " + it } ?: ""),
                            viewModel::refresh
                        )
                    }
                    state.games.isEmpty() -> item { Note(stringResource(R.string.sports_no_games)) }
                    else -> items(state.games, key = { it.game.id }) { entry ->
                        GameCard(entry, onClick = { openId = entry.game.id })
                    }
                }
            }
        }
    }
}

@Composable
private fun GameCard(entry: SportsGame, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val game = entry.game
    val context = LocalContext.current
    val time = Date(game.startMs)
    val start = DateFormat.format("EEE ", time).toString() + DateFormat.getTimeFormat(context).format(time)
    val title = if (game.state == GameState.UPCOMING) {
        "${game.home.name}  v  ${game.away.name}"
    } else {
        "${game.home.name}  ${game.home.score.orEmpty()} - ${game.away.score.orEmpty()}  ${game.away.name}"
    }
    val detail = when (game.state) {
        GameState.UPCOMING -> start
        GameState.LIVE -> stringResource(R.string.sports_live) + "  ·  " + game.status
        GameState.FINISHED -> game.status
    }
    val channels = if (entry.channels.isEmpty()) "" else "  ·  " + stringResource(R.string.sports_channel_count, entry.channels.size)
    SportsRow(title, detail + channels, onClick, modifier, game.home.smallLogo, game.away.smallLogo)
}

@Composable
private fun SportsRow(
    title: String,
    detail: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    startLogo: String? = null,
    endLogo: String? = null
) {
    Card(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (startLogo != null) TeamLogo(startLogo, 40.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodySmall)
            }
            if (endLogo != null) TeamLogo(endLogo, 40.dp)
        }
    }
}

/** A team's crest, fitted inside a square [size]; nothing is drawn if it can't load. */
@Composable
fun TeamLogo(url: String, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    coil3.compose.AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        modifier = modifier.size(size)
    )
}

@Composable
private fun Note(text: String) {
    Text(text, color = NuvioTheme.colors.TextPrimary)
}
