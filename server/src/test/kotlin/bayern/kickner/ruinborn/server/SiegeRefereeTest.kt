package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.SiegeRunT
import bayern.kickner.ruinborn.server.engine.ManualClock
import bayern.kickner.ruinborn.server.engine.OK
import bayern.kickner.ruinborn.server.engine.SiegeReferee
import bayern.kickner.ruinborn.server.engine.SiegeRunRow
import bayern.kickner.ruinborn.server.engine.accountByName
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.sim.playSiege
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.Headers
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.ErrorDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.SiegeReportRequest
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.dto.SiegeRunDto
import bayern.kickner.ruinborn.shared.dto.TokenResponse
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.siege.MAX_STEPS
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeMoves
import bayern.kickner.ruinborn.shared.siege.SiegeReplay
import bayern.kickner.ruinborn.shared.siege.TICKS
import bayern.kickner.ruinborn.shared.siege.TimedMove
import bayern.kickner.ruinborn.shared.siege.replay
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import org.jetbrains.exposed.v1.jdbc.selectAll

/** The server finds out itself what a run is worth, and nothing a client sends gets in the way of the others. */
class SiegeRefereeTest {
    private val w = TestWorld()
    private val numbers = BalanceCodec.default.siege

    /** Replays wait here until the test lets them go. */
    private val gate = CountDownLatch(1)

    @AfterTest
    fun tearDown() {
        gate.countDown()
        w.close()
    }

    private class Http(val client: HttpClient, scope: CoroutineScope) : CoroutineScope by scope

    private fun api(block: suspend Http.() -> Unit) = testApplication {
        application { w.app.module(this) }
        startApplication()
        coroutineScope { Http(client, this).block() }
    }

    private suspend fun HttpClient.send(path: String, token: String?, json: String = "{}", id: String? = null): HttpResponse = post(path) {
        token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
        id?.let { header(Headers.REQUEST_ID, it) }
        contentType(ContentType.Application.Json)
        setBody(json)
    }

    private suspend fun <T> HttpResponse.read(ser: KSerializer<T>): T {
        assertEquals(HttpStatusCode.OK, status, bodyAsText())
        return ApiJson.decodeFromString(ser, bodyAsText())
    }

    private suspend fun HttpResponse.refused(code: ErrorCode, text: String? = null) {
        val e = ApiJson.decodeFromString(ErrorDto.serializer(), bodyAsText())
        assertEquals(code, e.code, e.message)
        assertEquals(code.httpStatus, status.value)
        text?.let { assertEquals(it, e.message) }
    }

    private suspend fun HttpClient.register(name: String): String =
        send("/api/auth/register", null, """{"username":"$name","password":"geheim123","inviteCode":"code","rulesAccepted":true}""").read(TokenResponse.serializer()).token

    /** Time enough passes for everything that is reported afterwards. */
    private suspend fun HttpClient.start(token: String): SiegeRunDto = send("/api/siege/runs", token).read(SiegeRunDto.serializer()).also { w.clock.advance(4 * 60 * 60_000) }

    private suspend fun HttpClient.report(token: String?, run: Long, r: SiegeReportRequest, id: String? = null) =
        send("/api/siege/runs/$run/report", token, ApiJson.encodeToString(SiegeReportRequest.serializer(), r), id)

    private suspend fun HttpClient.state(token: String): PlayerState = get("/api/state") { header(HttpHeaders.Authorization, "Bearer $token") }.read(PlayerState.serializer())

    /** Replays that have begun since [block]. */
    private val replays = AtomicInteger()

    /** From now on every replay takes until [gate] opens. [begun] tells when the first one is there. */
    private fun block(begun: CountDownLatch) {
        w.app.referee = SiegeReferee(w.app.scope, w.clock) { c, m, u ->
            replays.incrementAndGet()
            begun.countDown()
            gate.await(20, TimeUnit.SECONDS)
            replay(numbers, c, m, u)
        }
    }

    @Test
    fun aRunFromStartToRecord() = api {
        val max = client.register("max")
        w.setLevels(w.exec { ok(accountByName("max")!!.id) }, Plot.HQ to 12)
        val run = client.start(max)
        assertEquals(12 to SiegeMode.ENDLESS, run.config.hq to run.config.mode)
        // Section by section, like the app: every report brings the seed for another one.
        val p = SiegePlayer(w, 0, run)
        listOf(5, 10, 15).forEach { waves -> p.answered(client.report(max, run.id, p.hold(waves).request()).read(SiegeResultDto.serializer())) }
        p.hold(17)
        val r = client.report(max, run.id, p.request(over = true)).read(SiegeResultDto.serializer())
        assertEquals(SiegeResultDto(17, over = true, 17, newRecord = true, r.discovered), r)
        val s = client.state(max).siege!!
        assertEquals(listOf(17, 12, p.game.stats.kills), listOf(s.record, s.recordHq, s.kills.toInt()))
        assertTrue(s.found.containsAll(r.discovered) && s.found.isNotEmpty())
    }

