package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.admin.AdminCommand
import bayern.kickner.ruinborn.server.admin.adminCommand
import bayern.kickner.ruinborn.server.db.AuditLogT
import bayern.kickner.ruinborn.server.db.ScheduledEventT
import bayern.kickner.ruinborn.server.db.SessionT
import bayern.kickner.ruinborn.server.engine.EventPayload
import bayern.kickner.ruinborn.server.engine.EventType
import bayern.kickner.ruinborn.server.engine.Notifier
import bayern.kickner.ruinborn.server.engine.accountById
import bayern.kickner.ruinborn.server.engine.activateShield
import bayern.kickner.ruinborn.server.engine.build
import bayern.kickner.ruinborn.server.engine.buildings
import bayern.kickner.ruinborn.server.engine.chatHistory
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.fail
import bayern.kickner.ruinborn.server.engine.itemCount
import bayern.kickner.ruinborn.server.engine.login
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.postChat
import bayern.kickner.ruinborn.server.engine.register
import bayern.kickner.ruinborn.server.engine.reportChat
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.timers
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.BuildRequest
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll

/** Admin commands beyond the basics, and what the engine does when something unexpected happens. */
class AdminTest {
    private val w = TestWorld()
    private val admin = w.register("admin")
    private val max = w.register("max")
    private val sent = mutableListOf<Pair<Long?, WsEvent>>()

    init {
        w.app.game.notifier = object : Notifier {
            override fun send(playerId: Long, event: WsEvent) { sent += playerId to event }
            override fun broadcast(event: WsEvent) { sent += null to event }
            override fun endSessions(playerId: Long, reason: String) { sent += playerId to WsEvent.SessionEnded(reason) }
        }
    }

    @AfterTest
    fun tearDown() = w.close()

    private fun tryAdmin(text: String, hash: String? = null) = w.tryExec { adminCommand(admin, AdminCommand.parse(text)!!, hash) }
    private fun admin(text: String, hash: String? = null) = w.exec { adminCommand(admin, AdminCommand.parse(text)!!, hash) }
    private fun log() = w.exec { ok(AuditLogT.selectAll().map { listOf(it[AuditLogT.action], it[AuditLogT.target], it[AuditLogT.details]) }) }
    private fun titles(pid: Long) = w.exec { ok(reportList(pid, null, 50)) }.map { it.title }

    @Test
    fun incompleteCommandsChangeNothing() {
        val before = w.exec { ok(accountById(max)!!) }
        listOf(
            "/ban", "/ban niemand 1h", "/ban max", "/ban max 5x", "/ban max 0d", "/unban niemand", "/mute max", "/mute niemand 1h", "/unmute niemand",
            "/del", "/del abc", "/rename max", "/rename niemand neu", "/rename max x!", "/password niemand geheim123", "/password max", "/gift", "/gift UNSINN 1",
            "/gift SPEED_1M", "/gift SPEED_1M 0", "/gift SPEED_1M -1", "/announce", "/resolve", "/resolve abc",
            "/give niemand SPEED_1M 1", "/give max UNSINN 1", "/give max SPEED_1M 0", "/res max 1 2", "/res max 1 2 -3", "/finish niemand",
        ).forEach { assertRefused(ErrorCode.VALIDATION, tryAdmin(it)) }
        listOf("/del 999", "/resolve 999").forEach { assertRefused(ErrorCode.NOT_FOUND, tryAdmin(it)) }
        assertRefused(ErrorCode.NAME_TAKEN, tryAdmin("/rename max ADMIN"))
        assertEquals(before, w.exec { ok(accountById(max)!!) })
        assertEquals(0, log().size)
        assertTrue(admin("/help").contains("/ban <name>"))
        listOf("Hallo", "/", "/  ").forEach { assertNull(AdminCommand.parse(it)) }
    }

    @Test
    fun banAndUnban() {
        w.exec { login(max) }
        sent.clear()
        admin("/ban max 7d Beleidigung im Chat")
        val acc = w.exec { ok(accountById(max)!!) }
        assertEquals(w.clock.now() + 7 * MS_PER_DAY to "Beleidigung im Chat", acc.bannedUntil to acc.banReason)
        assertEquals(acc.bannedUntil, w.state(max).shieldUntil, "die Basis eines Gesperrten ist geschützt")
        assertTrue(max to WsEvent.SessionEnded("Sperre") in sent)
        assertEquals(0L, w.exec { ok(SessionT.selectAll().where { SessionT.accountId eq max }.count()) })
        assertRefused(ErrorCode.BANNED, w.tryExec { login(max) })
        w.advance(MS_PER_DAY)
        admin("/unban max")
        assertTrue(w.state(max).shieldUntil <= w.clock.now(), "mit der Sperre endet ihr Schild")
        w.exec { login(max) }
        assertEquals(listOf(listOf("ban", "max", "7d Beleidigung im Chat"), listOf("unban", "max", null)), log())
        // A shield of the player that lasts longer survives the end of the ban.
        w.run { activateShield(max, 30 * MS_PER_DAY, "Test") }
        val own = w.state(max).shieldUntil
        admin("/ban max 1d")
        admin("/unban max")
        assertEquals(own, w.state(max).shieldUntil)
    }

    /** Beyond the year 9999 there is only "perm". A number too large for the clock must not look like a ban. */
    @Test
    fun durationsBeyondTheCalendarAreRefused() {
        val before = w.exec { ok(accountById(max)!!) }
        listOf("99999999999999999999d", "200000000000d", "110000000000d", "9000000000000h", "9223372036854775807m", "3000000d").forEach { d ->
            listOf("/ban max $d", "/mute max $d").forEach { assertRefused(ErrorCode.VALIDATION, tryAdmin(it)) }
        }
        assertEquals(before, w.exec { ok(accountById(max)!!) })
        admin("/ban max 36500d")
        assertEquals(w.clock.now() + 36_500 * MS_PER_DAY, w.exec { ok(accountById(max)!!.bannedUntil) })
    }

