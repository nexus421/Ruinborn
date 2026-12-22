package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.AllianceTechT
import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.Notifier
import bayern.kickner.ruinborn.server.engine.alliRallies
import bayern.kickner.ruinborn.server.engine.cancelRally
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.joinRally
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.placeBase
import bayern.kickner.ruinborn.server.engine.rallyMarches
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.register
import bayern.kickner.ruinborn.server.engine.troops
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotnexlib.ResultOf2
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.update

/** Who may start and join a rally, who is told about it, and what happens if it cannot take place. */
class RallyTest {
    private val w = TestWorld()

    /** Everything the server would push to the apps. */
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

    private val waits = w.balance.rally.waitMinutes
    private val join = RallyJoinRequest(HeroId.RHEA, inf(50))
    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))
    private fun warnings(pid: Long) = sent.filter { it.first == pid }.map { it.second }.filterIsInstance<WsEvent.Incoming>()

    /** Player at HQ 5 without protection. */
    private fun player(name: String, x: Int, y: Int): Long {
        val pid = w.register(name)
        w.setLevels(pid, Plot.HQ to 5, Plot.MAUER to 4, Plot.ALLIANZ to 5, Plot.SAMMELPUNKT to 5)
        w.placeBase(pid, x, y)
        unprotect(pid)
        return pid
    }

    private fun unprotect(pid: Long) = w.run { PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = 0 } }

    private fun ally(leader: Long, vararg members: Long, name: String = "Die Ersten", tag: String = "ERS"): Long {
        val aid = w.exec { createAlliance(leader, AllianceCreateRequest(name, tag, JoinMode.OPEN)) }
        members.forEach { p -> w.exec { joinAlliance(p, aid) } }
        return aid
    }

    private fun start(pid: Long, at: Pair<Int, Int>, wait: Int = waits.first()) = w.tryExec { createRally(pid, RallyRequest(at.first, at.second, wait, HeroId.RHEA, inf(100))) }

    @Test
    fun onlyAllowedTargetsAndTimes() {
        val a = player("anna", 40, 40)
        val c = player("carl", 40, 42)
        val b = player("bert", 44, 40)
        val nest = w.placeObject(a, MapObjectKind.NEST, 1)
        val zombie = w.placeObject(a, MapObjectKind.ZOMBIE, 1, dy = 3)
        assertRefused(ErrorCode.NOT_IN_ALLIANCE, start(a, nest))
        ally(a, c)
        assertRefused(ErrorCode.VALIDATION, start(a, nest, waits.max() + 1))
        assertRefused(ErrorCode.VALIDATION, start(a, -1 to 5))
        assertRefused(ErrorCode.TARGET_INVALID, start(a, 47 to 47))
        assertRefused(ErrorCode.TARGET_INVALID, start(a, zombie))
        assertRefused(ErrorCode.TARGET_INVALID, start(a, 40 to 40))
        assertRefused(ErrorCode.TARGET_INVALID, start(a, 40 to 42))
        w.run { PlayerT.update({ PlayerT.id eq b }) { it[protectionUntil] = now + MS_PER_DAY } }
        assertRefused(ErrorCode.TARGET_SHIELDED, start(a, 44 to 40))
        assertEquals(0, w.exec { ok(alliRallies(a)) }.size)
        assertEquals(200, w.state(a).troops.single().home)
        unprotect(b)
        assertIs<ResultOf2.Success<*>>(start(a, 44 to 40))
    }

    @Test
    fun theOwnerOfABaseIsWarnedAtOnceAndAtTheStart() {
        val a = player("anna", 40, 40)
        val c = player("carl", 40, 42)
        val b = player("bert", 44, 40)
        ally(a, c)
        w.run { PlayerT.update({ PlayerT.id eq a }) { it[protectionUntil] = now + MS_PER_DAY } }
        sent.clear()
        val launch = w.clock.now() + waits.first() * 60_000L
        val rally = (start(a, 44 to 40) as ResultOf2.Success).value
        assertEquals(listOf(WsEvent.Incoming(0, "anna", MarchKind.RALLY, launch)), warnings(b))
        assertTrue(b to WsEvent.StateChanged in sent, "Berts App lädt die Warnung")
        assertEquals(listOf(launch), w.state(b).incoming.map { it.arriveAt })
        assertTrue(w.state(a).protectionUntil <= w.clock.now(), "wer angreift, verliert den eigenen Schutz")
        w.exec { joinRally(c, rally, join) }
        sent.clear()
        w.advance(waits.first() * 60_000L)
        val march = w.state(a).marches.single()
        assertEquals(MarchState.OUTBOUND, march.state)
        assertEquals(listOf(march.arriveAt), warnings(b).map { it.arriveAt })
        assertTrue(march.arriveAt > launch)
        assertEquals(listOf(march.arriveAt), w.state(b).incoming.map { it.arriveAt }.distinct())
        // Everyone travels together from the starter's base.
        assertEquals(march.arriveAt to (40 to 40), w.state(c).marches.single().let { it.arriveAt to (it.fromX to it.fromY) })
        assertRefused(ErrorCode.VALIDATION, w.tryExec { cancelRally(a, rally) })
    }

    @Test
    fun aRallyHasALimitedNumberOfPlacesForItsOwnAlliance() {
        val max = w.balance.rally.maxJoiners
        val a = player("anna", 40, 40)
        val stranger = player("fremd", 46, 40)
        val far = player("fern", 90, 90)
        // More members than places in the rally, so the alliance needs additional member places.
        val members = (0..max).map { player("mitglied$it", 38 + it * 2, 43) }
        val aid = ally(a)
        w.run { AllianceTechT.insert { it[allianceId] = aid; it[category] = AllianceTech.MEMBERS; it[level] = 3; it[progress] = 0 } }
        (members + far).forEach { p -> w.exec { joinAlliance(p, aid) } }
        ally(stranger, name = "Die Anderen", tag = "AND")
        val nest = w.placeObject(a, MapObjectKind.NEST, 1)
        val rally = (start(a, nest, waits.min()) as ResultOf2.Success).value
        assertRefused(ErrorCode.NOT_IN_ALLIANCE, w.tryExec { joinRally(stranger, rally, join) })
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { joinRally(members[0], rally + 1, join) })
        assertRefused(ErrorCode.VALIDATION, w.tryExec { joinRally(far, rally, join) })
        assertEquals(200, w.state(far).troops.single().home)
        members.take(max).forEach { p -> w.exec<Long> { joinRally(p, rally, join) } }
        assertRefused(ErrorCode.MARCH_LIMIT, w.tryExec { joinRally(members[max], rally, join) })
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { cancelRally(members[0], rally) })
        // A place becomes free again.
        val leaving = w.state(members[0]).marches.single().id
        w.exec { recall(members[0], leaving) }
        w.exec { joinRally(members[max], rally, join) }
        w.advance(waits.min() * 60_000L)
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { joinRally(members[0], rally, join) })
        assertEquals(max + 1, w.exec { ok(rallyMarches(rally)) }.count { it.state == MarchState.OUTBOUND })
    }

    @Test
    fun aRallyWithoutATargetSendsEveryoneHome() {
        val a = player("anna", 40, 40)
        val c = player("carl", 40, 42)
        ally(a, c)
        val nest = w.placeObject(a, MapObjectKind.NEST, 1)
        fun rally() = (start(a, nest) as ResultOf2.Success).value.also { r -> w.exec<Long> { joinRally(c, r, join) } }
        fun nestGone() = w.run { mapObjectAt(nest.first, nest.second)!!.id.let { id -> MapObjectT.deleteWhere { MapObjectT.id eq id } } }
        fun allHome() {
            repeat(3) { w.advance(waits.first() * 60_000L) }
            listOf(a, c).forEach { p -> assertEquals(200 to 0, w.state(p).let { it.troops.single().home to it.marches.size }) }
        }
        // Gone while everyone was waiting.
        rally()
        nestGone()
        w.advance(waits.first() * 60_000L)
        assertEquals(0 to MarchState.RETURNING, w.state(a).marches.size to w.state(c).marches.single().state)
        allHome()
        // Gone while the rally was on its way.
        w.placeObject(a, MapObjectKind.NEST, 1)
        rally()
        w.advance(waits.first() * 60_000L)
        nestGone()
        w.advance(w.state(a).marches.single().arriveAt - w.clock.now())
        assertEquals(listOf(MarchState.RETURNING, MarchState.RETURNING), listOf(a, c).map { w.state(it).marches.single().state })
        assertEquals(0L, w.state(a).badges)
        allHome()
    }

    @Test
    fun theVictimIsToldWhenARallyIsCalledOff() {
        val a = player("anna", 40, 40)
        val b = player("bert", 44, 40)
        ally(a)
        val rally = (start(a, 44 to 40) as ResultOf2.Success).value
        assertEquals(1, w.state(b).incoming.size)
        sent.clear()
        w.exec { cancelRally(a, rally) }
        assertTrue(b to WsEvent.StateChanged in sent)
        assertEquals(0, w.state(b).incoming.size)
        assertRefused(ErrorCode.VALIDATION, w.tryExec { cancelRally(a, rally) })
        w.advance(waits.first() * 60_000L)
        assertEquals(200 to 0, w.state(a).let { it.troops.single().home to it.marches.size })
    }
}
