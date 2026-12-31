package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.SiegeAlarmT
import bayern.kickner.ruinborn.server.db.SiegePlayerT
import bayern.kickner.ruinborn.server.db.SiegeRunT
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.build
import bayern.kickner.ruinborn.server.engine.deleteAccount
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.reportSiege
import bayern.kickner.ruinborn.server.engine.setTimerEnd
import bayern.kickner.ruinborn.server.engine.siegeRun
import bayern.kickner.ruinborn.server.engine.startSiege
import bayern.kickner.ruinborn.server.engine.timers
import bayern.kickner.ruinborn.server.sim.playSiege
import bayern.kickner.ruinborn.shared.balance.Balance
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.BuildRequest
import bayern.kickner.ruinborn.shared.dto.SiegeDto
import bayern.kickner.ruinborn.shared.dto.SiegeReportRequest
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.dto.SiegeRunDto
import bayern.kickner.ruinborn.shared.dto.SiegeStartRequest
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.siege.SIEGE_RULES
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeMove
import bayern.kickner.ruinborn.shared.siege.SiegeMoves
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.TimedMove
import bayern.kickner.ruinborn.shared.siege.replay
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotnexlib.ResultOf2
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert

private val numbers = BalanceCodec.default.siege

/** Runs of the minigame, the record and the finds of a player (concept section 11). */
class SiegeRunTest {
    private val w = TestWorld()
    private val max = w.register("max")

    @AfterTest
    fun tearDown() = w.close()

    private fun start(r: SiegeStartRequest = SiegeStartRequest(), pid: Long = max): SiegeRunDto = w.exec { startSiege(pid, r) }

    private fun play(r: SiegeStartRequest = SiegeStartRequest(), pid: Long = max) = SiegePlayer(w, pid, start(r, pid))

    /** Long enough for everything that is reported after it. */
    private fun timePasses() = w.clock.advance(60 * 60_000)

    private fun tryReport(run: SiegeRunDto, r: SiegeReportRequest, pid: Long = max): Res<SiegeResultDto> = SiegePlayer(w, max, run).send(r, by = pid)

    private fun report(run: SiegeRunDto, r: SiegeReportRequest): SiegeResultDto = assertIs<ResultOf2.Success<SiegeResultDto>>(tryReport(run, r)).value
    private fun siege(pid: Long = max): SiegeDto = w.state(pid).siege!!

    private fun record(waves: Int, hq: Int = 5) = w.run {
        SiegePlayerT.upsert {
            it[playerId] = max
            it[record] = waves
            it[recordHq] = hq
            it[recordAt] = now
            it[kills] = 0
            it[found] = ""
        }
    }

    @Test
    fun theServerDecidesHowARunBegins() {
        w.setLevels(max, Plot.HQ to 12)
        val first = start()
        assertEquals(SiegeConfig(first.config.seed, 12, seeds = first.config.seeds), first.config)
        assertEquals(w.app.game.siegeRules, first.rules)
        assertEquals(first.rules, siege().rules)
        assertTrue(first.rules.matches(Regex("$SIEGE_RULES-[0-9a-f]{12}")), first.rules)
        assertNotEquals(first.config.seed, start().config.seed)

        record(28)
        assertEquals(0, start().config.start, "ab Welle 1, solange niemand etwas anderes will")
        assertEquals(10, start(SiegeStartRequest(later = true)).config.start)
        record(9)
        assertEquals(0, start(SiegeStartRequest(later = true)).config.start)

        w.run { SiegePlayerT.update({ SiegePlayerT.playerId eq max }) { it[found] = "CHAIN,MIX" } }
        assertEquals(setOf(SiegeFind.CHAIN, SiegeFind.MIX), start().config.found)
    }

    /** An upgrade that got finished while nobody was looking counts for the run. */
    @Test
    fun aFinishedUpgradeCounts() {
        w.setLevels(max, Plot.HQ to 2, Plot.MAUER to 2)
        w.exec { build(max, BuildRequest(Plot.HQ)) }
        w.run { timers(max).forEach { setTimerEnd(it.id, now) } }
        assertEquals(3, start().config.hq)
    }

    @Test
    fun theBestRunCounts() {
        w.setLevels(max, Plot.HQ to 12)
        assertEquals(SiegeDto(rules = w.app.game.siegeRules), siege())
        val good = play().hold(17)
        w.setLevels(max, Plot.HQ to 13)
        val r = good.report()
        assertEquals(SiegeResultDto(17, over = false, 17, newRecord = true, r.discovered, r.seeds), r)
        val before = siege()
        assertEquals(17 to 12, before.record to before.recordHq, "es zählt das HQ, mit dem der Lauf begann")
        assertTrue(before.kills > 100, "${before.kills}")

        assertEquals(SiegeResultDto(17, over = false, 17, newRecord = false, seeds = r.seeds), good.report(), "dieselbe Meldung noch einmal")
        assertEquals(before, siege())

        assertEquals(SiegeResultDto(12, over = true, 17, newRecord = false), play().hold(12).report(over = true).copy(discovered = emptySet()))
        assertEquals(17 to 12, siege().record to siege().recordHq)
        assertTrue(siege().kills > before.kills, "besiegte Zombies zählen aus jedem Lauf")
    }

