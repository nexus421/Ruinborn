package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.SiegeRunT
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.siegeRun
import bayern.kickner.ruinborn.server.engine.startSiege
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.SiegeReportRequest
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.dto.SiegeRunDto
import bayern.kickner.ruinborn.shared.dto.SiegeStartRequest
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeMove
import bayern.kickner.ruinborn.shared.siege.SiegeMoves
import bayern.kickner.ruinborn.shared.siege.SiegeTheme
import bayern.kickner.ruinborn.shared.siege.TICKS
import bayern.kickner.ruinborn.shared.siege.TimedMove
import java.security.SecureRandom
import kotlin.random.asJavaRandom
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotnexlib.ResultOf2
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll

/** Somebody has changed the app: nobody can compute a run beforehand, play a bad wave again or be faster than the game. */
class SiegeCheatTest {
    private val w = TestWorld()
    private val max = w.register("max").also { w.setLevels(it, Plot.HQ to 20) }

    @AfterTest
    fun tearDown() = w.close()

    private fun start(r: SiegeStartRequest = SiegeStartRequest()): SiegeRunDto = w.exec { startSiege(max, r) }
    private fun row(id: Long) = w.exec { ok(assertNotNull(siegeRun(max, id))) }
    private fun moves(r: SiegeReportRequest) = SiegeMoves.decode(r.moves)!!
    private fun SiegeReportRequest.with(moves: List<TimedMove>) = copy(moves = SiegeMoves.encode(moves))

    // ---------------------------------------------------------------- The future comes in sections

    @Test
    fun theFutureComesInSections() {
        val p = SiegePlayer(w, max, start())
        assertEquals(1, p.run.config.seeds?.size, "der laufende Abschnitt und einer als Vorrat")
        p.hold(3)
        assertEquals(1, p.report().seeds.size, "mitten im Abschnitt gibt es nichts Neues")
        p.hold(5)
        val two = p.report().seeds
        assertEquals(p.run.config.seeds!!, two.take(1))
        assertEquals(2, two.size)
        assertEquals(two, p.report().seeds, "dieselbe Meldung noch einmal bringt keinen weiteren")
        p.hold(15)
        assertEquals(4, p.report().seeds.size)
        assertEquals(4, p.game.config.seeds!!.toSet().size)
        assertEquals(p.game.config, row(p.run.id).config)
    }

    /** Without a connection the run goes on for one more section, and nothing of it is lost. */
    @Test
    fun aTunnelIsNoProblem() {
        val run = start()
        val offline = w.reportAfter(run, 10)
        w.clock.advance(10 * 60_000)
        val p = SiegePlayer(w, max, run)
        val r = assertIs<ResultOf2.Success<SiegeResultDto>>(p.send(offline)).value
        assertEquals(listOf(10, 10, 3), listOf(r.held, r.record, r.seeds.size))
    }

    @Test
    fun aLaterStartBeginsWithTwoSectionsAsWell() {
        val p = SiegePlayer(w, max, start())
        p.hold(20)
        p.report(over = true)
        val later = SiegePlayer(w, max, start(SiegeStartRequest(later = true)))
        assertEquals(10 to 1, later.run.config.start to later.run.config.seeds?.size)
        later.hold(14)
        assertEquals(1, later.report().seeds.size, "die übersprungenen Wellen bringen keine Abschnitte")
        later.hold(15)
        assertEquals(2, later.report().seeds.size)
    }

    /** Whoever claims to have taken the find without the seed has made it up: the run counts up to there. */
    @Test
    fun nobodyGetsPastAFindWithoutTheSeed() {
        val run = start()
        val ten = w.reportAfter(run, 10)
        w.clock.advance(60 * 60_000)
        val invented = ten.with(moves(ten) + TimedMove(ten.until, SiegeMove.Pick(0))).copy(until = ten.until + 1_000, held = 12)
        val r = assertIs<ResultOf2.Success<SiegeResultDto>>(SiegePlayer(w, max, run).send(invented)).value
        assertEquals(Triple(10, true, emptyList()), Triple(r.held, r.over, r.seeds))
    }

    /** Otherwise the next seed could be computed from the ones before. */
    @Test
    fun nobodyCanGuessTheNextSeed() {
        val app = App(testConfig(w.dir), w.balance)
        assertIs<SecureRandom>(app.game.random.asJavaRandom())
    }

    // ---------------------------------------------------------------- What was reported stays

    @Test
    fun whatWasReportedStaysAsItWas() {
        val p = SiegePlayer(w, max, start())
        p.hold(5)
        val five = p.request()
        p.report()
        val before = row(p.run.id)
        p.hold(9)
        val nine = p.request()
        val all = moves(nine)
        val known = moves(five).size
        w.clock.advance(60 * 60_000)

        fun refused(r: SiegeReportRequest, what: String) {
            assertRefused(ErrorCode.REQUIREMENT_NOT_MET, p.send(r), "Dieser Lauf passt nicht zu dem, was schon gemeldet ist.")
            assertEquals(listOf(before.moves, before.until, before.config), row(p.run.id).let { listOf(it.moves, it.until, it.config) }, what)
        }
        refused(nine.with(all.drop(1)), "ein Zug fehlt")
        refused(nine.with(all.toMutableList().also { it[known - 1] = it[known - 1].copy(at = it[known - 1].at + 1) }), "ein Zug kommt später")
        refused(nine.with(all.toMutableList().also { it.add(known, TimedMove(five.until - 1, SiegeMove.Grenade(400, 400))) }), "eine Granate kommt nachträglich dazu")

        assertIs<ResultOf2.Success<*>>(p.send(nine), "die ehrliche Meldung zählt")
        assertEquals(nine.until, row(p.run.id).until)
        assertIs<ResultOf2.Success<*>>(p.send(five), "eine ältere, die später ankommt, schadet nicht")
        assertEquals(nine.moves to nine.until, row(p.run.id).let { it.moves to it.until })
    }

