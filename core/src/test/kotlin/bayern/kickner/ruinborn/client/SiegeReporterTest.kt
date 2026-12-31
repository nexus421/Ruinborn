package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.siege.SiegeReporter
import bayern.kickner.ruinborn.client.siege.SiegeSession
import bayern.kickner.ruinborn.client.siege.SiegeStore
import bayern.kickner.ruinborn.shared.balance.SiegeBalance
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.dto.SiegeRunDto
import bayern.kickner.ruinborn.shared.dto.SiegeStartRequest
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeMove
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the phone tells the server about a run, whatever the connection does. Nothing gets lost and nothing counts twice. */
class SiegeReporterTest {
    private val memory = Memory()
    private val store = SiegeStore(memory, "test|1")
    private val server = FakeServer()
    private var numbers: Pair<String, SiegeBalance> = "4-test" to SIEGE
    private val reporter = SiegeReporter(server, store) { numbers }
    private fun saved() = store.run(SiegeMode.ENDLESS)

    private fun play(): SiegeSession = siegeSession(store).also { reporter.session = it }

    /** Time passes on the screen. */
    private fun wait(seconds: Float) = repeat((seconds * 10).toInt()) { reporter.act(0.1f) }

    @Test
    fun everySectionIsReportedAndBringsTheNextSeed() {
        val s = play().hold(5)
        reporter.act(0.1f)
        assertEquals(1, server.reports.size)
        assertEquals(Triple(1L, 5, false), Triple(server.last.run, server.last.request.held, server.last.request.over))
        assertEquals(s.run.step, server.last.request.until)
        server.last.answer(FakeServer.ok(5, seeds = listOf(11, 12), newRecord = true))
        assertEquals(listOf(11, 12), s.run.config.seeds)
        assertEquals(listOf(11, 12), saved()?.config?.seeds, "auch gespeichert")
        assertEquals(emptyList(), store.pending)
        s.hold(9)
        wait(10f)
        assertEquals(1, server.reports.size, "mitten im Abschnitt gibt es nichts zu melden")
        s.hold(10)
        reporter.act(0.1f)
        assertEquals(10, server.last.request.held)
    }

    /** Otherwise a run that is continued from an older save would not fit to what the server knows. */
    @Test
    fun itIsSavedBeforeItIsReported() {
        val s = play().hold(5)
        reporter.act(0.1f)
        val again = assertNotNull(SiegeSession.resume(SIEGE, assertNotNull(saved()), store))
        assertTrue(again.run.step >= server.last.request.until)
        assertEquals(s.run.digest(), again.run.digest())
    }

    /** Some minutes without a connection: the next section can be played, its find has to wait. */
    @Test
    fun aTunnelIsNotNoticed() {
        val s = play().hold(5)
        reporter.act(0.1f)
        server.last.answer(FakeServer.OFFLINE)
        assertEquals(1, store.pending.size)
        s.hold(10)
        assertTrue(s.run.waitsForSeed)
        val offer = s.run.offer
        assertFalse(s.act(SiegeMove.Pick(0)))
        var tries = server.reports.size
        repeat(4) {
            wait(6f)
            assertEquals(tries + 1, server.reports.size, "nach einigen Sekunden der nächste Versuch")
            tries = server.reports.size
            server.last.answer(FakeServer.OFFLINE)
        }
        wait(6f)
        assertEquals(10, server.last.request.held, "gemeldet wird immer der neueste Stand")
        server.last.answer(FakeServer.ok(10, seeds = listOf(11, 12, 13)))
        assertEquals(offer, s.run.offer)
        assertFalse(s.run.waitsForSeed)
        assertTrue(s.act(SiegeMove.Pick(0)), "es geht von selbst weiter")
        val never = siegeSession(SiegeStore(Memory(), "x"), config = SiegeConfig(7, 100, seeds = listOf(11, 12, 13))).hold(5).hold(10).also { it.act(SiegeMove.Pick(0)) }
        assertEquals(never.run.digest(), s.run.digest(), "als hätte es kein Funkloch gegeben")
    }