    @Test
    fun nonsenseIsRefusedAtOnce() = api {
        val seen = mutableListOf<Int>()
        w.app.referee = SiegeReferee(w.app.scope, w.clock) { c, m, u -> seen += u; replay(numbers, c, m, u) }
        val max = client.register("max")
        val lena = client.register("lena")
        val run = client.start(max)
        client.report(max, run.id, SiegeReportRequest("x")).refused(ErrorCode.VALIDATION, "Die Züge sind nicht lesbar.")
        client.report(max, run.id, SiegeReportRequest(List(SiegeMoves.MAX + 1) { "0r" }.joinToString(" "))).refused(ErrorCode.VALIDATION, "Die Züge sind nicht lesbar.")
        client.report(lena, run.id, SiegeReportRequest()).refused(ErrorCode.NOT_FOUND)
        client.report(max, 999_999, SiegeReportRequest()).refused(ErrorCode.NOT_FOUND)
        client.report(null, run.id, SiegeReportRequest("x")).refused(ErrorCode.UNAUTHORIZED)
        client.send("/api/siege/runs/${run.id}/report", null, "kein JSON").refused(ErrorCode.UNAUTHORIZED)
        assertEquals(emptyList(), seen, "nichts davon wird nachgerechnet")
        assertEquals(1L, w.exec { ok(SiegeRunT.selectAll().count()) }, "der Lauf ist noch offen")

        // Nobody can make the server count for longer than the longest run.
        client.report(max, run.id, SiegeReportRequest(until = -5)).read(SiegeResultDto.serializer())
        client.report(max, run.id, SiegeReportRequest(until = Int.MAX_VALUE)).read(SiegeResultDto.serializer())
        assertEquals(listOf(0, MAX_STEPS), seen)
    }

    @Test
    fun theEngineNeverWaits() = api {
        val begun = CountDownLatch(1)
        block(begun)
        val max = client.register("max")
        val lena = client.register("lena")
        val (his, hers) = client.start(max) to client.start(lena)
        val first = async(Dispatchers.IO) { client.report(max, his.id, w.reportAfter(his, 5)) }
        withContext(Dispatchers.IO) { assertTrue(begun.await(20, TimeUnit.SECONDS)) }
        assertEquals(Unit, w.exec { OK })
        client.report(max, his.id, w.reportAfter(his, 10)).refused(ErrorCode.RATE_LIMITED, "Dein letzter Lauf wird noch geprüft.")
        val other = async(Dispatchers.IO) { client.report(lena, hers.id, w.reportAfter(hers, 5)) }
        delay(100)
        assertFalse(other.isCompleted, "Lena ist an der Reihe, sobald Max fertig ist")
        assertEquals(1, replays.get(), "es wird immer nur ein Lauf nachgerechnet")
        gate.countDown()
        assertEquals(listOf(5, 5), listOf(first, other).map { it.await().read(SiegeResultDto.serializer()).held })
        assertEquals(10, client.report(max, his.id, w.reportAfter(his, 10)).read(SiegeResultDto.serializer()).record, "danach geht es weiter")
    }

    /** The answer got lost, and the app asks again. The run is gone by then, only the stored answer knows how it went. */
    @Test
    fun repeatedRequestsCountOnce() = api {
        val max = client.register("max")
        val run = client.start(max)
        val last = w.reportAfter(run, 10, over = true)
        val answers = List(2) { client.report(max, run.id, last, id = "letzte Meldung").read(SiegeResultDto.serializer()) }
        assertEquals(answers[0], answers[1])
        assertTrue(answers[0].newRecord && answers[0].discovered.isNotEmpty())
        val kills = replay(numbers, run.config, SiegeMoves.decode(last.moves)!!, last.until).run.stats.kills
        assertEquals(kills.toLong(), client.state(max).siege!!.kills)
        assertTrue(client.report(max, run.id, last, id = "andere Meldung").read(SiegeResultDto.serializer()).over, "auch mit neuer Kennung dieselbe Antwort")
    }

