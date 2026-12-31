package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.sim.SiegeBot
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.siege.SIEGE_RULES
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeMoves
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.TimedMove
import bayern.kickner.ruinborn.shared.siege.replay
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Runs that were recorded once must always come out the same, down to the last bit. If one of them changes, app and server no longer play the
 * same game, or somebody changed a rule: then every run that players have saved is worth nothing any more. See `SiegeRun`.
 */
class SiegeGoldenTest {
    @Serializable
    private class Golden(val rules: Int, val note: String, val runs: List<GoldenRun>)

    @Serializable
    private class GoldenRun(val config: SiegeConfig, val bot: Player? = null, val map: String, @SerialName("moves") val text: String, val until: Int, val digests: List<List<Int>>, val result: Result) {
        val moves: List<TimedMove> get() = SiegeMoves.decode(text)!!
    }

    /** The test player who recorded the run. */
    @Serializable
    private class Player(val skill: Double, val every: Int, val seed: Int)

    @Serializable
    private class Result(val wave: Int, val held: Int, val lives: Int, val kills: Int, val scrap: Double, val end: SiegeEnd? = null, val finds: List<SiegeFind>, val discovered: List<SiegeFind>)

    private val golden = ApiJson.decodeFromString(Golden.serializer(), File("src/test/resources/siege/golden.json").readText())
    private val balance = BalanceCodec.default.siege

    @Test
    fun theyWereRecordedWithTheseRules() = assertEquals(SIEGE_RULES, golden.rules)

    @Test
    fun recordedRunsComeOutTheSame() = golden.runs.forEachIndexed { i, g ->
        val run = SiegeRun(balance, g.config)
        val all = g.moves
        var next = 0
        fun moves() {
            while (next < all.size && all[next].at <= run.step) assertTrue(run.act(all[next].move), "Lauf $i, Zug $next: ${all[next++]} geht nicht")
        }
        assertEquals(g.map, run.map.name, "Lauf $i")
        moves()
        g.digests.forEach { (at, digest) ->
            while (run.step < at && run.end == null) {
                run.step()
                moves()
            }
            assertEquals(digest, run.digest(), "Lauf $i weicht spätestens bei Schritt $at ab (Welle ${run.wave})")
        }
        assertEquals(g.text, SiegeMoves.encode(run.moves), "Lauf $i")
        check(i, g, run)
    }

    @Test
    fun theServerFindsOutTheSame() = golden.runs.forEachIndexed { i, g ->
        val r = replay(balance, g.config, g.moves, g.until)
        assertTrue(r.clean, "Lauf $i")
        check(i, g, r.run)
    }

    /** The test player decides like the one who recorded the runs. Otherwise the alarms would be tuned for somebody else. */
    @Test
    fun theTestPlayerMakesTheSameMoves() = golden.runs.forEachIndexed { i, g ->
        val p = g.bot ?: return@forEachIndexed
        val run = SiegeRun(balance, g.config)
        val bot = SiegeBot(balance, run, p.skill, p.seed)
        while (run.end == null && run.step < g.until) {
            if (run.offer != null) bot.think()
            else {
                run.step()
                if (run.step % p.every == 0) bot.think()
            }
        }
        g.moves.zip(run.moves).forEachIndexed { n, (expected, made) -> assertEquals(expected, made, "Lauf $i, Zug $n") }
        assertEquals(g.moves.size, run.moves.size, "Lauf $i")
    }

    private fun check(i: Int, g: GoldenRun, run: SiegeRun) {
        val r = g.result
        assertEquals(listOf(r.wave, r.held, r.lives, r.kills, g.until), listOf(run.wave, run.held, run.lives, run.stats.kills, run.step), "Lauf $i")
        assertEquals(r.scrap, run.scrap, "Lauf $i")
        assertEquals(r.end, run.end, "Lauf $i")
        assertEquals(r.finds, run.finds, "Lauf $i")
        assertEquals(r.discovered.toSet(), run.discovered(run.stats.kills.toLong()), "Lauf $i")
    }
}
