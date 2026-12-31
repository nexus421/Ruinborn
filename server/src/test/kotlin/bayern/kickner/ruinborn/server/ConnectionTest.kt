package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.client.GameClient
import bayern.kickner.ruinborn.client.TokenStorage
import bayern.kickner.ruinborn.client.net.ApiClient
import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.SessionT
import bayern.kickner.ruinborn.server.db.SiegeRunT
import bayern.kickner.ruinborn.server.engine.EventType
import bayern.kickner.ruinborn.server.engine.accountByName
import bayern.kickner.ruinborn.server.engine.addItem
import bayern.kickner.ruinborn.server.engine.chatHistory
import bayern.kickner.ruinborn.server.engine.mapSnapshot
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.postChat
import bayern.kickner.ruinborn.shared.dto.BuildRequest
import bayern.kickner.ruinborn.shared.dto.ItemUseRequest
import bayern.kickner.ruinborn.shared.dto.MapObjectDto
import bayern.kickner.ruinborn.shared.dto.PasswordChangeRequest
import bayern.kickner.ruinborn.shared.dto.SiegeReportRequest
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.dto.SiegeRunDto
import bayern.kickner.ruinborn.shared.dto.SiegeStartRequest
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import io.ktor.client.engine.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.net.ServerSocket
import java.util.Timer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.timerTask
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Real client and real server with a bad network in between (concept section 12, E-76). Whatever happens to the connection: no command
 * runs twice, nothing gets lost, and afterwards the client shows the same as the server without anyone doing something.
 */
class ConnectionTest {
    private val w = TestWorld()
    private val serverPort = ServerSocket(0).use { it.localPort }
    private var server = startServer()
    private val net = FlakyProxy(serverPort)
    private val phones = mutableListOf<Phone>()

    /** The rate limits count in game time, so it has to pass here. */
    private val time = Timer(true).apply { schedule(timerTask { w.clock.advance(20) }, 20, 20) }

    private fun startServer(): EmbeddedServer<*, *> = embeddedServer(io.ktor.server.cio.CIO, port = serverPort, host = "127.0.0.1") { w.app.module(this) }.start(wait = false)

    /** The app of one player with its own UI thread and token storage. */
    private inner class Phone(var token: String? = null, pingMs: Long = 400) {
        val ui = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val toasts = CopyOnWriteArrayList<String>()
        val loggedOut = CopyOnWriteArrayList<String?>()
        val client = GameClient(
            ApiClient(CIO.create(), "http://127.0.0.1:${net.port}", ServerBuildInfo.VERSION_CODE, timeoutMs = 1_500, pingMs = pingMs, clock = { w.clock.now() }),
            scope,
            ui,
            object : TokenStorage {
                override fun load() = token
                override fun save(token: String?) { this@Phone.token = token }
            },
            restAfterMs = 500,
        ).also { it.onToast = toasts::add; it.onLoggedOut = loggedOut::add }
        val state: GameState get() = client.state

        init { phones += this }

        fun <T> command(call: suspend ApiClient.() -> ApiResult<T>): ApiResult<T> {
            val done = CompletableFuture<ApiResult<T>>()
            client.command(call) { done.complete(it) }
            return done.get(10, TimeUnit.SECONDS)
        }

        fun chat(text: String) = state.chat["world"].orEmpty().count { it.text == text }
        fun level(plot: Plot) = state.player?.buildings?.singleOrNull { it.plot == plot }?.level
        fun close() {
            client.dispose()
            scope.cancel()
            ui.close()
        }
    }

    private fun until(what: String, seconds: Int = 10, check: () -> Boolean) {
        val end = System.nanoTime() + seconds * 1_000_000_000L
        while (check().not()) {
            if (System.nanoTime() > end) fail("Nach $seconds s noch nicht: $what")
            Thread.sleep(10)
        }
    }

    private fun Phone.ready() = until("alles geladen") { state.connected && state.player != null && state.balance != null && state.map.objects.isNotEmpty() }

    private fun online(name: String = "max", pingMs: Long = 400): Phone = Phone(pingMs = pingMs).apply {
        assertIs<ApiResult.Ok<Unit>>(runBlocking { client.register(name, "geheim123", "code", rulesAccepted = true) })
        ready()
    }

    private fun idOf(name: String) = w.exec { ok(accountByName(name)!!.id) }

