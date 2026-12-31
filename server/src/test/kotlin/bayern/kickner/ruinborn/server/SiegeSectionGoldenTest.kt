package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.sim.playSiege
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.siege.SIEGE_RULES
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeMoves
import bayern.kickner.ruinborn.shared.siege.SiegeRandom
import bayern.kickner.ruinborn.shared.siege.replay
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * The same as `SiegeGoldenTest` for runs whose seeds come in sections, the way players get them. With changed rules or numbers
 * `./gradlew :server:test --tests '*SiegeSectionGoldenTest*' -Pruinborn.record` records them again.
 */
class SiegeSectionGoldenTest {
    /** [digests] = one number at the end of every section and one at the end of the run. */
    @Serializable
    private data class Recorded(val rules: Int, val config: SiegeConfig, val moves: String, val until: Int, val held: Int, val sections: List<Int>, val digests: List<Int>)

    private val file = File("src/test/resources/siege/golden-sections.json")
    private val numbers = BalanceCodec.default.siege

    private fun recorded(config: SiegeConfig, moves: String, until: Int): Recorded {
        val all = SiegeMoves.decode(moves)!!
        val r = replay(numbers, config, all, until)
        assertTrue(r.clean)
        val digests = (r.run.sectionSteps.drop(1) + until).map { at -> replay(numbers, config, all.filter { it.at < at }, at).run.digest() }
        return Recorded(SIEGE_RULES, config, moves, until, r.run.held, r.run.sectionSteps, digests)
    }

    @Test
    fun recordedRunsComeOutTheSame() {
        val ser = ListSerializer(Recorded.serializer())
        if (recording) {
            val runs = listOf(5 to 0, 20 to 0, 60 to 10, 100 to 25).mapIndexed { i, (hq, start) ->
                val r = SiegeRandom(8_100 + i)
                val config = SiegeConfig(r.below(1_000_000), hq, start = start, seeds = List(30) { r.below(1_000_000) })
                playSiege(numbers, config, 1.0, 110).let { recorded(config, SiegeMoves.encode(it.moves), it.step) }
            }
            file.writeText(runs.joinToString(",\n", "[\n", "\n]\n") { ApiJson.encodeToString(Recorded.serializer(), it) })
        }
        val runs = ApiJson.decodeFromString(ser, file.readText())
        assertEquals(4, runs.size)
        runs.forEach { assertTrue(it.sections.size > 4); assertEquals(it, recorded(it.config, it.moves, it.until)) }
    }
}
