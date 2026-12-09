package com.nuvio.tv.sports

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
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
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            com.nuvio.tv.ui.components.EmptyState(Icons.Filled.LiveTv, stringResource(R.string.sports_no_channels))
                            MarqueeGlassTextButton(
                                label = stringResource(R.string.sports_search_addons),
                                onClick = { viewModel.retryAddons(open.game) }
                            )
                        }
                    }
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
                    state.games.isEmpty() -> item {
                        com.nuvio.tv.ui.components.EmptyState(Icons.Filled.SportsSoccer, stringResource(R.string.sports_no_games))
                    }
                    else -> {
                        val groups = groupByDay(state.games, System.currentTimeMillis())
                        groups.forEach { group ->
                            item(key = "day:" + group.key) { DayHeader(dayLabel(group.key)) }
                            items(group.games, key = { it.game.id }) { entry ->
                                GameCard(entry, onClick = { openId = entry.game.id })
                            }
                        }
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
    val start = DateFormat.getTimeFormat(context).format(time)
    val title = if (game.state == GameState.UPCOMING) {
        "${game.home.name}  v  ${game.away.name}"
    } else {
        "${game.home.name}  ${game.home.score.orEmpty()} - ${game.away.score.orEmpty()}  ${game.away.name}"
    }
    val channels = if (entry.channels.isEmpty()) "" else stringResource(R.string.sports_channel_count, entry.channels.size)
    // The left block answers "when": kickoff time, the minute it is on, or the result.
    val lead = when (game.state) {
        GameState.UPCOMING -> start
        GameState.LIVE -> game.status
        GameState.FINISHED -> game.status
    }
    SportsRow(
        title = title,
        detail = channels,
        onClick = onClick,
        modifier = modifier,
        startLogo = game.home.smallLogo,
        endLogo = game.away.smallLogo,
        lead = lead,
        live = game.state == GameState.LIVE
    )
}

private class DayGroup(val key: Long, val games: List<SportsGame>)

private const val DAY_MS = 86_400_000L
private const val LIVE_KEY = Long.MIN_VALUE

/** Matches on now first, then one group per local day, in kickoff order. */
private fun groupByDay(games: List<SportsGame>, now: Long): List<DayGroup> {
    val offset = java.util.TimeZone.getDefault().getOffset(now).toLong()
    fun day(ms: Long) = Math.floorDiv(ms + offset, DAY_MS)
    val live = games.filter { it.game.state == GameState.LIVE }
    val rest = games.filter { it.game.state != GameState.LIVE }.groupBy { day(it.game.startMs) }
    return buildList {
        if (live.isNotEmpty()) add(DayGroup(LIVE_KEY, live))
        rest.toSortedMap().forEach { (d, list) -> add(DayGroup(d, list)) }
    }
}

@Composable
private fun dayLabel(key: Long): String {
    if (key == LIVE_KEY) return stringResource(R.string.sports_group_live)
    val now = System.currentTimeMillis()
    val offset = java.util.TimeZone.getDefault().getOffset(now).toLong()
    return when (key - Math.floorDiv(now + offset, DAY_MS)) {
        0L -> stringResource(R.string.sports_group_today)
        1L -> stringResource(R.string.sports_group_tomorrow)
        -1L -> stringResource(R.string.sports_group_yesterday)
        else -> java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.getDefault()).format(Date(key * DAY_MS - offset + DAY_MS / 2))
    }
}

/** The start screen's eyebrow, so day groups read like the rest of the app. */
@Composable
private fun DayHeader(text: String) {
    Row(
        Modifier.padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.width(24.dp).height(3.dp).background(NuvioTheme.colors.Secondary))
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = com.nuvio.tv.ui.theme.PlexMonoFamily,
                letterSpacing = 1.5.sp
            ),
            color = NuvioTheme.colors.Secondary
        )
    }
}

@Composable
private fun SportsRow(
    title: String,
    detail: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    startLogo: String? = null,
    endLogo: String? = null,
    lead: String? = null,
    live: Boolean = false
) {
    Card(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (lead != null) {
                Text(
                    text = lead,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (live) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary,
                    maxLines = 1,
                    modifier = Modifier.width(76.dp)
                )
            }
            if (startLogo != null) TeamLogo(startLogo, 40.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall)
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