    /** Messages with this text on the server. */
    private fun sent(text: String) = w.exec { chatHistory(accountByName("max")!!.id, "world", null, 100) }.count { it.text == text }

    /** Runs a change of the world in the engine, the players get the event for it. */
    private fun zombies(level: Int): Pair<Int, Int> = w.exec {
        val o = MapObjectT.selectAll().where { MapObjectT.kind eq MapObjectKind.ZOMBIE }.first()
        MapObjectT.update({ MapObjectT.id eq o[MapObjectT.id] }) { it[MapObjectT.level] = level }
        changedObjects += o[MapObjectT.id]
        ok(o[MapObjectT.x] to o[MapObjectT.y])
    }

    @AfterTest
    fun close() {
        time.cancel()
        phones.forEach { it.close() }
        net.close()
        server.stop(0, 200)
        w.close()
    }

    // ---------------------------------------------------------------- Loading

    @Test
    fun appStartedWithoutNetworkLoadsAsSoonAsThereIsOne() {
        val token = online().run { client.dispose(); token }
        net.up = false
        val phone = Phone(token)
        phone.client.resumeSession()
        Thread.sleep(1_500)
        assertEquals(null, phone.state.player)
        net.up = true
        phone.ready()
        assertEquals("max", phone.state.player!!.name)
        assertEquals(emptyList(), phone.loggedOut.toList(), "Ohne Netz bleibt man angemeldet")
    }

    @Test
    fun loadingThatBreaksInTheMiddleIsRepeated() {
        val token = online().run { client.dispose(); token }
        net.lose = "GET /api/map"
        net.loseTimes.set(3)
        val phone = Phone(token)
        phone.client.resumeSession()
        phone.ready()
    }

    /** What an open dialog shows arrives as soon as the network is back. A closed dialog asks no longer. */
    @Test
    fun openDialogsLoadOnceThereIsAConnection() {
        val phone = online()
        net.up = false
        val shown = CopyOnWriteArrayList<ApiResult<*>>()
        val closed = CopyOnWriteArrayList<ApiResult<*>>()
        phone.client.loadUntilAnswered({ true }, { ranking("player-power") }) { shown += it }
        phone.client.loadUntilAnswered({ false }, { ranking("zombies") }) { closed += it }
        Thread.sleep(2_500)
        assertEquals(0, shown.size)
        net.up = true
        until("Rangliste") { shown.isNotEmpty() }
        Thread.sleep(1_000)
        assertIs<ApiResult.Ok<*>>(shown.single())
        assertEquals(0, closed.size)
    }

    /** Too many requests at once: everything arrives, only later. An error of the server is an answer and gets not repeated. */
    @Test
    fun openDialogsWaitForTheRateLimit() {
        val phone = online()
        val results = CopyOnWriteArrayList<ApiResult<*>>()
        repeat(60) { phone.client.loadUntilAnswered({ true }, { ranking("player-power") }) { results += it } }
        until("alle 60 Antworten", 20) { results.size == 60 }
        assertTrue(results.all { it is ApiResult.Ok })
        val missing = CopyOnWriteArrayList<ApiResult<*>>()
        phone.client.loadUntilAnswered({ true }, { profile(4711) }) { missing += it }
        until("Fehler des Servers") { missing.isNotEmpty() }
        assertEquals(ErrorCode.NOT_FOUND, assertIs<ApiResult.Fail>(missing.single()).code)
    }

    // ---------------------------------------------------------------- Commands

    @Test
    fun commandWithLostAnswerRunsOnce() {
        val phone = online()
        val pid = idOf("max")
        w.run { addItem(pid, ItemId.RES_FOOD_1K, 5) }
        val before = w.amount(pid, Resource.FOOD)
        for (part in listOf(false, true)) {
            net.half = part
            net.lose = "POST /api/items/use"
            net.loseTimes.set(1)
            assertIs<ApiResult.Ok<*>>(phone.command { useItem(ItemUseRequest(ItemId.RES_FOOD_1K)) }, "Die App wiederholt es selbst")
        }
        assertEquals(before + 2_000, w.amount(pid, Resource.FOOD))
        assertEquals(3, w.state(pid).items.single { it.item == ItemId.RES_FOOD_1K }.count)
        assertEquals(3, phone.state.player!!.items.single { it.item == ItemId.RES_FOOD_1K }.count)
        assertEquals(emptyList(), phone.toasts.toList())
    }

