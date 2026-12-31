package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.emergencyRecall
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.heal
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.setResearch
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.HealRequest
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** How long marches really take (E-163), and that research makes them faster and healing cheaper: from the command to the result. */
class MarchTimesFlowTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun player(name: String, x: Int, y: Int): Long {
        val pid = w.register(name)
        w.setLevels(pid, Plot.HQ to 10, Plot.MAUER to 9, Plot.SAMMELPUNKT to 5)
        w.run {
            PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = 0 }
            ensureHeroes(pid, 10)
            changeTroops(pid, UnitType.INFANTRY, 1, 500, 0)
        }
        w.placeBase(pid, x, y)
        return pid
    }

    private fun go(pid: Long, kind: MarchKind, to: Pair<Int, Int>): Long = w.exec {
        val scout = kind == MarchKind.SCOUT
        startMarch(pid, MarchRequest(kind, HeroId.RHEA.takeIf { scout.not() }, if (scout) emptyList() else listOf(TroopCount(UnitType.INFANTRY, 1, 200)), to.first, to.second))
    }

    private fun march(pid: Long): MarchDto = w.state(pid).marches.single()
    private fun left(pid: Long) = march(pid).arriveAt - w.clock.now()
    private fun zombies(pid: Long) = w.placeObject(pid, MapObjectKind.ZOMBIE, 1, 10)

    @Test
    fun outAndBack() {
        val a = player("anna", 20, 20)
        go(a, MarchKind.ATTACK, zombies(a))
        assertEquals(60_000, left(a))
        w.advance(60_000)
        assertEquals(MarchState.RETURNING, march(a).state)
        assertEquals(30_000, left(a))
        w.advance(30_000)
        assertEquals(emptyList(), w.state(a).marches)
    }

    @Test
    fun recalledOnTheWayOut() {
        val a = player("anna", 20, 20)
        for ((walked, home) in listOf(20_000L to 10_000L, 1_000L to 1_000L, 0L to 1_000L)) {
            val id = go(a, MarchKind.ATTACK, zombies(a))
            w.advance(walked)
            w.exec { recall(a, id) }
            assertEquals(home, left(a), "after $walked ms")
            w.advance(home)
            assertEquals(emptyList(), w.state(a).marches, "home exactly once")
        }
        assertEquals(700, w.state(a).troops.filter { it.type == UnitType.INFANTRY }.sumOf { it.home })
    }

    /** Its three seconds are a promise of their own, nothing halves them. */
    @Test
    fun theEmergencyRecallKeepsItsThreeSeconds() {
        val a = player("anna", 20, 20)
        go(a, MarchKind.ATTACK, zombies(a))
        w.advance(30_000)
        w.exec { emergencyRecall(a) }
        assertEquals(3_000, left(a))
    }

    @Test
    fun scoutsTakeAQuarterOfTheTimeOfInfantry() {
        val a = player("anna", 20, 20)
        player("bert", 30, 20)
        go(a, MarchKind.SCOUT, 30 to 20)
        assertEquals(15_000, left(a))
        w.advance(15_000)
        assertEquals(8_000, left(a))
    }

    @Test
    fun researchCountsOnBothWays() {
        val a = player("anna", 20, 20)
        w.run { setResearch(a, Tech.LOGISTICS, 10) }
        go(a, MarchKind.ATTACK, zombies(a))
        assertEquals(38_000, left(a))
        w.advance(38_000)
        assertEquals(19_000, left(a))
    }

    @Test
    fun fieldMedicineMakesHealingCheaperAndFaster() {
        fun healed(name: String, level: Int): Pair<Long, Long> {
            val a = player(name, 20, if (level == 0) 20 else 25)
            w.run {
                if (level > 0) setResearch(a, Tech.FIELD_MEDICINE, level)
                changeTroops(a, UnitType.INFANTRY, 1, 0, 100)
                credit(a, Cost(9_000_000, 9_000_000, 9_000_000))
            }
            val food = w.amount(a, Resource.FOOD)
            w.exec { heal(a, HealRequest(listOf(TroopCount(UnitType.INFANTRY, 1, 100)))) }
            return food - w.amount(a, Resource.FOOD) to w.state(a).timers.single().let { it.endsAt - it.startedAt }
        }
        assertEquals(1_050L to 1_000_000L, healed("anna", 0))
        assertEquals(525L to 667_000L, healed("bert", 10))
    }
}
