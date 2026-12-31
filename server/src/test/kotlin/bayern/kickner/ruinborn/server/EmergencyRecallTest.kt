package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.emergencyRecall
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The emergency recall brings attack and gathering marches home within three seconds, every four hours (E-98). */
class EmergencyRecallTest {
    private var w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    /** 200 infantry, two heroes from HQ 4 on, no newcomer protection, base at a known place. */
    private fun player(name: String, x: Int, y: Int, hq: Int = 10): Long {
        val pid = w.register(name)
        w.setLevels(pid, Plot.HQ to hq, Plot.MAUER to 4, Plot.ALLIANZ to 5, Plot.SAMMELPUNKT to 5, Plot.R1 to 1)
        w.run {
            PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = 0 }
            ensureHeroes(pid, hq)
        }
        w.placeBase(pid, x, y)
        return pid
    }

    private fun ally(leader: Long, member: Long) {
        val aid = w.exec { createAlliance(leader, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN)) }
        w.exec { joinAlliance(member, aid) }
    }

    private fun send(pid: Long, kind: MarchKind, to: Pair<Int, Int>, hero: HeroId = HeroId.RHEA): Long = w.exec {
        val scout = kind == MarchKind.SCOUT
        startMarch(pid, MarchRequest(kind, hero.takeIf { scout.not() }, if (scout) emptyList() else listOf(TroopCount(UnitType.INFANTRY, 1, 50)), to.first, to.second))
    }

    private fun field(owner: Long, dx: Int = 5, dy: Int = 0) = w.placeObject(owner, MapObjectKind.FIELD, 1, dx, dy, Resource.WOOD, 100_000)
    private fun zombies(owner: Long, dx: Int = 10) = w.placeObject(owner, MapObjectKind.ZOMBIE, 1, dx)
    private fun recallAll(pid: Long) = w.exec { emergencyRecall(pid) }
    private fun march(pid: Long, id: Long): MarchDto? = w.state(pid).marches.firstOrNull { it.id == id }
    private fun infantry(pid: Long) = w.state(pid).troops.first { it.type == UnitType.INFANTRY }.home
    private fun arrive(pid: Long, id: Long) = w.advance(march(pid, id)!!.arriveAt - w.clock.now())

    @Test
    fun marchesOnTheirWayOutAreHomeInThreeSeconds() {
        val a = player("anna", 20, 20)
        val before = infantry(a)
        val attack = send(a, MarchKind.ATTACK, zombies(a))
        val gather = send(a, MarchKind.GATHER, field(a, dy = 5), HeroId.VIKTOR)
        w.advance(30_000)
        recallAll(a)
        listOf(attack, gather).forEach { id ->
            val m = march(a, id)!!
            assertEquals(MarchState.RETURNING, m.state)
            assertEquals(w.clock.now() + 3_000, m.arriveAt)
        }
        w.advance(3_000)
        assertEquals(emptyList(), w.state(a).marches)
        assertEquals(before, infantry(a))
        assertTrue(w.state(a).heroes.all { it.marchId == null })
    }

    @Test
    fun whatWasGatheredComesAlong() {
        val a = player("anna", 20, 20)
        val at = field(a)
        val id = send(a, MarchKind.GATHER, at)
        arrive(a, id)
        // Not longer than the troops can carry.
        w.advance(5 * 60_000)
        val left = { w.exec { bayern.kickner.ruinborn.server.engine.ok(mapObjectAt(at.first, at.second)!!) } }
        recallAll(a)
        val cargo = march(a, id)!!.cargo!!.wood
        assertTrue(cargo > 0, "nichts gesammelt")
        assertEquals(100_000 - cargo, left().amount)
        assertNull(left().occupiedBy)
        val wood = w.amount(a, Resource.WOOD)
        w.advance(3_000)
        assertTrue(w.amount(a, Resource.WOOD) >= wood + cargo)
        assertEquals(emptyList(), w.state(a).marches)
    }

    @Test
    fun aMarchOnItsWayBackIsFasterAndKeepsItsCargo() {
        val a = player("anna", 20, 20)
        val id = send(a, MarchKind.GATHER, field(a))
        arrive(a, id)
        w.advance(5 * 60_000)
        w.exec { recall(a, id) }
        w.advance(5_000)
        val before = march(a, id)!!
        assertTrue(before.arriveAt > w.clock.now() + 3_000)
        recallAll(a)
        val after = march(a, id)!!
        assertEquals(w.clock.now() + 3_000, after.arriveAt)
        assertEquals(before.cargo, after.cargo)
        w.advance(3_000)
        assertNull(march(a, id))
    }

    /** Somebody who just set out is home in half of the time they have been gone, like after an ordinary recall. */
    @Test
    fun nobodyGetsSlower() {
        val a = player("anna", 20, 20)
        send(a, MarchKind.ATTACK, zombies(a))
        w.advance(2_000)
        recallAll(a)
        assertEquals(w.clock.now() + 1_000, w.state(a).marches.single().arriveAt)
    }

    @Test
    fun thoseOthersRelyOnAndScoutsStay() {
        val a = player("anna", 20, 20)
        val b = player("bert", 24, 20)
        val c = player("carl", 20, 26)
        ally(a, b)
        val help = send(a, MarchKind.REINFORCE, 24 to 20)
        arrive(a, help)
        val scout = send(a, MarchKind.SCOUT, 20 to 26)
        val attack = send(a, MarchKind.ATTACK, zombies(a), HeroId.VIKTOR)
        recallAll(a)
        assertEquals(MarchState.STATIONED, march(a, help)!!.state)
        assertEquals(MarchState.OUTBOUND, march(a, scout)!!.state)
        assertEquals(MarchState.RETURNING, march(a, attack)!!.state)
        assertEquals(20 to 26, w.state(c).base.let { it.x to it.y })
    }

    @Test
    fun aRallyGoesOn() {
        val a = player("anna", 20, 20)
        ally(a, player("bert", 24, 20))
        val nest = w.placeObject(a, MapObjectKind.NEST, 1, 6)
        w.exec { createRally(a, RallyRequest(nest.first, nest.second, 5, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 1, 50)))) }
        val rally = w.state(a).marches.single().id
        send(a, MarchKind.ATTACK, zombies(a), HeroId.VIKTOR)
        recallAll(a)
        assertEquals(MarchState.WAITING, march(a, rally)!!.state)
        w.advance(5 * 60_000)
        assertEquals(MarchState.OUTBOUND, march(a, rally)!!.state)
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { emergencyRecall(a) })
        assertEquals(MarchState.OUTBOUND, march(a, rally)!!.state)
    }

    /** Nobody relies any more on troops that are coming home, whatever they were sent for. */
    @Test
    fun reinforcementsOnTheirWayBackComeToo() {
        val a = player("anna", 20, 20)
        ally(a, player("bert", 24, 20))
        val help = send(a, MarchKind.REINFORCE, 24 to 20)
        arrive(a, help)
        w.exec { recall(a, help) }
        recallAll(a)
        assertEquals(w.clock.now() + 3_000, march(a, help)!!.arriveAt)
    }

    /** What it is made for: the troops defend the base although they were far away. */
    @Test
    fun theTroopsAreHomeBeforeTheAttacker() {
        val a = player("anna", 20, 20)
        val b = player("bert", 26, 20)
        send(a, MarchKind.ATTACK, zombies(a, dx = 30))
        w.advance(60_000)
        val attack = send(b, MarchKind.ATTACK, 20 to 20)
        assertEquals(1, w.state(a).incoming.size)
        w.advance(march(b, attack)!!.arriveAt - w.clock.now() - 4_000)
        assertEquals(150, infantry(a))
        recallAll(a)
        w.advance(3_000)
        assertEquals(200, infantry(a))
        assertEquals(1, w.state(a).incoming.size, "der Angriff ist noch unterwegs")
    }

    @Test
    fun onceEveryFourHoursAlsoAfterARestart() {
        val a = player("anna", 20, 20)
        assertEquals(0L, w.state(a).emergencyRecallAt)
        send(a, MarchKind.ATTACK, zombies(a))
        w.advance(10_000)
        recallAll(a)
        val ready = w.clock.now() + 4 * MS_PER_HOUR
        assertEquals(ready, w.state(a).emergencyRecallAt)
        w.advance(3_000)
        w.restart()
        assertEquals(ready, w.state(a).emergencyRecallAt)
        w.advance(ready - w.clock.now() - 10_000)
        send(a, MarchKind.ATTACK, zombies(a))
        w.advance(9_999)
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { emergencyRecall(a) })
        w.advance(1)
        recallAll(a)
        assertEquals(ready + 4 * MS_PER_HOUR, w.state(a).emergencyRecallAt)
    }

    @Test
    fun theAppKnowsWhenItIsNotUnlockedYet() {
        assertNull(w.state(player("anna", 20, 20, hq = 9)).emergencyRecallAt)
        assertNotNull(w.state(player("bert", 26, 20, hq = 10)).emergencyRecallAt)
    }

    /** Real time: a fast server neither shortens the cooldown nor the three seconds. */
    @Test
    fun theGameSpeedDoesNotMatter() {
        w.close()
        w = TestWorld(gameSpeed = 10.0)
        val a = player("anna", 20, 20)
        send(a, MarchKind.ATTACK, zombies(a, dx = 30))
        w.advance(10_000)
        recallAll(a)
        assertEquals(w.clock.now() + 3_000, w.state(a).marches.single().arriveAt)
        assertEquals(w.clock.now() + 4 * MS_PER_HOUR, w.state(a).emergencyRecallAt)
    }
}
