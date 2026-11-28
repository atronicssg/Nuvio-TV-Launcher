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
fun matchChannels(game: Game, channels: List<SportsChannel>): List<ChannelMatch> {
    if (game.state == GameState.FINISHED) return emptyList()
    val home = game.home.names.map(::fold).filter { it.length > 4 }
    val away = game.away.names.map(::fold).filter { it.length > 4 }
    val networks = game.broadcasters.map { fold(it) to it }.filter { it.first.length > 4 }
    return channels.mapNotNull { channel ->
        var oneTeam: String? = null
        for (entry in channel.guide) {
            if (entry.stopMs <= game.startMs || entry.startMs >= game.startMs + GAME_LENGTH_MS) continue
            val title = fold(entry.title)
            val hasHome = home.any { title.hasWords(it) }
            val hasAway = away.any { title.hasWords(it) }
            if (hasHome && hasAway) {
                return@mapNotNull ChannelMatch(channel.key, channel.name, Confidence.SHOWING, entry.title)
            }
            if (hasHome || hasAway) oneTeam = entry.title
        }
        val reason = oneTeam ?: fold(channel.name).let { name ->
            networks.firstOrNull { name.isNetwork(it.first) }?.second
        }
        reason?.let { ChannelMatch(channel.key, channel.name, Confidence.MAYBE, it) }
    }.sortedBy { it.confidence }.take(MAX_MATCHES)
}

/** Lower case, no accents, words separated and surrounded by single spaces. */
private fun fold(text: String): String =
    " " + Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase(Locale.ROOT)
        .split(Regex("[^\\p{L}\\p{N}+]+"))
        .filter { it.isNotEmpty() }
        .joinToString(" ") + " "

private fun String.hasWords(folded: String): Boolean = contains(folded)

/** A whole-word hit not followed by a number: "ESPN" is not "ESPN 2". */
private fun String.isNetwork(folded: String): Boolean {
    val at = indexOf(folded)
    if (at < 0) return false
    return substring(at + folded.length).substringBefore(' ').toIntOrNull() == null
}
