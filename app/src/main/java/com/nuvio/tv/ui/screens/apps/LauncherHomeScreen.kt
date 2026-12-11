package com.nuvio.tv.ui.screens.apps

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.ContinueWatchingItem
import com.nuvio.tv.sports.GameState
import com.nuvio.tv.sports.SportsGame
import com.nuvio.tv.sports.SportsViewModel
import com.nuvio.tv.ui.components.marquee.MarqueeCard
import com.nuvio.tv.ui.screens.home.HomeViewModel
import com.nuvio.tv.ui.theme.NuvioTheme
import java.util.Date

private val CW_WIDTH = 260.dp
private val CW_HEIGHT = 146.dp
private val SCORE_WIDTH = 250.dp
private val SCORE_HEIGHT = 92.dp
private val SHORTCUT_WIDTH = 230.dp
private val HERO_WIDTH = 340.dp
// Two spacings only: 16 inside a block, 32 between blocks.
private val SPACE_M = 16.dp
private val SPACE_L = 32.dp
private val SHORTCUT_HEIGHT = 84.dp
private const val MAX_CW = 8
private const val MAX_SCORES = 8

/**
 * The start screen: the apps strip on the left, then shortcuts to Live TV and Browse, Continue Watching and
 * football scores. It loads no catalogs; those live behind the Browse tab. [homeViewModel] is the light
 * instance of the route (`light` = true), which runs the Continue Watching pipeline only.
 */
@Composable
fun LauncherHomeScreen(
    liveTvEnabled: Boolean,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onOpenLiveTv: () -> Unit,
    onOpenBrowse: () -> Unit,
    onOpenSports: () -> Unit,
    homeViewModel: HomeViewModel = hiltViewModel(),
    sportsViewModel: SportsViewModel = hiltViewModel()
) {
    HomeWithApps {
        val homeState by homeViewModel.uiState.collectAsState()
        val sportsState by sportsViewModel.state.collectAsState()
        if (liveTvEnabled) {
            LifecycleResumeEffect(sportsViewModel) {
                sportsViewModel.refreshIfStale()
                onPauseOrDispose { }
            }
        }
        val context = LocalContext.current
        val appsState = LocalAppsState.current
        val inputs by produceState(emptyList<TvInput>()) {
            value = withContext(Dispatchers.IO) { loadTvInputs(context) }
        }
        val firstFocus = LocalContentFocusRequester.current
        val side = NuvioTheme.layout.tvSafeHorizontal
        val watching = remember(homeState.continueWatchingItems) { homeState.continueWatchingItems.take(MAX_CW) }
        // The hero match: one live now, else the next to kick off. The row below skips it.
        val hero = remember(sportsState.games) {
            if (!liveTvEnabled) null
            else sportsState.games.firstOrNull { it.game.state == GameState.LIVE }
                ?: sportsState.games.firstOrNull { it.game.state == GameState.UPCOMING }
        }
        val scores = remember(sportsState.games, hero) {
            sportsState.games.filter { it !== hero }.take(MAX_SCORES)
        }

        var receiveOpen by remember { mutableStateOf(false) }
        if (receiveOpen) ReceiveFilesDialog(onDismiss = { receiveOpen = false })
        var memoryOpen by remember { mutableStateOf(false) }
        if (memoryOpen) MemoryDialog(onDismiss = { memoryOpen = false })
        var privacyOpen by remember { mutableStateOf(false) }
        if (privacyOpen) PrivacyDialog(onDismiss = { privacyOpen = false })

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = NuvioTheme.marquee.topBar.contentTop + 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(SPACE_L)
        ) {
            item(key = "hero") { HeroStrip(hero, onOpenSports) }
            item(key = "shortcuts") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = side),
                    horizontalArrangement = Arrangement.spacedBy(SPACE_M)
                ) {
                    item {
                        Tile(
                            title = stringResource(R.string.home_shortcut_browse),
                            onClick = onOpenBrowse,
                            modifier = Modifier.focusRequester(firstFocus)
                        )
                    }
                    if (liveTvEnabled) {
                        item { Tile(title = stringResource(R.string.nav_live_tv), onClick = onOpenLiveTv) }
                    }
                    item {
                        Tile(title = stringResource(R.string.home_shortcut_receive), onClick = { receiveOpen = true })
                    }
                    item { Tile(title = stringResource(R.string.home_shortcut_memory), onClick = { memoryOpen = true }) }
                    item { Tile(title = stringResource(R.string.home_shortcut_privacy), onClick = { privacyOpen = true }) }
                }
            }
            if (appsState.recent.isNotEmpty()) {
                item(key = "recent_apps") {
                    Section(stringResource(R.string.home_recent_apps)) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = side),
                            horizontalArrangement = Arrangement.spacedBy(SPACE_M)
                        ) {
                            items(appsState.recent, key = { it.packageName }) { app ->
                                AppCard(app, onClick = {
                                    appsState.controller?.opened(app)
                                    open(context, app.launch)
                                })
                            }
                        }
                    }
                }
            }
            if (watching.isNotEmpty()) {
                item(key = "continue_watching") {
                    Section(stringResource(R.string.continue_watching)) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = side),
                            horizontalArrangement = Arrangement.spacedBy(SPACE_M)
                        ) {
                            items(watching, key = { it.stableKey() }) { item ->
                                WatchingCard(item, onClick = { onContinueWatchingClick(item) })
                            }
                        }
                    }
                }
            }
            if (inputs.isNotEmpty()) {
                item(key = "inputs") {
                    Section(stringResource(R.string.home_inputs)) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = side),
                            horizontalArrangement = Arrangement.spacedBy(SPACE_M)
                        ) {
                            items(inputs, key = { it.id }) { input ->
                                Tile(title = input.label, onClick = { openTvInput(context, input) })
                            }
                        }
                    }
                }
            }
            if (watching.isEmpty() && !homeState.isLoading) {
                item(key = "continue_watching_empty") {
                    Section(stringResource(R.string.continue_watching)) {
                        com.nuvio.tv.ui.components.EmptyState(
                            Icons.Filled.History,
                            stringResource(R.string.home_empty_watching),
                            Modifier.padding(start = side)
                        )
                    }
                }
            }
            if (liveTvEnabled && scores.isEmpty() && hero == null && !sportsState.loading) {
                item(key = "football_empty") {
                    Section(stringResource(R.string.home_football)) {
                        com.nuvio.tv.ui.components.EmptyState(
                            Icons.Filled.SportsSoccer,
                            stringResource(R.string.sports_no_games),
                            Modifier.padding(start = side)
                        )
                    }
                }
            }
            if (liveTvEnabled && scores.isNotEmpty()) {
                item(key = "football") {
                    Section(stringResource(R.string.home_football)) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = side),
                            horizontalArrangement = Arrangement.spacedBy(SPACE_M)
                        ) {
                            items(scores, key = { it.game.id }) { entry ->
                                ScoreCard(entry, onClick = onOpenSports)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column {
        Row(
            modifier = Modifier.padding(start = NuvioTheme.layout.tvSafeHorizontal, bottom = SPACE_M),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // The site's eyebrow: a short blue dash, then small spaced capitals.
            Box(Modifier.width(24.dp).height(3.dp).background(NuvioTheme.colors.Secondary))
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = com.nuvio.tv.ui.theme.PlexMonoFamily, letterSpacing = 1.5.sp),
                color = NuvioTheme.colors.Secondary
            )
        }
        content()
    }
}