    /** The clock of the server was changed, or it still counts. It is not the end of the run. */
    @Test
    fun tooEarlyIsTriedAgain() {
        play().hold(5)
        reporter.act(0.1f)
        val first = server.last.request
        server.last.answer(FakeServer.refused(ErrorCode.RATE_LIMITED))
        assertNotNull(saved())
        wait(6f)
        assertEquals(2, server.reports.size)
        assertEquals(first, server.last.request)
    }

    /** These say nothing about the run: it stays and is reported after the next login or update. */
    @Test
    fun onlySomeRefusalsAreFinal() {
        listOf(ErrorCode.UNAUTHORIZED, ErrorCode.BANNED, ErrorCode.CLIENT_OUTDATED, ErrorCode.INTERNAL).forEach { code ->
            val s = play().hold(5)
            reporter.act(0.1f)
            server.last.answer(FakeServer.refused(code))
            assertNotNull(saved(), "$code")
            assertEquals(1, store.pending.size, "$code")
            assertNull(s.refused)
            store.pending = emptyList()
        }
        listOf(ErrorCode.NOT_FOUND, ErrorCode.REQUIREMENT_NOT_MET, ErrorCode.VALIDATION).forEach { code ->
            val s = play().hold(5)
            reporter.act(0.1f)
            server.last.answer(FakeServer.refused(code, "Dieser Lauf ist vorbei."))
            assertNull(saved(), "$code")
            assertEquals(emptyList(), store.pending)
            assertEquals("Dieser Lauf ist vorbei." to true, s.refused to s.isOver)
        }
    }

    @Test
    fun aNewerReportReplacesTheWaitingOne() {
        val s = play().hold(5)
        reporter.act(0.1f)
        val old = server.last
        s.hold(10)
        reporter.act(0.1f)
        assertEquals(1, server.reports.size, "eine Meldung nach der anderen")
        assertEquals(listOf(10), store.pending.map { it.request.held })
        old.answer(FakeServer.ok(5, seeds = listOf(11, 12)))
        assertEquals(listOf(10), store.pending.map { it.request.held }, "die alte Antwort erledigt nicht die neue Meldung")
        assertEquals(10, server.last.request.held)
        server.last.answer(FakeServer.ok(10, seeds = listOf(11, 12, 13)))
        assertEquals(emptyList(), store.pending)
    }

    /** Phone and server have counted differently. The player must not wait forever or play on for nothing. */
    @Test
    fun theServerHasTheLastWord() {
        val lost = play().hold(5)
        reporter.act(0.1f)
        server.last.answer(FakeServer.ok(4, over = true))
        assertTrue(lost.isOver)
        assertEquals(4, lost.held)
        assertNull(saved())

        val stuck = play().hold(10)
        reporter.act(0.1f)
        assertTrue(stuck.run.waitsForSeed)
        server.last.answer(FakeServer.ok(9, seeds = listOf(11)))
        assertTrue(stuck.isOver, "ohne neuen Startwert käme man hier nie weiter")
        assertEquals(9, stuck.held)
    }

    @Test
    fun theEndIsReportedAndRemembered() {
        val s = play().hold(2)
        s.giveUp()
        assertTrue(s.isOver)
        reporter.act(0.1f)
        assertEquals(2 to true, server.last.request.let { it.held to it.over })
        assertNull(saved(), "es geht nicht mehr weiter")
        assertEquals(1, store.pending.size)
        server.last.answer(ApiResult.Ok(SiegeResultDto(2, true, 5, false, setOf(SiegeFind.CHAIN))))
        assertEquals(emptyList(), store.pending)
        assertEquals(setOf(SiegeFind.CHAIN), s.discovered)
        assertTrue(s.isReported)
    }

