package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.shared.balance.Balance
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.BossBalance
import bayern.kickner.ruinborn.shared.dto.BossDto
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

/** When the boss comes, where it stands and how strong it is (E-124). */
class BossPlanTest {
    private var world: TestWorld? = null
    private val w get() = world!!

    @AfterTest
    fun tearDown() {
        world?.close()
    }

    private fun start(change: (BossBalance) -> BossBalance = { it.copy(daysPerWeek = 7, minShare = 1.0, maxShare = 1.0) }) {
        val b: Balance = BalanceCodec.default
        // One spawn a day is enough here, the days pass much faster.
        world = TestWorld(balance = b.copy(boss = change(b.boss), spawn = b.spawn.copy(intervalSec = 86_400)))
    }

    private val zone = ZoneId.of("Europe/Berlin")
    private fun local(at: Long) = Instant.ofEpochMilli(at).atZone(zone)
    private fun boss(pid: Long): BossDto? = w.state(pid).boss
    private fun until(at: Long) = w.advance(at - w.clock.now())
    private fun toReset(pid: Long) = until(w.state(pid).nextDailyResetAt)

    private fun player(name: String, infantry: Int): Long {
        val id = w.register(name)
        w.setLevels(id, Plot.HQ to 10, Plot.SAMMELPUNKT to 10)
        w.run { changeTroops(id, UnitType.INFANTRY, 1, infantry - 200, 0) }
        return id
    }

    private fun seen(vararg pids: Long) = w.run { pids.forEach { p -> PlayerT.update({ PlayerT.id eq p }) { it[lastActiveAt] = now } } }

    @Test
    fun threeDaysAWeekAndNobodyKnowsBefore() {
        start { it }
        val a = player("anna", 500)
        toReset(a)
        // The first full week begins on a Monday.
        while (local(w.clock.now()).dayOfWeek != DayOfWeek.MONDAY) { seen(a); until(w.state(a).nextDailyResetAt) }
        val weeks = List(8) {
            (1..7).filter { day ->
                assertEquals(day, local(w.clock.now()).dayOfWeek.value)
                seen(a)
                val b = boss(a)
                if (b != null) {
                    val at = local(b.startsAt)
                    assertEquals(local(w.clock.now()).toLocalDate(), at.toLocalDate())
                    assertTrue(at.toLocalTime() in LocalTime.of(15, 0)..LocalTime.of(20, 0), "$at")
                    assertEquals(MS_PER_HOUR, b.endsAt - b.startsAt)
                    assertTrue(w.app.game.rules.zoneOf(b.x, b.y) == 2)
                    assertEquals(null to 0, b.objectId to b.unitsAtStart, "wie stark er wird, weiß noch niemand")
                }
                until(w.state(a).nextDailyResetAt - 1)
                assertNull(boss(a), "kurz vor dem Reset ist nichts bekannt")
                w.advance(1)
                b != null
            }
        }
        assertEquals(List(8) { 3 }, weeks.map { it.size }, "$weeks")
        assertTrue(weeks.distinct().size > 3, "zufällige Tage: $weeks")
    }

    @Test
    fun itAppearsForAnHour() {
        start()
        val a = player("anna", 500)
        toReset(a)
        val plan = assertNotNull(boss(a))
        until(plan.startsAt - 1)
        assertNull(boss(a)!!.objectId)
        w.advance(1)
        val b = boss(a)!!
        val o = w.exec { ok(mapObjectAt(b.x, b.y)!!) }
        assertEquals(MapObjectKind.BOSS to 500L, o.kind to o.amount)
        assertEquals(Triple(o.id, 500, 500), Triple(b.objectId, b.unitsLeft, b.unitsAtStart))
        assertEquals(plan.x to plan.y, b.x to b.y)
        until(b.endsAt - 1)
        assertNotNull(boss(a))
        w.advance(1)
        assertNull(boss(a))
        assertNull(w.exec { ok(mapObjectAt(b.x, b.y)) })
    }