@Composable
private fun Tile(title: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    MarqueeCard(
        onClick = onClick,
        width = SHORTCUT_WIDTH,
        height = SHORTCUT_HEIGHT,
        modifier = modifier,
        containerColor = NuvioTheme.colors.BackgroundCard
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = NuvioTheme.colors.TextPrimary,
            modifier = Modifier.align(Alignment.Center)
        )
    }
}

@Composable
private fun WatchingCard(item: ContinueWatchingItem, onClick: () -> Unit) {
    val title: String
    val detail: String
    val image: String?
    val progress: Float
    when (item) {
        is ContinueWatchingItem.InProgress -> {
            val p = item.progress
            title = p.name
            detail = episodeLabel(p.season, p.episode)
            image = item.episodeThumbnail ?: p.backdrop ?: p.poster
            progress = p.progressPercentage.coerceIn(0f, 1f)
        }
        is ContinueWatchingItem.NextUp -> {
            val info = item.info
            title = info.name
            detail = episodeLabel(info.season, info.episode)
            image = info.thumbnail ?: info.backdrop ?: info.poster
            progress = 0f
        }
    }
    Column(Modifier.width(CW_WIDTH)) {
        MarqueeCard(
            onClick = onClick,
            width = CW_WIDTH,
            height = CW_HEIGHT,
            containerColor = NuvioTheme.colors.BackgroundCard
        ) {
            // The AT mark shows until the picture arrives (or if there is none).
            Text(
                text = "AT",
                style = MaterialTheme.typography.headlineMedium,
                color = NuvioTheme.colors.Secondary.copy(alpha = 0.35f),
                modifier = Modifier.align(Alignment.Center)
            )
            if (image != null) {
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // A soft dark base so the progress bar and edges stay readable on bright frames.
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(36.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(androidx.compose.ui.graphics.Color.Transparent, androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f))
                        )
                    )
            )
            if (progress > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(progress)
                        .height(4.dp)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(NuvioTheme.colors.Primary)
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = NuvioTheme.colors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp)
        )
        if (detail.isNotEmpty()) {
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = NuvioTheme.colors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ScoreCard(entry: SportsGame, onClick: () -> Unit, width: androidx.compose.ui.unit.Dp = SCORE_WIDTH) {
    val context = LocalContext.current
    val game = entry.game
    val detail = when (game.state) {
        GameState.UPCOMING -> {
            val time = Date(game.startMs)
            DateFormat.format("EEE ", time).toString() + DateFormat.getTimeFormat(context).format(time)
        }
        GameState.LIVE -> game.status
        GameState.FINISHED -> game.status
    }
    val showScore = game.state != GameState.UPCOMING
    // Finished matches sit back so live and upcoming ones stand out.
    val nameColor = if (game.state == GameState.FINISHED) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.TextPrimary
    MarqueeCard(
        onClick = onClick,
        width = width,
        height = SCORE_HEIGHT,
        containerColor = NuvioTheme.colors.BackgroundCard
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center
        ) {
            TeamLine(game.home, if (showScore) game.home.score.orEmpty() else "", nameColor)
            TeamLine(game.away, if (showScore) game.away.score.orEmpty() else "", nameColor)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (game.state == GameState.LIVE) LiveBadge()
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = NuvioTheme.colors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun episodeLabel(season: Int?, episode: Int?): String =
    if (season != null && episode != null) "S$season · E$episode" else ""

private fun ContinueWatchingItem.stableKey(): String = when (this) {
    is ContinueWatchingItem.InProgress -> "p:${progress.contentId}:${progress.videoId}"
    is ContinueWatchingItem.NextUp -> "n:${info.contentId}:${info.season}:${info.episode}"
}

@Composable
private fun TeamLine(team: com.nuvio.tv.sports.Team, score: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        team.smallLogo?.let { com.nuvio.tv.sports.TeamLogo(it, 20.dp) }
        Text(
            text = team.name,
            style = MaterialTheme.typography.bodyMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (score.isNotEmpty()) {
            Text(text = score, style = MaterialTheme.typography.bodyMedium, color = color)
        }
    }
}

/** A-Tronics clock panel: the time large, the date under an eyebrow. Ticks once a minute, only while shown. */
@Composable
private fun ClockHeader() {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000L - now % 60_000L + 50L)
        }
    }
    val time = remember(now) { DateFormat.getTimeFormat(context).format(Date(now)) }
    val date = remember(now) { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(now)) }
    Column {
        Text(
            text = time,
            style = MaterialTheme.typography.displaySmall,
            color = NuvioTheme.colors.TextPrimary
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(24.dp).height(3.dp).background(NuvioTheme.colors.Secondary))
            Text(
                text = date.uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = com.nuvio.tv.ui.theme.PlexMonoFamily, letterSpacing = 1.5.sp),
                color = NuvioTheme.colors.Secondary
            )
        }
    }
}