    @Test
    fun muteEndsByItselfOrByTheAdmin() {
        admin("/mute max 30m")
        assertRefused(ErrorCode.MUTED, w.tryExec { postChat(max, "world", "Hallo") })
        w.advance(30 * 60_000)
        w.exec { postChat(max, "world", "Hallo") }
        admin("/mute max perm")
        w.advance(MS_PER_DAY)
        assertRefused(ErrorCode.MUTED, w.tryExec { postChat(max, "world", "Und jetzt?") })
        admin("/unmute max")
        w.exec { postChat(max, "world", "Und jetzt?") }
    }

    @Test
    fun announcementReachesEveryone() {
        admin("/announce Heute Abend  Neustart")
        assertEquals(setOf("Durchsage: Heute Abend  Neustart"), listOf(admin, max).flatMap { titles(it) }.toSet())
        assertTrue(null to WsEvent.Notice("Heute Abend  Neustart") in sent)
        val chat = w.exec { chatHistory(max, "world", null, 10) }.single()
        assertEquals(Triple("Heute Abend  Neustart", "System", true), Triple(chat.text, chat.senderName, chat.system))
    }

    @Test
    fun giftGoesToEveryAccount() {
        admin("/gift SHIELD_24H 2 Danke fürs Testen")
        listOf(admin, max).forEach { p -> assertEquals(2, w.exec { ok(itemCount(p, ItemId.SHIELD_24H)) }) }
        assertEquals(listOf<String?>("gift", null, "2 × SHIELD_24H an 2 Konten: Danke fürs Testen"), log().single())
    }

    @Test
    fun reportedMessagesAreWorkedOff() {
        assertEquals("Keine offenen Meldungen.", admin("/reports"))
        val msg = w.exec { postChat(max, "world", "Schimpfwort") }.id
        w.exec { reportChat(admin, msg) }
        val open = admin("/reports")
        assertTrue("Schimpfwort" in open && "von max" in open && "gemeldet von admin" in open, open)
        sent.clear()
        admin("/del $msg")
        assertTrue(sent.any { (to, e) -> to == null && e is WsEvent.Chat && e.message.deleted && "Schimpfwort" !in e.message.text }, "auch offene Apps vergessen den Text")
        admin("/resolve ${Regex("#(\\d+)").find(open)!!.groupValues[1]}")
        assertEquals("Keine offenen Meldungen.", admin("/reports"))
    }

    @Test
    fun passwordNeverAppearsInTheLog() {
        w.exec { login(max) }
        admin("/password max streng-geheim", "neuer-hash")
        assertEquals("neuer-hash", w.exec { ok(accountById(max)!!.pwHash) })
        assertEquals(0L, w.exec { ok(SessionT.selectAll().where { SessionT.accountId eq max }.count()) })
        assertTrue(max to WsEvent.SessionEnded("Passwort geändert") in sent)
        assertEquals(listOf(listOf("password", "max", null)), log())
    }

    @Test
    fun developerCommands() {
        val before = w.amount(max, Resource.WOOD)
        admin("/res max 100 200 300")
        assertEquals(before + 200, w.amount(max, Resource.WOOD))
        w.exec { build(max, BuildRequest(Plot.HQ)) }
        admin("/finish max")
        assertEquals(0, w.state(max).timers.size)
        assertEquals(2, w.state(max).buildings.single { it.plot == Plot.HQ }.level)
    }

    // ---------------------------------------------------------------- Engine

    @Test
    fun crashInACommandRollsBackAndTheServerGoesOn() {
        val before = w.amount(max, Resource.FOOD)
        val r = w.tryExec<Unit> {
            credit(max, Cost(1_000_000, 0, 0))
            schedule(EventType.SHIELD_END, now, EventPayload(playerId = max))
            broadcast(WsEvent.Notice("darf nie ankommen"))
            error("kaputt")
        }
        assertRefused(ErrorCode.INTERNAL, r)
        assertEquals(before, w.amount(max, Resource.FOOD))
        assertTrue(sent.none { it.second is WsEvent.Notice })
        // A refused command rolls back as well.
        assertRefused(ErrorCode.VALIDATION, w.tryExec<Unit> { credit(max, Cost(1_000_000, 0, 0)); fail(ErrorCode.VALIDATION, "nein") })
        assertEquals(before, w.amount(max, Resource.FOOD))
    }

    @Test
    fun brokenEventIsDroppedAndRecurringOnesContinue() {
        fun events(type: EventType) = w.exec { ok(ScheduledEventT.selectAll().where { ScheduledEventT.type eq type.name }.map { it[ScheduledEventT.dueAt] }) }
        w.run { schedule(EventType.MARCH_HOME, now + 1_000) }
        w.advance(1_000)
        assertEquals(0, events(EventType.MARCH_HOME).size, "ein Ereignis ohne Marsch wird verworfen")
        var runs = 0
        w.app.game.backupTrigger = { runs++; error("Platte voll") }
        val first = events(EventType.BACKUP).single()
        w.advance(first - w.clock.now())
        assertEquals(1, runs)
        assertEquals(first + MS_PER_DAY, events(EventType.BACKUP).single(), "morgen der nächste Versuch")
        assertEquals("max", w.state(max).name)
    }

    @Test
    fun stoppedServerRefusesCommands() {
        runBlocking { w.app.stop() }
        assertRefused(ErrorCode.INTERNAL, w.tryExec { ok(Unit) })
    }
}
