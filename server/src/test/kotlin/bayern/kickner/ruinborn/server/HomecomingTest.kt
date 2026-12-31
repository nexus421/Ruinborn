package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.client.state.Homecoming
import bayern.kickner.ruinborn.client.state.MapData
import bayern.kickner.ruinborn.client.state.homecomings
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.emergencyRecall
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.mapObjects
import bayern.kickner.ruinborn.server.engine.mapSnapshot
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.setResearch
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the app of a player believes about the way home of the own marches is what the real engine does (E-172). */
class HomecomingTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun player(name: String, x: Int, y: Int, infantry: Int = 3_000): Long {
        val pid = w.register(name)
        w.setFixedLevels(pid, 16)
        w.setLevels(pid, Plot.R1 to 5)
        w.run {
            PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = 0 }
            ensureHeroes(pid, 16)
            changeTroops(pid, UnitType.INFANTRY, 1, infantry, 0)
            listOf(Tech.LOGISTICS to 7, Tech.GATHERING to 4).forEach { (t, l) -> setResearch(pid, t, l) }
        }
        w.placeBase(pid, x, y)
        return pid
    }

    private fun go(pid: Long, kind: MarchKind, to: Pair<Int, Int>, n: Int = 1_000, hero: HeroId = HeroId.RHEA): Long = w.exec {
        val scout = kind == MarchKind.SCOUT
        startMarch(pid, MarchRequest(kind, hero.takeIf { scout.not() }, if (scout) emptyList() else listOf(TroopCount(UnitType.INFANTRY, 1, n)), to.first, to.second))
    }

    private fun known(pid: Long): List<Homecoming> = homecomings(w.state(pid), MapData.of(w.exec { ok(mapSnapshot(pid)) }), w.app.game.rules, w.clock.now())

    /** Everything that happens on the way happens in time, a single big step would delay it. */
    private fun walkTo(pid: Long, at: Long) {
        while (w.clock.now() < at) {
            val next = w.state(pid).marches.flatMap { listOfNotNull(it.arriveAt, it.gatherEndAt) }.filter { it > w.clock.now() }.minOrNull() ?: at
            w.advance(minOf(next, at) - w.clock.now())
        }
    }

    /** Leaves the app now, and looks when the march is really home. */
    private fun assertRight(pid: Long, what: String) {
        val said = known(pid).single()
        walkTo(pid, said.at - 1_500)
        assertEquals(1, w.state(pid).marches.size, "$what: sooner than said")
        w.advance(3_000)
        assertEquals(0, w.state(pid).marches.size, "$what: later than said")
    }

    @Test
    fun attacksOnZombiesAndBases() {
        val a = player("anna", 20, 20)
        player("bert", 33, 27, infantry = 0)
        go(a, MarchKind.ATTACK, w.placeObject(a, MapObjectKind.ZOMBIE, 1, 9, 4))
        assertEquals(1 to 0, known(a).single().let { it.marches to it.scouts })
        assertRight(a, "zombies")
        go(a, MarchKind.ATTACK, 33 to 27)
        w.advance(5_000)
        assertRight(a, "base")
    }

    /** Full march, empty field, a hero who gathers faster, and from the field as well as on the way there. */
    @Test
    fun gathering() {
        // Gathering takes hours. On a road the base would be moved in the meantime.
        val a = player("anna", 20, 16)
        for ((amount, hero) in listOf(1_000_000L to HeroId.RHEA, 3_000L to HeroId.RHEA, 1_000_000L to HeroId.KAYA)) {
            go(a, MarchKind.GATHER, w.placeObject(a, MapObjectKind.FIELD, 1, 6, 5, Resource.WOOD, amount), hero = hero)
            val early = known(a).single().at
            w.advance(w.state(a).marches.single().arriveAt - w.clock.now() + 10_000)
            assertTrue(abs(early - known(a).single().at) <= 1_000, "$amount $hero: on the way ${early - known(a).single().at} ms off")
            assertRight(a, "$amount $hero")
        }
    }

    @Test
    fun scouts() {
        val a = player("anna", 20, 20)
        player("bert", 40, 31)
        go(a, MarchKind.SCOUT, 40 to 31)
        assertEquals(0 to 1, known(a).single().let { it.marches to it.scouts })
        assertRight(a, "scout")
    }

    @Test
    fun aRecallMovesItAndTheEmergencyRecallEndsIt() {
        val a = player("anna", 20, 20)
        val zombies = w.placeObject(a, MapObjectKind.ZOMBIE, 1, 20)
        val id = go(a, MarchKind.ATTACK, zombies)
        val before = known(a).single().at
        w.advance(10_000)
        w.exec { recall(a, id) }
        assertEquals(w.clock.now() + 5_000, known(a).single().at)
        assertTrue(known(a).single().at < before)
        w.advance(5_000)
        assertEquals(emptyList(), known(a))
        go(a, MarchKind.ATTACK, zombies)
        w.advance(10_000)
        w.exec { emergencyRecall(a) }
        w.advance(3_000)
        assertEquals(emptyList(), known(a))
    }

    @Test
    fun whoeverStaysDoesNotCount() {
        val a = player("anna", 20, 20)
        val friend = player("bert", 24, 20)
        val aid = w.exec { createAlliance(a, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN)) }
        w.exec { joinAlliance(friend, aid) }
        val help = go(a, MarchKind.REINFORCE, 24 to 20, 100)
        assertEquals(emptyList(), known(a), "on the way to a friend")
        w.advance(60_000)
        assertEquals(emptyList(), known(a), "with a friend")
        w.exec { recall(a, help) }
        assertEquals(1, known(a).single().marches, "on the way back")
        w.advance(60_000)
        val nest = w.placeObject(a, MapObjectKind.NEST, 1, 12)
        w.exec { createRally(a, RallyRequest(nest.first, nest.second, 5, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 1, 100)))) }
        assertEquals(emptyList(), known(a), "a rally that waits")
        val post = w.exec { ok(mapObjects().first { it.kind == MapObjectKind.OUTPOST }) }
        go(a, MarchKind.ATTACK, post.x to post.y, 100, HeroId.VIKTOR)
        assertEquals(emptyList(), known(a), "the winner stays at an outpost")
    }

    @Test
    fun whoeverComesHomeTogetherSharesAMessage() {
        val a = player("anna", 20, 20)
        player("bert", 26, 20)
        go(a, MarchKind.ATTACK, w.placeObject(a, MapObjectKind.ZOMBIE, 1, 0, 5), 500)
        go(a, MarchKind.ATTACK, w.placeObject(a, MapObjectKind.ZOMBIE, 1, 0, 8), 500, HeroId.VIKTOR)
        go(a, MarchKind.SCOUT, 26 to 20)
        val near = known(a).single()
        assertEquals(2 to 1, near.marches to near.scouts)
        assertEquals(near.at, w.state(a).marches.maxOf { m -> homecomings(w.state(a).copy(marches = listOf(m)), MapData.of(w.exec { ok(mapSnapshot(a)) }), w.app.game.rules, w.clock.now()).single().at }, "at the time of the last")
        go(a, MarchKind.ATTACK, w.placeObject(a, MapObjectKind.ZOMBIE, 1, 40, 0), 500, HeroId.KAYA)
        assertEquals(listOf(2, 1), known(a).map { it.marches })
    }
}