    /** The player taps again because the app said that there is no connection. */
    @Test
    fun tappingAgainAfterAnErrorRunsOnce() {
        val phone = online()
        net.refuse = "/api/state"
        net.lose = "POST /api/chat"
        net.loseTimes.set(2)
        assertIs<ApiResult.Fail>(phone.command { postChat("world", "Hallo") })
        assertEquals(listOf("Keine Verbindung zum Server."), phone.toasts.toList())
        assertIs<ApiResult.Ok<*>>(phone.command { postChat("world", "Hallo") })
        net.refuse = null
        assertEquals(1, sent("Hallo"))
        // Whoever has seen the result and wants the same once more gets it.
        w.clock.advance(60_000)
        assertIs<ApiResult.Ok<*>>(phone.command { postChat("world", "Hallo") })
        assertEquals(2, sent("Hallo"))
    }

    /** The minigame (E-151): neither a second run nor a report that counts twice. */
    @Test
    fun runAndReportWithLostAnswersCountOnce() {
        val phone = online()
        net.lose = "POST /api/siege/runs"
        net.loseTimes.set(1)
        val run = assertIs<ApiResult.Ok<SiegeRunDto>>(phone.command { startSiege(SiegeStartRequest()) }).value
        assertEquals(1, w.exec { ok(SiegeRunT.selectAll().count()) }.toInt())
        assertEquals(run.rules, phone.state.player!!.siege!!.rules, "die App rechnet mit denselben Zahlen")
        net.lose = "POST /api/siege/runs/${run.id}/report"
        net.loseTimes.set(1)
        // The run is gone after the first of the two, and still the answer is the one to the report.
        val result = assertIs<ApiResult.Ok<SiegeResultDto>>(phone.command { reportSiege(run.id, SiegeReportRequest(over = true)) }).value
        assertEquals(SiegeResultDto(held = 0, over = true, record = 0, newRecord = false), result)
        assertEquals(result, assertIs<ApiResult.Ok<SiegeResultDto>>(phone.command { reportSiege(run.id, SiegeReportRequest(until = 1, over = true)) }).value, "auch als neue Meldung")
        assertEquals(ErrorCode.NOT_FOUND, assertIs<ApiResult.Fail>(phone.command { reportSiege(run.id + 1, SiegeReportRequest(over = true)) }).code)
    }

    /** The first touch of the day begins the alarm (E-160), whatever happens to it on the way. */
    @Test
    fun theAlarmBeginsOnceWithATouch() {
        val phone = online()
        val pid = idOf("max")
        w.setLevels(pid, Plot.HQ to 5)
        w.alarmOn(w.today)
        phone.client.refreshState()
        until("der Alarm wartet") { phone.state.player?.siege?.alarm?.waiting == true }
        net.lose = "POST /api/siege/alarm"
        net.loseTimes.set(1)
        repeat(5) { runBlocking { withContext(phone.ui) { phone.client.playerIsHere() } } }
        until("der Alarm läuft") { phone.state.player?.siege?.alarm?.let { it.waiting.not() && it.endsAt > 0 } == true }
        assertEquals(1, w.app.game.events.all().count { it.type == EventType.ALARM_END })
        assertEquals(emptyList(), phone.toasts.toList())
    }

    /** Whoever waits for fresh numbers gets an answer in any case. */
    @Test
    fun loadingOnceAlwaysComesToAnEnd() {
        val phone = online()
        net.up = false
        val without = CompletableFuture<Boolean>()
        phone.client.reloadThen { without.complete(true) }
        assertTrue(without.get(10, TimeUnit.SECONDS))
        net.up = true
        phone.ready()
        val pid = idOf("max")
        w.run { addItem(pid, ItemId.RES_FOOD_1K, 7) }
        val with = CompletableFuture<Int?>()
        phone.client.reloadThen { with.complete(phone.state.player!!.items.singleOrNull { it.item == ItemId.RES_FOOD_1K }?.count) }
        assertEquals(7, with.get(10, TimeUnit.SECONDS))
    }