    /** The app reports after every fifth wave. Whatever was counted once must not be counted again. */
    @Test
    fun everyZombieCountsOnce() {
        w.setLevels(max, Plot.HQ to 12)
        val p = play()
        val reports = listOf(5, 10, 15).map { p.hold(it).also { p.report() }.request() }
        val run = p.run
        val beaten = p.game.stats.kills.toLong()
        assertEquals(beaten, siege().kills)
        // A shorter report that arrives late takes nothing away, and nobody can collect the same zombies by taking turns.
        repeat(2) {
            report(run, reports[1])
            assertEquals(listOf(15L, 15L, beaten), listOf(w.exec { ok(siegeRun(max, run.id)!!.held.toLong()) }, siege().record.toLong(), siege().kills))
            report(run, reports[2])
            assertEquals(beaten, siege().kills)
        }
    }

    @Test
    fun aTaskIsDiscoveredOnce() {
        w.setLevels(max, Plot.HQ to 12)
        val run = start()
        timePasses()
        assertTrue(SiegeFind.CHAIN !in report(run, w.reportAfter(run, 5)).discovered)
        assertTrue(SiegeFind.CHAIN in report(run, w.reportAfter(run, 10)).discovered)
        assertTrue(SiegeFind.CHAIN in siege().found)
        assertEquals(emptySet(), report(run, w.reportAfter(run, 10)).discovered)
        assertTrue(SiegeFind.CHAIN in start().config.found)
        assertTrue(SiegeFind.CHAIN !in run.config.found, "ein laufender Lauf behält seine Funde")
    }

    @Test
    fun aRunEndsWhenThePlayerSaysSo() {
        val run = start()
        timePasses()
        val end = report(run, w.reportAfter(run, 5, over = true))
        assertTrue(end.over)
        assertNull(w.exec { ok(siegeRun(max, run.id)) })
        // The answer may have got lost. Whoever asks again hears the same, whatever he says, and nothing counts twice.
        val before = siege()
        assertEquals(end, report(run, w.reportAfter(run, 5, over = true)))
        assertEquals(end, report(run, SiegeReportRequest(until = 1)))
        assertEquals(before, siege())
        // Only the newest one is remembered.
        start()
        assertRefused(ErrorCode.NOT_FOUND, tryReport(run, w.reportAfter(run, 5)), "Dieser Lauf wurde durch einen neueren ersetzt.")
        assertEquals(5, siege().record)
    }

    /** Somebody loses while the app thinks the run goes on: the server decides. */
    @Test
    fun aLostRunIsOver() {
        val run = start()
        val p = SiegePlayer(w, max, run).lose()
        val r = p.report()
        assertEquals(p.game.held to true, r.held to r.over)
        assertNull(w.exec { ok(siegeRun(max, run.id)) })
    }

    /** Moves that do not work: what came before them counts, and the run is over. */
    @Test
    fun aRunCountsAsFarAsItCanBePlayed() {
        val run = start()
        timePasses()
        val honest = w.reportAfter(run, 5)
        val moves = SiegeMoves.decode(honest.moves)!! + TimedMove(honest.until, SiegeMove.Sell(99))
        val r = report(run, SiegeReportRequest(SiegeMoves.encode(moves), honest.until + 5_000, held = 40))
        assertEquals(5 to true, r.held to r.over)
        assertEquals(5, siege().record)
        assertNull(w.exec { ok(siegeRun(max, run.id)) })
    }

    @Test
    fun aSecondDeviceEndsTheFirstRun() {
        val phone = start()
        timePasses()
        report(phone, w.reportAfter(phone, 5))
        val tablet = start()
        assertRefused(ErrorCode.NOT_FOUND, tryReport(phone, w.reportAfter(phone, 10)), "Dieser Lauf wurde durch einen neueren ersetzt.")
        assertRefused(ErrorCode.NOT_FOUND, tryReport(phone, w.reportAfter(phone, 10, over = true)), "Dieser Lauf wurde durch einen neueren ersetzt.")
        assertEquals(5, siege().record)
        assertEquals(listOf(tablet.id), w.exec { ok(SiegeRunT.selectAll().map { it[SiegeRunT.id] }) })
    }

