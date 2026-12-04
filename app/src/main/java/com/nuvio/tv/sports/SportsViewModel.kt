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

data class SportsGame(val game: Game, val channels: List<ChannelMatch>)

data class SportsUiState(
    val league: League = LEAGUES.first(),
    val loading: Boolean = true,
    val failed: Boolean = false,
    /** What went wrong, shown under the retry line while the cause is being found. */
    val error: String? = null,
    val games: List<SportsGame> = emptyList()
)

/** One league's live matches and the coming week's, matched to the user's channels. */
@HiltViewModel
class SportsViewModel @Inject constructor(
    @Download private val client: OkHttpClient,
    private val sourceManager: LiveSourceManager,
    private val channelRepository: ChannelRepository,
    private val guideRepository: GuideRepository,
    private val metadataRepository: IptvMetadataRepository,
    private val hiddenStore: HiddenChannelStore
) : ViewModel() {

    private val _state = MutableStateFlow(SportsUiState())
    val state: StateFlow<SportsUiState> = _state.asStateFlow()
    private var job: Job? = null

    fun select(league: League) {
        if (league == _state.value.league) return
        _state.value = SportsUiState(league = league)
        refresh()
    }

    fun refresh() {
        job?.cancel()
        val league = _state.value.league
        job = viewModelScope.launch {
            try {
                val games = withContext(Dispatchers.IO) { fetch(league) }
                // Matching games to channels is a bonus: if it fails, the scores still show.
                val channels = withContext(Dispatchers.Default) { runCatching { channels() }.getOrDefault(emptyList()) }
                val matched = withContext(Dispatchers.Default) {
                    games.zip(matchGames(games, channels), ::SportsGame)
                }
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

    private fun fetch(league: League): List<Game> {
        // ESPN files games under US dates, so ask a day either side and cut to local days here.
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        fun day(offset: Int) = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, offset) }
        val format = SimpleDateFormat("yyyyMMdd", Locale.US)
        val url = "https://site.api.espn.com/apis/site/v2/sports/${league.path}/scoreboard" +
            "?dates=${format.format(day(-1).time)}-${format.format(day(DAYS_SHOWN + 1).time)}&limit=200"
        val body = client.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Linux; Android TV) NuvioAT").header("Accept", "application/json").build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Scoreboard HTTP ${response.code}")
            response.body?.string() ?: throw IOException("Empty scoreboard")
        }
        return liveAndUpcoming(parseScoreboard(body), day(0).timeInMillis, day(DAYS_SHOWN).timeInMillis)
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