    @Test
    fun commandWithoutNetworkFailsWithoutEffectAndWorksLater() {
        val phone = online()
        net.up = false
        assertIs<ApiResult.Fail>(phone.command { build(BuildRequest(Plot.HQ)) })
        assertEquals(0, w.state(idOf("max")).timers.size)
        net.up = true
        phone.ready()
        assertIs<ApiResult.Ok<*>>(phone.command { build(BuildRequest(Plot.HQ)) })
        assertEquals(1, phone.state.player!!.timers.size)
    }

    @Test
    fun wrongOldPasswordKeepsTheSession() {
        val phone = online()
        val r = phone.command { changePassword(PasswordChangeRequest("falsch123", "neues-geheim")) }
        assertEquals(ErrorCode.VALIDATION, assertIs<ApiResult.Fail>(r).code)
        assertEquals(listOf("Das alte Passwort ist falsch."), phone.toasts.toList())
        assertTrue(phone.state.loggedIn)
        // Even if the answer to the change gets lost: the second attempt does not complain about the old password.
        net.lose = "POST /api/auth/password"
        net.loseTimes.set(1)
        assertIs<ApiResult.Ok<*>>(phone.command { changePassword(PasswordChangeRequest("geheim123", "neues-geheim")) })
        assertTrue(phone.state.loggedIn)
    }

    /** A slow answer from before a command must not undo on the screen what the command did. */
    @Test
    fun olderAnswerDoesNotReplaceANewerState() {
        val phone = online()
        net.hold = "GET /api/state"
        val slow = phone.scope.launch { phone.client.refreshStateNow() }
        until("Zustand unterwegs") { net.held }
        w.clock.advance(1_000)
        assertIs<ApiResult.Ok<*>>(phone.command { build(BuildRequest(Plot.HQ)) })
        val timers = CopyOnWriteArrayList<Int>()
        phone.client.store.listen { timers += it.player!!.timers.size }
        net.hold = null
        runBlocking { slow.join() }
        assertTrue(0 !in timers)
        assertEquals(1, phone.state.player!!.timers.size)
    }

    /** One fault after the other. The player reads the screen and taps again only if the command had no effect. */
    @Test
    fun manyFaultsInARowLoseAndDoubleNothing() {
        val phone = online()
        val pid = idOf("max")
        val item = ItemId.RES_WOOD_10
        w.run { addItem(pid, item, 100) }
        runBlocking { phone.client.refreshStateNow() }
        fun left() = phone.state.player!!.items.singleOrNull { it.item == item }?.count
        val random = Random(4711)
        var failed = 0
        for (n in 1..15) {
            net.half = random.nextBoolean()
            net.lose = "/api/items/use"
            net.loseTimes.set(random.nextInt(4))
            when (random.nextInt(4)) {
                0 -> net.cut()
                1 -> phone.scope.launch { delay(random.nextLong(5)); net.cut() }
                2 -> { net.up = false; phone.scope.launch { delay(random.nextLong(700)); net.up = true } }
            }
            while (left() != 100 - n) {
                if (phone.command { useItem(ItemUseRequest(item)) } is ApiResult.Ok) continue
                failed++
                until("Anzeige stimmt wieder") { phone.state.connected && left() == w.state(pid).items.single { it.item == item }.count }
            }
            net.up = true
        }
        net.loseTimes.set(0)
        assertTrue(failed > 0, "Die Störungen müssen auch bis zum Spieler durchkommen")
        phone.ready()
        assertEquals(85, w.state(pid).items.single { it.item == item }.count)
        until("Karte wie am Server") { w.exec { ok(mapSnapshot(pid)) }.objects.toSet() == phone.state.map.objects.values.toSet() }
        assertEquals(emptyList(), phone.loggedOut.toList())
    }

    // ---------------------------------------------------------------- Coming back

    @Test
    fun shortCutBringsEverythingThatHappenedMeanwhile() {
        val phone = online()
        val pid = idOf("max")
        assertIs<ApiResult.Ok<*>>(phone.command { build(BuildRequest(Plot.HQ)) })
        net.up = false
        until("Anzeige: getrennt") { phone.state.connected.not() }
        w.advance(156_000)
        val other = w.register("anna")
        w.exec { postChat(other, "world", "Bin da") }
        net.up = true
        until("HQ 2") { phone.level(Plot.HQ) == 2 }
        until("Chat") { phone.chat("Bin da") == 1 }
        until("Basis von anna") { phone.state.map.objects.values.any { it.playerId == other } }
        phone.ready()
        assertEquals(w.exec { ok(mapSnapshot(pid)) }.objects.toSet(), phone.state.map.objects.values.toSet())
        assertEquals(emptyList(), phone.loggedOut.toList())
    }