    @Test
    fun nobodyReportsTheRunOfSomebodyElse() {
        val run = start()
        timePasses()
        val lena = w.register("lena")
        assertRefused(ErrorCode.NOT_FOUND, tryReport(run, w.reportAfter(run, 5), pid = lena))
        assertEquals(0, siege(lena).record)
        assertEquals(run.id, w.exec { ok(siegeRun(max, run.id)!!.id) })
    }

    @Test
    fun newNumbersEndARun() {
        val run = start()
        timePasses()
        report(run, w.reportAfter(run, 5))
        w.run { SiegeRunT.update({ SiegeRunT.id eq run.id }) { it[rules] = "$SIEGE_RULES-000000000000" } }
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, tryReport(run, w.reportAfter(run, 10)), "Die Regeln haben sich geändert, dieser Lauf ist beendet.")
        assertEquals(5, siege().record)
        assertNotEquals(run.id, start().id)
    }

    /** A later version may no longer know a find of an open run. */
    @Test
    fun aRunNobodyCanReadAnyMoreIsOver() {
        val run = start()
        timePasses()
        w.run {
            SiegeRunT.update({ SiegeRunT.id eq run.id }) {
                it[rules] = "0-000000000000"
                it[config] = """{"seed":1,"hq":5,"found":["GIBT_ES_NICHT_MEHR"]}"""
            }
        }
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, tryReport(run, w.reportAfter(run, 5)), "Die Regeln haben sich geändert, dieser Lauf ist beendet.")
        assertNotEquals(run.id, start().id)
    }

    /** The server is updated with other numbers while a run is open. */
    @Test
    fun anUpdateWithNewNumbersEndsOpenRuns() {
        val run = start()
        timePasses()
        report(run, w.reportAfter(run, 5))
        runBlocking { w.app.stop() }
        val normal = BalanceCodec.default
        TestWorld(dir = w.dir, start = w.clock.now(), balance = normal.copy(siege = normal.siege.copy(scrap = normal.siege.scrap + 1))).let { later ->
            val r = w.reportAfter(run, 10)
            val played = replay(numbers, run.config, SiegeMoves.decode(r.moves)!!, r.until)
            assertRefused(ErrorCode.REQUIREMENT_NOT_MET, later.tryExec { reportSiege(max, run.id, played, r) }, "Die Regeln haben sich geändert, dieser Lauf ist beendet.")
            assertEquals(5, later.state(max).siege!!.record)
            assertEquals(later.app.game.siegeRules, later.exec { startSiege(max, SiegeStartRequest()) }.rules)
            runBlocking { later.app.stop() }
        }
        w.restart()
    }

    /** Other numbers of the minigame are other rules, everything else in the balance does not matter. */
    @Test
    fun onlyNumbersOfTheMinigameChangeTheRules() {
        fun rules(b: Balance) = TestWorld(balance = b).use { it.app.game.siegeRules }
        val normal = BalanceCodec.default
        assertEquals(w.app.game.siegeRules, rules(normal.copy(hospital = normal.hospital.copy(healSecPerUnit = normal.hospital.healSecPerUnit * 2))))
        assertNotEquals(w.app.game.siegeRules, rules(normal.copy(siege = normal.siege.copy(scrap = normal.siege.scrap + 1))))
    }

    @Test
    fun itGoesWithThePlayer() {
        val lena = w.register("lena")
        fun rows() = w.exec { ok(listOf(SiegePlayerT, SiegeRunT, SiegeAlarmT).map { it.selectAll().count() }) }
        listOf(max, lena).forEach { pid ->
            play(pid = pid).hold(5).report()
            w.run {
                SiegeAlarmT.insert {
                    it[playerId] = pid
                    it[week] = "2026-09-28"
                    it[plan] = 0
                    it[startedAt] = now
                    it[endsAt] = now + 1
                    it[attempts] = 0
                    it[outcome] = null
                    it[wounded] = 0
                }
            }
        }
        assertEquals(listOf(2L, 2L, 2L), rows())
        w.run { deleteAccount(lena, "Test") }
        assertEquals(listOf(1L, 1L, 1L), rows())
        runBlocking { w.app.stop() }
        assertTrue(NewWorld.run(w.config, { NewWorld.CONFIRMATION }, {}))
        w.restart()
        assertEquals(listOf(0L, 0L, 0L), rows())
    }

    /** Until the second part is built and whenever no alarm is running. */
    @Test
    fun withoutAnAlarmThereIsNoAttempt() {
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { startSiege(max, SiegeStartRequest(SiegeMode.ALARM)) }, "Der Zombieangriff ist schon vorbei.")
        assertEquals(0L, w.exec { ok(SiegeRunT.selectAll().count()) })
    }
}
