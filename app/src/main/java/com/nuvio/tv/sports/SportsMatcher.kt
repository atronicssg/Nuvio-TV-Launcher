package com.nuvio.tv.sports

import java.text.Normalizer
import java.util.Locale

data class GuideEntry(val startMs: Long, val stopMs: Long, val title: String)

/** One of the user's channels as the matcher reads it. */
data class SportsChannel(val key: String, val name: String, val guide: List<GuideEntry>)

enum class Confidence { SHOWING, MAYBE }

data class ChannelMatch(val key: String, val name: String, val confidence: Confidence, val reason: String)

private const val GAME_LENGTH_MS = 2 * 60 * 60 * 1000L
private const val MAX_MATCHES = 40

/**
 * Channels for [game], SHOWING first: a guide programme during the game naming both teams. MAYBE:
 * one naming a single team, or a channel named after a listed broadcaster.
 */
fun matchChannels(game: Game, channels: List<SportsChannel>): List<ChannelMatch> =
    matchGames(listOf(game), channels).single()

/**
 * [matchChannels] for every game of [games], in order. Names and guide titles are folded once for
 * the whole list, not once per game: a large channel list would otherwise keep a TV's CPU busy.
 */
fun matchGames(games: List<Game>, channels: List<SportsChannel>): List<List<ChannelMatch>> {
    val open = games.filter { it.state != GameState.FINISHED }
    if (open.isEmpty()) return games.map { emptyList() }
    val from = open.minOf { it.startMs }
    val until = open.maxOf { it.startMs } + GAME_LENGTH_MS
    val titles = HashMap<String, String>()
    val prepared = channels.map { channel ->
        PreparedChannel(
            channel,
            fold(channel.name),
            // Only programmes that can overlap a listed game; repeated titles are folded once.
            channel.guide
                .filter { it.stopMs > from && it.startMs < until }
                .map { it to titles.getOrPut(it.title) { fold(it.title) } }
        )
    }
    return games.map { matchPrepared(it, prepared) }
}

private class PreparedChannel(
    val channel: SportsChannel,
    val name: String,
    val guide: List<Pair<GuideEntry, String>>
)

private fun matchPrepared(game: Game, channels: List<PreparedChannel>): List<ChannelMatch> {
    if (game.state == GameState.FINISHED) return emptyList()
    val home = game.home.names.map(::fold).filter { it.length > 4 }
    val away = game.away.names.map(::fold).filter { it.length > 4 }
    val networks = game.broadcasters.map { fold(it) to it }.filter { it.first.length > 4 }
    return channels.mapNotNull { prepared ->
        val channel = prepared.channel
        var oneTeam: String? = null
        for ((entry, title) in prepared.guide) {
            if (entry.stopMs <= game.startMs || entry.startMs >= game.startMs + GAME_LENGTH_MS) continue
            val hasHome = home.any { title.hasWords(it) }
            val hasAway = away.any { title.hasWords(it) }
            if (hasHome && hasAway) {
                return@mapNotNull ChannelMatch(channel.key, channel.name, Confidence.SHOWING, entry.title)
            }
            if (hasHome || hasAway) oneTeam = entry.title
        }
        val reason = oneTeam ?: networks.firstOrNull { prepared.name.isNetwork(it.first) }?.second
        reason?.let { ChannelMatch(channel.key, channel.name, Confidence.MAYBE, it) }
    }.sortedBy { it.confidence }.take(MAX_MATCHES)
}

private val ACCENTS = Regex("\\p{M}+")
private val SEPARATORS = Regex("[^\\p{L}\\p{N}+]+")

/** Lower case, no accents, words separated and surrounded by single spaces. */
private fun fold(text: String): String =
    " " + Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(ACCENTS, "")
        .lowercase(Locale.ROOT)
        .split(SEPARATORS)
        .filter { it.isNotEmpty() }
        .joinToString(" ") + " "

private fun String.hasWords(folded: String): Boolean = contains(folded)

/** A whole-word hit not followed by a number: "ESPN" is not "ESPN 2". */
private fun String.isNetwork(folded: String): Boolean {
    val at = indexOf(folded)
    if (at < 0) return false
    return substring(at + folded.length).substringBefore(' ').toIntOrNull() == null
}