    @Test
    fun serverRestartKeepsSessionTimersAndCommands() {
        val phone = online()
        assertIs<ApiResult.Ok<*>>(phone.command { build(BuildRequest(Plot.HQ)) })
        server.stop(0, 200)
        w.clock.advance(156_000)
        w.restart()
        server = startServer()
        until("HQ 2 nach dem Neustart") { phone.level(Plot.HQ) == 2 }
        phone.ready()
        assertIs<ApiResult.Ok<*>>(phone.command { build(BuildRequest(Plot.MAUER)) }, phone.toasts.toString())
        assertEquals(emptyList(), phone.loggedOut.toList())
    }

    /** The server takes the connection but never answers. */
    @Test
    fun connectionThatNeverAnswersIsGivenUp() {
        val phone = online()
        net.hold = "GET /ws"
        net.cut()
        until("wartet auf Antwort") { net.held }
        net.hold = "nichts"
        phone.ready()
    }

    // ---------------------------------------------------------------- App in the background

    @Test
    fun appInTheBackgroundRestsAndCatchesUpAfterwards() {
        val phone = online()
        assertIs<ApiResult.Ok<*>>(phone.command { build(BuildRequest(Plot.HQ)) })
        phone.client.pause()
        until("Verbindung ruht") { w.app.hub.connectedPlayers.isEmpty() }
        w.advance(156_000)
        Thread.sleep(1_500)
        assertEquals(emptySet(), w.app.hub.connectedPlayers, "keine neue Verbindung im Hintergrund")
        assertEquals(1, phone.level(Plot.HQ))
        phone.client.resume()
        until("HQ 2") { phone.level(Plot.HQ) == 2 }
        phone.ready()
    }

    @Test
    fun quickLookAtAnotherAppKeepsTheConnection() {
        val phone = online()
        val seen = CopyOnWriteArrayList<Boolean>()
        phone.client.store.listen { seen += it.connected }
        repeat(5) {
            phone.client.pause()
            Thread.sleep(50)
            phone.client.resume()
        }
        Thread.sleep(800)
        assertTrue(false !in seen)
        assertTrue(phone.state.connected)
    }

    /** The network goes while the app is in the background. Coming back it must not wait for the next planned attempt. */
    @Test
    fun comingBackConnectsAtOnce() {
        val phone = online()
        net.up = false
        phone.client.pause()
        Thread.sleep(4_000) // The next attempt would be 5 s after the last one.
        net.up = true
        phone.client.resume()
        until("wieder verbunden", 2) { phone.state.connected }
    }

    /** Every sign of life of the server counts, nobody has to wait for the next planned attempt. */
    @Test
    fun anyAnswerBringsTheConnectionBack() {
        val phone = online()
        net.up = false
        Thread.sleep(3_500) // The next attempt would be 5 s after the last one.
        net.up = true
        phone.client.refreshState()
        until("wieder verbunden", 2) { phone.state.connected }
    }

    /** The line looks fine but nothing gets through, for example in a tunnel or when Wi-Fi changes to mobile. */
    @Test
    fun frozenConnectionIsNoticedAndReplaced() {
        val phone = online()
        net.frozen = true
        until("Anzeige: getrennt") { phone.state.connected.not() }
        w.exec { postChat(accountByName("max")!!.id, "world", "Im Tunnel") }
        net.frozen = false
        phone.ready()
        until("Chat") { phone.chat("Im Tunnel") == 1 }
    }

    /** Some networks let requests through but no WebSocket. */
    @Test
    fun withoutWebSocketTheStateIsStillRefreshed() {
        val phone = online()
        assertIs<ApiResult.Ok<*>>(phone.command { build(BuildRequest(Plot.HQ)) })
        net.refuse = "GET /ws"
        net.cut()
        until("Anzeige: getrennt") { phone.state.connected.not() }
        Thread.sleep(500) // Whatever the command still triggered is over.
        w.advance(156_000)
        until("HQ 2 ohne WebSocket") { phone.level(Plot.HQ) == 2 }
        Thread.sleep(2_000)
        assertTrue(net.refused.get() in 1..6, "Kein Dauerfeuer: ${net.refused.get()} Versuche")
    }