    /** Hiding troops on a march or in the hospital does not make it smaller, and more than one march never counts. */
    @Test
    fun itMirrorsTheTroopsOfTheStrongestPlayer() {
        start()
        val a = player("anna", 1_000)
        player("bert", 400)
        w.run { changeTroops(a, UnitType.INFANTRY, 1, -200, 200) }
        toReset(a)
        val plan = boss(a)!!
        until(plan.startsAt - 60_000)
        val (x, y) = w.placeObject(a, MapObjectKind.ZOMBIE, 1, dx = 20)
        w.exec { startMarch(a, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 1, 300)), x, y)) }
        until(plan.startsAt)
        assertEquals(1_000, boss(a)!!.unitsAtStart)
        val big = boss(a)!!
        toReset(a)
        w.run { changeTroops(a, UnitType.INFANTRY, 1, 50_000, 0) }
        until(boss(a)!!.startsAt)
        val march = w.state(a).limits.marchSize
        assertTrue(boss(a)!!.unitsAtStart.toLong() in march..march * 11 / 10, "höchstens ein Marsch: ${boss(a)!!.unitsAtStart} bei $march")
        assertTrue(boss(a)!!.power > big.power)
    }

    @Test
    fun theSizeIsRandomBetweenTheShares() {
        start { it.copy(daysPerWeek = 7) }
        val a = player("anna", 1_000)
        val sizes = List(12) {
            toReset(a)
            seen(a)
            until(boss(a)!!.startsAt)
            boss(a)!!.unitsAtStart
        }
        assertTrue(sizes.all { it in 900..1_100 } && sizes.distinct().size > 6, "$sizes")
        assertTrue(sizes.min() < 960 && sizes.max() > 1_040, "$sizes")
    }

    @Test
    fun onlyActivePlayersCount() {
        start()
        val a = player("anna", 2_000)
        val b = player("bert", 400)
        w.run { PlayerT.update({ PlayerT.id eq a }) { it[maxZombieLevel] = 9 } }
        w.run { PlayerT.update({ PlayerT.id eq b }) { it[maxZombieLevel] = 4 } }
        toReset(b)
        until(boss(b)!!.startsAt)
        assertEquals(2_000 to 9, boss(b)!!.let { it.unitsAtStart to it.rewardLevel })
        toReset(b)
        w.run { PlayerT.update({ PlayerT.id eq a }) { it[lastActiveAt] = now - 8 * MS_PER_DAY } }
        until(boss(b)!!.startsAt)
        assertEquals(400 to 4, boss(b)!!.let { it.unitsAtStart to it.rewardLevel })
        toReset(b)
        w.run { listOf(a, b).forEach { p -> PlayerT.update({ PlayerT.id eq p }) { it[lastActiveAt] = now - 8 * MS_PER_DAY } } }
        until(boss(b)?.startsAt ?: w.clock.now())
        assertNull(boss(b), "ohne aktive Spieler kein Boss")
        until(w.state(b).nextDailyResetAt)
        assertEquals(0, w.exec { ok(MapObjectT.selectAll().where { MapObjectT.kind eq MapObjectKind.BOSS }.count()) })
    }

    @Test
    fun aTakenTileMovesItToTheNextFreeOne() {
        start()
        val a = player("anna", 500)
        toReset(a)
        val plan = boss(a)!!
        w.run {
            if (mapObjectAt(plan.x, plan.y) == null) MapObjectT.insert {
                it[kind] = MapObjectKind.ZOMBIE; it[x] = plan.x; it[y] = plan.y; it[zone] = 2; it[level] = 6
                it[resType] = null; it[amount] = 0; it[playerId] = null; it[occupiedBy] = null
            }
        }
        until(plan.startsAt)
        val b = boss(a)!!
        assertNotEquals(plan.x to plan.y, b.x to b.y)
        assertTrue(w.app.game.rules.distance(plan.x, plan.y, b.x, b.y) < 4, "$b statt $plan")
        assertEquals(b.objectId, w.exec { ok(mapObjectAt(b.x, b.y)!!.id) })
    }

    // ---------------------------------------------------------------- Server off at its time

    private fun offUntil(at: Long) {
        runBlocking { w.app.stop() }
        w.clock.time = at
        w.restart()
    }

    @Test
    fun aShortBreakOnlyDelaysIt() {
        start()
        val a = player("anna", 500)
        toReset(a)
        val plan = boss(a)!!
        until(plan.startsAt - 60_000)
        offUntil(plan.startsAt + 40 * 60_000)
        w.advance(0)
        val b = boss(a)!!
        assertNotNull(b.objectId)
        assertEquals(w.clock.now() + MS_PER_HOUR, b.endsAt, "eine volle Stunde")
    }

    @Test
    fun aLongBreakSkipsIt() {
        start()
        val a = player("anna", 500)
        toReset(a)
        val plan = boss(a)!!
        until(plan.startsAt - 60_000)
        offUntil(plan.startsAt + MS_PER_HOUR + 60_000)
        w.advance(0)
        assertNull(boss(a))
    }

    /** The server was off for days: old plans do not pile up. */
    @Test
    fun afterDaysOnlyTheNextOneIsAnnounced() {
        start()
        val a = player("anna", 500)
        toReset(a)
        val plan = boss(a)!!
        offUntil(plan.startsAt + 3 * MS_PER_DAY + 10 * MS_PER_HOUR)
        w.advance(0)
        val b = boss(a)
        if (b != null) assertTrue(b.endsAt > w.clock.now(), "$b")
        seen(a)
        toReset(a)
        assertTrue(boss(a)!!.startsAt > w.clock.now())
    }
}