    /** What earlier reports of this run have found belongs into the end window, also after a pause. */
    @Test
    fun findsOfTheWholeRunAreRemembered() {
        val s = play().hold(5)
        reporter.act(0.1f)
        server.last.answer(ApiResult.Ok(SiegeResultDto(5, false, 5, true, setOf(SiegeFind.MIX), listOf(11, 12))))
        s.leave()
        val again = assertNotNull(SiegeSession.resume(SIEGE, assertNotNull(saved()), store))
        assertEquals(setOf(SiegeFind.MIX), again.discovered)
        assertEquals(0, again.recordBefore)
    }

    /** The answer to the last report got lost and the app was started anew: the server remembers how it ended and says it again. */
    @Test
    fun aFinishedRunIsDelivered() {
        play().hold(2).giveUp()
        reporter.act(0.1f)
        server.last.answer(FakeServer.OFFLINE)
        reporter.session = null
        val later = FakeServer()
        val messages = mutableListOf<String>()
        val fresh = SiegeReporter(later, SiegeStore(memory, "test|1")) { numbers }.also { it.onMessage = messages::add }
        fresh.sendPending()
        later.last.answer(FakeServer.ok(2, over = true))
        assertEquals(emptyList(), store.pending)
        assertEquals(emptyList(), messages)
    }

    private val replaced = FakeServer.refused(ErrorCode.NOT_FOUND, "Dieser Lauf wurde durch einen neueren ersetzt.")

    /** A second device has begun a run meanwhile. This one does not count, also if it just ended, and the player is told. */
    @Test
    fun aRunReplacedByAnotherDeviceSaysSoAlsoAtItsEnd() {
        val s = play().hold(3)
        s.giveUp()
        reporter.act(0.1f)
        assertTrue(server.last.request.over)
        server.last.answer(replaced)
        assertEquals(replaced.message to false, s.refused to s.isReported)
        assertEquals(emptyList(), store.pending)
        // The same if the app was closed in between.
        play().hold(3).giveUp()
        reporter.act(0.1f)
        server.last.answer(FakeServer.OFFLINE)
        reporter.session = null
        val messages = mutableListOf<String>()
        reporter.onMessage = messages::add
        wait(6f)
        server.last.answer(replaced)
        assertEquals(listOf(replaced.message), messages)
    }

    /** Left over from an alarm that is long over. It only has to go, nobody has asked for it. */
    @Test
    fun anOldAttemptGoesQuietly() {
        siegeSession(store, 8, SiegeConfig(4711, 20, SiegeMode.ALARM)).leave()
        val messages = mutableListOf<String>()
        reporter.onMessage = messages::add
        begin(SiegeStartRequest(SiegeMode.ALARM))
        server.last.answer(replaced)
        assertEquals(1, server.starts.size)
        assertNull(store.run(SiegeMode.ALARM))
        assertEquals(emptyList(), messages)
    }

    /** Tapped twice, or from another window: the server is asked once, and whoever asked last gets the run. */
    @Test
    fun oneRunAtATime() {
        val first = mutableListOf<SiegeSession>()
        reporter.begin(SiegeStartRequest(), 0, onFail = { failed += it }) { first += it }
        begin()
        assertEquals(1, server.starts.size)
        reporter.begin(SiegeStartRequest(SiegeMode.ALARM), 0, onFail = { failed += "Alarm" }) { first += it }
        assertEquals(listOf<String?>("Alarm"), failed, "ein Alarm bekommt keinen anderen Lauf")
        server.starts.last().second(ApiResult.Ok(SiegeRunDto(6, "4-test", SiegeConfig(3, 12, seeds = listOf(4)))))
        assertEquals(0 to 1, first.size to ready.size)
        begin()
        server.last.answer(FakeServer.ok(0))
        assertEquals(2, server.starts.size, "danach geht es wieder")
    }

