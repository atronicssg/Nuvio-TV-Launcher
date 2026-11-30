package com.nuvio.tv.sports

import org.junit.Assert.assertEquals
import org.junit.Test

class SportsTest {

    private val body = """{"events":[
      {"id":"1","date":"2026-11-28T15:00Z","status":{"type":{"state":"pre","shortDetail":"3:00 PM"}},
       "competitions":[{"competitors":[
         {"homeAway":"home","score":"0","team":{"displayName":"Atlético Madrid","shortDisplayName":"Atlético"}},
         {"homeAway":"away","score":"0","team":{"displayName":"Arsenal","shortDisplayName":"Arsenal"}}],
         "broadcasts":[{"market":"national","names":["ESPN"]}]}]},
      {"id":"broken","date":"2026-11-28T15:00Z","competitions":[]}
    ]}"""

    private val game = parseScoreboard(body).single()
    private val start = game.startMs

    private fun channel(name: String, title: String? = null, at: Long = start) = SportsChannel(
        name, name, listOfNotNull(title?.let { GuideEntry(at, at + 3_600_000, it) })
    )

    @Test
    fun `parses teams, time, state and broadcasters`() {
        assertEquals(1795878000000L, start)
        assertEquals(GameState.UPCOMING, game.state)
        assertEquals("Atlético Madrid", game.home.name)
        assertEquals("Arsenal", game.away.name)
        assertEquals(listOf("ESPN"), game.broadcasters)
    }

    @Test
    fun `both teams in the guide is showing, one team or a broadcaster is maybe`() {
        val matches = matchChannels(
            game,
            listOf(
                channel("ESPN HD"),
                channel("One", "Arsenal Magazine"),
                channel("Two", "Live: Atletico Madrid v Arsenal"),
                channel("ESPN 2"),
                channel("Later", "Atletico v Arsenal", at = start + 86_400_000),
                channel("Other", "News")
            )
        )
        assertEquals(listOf("Two", "ESPN HD", "One"), matches.map { it.key })
        assertEquals(Confidence.SHOWING, matches.first().confidence)
    }

    @Test
    fun `matching a list of games gives each game its own channels`() {
        val later = game.copy(id = "2", startMs = start + 86_400_000)
        val channels = listOf(
            channel("Today", "Atletico v Arsenal"),
            channel("Tomorrow", "Atletico v Arsenal", at = start + 86_400_000)
        )
        val all = matchGames(listOf(game, later, game.copy(state = GameState.FINISHED)), channels)
        assertEquals(listOf(listOf("Today"), listOf("Tomorrow"), emptyList<String>()), all.map { m -> m.map { it.key } })
    }

    @Test
    fun `only live and upcoming matches are listed, live ones first`() {
        val soon = game.copy(id = "soon", startMs = start + 1_000)
        val live = game.copy(id = "live", state = GameState.LIVE, startMs = start + 2_000)
        val done = game.copy(id = "done", state = GameState.FINISHED)
        val far = game.copy(id = "far", startMs = start + 10_000)
        assertEquals(listOf("live", "soon"), liveAndUpcoming(listOf(done, soon, far, live), start, start + 5_000).map { it.id })
    }

    @Test
    fun `finished games have no channels`() {
        assertEquals(emptyList<ChannelMatch>(), matchChannels(game.copy(state = GameState.FINISHED), listOf(channel("ESPN"))))
    }
}
