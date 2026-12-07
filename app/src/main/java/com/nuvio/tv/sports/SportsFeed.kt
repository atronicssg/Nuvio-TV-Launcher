package com.nuvio.tv.sports

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale

// Sports tab idea and ESPN feed use follow homelessbrian/NuvioPlusIPTV (GPL-3.0); written afresh for KE.

/** A league on ESPN's public scoreboard; [path] is `sport/league`. */
data class League(val label: String, val path: String, val logoId: Int) {
    /** ESPN's league badge at 48 px; [onLight] picks the version drawn for a light background. */
    fun logo(onLight: Boolean): String =
        "https://a.espncdn.com/combiner/i?img=/i/leaguelogos/soccer/" + (if (onLight) "500" else "500-dark") + "/$logoId.png&w=48&h=48"
}

val LEAGUES = listOf(
    League("Premier League", "soccer/eng.1", 23),
    League("Champions League", "soccer/uefa.champions", 2),
    League("LaLiga", "soccer/esp.1", 15),
    League("Serie A", "soccer/ita.1", 12),
    League("Bundesliga", "soccer/ger.1", 10),
    League("Ligue 1", "soccer/fra.1", 9)
)

enum class GameState { UPCOMING, LIVE, FINISHED }

data class Team(val names: List<String>, val score: String?, val logo: String? = null) {
    val name: String get() = names.first()

    /** ESPN's 500 px crest is far more than a card needs: its resizer serves 64 px (less RAM on small TVs). */
    val smallLogo: String? get() = logo?.let { url ->
        val path = url.substringAfter("espncdn.com", "")
        if (path.startsWith("/")) "https://a.espncdn.com/combiner/i?img=$path&w=64&h=64" else url
    }
}

data class Game(
    val id: String,
    val startMs: Long,
    val state: GameState,
    /** ESPN's short status line ("FT", "Q3 4:12"). */
    val status: String,
    val home: Team,
    val away: Team,
    /** TV networks ESPN lists for the game (mostly US ones). */
    val broadcasters: List<String>
)

/** Matches being played, then those starting in [from] until [until], each by start time; finished ones are left out. */
fun liveAndUpcoming(games: List<Game>, from: Long, until: Long): List<Game> =
    games.filter { it.state == GameState.LIVE || (it.state == GameState.UPCOMING && it.startMs in from until until) }
        .sortedWith(compareBy<Game> { it.state != GameState.LIVE }.thenBy { it.startMs })

/** Games of an ESPN scoreboard reply, by start time; events without two named teams are skipped. */
fun parseScoreboard(body: String): List<Game> =
    Json.parseToJsonElement(body).field("events").list().mapNotNull(::parseGame).sortedBy { it.startMs }

private fun parseGame(event: JsonElement): Game? {
    val competition = event.field("competitions").list().firstOrNull() ?: return null
    val competitors = competition.field("competitors").list()
    fun team(side: String): Team? {
        val competitor = competitors.firstOrNull { it.field("homeAway").text() == side } ?: return null
        val names = listOf("displayName", "shortDisplayName", "name")
            .mapNotNull { competitor.field("team").field(it).text() }
            .distinct()
        val logo = competitor.field("team").field("logo").text()?.replace("http://", "https://")
        return if (names.isEmpty()) null else Team(names, competitor.field("score").text(), logo)
    }
    val type = event.field("status").field("type")
    val broadcasters = competition.field("broadcasts").list().flatMap { b -> b.field("names").list().mapNotNull { it.text() } } +
        competition.field("geoBroadcasts").list().mapNotNull { it.field("media").field("shortName").text() }
    return Game(
        id = event.field("id").text() ?: return null,
        startMs = parseTime(event.field("date").text() ?: return null) ?: return null,
        state = when (type.field("state").text()) {
            "in" -> GameState.LIVE
            "post" -> GameState.FINISHED
            else -> GameState.UPCOMING
        },
        status = type.field("shortDetail").text().orEmpty(),
        home = team("home") ?: return null,
        away = team("away") ?: return null,
        broadcasters = broadcasters.distinct()
    )
}

// SimpleDateFormat, not java.time: minSdk 24.
private fun parseTime(value: String): Long? =
    listOf("yyyy-MM-dd'T'HH:mmX", "yyyy-MM-dd'T'HH:mm:ssX").firstNotNullOfOrNull { pattern ->
        try {
            SimpleDateFormat(pattern, Locale.US).parse(value)?.time
        } catch (_: ParseException) {
            null
        }
    }

private fun JsonElement?.field(key: String): JsonElement? = (this as? JsonObject)?.get(key)
private fun JsonElement?.list(): List<JsonElement> = (this as? JsonArray).orEmpty()
private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