    /** The find is taken in the same step in which the wave was reported. */
    @Test
    fun aMoveInTheReportedStepIsNew() {
        val p = SiegePlayer(w, max, start())
        p.hold(5)
        p.report()
        val r = p.request().let { it.with(moves(it) + TimedMove(it.until, SiegeMove.Pick(2))) }
        assertIs<ResultOf2.Success<*>>(p.send(r))
        assertEquals(r.moves, row(p.run.id).moves)
        assertIs<ResultOf2.Success<*>>(p.send(p.request()), "die Meldung ohne den Fund kommt noch einmal")
        assertEquals(r.moves, row(p.run.id).moves)
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, p.send(p.request().let { it.with(moves(it) + TimedMove(it.until, SiegeMove.Pick(1))) }), "Dieser Lauf passt nicht zu dem, was schon gemeldet ist.")
    }

    // ---------------------------------------------------------------- Nobody is faster than the game

    @Test
    fun nobodyIsFasterThanTripleSpeed() {
        val run = start()
        val r = w.reportAfter(run, 5)
        val p = SiegePlayer(w, max, run)
        assertRefused(ErrorCode.RATE_LIMITED, p.send(r), "So schnell kann niemand spielen. Es wird später noch einmal gemeldet.")
        assertEquals(0, w.state(max).siege!!.record)
        assertEquals(1L, w.exec { ok(SiegeRunT.selectAll().where { SiegeRunT.id eq run.id }.count()) }, "der Lauf ist noch offen")

        val needed = r.until * 1_000L / TICKS / w.balance.siege.maxSpeed
        w.clock.advance(needed - 6_000)
        assertRefused(ErrorCode.RATE_LIMITED, p.send(r))
        w.clock.advance(6_000)
        assertIs<ResultOf2.Success<*>>(p.send(r), "dieselbe Meldung zählt, sobald genug Zeit vergangen ist")
        assertEquals(5, w.state(max).siege!!.record)
    }

    /** Waiting an hour at the beginning pays for the two sections that are known by then, not for the ones after them. */
    @Test
    fun timeCannotBeSavedUp() {
        val run = start()
        val p = SiegePlayer(w, max, run)
        w.clock.advance(60 * 60_000)
        val at = w.clock.now()
        listOf(5, 10).forEach { assertIs<ResultOf2.Success<*>>(p.send(w.reportAfter(run, it))) }
        p.hold(15)
        val r = p.request()
        // Somebody computes the third section in no time.
        w.clock.time = at + 1_000
        assertRefused(ErrorCode.RATE_LIMITED, p.send(r))
        w.clock.time = at + (p.game.step - p.game.sectionSteps.last()) * 1_000L / TICKS / w.balance.siege.maxSpeed
        assertIs<ResultOf2.Success<*>>(p.send(r))
    }

    /** Somebody sets the clock of the server right. Nobody loses anything, the report only has to wait. */
    @Test
    fun aClockThatGoesBackOnlyDelays() {
        val p = SiegePlayer(w, max, start())
        p.hold(5)
        val r = p.request()
        val at = w.clock.now()
        w.clock.time = at - 60 * 60_000
        assertRefused(ErrorCode.RATE_LIMITED, p.send(r))
        w.clock.time = at
        assertIs<ResultOf2.Success<*>>(p.send(r))
        assertEquals(5, w.state(max).siege!!.record)
    }

    /** A run with a single seed, like an alarm: it can be reported in the middle, and nothing is handed out. */
    @Test
    fun aRunWithOneSeedGetsNoSections() {
        val config = SiegeConfig(4711, 20, SiegeMode.ALARM, theme = SiegeTheme.PACK, strength = 60)
        val id = w.exec {
            ok(SiegeRunT.insert {
                it[playerId] = max
                it[mode] = SiegeMode.ALARM
                it[rules] = game.siegeRules
                it[SiegeRunT.config] = ApiJson.encodeToString(SiegeConfig.serializer(), config)
                it[given] = "$now"
                it[moves] = ""
                it[until] = 0
                it[held] = 0
                it[kills] = 0
            }[SiegeRunT.id])
        }
        val run = SiegeRunDto(id, w.app.game.siegeRules, config)
        val r = w.reportAfter(run, 3)
        val p = SiegePlayer(w, max, run)
        assertRefused(ErrorCode.RATE_LIMITED, p.send(r))
        w.clock.advance(60 * 60_000)
        val answer = assertIs<ResultOf2.Success<SiegeResultDto>>(p.send(r)).value
        assertEquals(listOf(3, 0, false, emptyList<Int>()), listOf(answer.held, answer.record, answer.over, answer.seeds), "ein Alarm zählt nicht für den Rekord")
        assertEquals(1 to config, row(id).let { it.given.size to it.config })
    }

    /** Every section of a run has its time, no matter how many there are. */
    @Test
    fun everyKnownSectionHasATime() {
        val p = SiegePlayer(w, max, start())
        assertEquals(1 + p.run.config.seeds!!.size, row(p.run.id).given.size)
        p.hold(10)
        p.report()
        assertEquals(1 + row(p.run.id).config.seeds!!.size, row(p.run.id).given.size)
    }

    /** Whoever plays honestly at triple speed is never too early, from the first wave to the last. */
    @Test
    fun honestPlayersNeverNotice() {
        repeat(4) {
            val p = SiegePlayer(w, max, start())
            p.lose()
            assertTrue(p.report().over)
        }
    }
}
