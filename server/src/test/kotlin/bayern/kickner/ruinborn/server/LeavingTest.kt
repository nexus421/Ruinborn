package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.engine.Ctx
import bayern.kickner.ruinborn.server.engine.OK
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.alliRallies
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.deleteAccount
import bayern.kickner.ruinborn.server.engine.hero
import bayern.kickner.ruinborn.server.engine.heroes
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.joinRally
import bayern.kickner.ruinborn.server.engine.leaveAlliance
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.placeBase
import bayern.kickner.ruinborn.server.engine.register
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.troops
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotnexlib.ResultOf2

/** Someone leaves the alliance or the game while the marches of others are with them or on their way to them. */
class LeavingTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))
    private fun march(pid: Long) = w.state(pid).marches.single()

    private fun player(name: String, x: Int, y: Int): Long {
        val pid = w.register(name)
        w.setLevels(pid, Plot.HQ to 5, Plot.MAUER to 4, Plot.ALLIANZ to 5, Plot.SAMMELPUNKT to 5)
        w.placeBase(pid, x, y)
        return pid
    }

    private fun ally(leader: Long, vararg members: Long) = w.exec { createAlliance(leader, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN)) }
        .also { aid -> members.forEach { p -> w.exec<Unit> { joinAlliance(p, aid).let { r -> if (r is ResultOf2.Failure) r else OK } } } }

    /** Everyone gets all 200 soldiers and the hero back. */
    private fun allHome(vararg players: Long) {
        repeat(3) { w.advance(MS_PER_HOUR) }
        players.forEach { p ->
            assertEquals(200 to 0, w.state(p).let { it.troops.single().home to it.marches.size })
            assertNull(w.state(p).heroes.single { it.hero == HeroId.RHEA }.marchId)
        }
    }

    private fun reinforcementsGoHomeWhen(hostGoes: Ctx.(Long) -> Res<Unit>) {
        val host = player("anna", 40, 40)
        val guest = player("bert", 42, 40)
        val late = player("carl", 40, 60)
        val later = player("dora", 60, 40)
        ally(guest, host, late, later)
        listOf(guest, late, later).forEach { p -> w.exec<Long> { startMarch(p, MarchRequest(MarchKind.REINFORCE, HeroId.RHEA, inf(50), 40, 40)) } }
        w.advance(march(late).let { (it.arriveAt - it.departAt) / 2 })
        assertEquals(listOf(MarchState.STATIONED, MarchState.OUTBOUND, MarchState.OUTBOUND), listOf(guest, late, later).map { march(it).state })
        w.exec { hostGoes(host) }
        assertEquals(setOf(MarchState.RETURNING), listOf(guest, late, later).map { march(it).state }.toSet())
        // Whoever was at the host starts there, whoever was still on the way turns around on the spot.
        assertEquals(40 to 40, march(guest).let { it.fromX to it.fromY })
        assertEquals(40 to 50, march(late).let { it.fromX to it.fromY })
        assertEquals(50 to 40, march(later).let { it.fromX to it.fromY })
        listOf(late, later).forEach { p -> assertEquals((w.clock.now() - T0) / 2, march(p).arriveAt - w.clock.now(), "Rückweg halb so lang wie der Hinweg") }
        allHome(guest, late, later)
    }

    @Test
    fun reinforcementsGoHomeWhenTheHostLeaves() = reinforcementsGoHomeWhen { leaveAlliance(it) }

    @Test
    fun reinforcementsGoHomeWhenTheHostIsDeleted() = reinforcementsGoHomeWhen { deleteAccount(it, "Test"); OK }

    @Test
    fun aRallyOnItsWayTurnsBackWhenItsLeaderIsDeleted() {
        val leader = player("anna", 40, 40)
        val member = player("bert", 40, 42)
        ally(leader, member)
        val (x, y) = w.placeObject(leader, MapObjectKind.NEST, 1, dx = 20)
        val wait = w.balance.rally.waitMinutes.first()
        val rally = w.exec { createRally(leader, RallyRequest(x, y, wait, HeroId.RHEA, inf(100))) }
        w.exec { joinRally(member, rally, RallyJoinRequest(HeroId.RHEA, inf(100))) }
        w.advance(wait * 60_000L)
        val half = march(member).let { (it.arriveAt - it.departAt) / 2 }
        w.advance(half)
        assertEquals(MarchState.OUTBOUND, march(member).state)
        w.run { deleteAccount(leader, "Test") }
        val back = march(member)
        assertEquals(MarchState.RETURNING to (50 to 40), back.state to (back.fromX to back.fromY))
        assertEquals(half / 2, back.arriveAt - w.clock.now())
        allHome(member)
        assertEquals(1, w.exec { ok(listOf(mapObjectAt(x, y)!!)) }.size, "das Nest steht noch")
    }

    @Test
    fun aMemberLeavesOnTheWayToARally() {
        val leader = player("anna", 40, 40)
        val member = player("bert", 40, 48)
        ally(leader, member)
        val (x, y) = w.placeObject(leader, MapObjectKind.NEST, 1)
        val rally = w.exec { createRally(leader, RallyRequest(x, y, w.balance.rally.waitMinutes.max(), HeroId.RHEA, inf(100))) }
        w.exec { joinRally(member, rally, RallyJoinRequest(HeroId.RHEA, inf(100))) }
        val half = march(member).let { (it.arriveAt - it.departAt) / 2 }
        w.advance(half)
        w.exec { leaveAlliance(member) }
        val back = march(member)
        assertEquals(MarchState.RETURNING to (40 to 44), back.state to (back.fromX to back.fromY))
        assertEquals(half / 2, back.arriveAt - w.clock.now())
        assertEquals(listOf(leader), w.exec { ok(alliRallies(leader)) }.single().participants.map { it.playerId })
        allHome(member)
    }
}