/** The single accent used as a signal: a small solid badge on a match that is on now. */
@Composable
private fun LiveBadge() {
    Text(
        text = stringResource(R.string.sports_live),
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = com.nuvio.tv.ui.theme.PlexMonoFamily, letterSpacing = 1.sp),
        color = NuvioTheme.colors.OnSecondary,
        modifier = Modifier
            .background(NuvioTheme.colors.Secondary, androidx.compose.foundation.shape.CutCornerShape(bottomEnd = 6.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

/** Top of the start screen: the clock and date on the left, the live or next match beside them. */
@Composable
private fun HeroStrip(hero: SportsGame?, onOpenSports: () -> Unit) {
    Row(
        modifier = Modifier.padding(horizontal = NuvioTheme.layout.tvSafeHorizontal).fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(SPACE_L)
    ) {
        ClockHeader()
        if (hero != null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = (if (hero.game.state == GameState.LIVE) stringResource(R.string.home_hero_live) else stringResource(R.string.home_hero_next)).uppercase(),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = com.nuvio.tv.ui.theme.PlexMonoFamily, letterSpacing = 1.5.sp),
                    color = NuvioTheme.colors.Secondary
                )
                ScoreCard(hero, onClick = onOpenSports, width = HERO_WIDTH)
            }
        }
    }
}