    /** The whole way: the replay is kept meanwhile, and a report that was too early counts later. */
    @Test
    fun tooEarlyIsNotTheEnd() = api {
        val max = client.register("max")
        val run = client.send("/api/siege/runs", max).read(SiegeRunDto.serializer())
        val r = w.reportAfter(run, 5)
        client.report(max, run.id, r, id = "erster Versuch").refused(ErrorCode.RATE_LIMITED, "So schnell kann niemand spielen. Es wird später noch einmal gemeldet.")
        w.clock.advance(100_000)
        client.report(max, run.id, r, id = "erster Versuch").refused(ErrorCode.RATE_LIMITED)
        assertEquals(5 to 2, client.report(max, run.id, r, id = "zweiter Versuch").read(SiegeResultDto.serializer()).let { it.record to it.seeds.size })
    }

    /** The app repeats a request after ten seconds without an answer, while the first one is still being played. */
    @Test
    fun theSameReportWaitsForTheSameReplay() = api {
        val begun = CountDownLatch(1)
        block(begun)
        val max = client.register("max")
        val run = client.start(max)
        val r = w.reportAfter(run, 5)
        val answers = List(2) { async(Dispatchers.IO) { client.report(max, run.id, r, id = "gleich") } }
        withContext(Dispatchers.IO) { assertTrue(begun.await(20, TimeUnit.SECONDS)) }
        delay(100)
        gate.countDown()
        assertEquals(1, answers.map { it.await().read(SiegeResultDto.serializer()) }.distinct().size)
        assertEquals(1, replays.get())
        assertEquals(5, client.state(max).siege!!.record)
    }

    private fun open(id: Long) = SiegeRunRow(id, 1, SiegeMode.ENDLESS, "", ApiJson.encodeToString(SiegeConfig.serializer(), SiegeConfig(id.toInt(), 5)), listOf(T0), "", 0, 0, 0)

    /** The connection breaks while the run is played. The repeated request finds the result. */
    @Test
    fun aBrokenConnectionDoesNotStopTheReplay() = runBlocking {
        val begun = CountDownLatch(1)
        block(begun)
        val waiting = launch(Dispatchers.IO) { w.app.referee.play(1, open(1), emptyList(), 100) }
        withContext(Dispatchers.IO) { assertTrue(begun.await(20, TimeUnit.SECONDS)) }
        waiting.cancelAndJoin()
        gate.countDown()
        assertEquals(100, w.app.referee.play(1, open(1), emptyList(), 100)!!.run.step)
        assertEquals(1, replays.get())
    }

    @Test
    fun aReplayIsKeptForTwoMinutes() {
        val clock = ManualClock(T0)
        val played = AtomicInteger()
        val scope = CoroutineScope(SupervisorJob())
        val referee = SiegeReferee(scope, clock) { c, m, u -> played.incrementAndGet(); replay(numbers, c, m, u) }
        fun row(id: Long) = open(id)
        fun play(id: Long = 1, moves: List<TimedMove> = emptyList(), until: Int = 100): SiegeReplay? = runBlocking { referee.play(1, row(id), moves, until) }
        val first = play()
        assertSame(first, play())
        clock.advance(119_000)
        assertSame(first, play())
        assertEquals(1, played.get())
        clock.advance(2_000)
        assertEquals(100, play()!!.run.step)
        assertEquals(2, played.get())
        play(until = 101)
        play(id = 2, until = 101)
        assertEquals(4, played.get(), "ein anderer Lauf oder ein anderer Stand ist etwas Neues")
        scope.cancel()
    }

    /** An error must not lock the player out. */
    @Test
    fun aBrokenReplayIsForgotten() {
        var broken = true
        val scope = CoroutineScope(SupervisorJob())
        val referee = SiegeReferee(scope, ManualClock(T0)) { c, m, u -> check(broken.not()) { "kaputt" }; replay(numbers, c, m, u) }
        val run = open(1)
        assertFails { runBlocking { referee.play(1, run, emptyList(), 10) } }
        broken = false
        assertEquals(10, runBlocking { referee.play(1, run, emptyList(), 10) }!!.run.step)
        scope.cancel()
    }

    /** A run of the best towers that lasts, and one in which nobody ever calls a wave, up to the last step there is. */
    @Test
    fun longRunsArePlayedQuickly() {
        val full = playSiege(numbers, SiegeConfig(4711, 100), 1.0, 110)
        assertTrue(full.step > 10 * 60 * TICKS, "${full.step}")
        listOf(full.moves to full.step, emptyList<TimedMove>() to MAX_STEPS).forEach { (moves, steps) ->
            val at = System.nanoTime()
            val r = replay(numbers, full.config, moves, MAX_STEPS)
            val ms = (System.nanoTime() - at) / 1_000_000
            assertEquals(true to steps, r.clean to r.run.step)
            assertTrue(ms < 5_000, "$steps Schritte in $ms ms")
        }
    }
}
