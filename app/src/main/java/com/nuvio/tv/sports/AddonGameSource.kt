package com.nuvio.tv.sports

import android.content.Context
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.network.safeApiCall
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** One playable stream an installed addon lists for a match. */
data class AddonStream(
    val url: String,
    val title: String,
    val addonName: String,
    val headers: Map<String, String>
)

/**
 * Streams for a match from the sports addons already installed (HighFly, StremVerse, MediaFusion…).
 * An addon counts as a sports addon when it has a catalog of live matches. Asked only when a match is
 * opened, never in the background. A trimmed take on NuvioPlusIPTV's SportsAddonSource (live only).
 */
@Singleton
class AddonGameSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: AddonApi,
    private val addons: AddonRepository
) {
    private class Cached(val at: Long, val metas: List<Meta>)
    private class Meta(val type: String, val id: String, val name: String, val text: String)

    private val cache = ConcurrentHashMap<String, Cached>()

    suspend fun find(game: Game): List<AddonStream> = coroutineScope {
        val installed = runCatching { addons.getInstalledAddons().first() }.getOrNull().orEmpty().enabledAddons()
        val home = game.home.names.map(::fold).filter { it.length > 4 }
        val away = game.away.names.map(::fold).filter { it.length > 4 }
        if (home.isEmpty() || away.isEmpty()) return@coroutineScope emptyList()
        installed.map { addon ->
            async { runCatching { forAddon(addon, game, home, away) }.getOrDefault(emptyList()) }
        }.awaitAll().flatten()
    }

    private suspend fun forAddon(addon: Addon, game: Game, home: List<String>, away: List<String>): List<AddonStream> =
        coroutineScope {
            val cats = addon.catalogs.filter(::isLive).take(MAX_CATALOGS)
            if (cats.isEmpty()) return@coroutineScope emptyList()
            fun hit(m: Meta) = home.any { m.text.contains(it) } && away.any { m.text.contains(it) }
            var found = cats.map { c -> async { metasOf(addon, c, null).filter(::hit) } }.awaitAll().flatten()
            if (found.isEmpty()) {
                // Not in the first page of any list: ask the lists that can search, by one team's name.
                found = cats.filter { c -> c.extra.any { it.name.equals("search", true) } }
                    .map { c -> async { metasOf(addon, c, game.home.name).filter(::hit) } }.awaitAll().flatten()
            }
            found.distinctBy { it.id }.take(MAX_GAMES)
                .map { m -> async { streamsOf(addon, m) } }.awaitAll().flatten().take(MAX_STREAMS)
        }

    private fun isLive(c: CatalogDescriptor): Boolean {
        if (c.apiType.lowercase(Locale.ROOT) in NOT_SPORTS_TYPES) return false
        if (c.extra.any { it.isRequired && !it.name.equals("skip", true) && !it.name.equals("search", true) }) return false
        val t = (c.id + " " + c.name).lowercase(Locale.ROOT)
        if (SKIP_WORDS.any { t.contains(it) }) return false
        return LIVE_WORDS.any { t.contains(it) } || c.apiType.equals("sport", true) || c.apiType.equals("sports", true)
    }

    private suspend fun metasOf(addon: Addon, c: CatalogDescriptor, search: String?): List<Meta> {
        val key = addon.baseUrl + "|" + c.id + "|" + search
        val now = System.currentTimeMillis()
        cache[key]?.let { if (now - it.at < TTL_MS) return it.metas }
        val (path, query) = split(addon.baseUrl)
        val args = if (search == null) "" else "/search=" + enc(search)
        val url = "$path/catalog/${enc(c.apiType)}/${enc(c.id)}$args.json$query"
        val metas = when (val r = safeApiCall(context) { api.getCatalog(url) }) {
            is NetworkResult.Success -> r.data.metas.filterNotNull().mapNotNull { m ->
                val id = m.id?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val name = m.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                Meta(
                    type = m.type?.takeIf { it.isNotBlank() } ?: c.apiType,
                    id = id,
                    name = name,
                    text = fold(name + " " + m.description.orEmpty())
                )
            }
            else -> return emptyList()
        }
        if (cache.size > 100) cache.clear()
        cache[key] = Cached(now, metas)
        return metas
    }

    private suspend fun streamsOf(addon: Addon, m: Meta): List<AddonStream> {
        val (path, query) = split(addon.baseUrl)
        val url = "$path/stream/${enc(m.type)}/${enc(m.id)}.json$query"
        return when (val r = safeApiCall(context) { api.getStreams(url, null) }) {
            is NetworkResult.Success -> r.data.streams.orEmpty().mapNotNull { s ->
                val link = s.url?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                    ?: return@mapNotNull null
                val info = listOfNotNull(s.name, s.title, s.description).joinToString(" ")
                if (NOT_A_STREAM.containsMatchIn(info)) return@mapNotNull null
                val title = listOfNotNull(s.name, s.title ?: s.description?.lineSequence()?.firstOrNull())
                    .map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" · ").take(70)
                AddonStream(link, title.ifBlank { m.name }, addon.displayName, s.behaviorHints?.proxyHeaders?.request.orEmpty())
            }.distinctBy { it.url }.take(MAX_STREAMS)
            else -> emptyList()
        }
    }

    private fun split(baseUrl: String): Pair<String, String> {
        val clean = baseUrl.trimEnd('/')
        val q = clean.indexOf('?')
        return if (q >= 0) clean.substring(0, q).trimEnd('/') to clean.substring(q) else clean to ""
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun fold(text: String): String =
        " " + Normalizer.normalize(text, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase(Locale.ROOT)
            .split(SEPARATORS).filter { it.isNotEmpty() }.joinToString(" ") + " "

    private companion object {
        const val TTL_MS = 90_000L
        const val MAX_CATALOGS = 6
        const val MAX_GAMES = 3
        const val MAX_STREAMS = 12
        val ACCENTS = Regex("\\p{M}+")
        val SEPARATORS = Regex("[^\\p{L}\\p{N}+]+")
        val NOT_SPORTS_TYPES = setOf("movie", "series", "anime")
        val SKIP_WORDS = listOf("iptv", "channel", "24/7", "news", "vod", "music", "radio", "replay", "recap", "highlight")
        val LIVE_WORDS = listOf("live", "today", "event", "match", "game", "fixture", "upcoming", "tonight")
        val NOT_A_STREAM = Regex("support us|donat|ko-fi|kofi|patreon|buy me a coffee", RegexOption.IGNORE_CASE)
    }
}