    @Test
    fun sessionThatEndedWhileOfflineLeadsToTheLogin() {
        val phone = online()
        val pid = idOf("max")
        net.up = false
        until("Anzeige: getrennt") { phone.state.connected.not() }
        w.run { SessionT.deleteWhere { SessionT.accountId eq pid } }
        net.up = true
        until("abgemeldet") { phone.loggedOut.isNotEmpty() }
        Thread.sleep(300)
        assertEquals(1, phone.loggedOut.size)
        assertEquals(null, phone.token)
        assertEquals(null, phone.state.player)
    }

    @Test
    fun loggingOutWorksWithoutNetwork() {
        val phone = online()
        net.frozen = true
        phone.client.logout()
        until("abgemeldet", 4) { phone.loggedOut.isNotEmpty() }
        assertEquals(null, phone.token)
        net.frozen = false
        assertIs<ApiResult.Ok<Unit>>(runBlocking { phone.client.login("max", "geheim123") })
        phone.ready()
    }

    /** The server cuts the connection before its answer arrives (E-89). The app must not take that for a session that ran out. */
    @Test
    fun slowLogoutShowsNoReason() {
        val phone = online()
        net.hold = "POST /api/auth/logout"
        phone.client.logout()
        until("abgemeldet", 4) { phone.loggedOut.isNotEmpty() }
        assertEquals(listOf<String?>(null), phone.loggedOut.toList())
    }

    // ---------------------------------------------------------------- Events

    /** The map goes on showing where fights have been (E-140): for a minute, and only the newest of them. */
    @Test
    fun battlesAreKeptForAMinuteAndNeverPileUp() {
        val phone = online()
        fun battle(x: Int) = w.exec {
            broadcast(WsEvent.Battle(x = x, y = 1, targetKind = MapObjectKind.ZOMBIE, targetLevel = 1, attackerWon = true))
            ok(Unit)
        }
        (1..15).forEach(::battle)
        until("nur die neuesten zwölf Kämpfe") { phone.state.battles.map { it.event.x } == (4..15).toList() }
        w.clock.advance(70_000)
        battle(50)
        until("die alten Kämpfe sind weg") { phone.state.battles.map { it.event.x } == listOf(50) }
    }

    private fun thing(id: Long, level: Int) = MapObjectDto(id = id, kind = MapObjectKind.ZOMBIE, x = 1, y = 1, level = level)

    @Test
    fun eventsKeepTheirOrder() {
        val phone = online()
        repeat(20) { round ->
            for (level in 1..100) w.app.hub.broadcast(WsEvent.MapChanged(objects = listOf(thing(-1, round * 100 + level))))
            w.app.hub.broadcast(WsEvent.Notice("$round"))
            until("Runde $round") { phone.state.notices.lastOrNull() == "$round" }
            assertEquals(round * 100 + 100, phone.state.map.objects[-1]?.level)
        }
    }

    @Test
    fun changesDuringTheReloadOfTheMapAreKept() {
        val phone = online()
        net.hold = "GET /api/map"
        val reload = phone.scope.launch { phone.client.reloadMap() }
        until("Karte unterwegs") { net.held }
        w.app.hub.broadcast(WsEvent.MapChanged(objects = listOf(thing(-5, 3)), removedObjectIds = listOf(-6)))
        w.app.hub.broadcast(WsEvent.Notice("danach"))
        until("Ereignis") { phone.state.notices.lastOrNull() == "danach" }
        net.hold = null
        runBlocking { reload.join() }
        assertEquals(3, phone.state.map.objects[-5]?.level, "Die Karte war schon unterwegs, als sich etwas änderte")
    }

    /** The server cannot keep everything for a client that takes nothing. It has to reload then instead of missing something. */
    @Test
    fun clientThatMissedEventsReloads() {
        val phone = online(pingMs = 60_000)
        net.frozen = true
        val much = WsEvent.Notice("x".repeat(20_000))
        repeat(1_000) { w.app.hub.broadcast(much) }
        val (x, y) = zombies(level = 77)
        repeat(1_500) { w.app.hub.broadcast(much) }
        until("Server gibt den Client auf") { w.app.hub.connectedPlayers.isEmpty() }
        net.frozen = false
        until("verpasste Änderung", 15) { phone.state.map.byTile[x to y]?.level == 77 }
        phone.ready()
    }
}