    /** What the older run was worth is known by now, although the state of the player is still on its way. */
    @Test
    fun theRecordBeforeARunIsUpToDate() {
        play().hold(3).giveUp()
        reporter.act(0.1f)
        server.last.answer(FakeServer.OFFLINE)
        begin()
        server.last.answer(FakeServer.ok(20, over = true, record = 20))
        server.starts.last().second(ApiResult.Ok(SiegeRunDto(6, "4-test", SiegeConfig(3, 12, seeds = listOf(4)))))
        assertEquals(20, ready.single().recordBefore, "statt der 7, die der Spieler beim Tippen hatte")
    }

    // ---------------------------------------------------------------- A new run

    private val ready = mutableListOf<SiegeSession>()
    private val failed = mutableListOf<String?>()
    private fun begin(r: SiegeStartRequest = SiegeStartRequest()) = reporter.begin(r, recordBefore = 7, onFail = { failed += it }) { ready += it }

    @Test
    fun aNewRunBeginsWithWhatTheServerSays() {
        begin(SiegeStartRequest(later = true))
        assertEquals(SiegeStartRequest(later = true), server.starts.single().first)
        server.starts.single().second(ApiResult.Ok(SiegeRunDto(5, "4-test", SiegeConfig(3, 12, seeds = listOf(4)))))
        val s = ready.single()
        assertEquals(Triple(5L, 12, 7), Triple(s.id, s.run.config.hq, s.recordBefore))
        assertEquals(5L, saved()?.id, "gleich gespeichert")
    }

    /** A record from a tunnel: it arrives before the new run ends the old one. */
    @Test
    fun nothingIsLostByANewRun() {
        play().hold(3).giveUp()
        reporter.act(0.1f)
        server.last.answer(FakeServer.OFFLINE)
        begin()
        assertEquals(emptyList(), server.starts, "erst die Meldung")
        server.last.answer(FakeServer.OFFLINE)
        assertEquals(listOf<String?>(null), failed)
        assertEquals(emptyList(), server.starts)
        assertEquals(1, store.pending.size)
        begin()
        server.last.answer(FakeServer.ok(3, over = true))
        assertEquals(1, server.starts.size)
    }

    /** Twelve waves held, ten of them reported. */
    @Test
    fun theRestOfAnOpenRunIsReportedAsWell() {
        val s = play().hold(5)
        reporter.act(0.1f)
        server.last.answer(FakeServer.ok(5, seeds = listOf(11, 12)))
        s.hold(7)
        s.leave()
        reporter.session = null
        begin()
        assertEquals(7 to false, server.last.request.let { it.held to it.over })
        server.last.answer(FakeServer.refused(ErrorCode.RATE_LIMITED, "So schnell kann niemand spielen."))
        assertEquals(listOf<String?>("So schnell kann niemand spielen."), failed, "das ist keine Antwort auf die Meldung")
        assertEquals(emptyList(), server.starts)
        assertNotNull(saved(), "der alte Lauf bleibt")
        begin()
        server.last.answer(FakeServer.ok(7))
        assertEquals(1, server.starts.size)
        server.starts.single().second(FakeServer.OFFLINE)
        assertNotNull(saved(), "ohne neuen Lauf bleibt der alte")
    }

    @Test
    fun newNumbersAreLoadedFirst() {
        val other = SIEGE.copy(scrap = SIEGE.scrap + 5)
        server.onReload = { numbers = "4-neu" to other }
        begin()
        server.starts.single().second(ApiResult.Ok(SiegeRunDto(5, "4-neu", SiegeConfig(3, 12, seeds = listOf(4)))))
        assertEquals(1, server.reloads)
        assertEquals(other.scrap.toDouble(), ready.single().run.scrap)

        // Still other ones: nobody may play by different rules than the server.
        server.onReload = {}
        begin()
        server.last.answer(FakeServer.ok(0))
        server.starts.last().second(ApiResult.Ok(SiegeRunDto(6, "4-wieder-neu", SiegeConfig(3, 12, seeds = listOf(4)))))
        assertEquals(1, ready.size)
        assertEquals(1, failed.size)
    }
}
