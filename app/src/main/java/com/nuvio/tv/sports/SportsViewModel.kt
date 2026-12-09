package com.nuvio.tv.sports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.di.Download
import com.nuvio.tv.livetv.data.ChannelRepository
import com.nuvio.tv.livetv.data.GuideShift
import com.nuvio.tv.livetv.data.GuideRepository
import com.nuvio.tv.livetv.data.HiddenChannelStore
import com.nuvio.tv.livetv.source.IptvMetadataRepository
import com.nuvio.tv.livetv.source.LiveSourceManager
import com.nuvio.tv.livetv.ui.LiveTvModel
import com.nuvio.tv.livetv.ui.shownName
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import javax.inject.Inject

/** Today and the six days after it. */
private const val DAYS_SHOWN = 7
private const val REFRESH_MIN_AGE_MS = 3 * 60_000L

data class SportsGame(val game: Game, val channels: List<ChannelMatch>)

/** Streams from installed addons for the match that is open. */
data class AddonUi(val gameId: String? = null, val loading: Boolean = false, val streams: List<AddonStream> = emptyList())

data class SportsUiState(
    val league: League = LEAGUES.first(),
    val loading: Boolean = true,
    val failed: Boolean = false,
    /** What went wrong, shown under the retry line while the cause is being found. */
    val error: String? = null,
    val games: List<SportsGame> = emptyList(),
    val addon: AddonUi = AddonUi()
)

/** One league's live matches and the coming week's, matched to the user's channels. */
@HiltViewModel
class SportsViewModel @Inject constructor(
    @Download private val client: OkHttpClient,
    private val sourceManager: LiveSourceManager,
    private val channelRepository: ChannelRepository,
    private val guideRepository: GuideRepository,
    private val metadataRepository: IptvMetadataRepository,
    private val hiddenStore: HiddenChannelStore,
    private val addonSource: AddonGameSource
) : ViewModel() {

    private val _state = MutableStateFlow(SportsUiState())
    val state: StateFlow<SportsUiState> = _state.asStateFlow()
    private var job: Job? = null

    fun select(league: League) {
        if (league == _state.value.league) return
        _state.value = SportsUiState(league = league)
        refresh()
    }

    private var loadedAt = 0L
    private var addonJob: Job? = null

    /** Looks in the installed sports addons for [game]; only when a match is opened. */
    fun openGame(game: Game) {
        if (_state.value.addon.gameId == game.id) return
        addonJob?.cancel()
        _state.update { it.copy(addon = AddonUi(gameId = game.id, loading = true)) }
        addonJob = viewModelScope.launch {
            val streams = runCatching { addonSource.find(game) }.getOrDefault(emptyList())
            _state.update { it.copy(addon = AddonUi(gameId = game.id, loading = false, streams = streams)) }
        }
    }

    /** Asks the addons again for [game], e.g. after one was installed or its list updated. */
    fun retryAddons(game: Game) {
        _state.update { it.copy(addon = AddonUi()) }
        openGame(game)
    }

    fun closeGame() {
        addonJob?.cancel()
        _state.update { it.copy(addon = AddonUi()) }
    }

    /** Reloads unless this league loaded within the last few minutes (the screens call this on every resume). */
    fun refreshIfStale() {
        val s = _state.value
        if (job?.isActive == true) return
        if (!s.failed && !s.loading && System.currentTimeMillis() - loadedAt < REFRESH_MIN_AGE_MS) return
        refresh()
    }

    fun refresh() {
        job?.cancel()
        val league = _state.value.league
        job = viewModelScope.launch {
            try {
                val games = fetch(league)
                // Matching games to channels is a bonus: if it fails, the scores still show.
                val channels = withContext(Dispatchers.Default) { runCatching { channels() }.getOrDefault(emptyList()) }
                val matched = withContext(Dispatchers.Default) {
                    games.zip(matchGames(games, channels), ::SportsGame)
                }
                loadedAt = System.currentTimeMillis()
                _state.update { it.copy(loading = false, failed = false, error = null, games = matched) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Network, storage or an unexpected reply: the screen offers Retry.
                _state.update {
                    it.copy(loading = false, failed = true, error = e.javaClass.simpleName + ": " + e.message.orEmpty().take(90))
                }
            }
        }
    }

    /**
     * ESPN refuses a range of days (`dates=A-B` answers HTTP 400 in every league), so this asks for one day
     * at a time, all at once. A day that fails is skipped; only when every day fails does the load fail.
     */
    private suspend fun fetch(league: League): List<Game> {
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        fun day(offset: Int) = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, offset) }
        // ESPN files games under US dates, so ask a day either side and cut to local days below.
        val format = SimpleDateFormat("yyyyMMdd", Locale.US)
        val days = (-1..DAYS_SHOWN + 1).map { format.format(day(it).time) }
        val results = coroutineScope {
            days.map { d ->
                async(Dispatchers.IO) { runCatching { fetchDay(league, d) } }
            }.awaitAll()
        }
        val bodies = results.mapNotNull { it.getOrNull() }
        if (bodies.isEmpty()) throw results.firstNotNullOf { it.exceptionOrNull() }
        val games = bodies.flatMap { parseScoreboard(it) }.distinctBy { it.id }
        return liveAndUpcoming(games, day(0).timeInMillis, day(DAYS_SHOWN).timeInMillis)
    }

    private fun fetchDay(league: League, day: String): String {
        val url = "https://site.api.espn.com/apis/site/v2/sports/${league.path}/scoreboard?dates=$day&limit=200"
        val request = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 12; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Safari/537.36")
            .header("Accept", "application/json")
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Scoreboard HTTP ${response.code}")
            response.body?.string() ?: throw IOException("Empty scoreboard")
        }
    }

    /** The channels Live TV would list (hidden, lost and adult ones left out), with their guides. */
    private suspend fun channels(): List<SportsChannel> {
        sourceManager.loadChannels()
        sourceManager.loadGuides()
        hiddenStore.load()
        val sources = sourceManager.sources.value
        val lineup = LiveTvModel.lineup(
            channelRepository.channels.value,
            sources.map { it.id },
            metadataRepository.metadata.value,
            hiddenStore.keys.value,
            GuideShift.headerShifts(sources.associate { it.id to it.playlistAttrs })
        )
        val guides = guideRepository.guides.value
        val refs = LiveTvModel.guideRefs(
            lineup.channels,
            LiveTvModel.guideCountries(sources),
            guides,
            channelRepository.overrides.value
        )
        return lineup.channels.map { channel ->
            val ref = refs[channel.key]
            val programmes = ref?.let { guides[it.epgSourceId]?.programmesOf(it.epgChannelId, channel.guideShiftMs) }
            SportsChannel(
                key = channel.key,
                name = channel.shownName,
                guide = programmes.orEmpty().map { GuideEntry(it.startMs, it.stopMs, it.title) }
            )
        }
    }
}
