package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.engine.GameError
import bayern.kickner.ruinborn.server.engine.addItem
import bayern.kickner.ruinborn.server.engine.allianceIdOf
import bayern.kickner.ruinborn.server.engine.cancelTimer
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.homeFighter
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.player
import bayern.kickner.ruinborn.server.engine.requestHelp
import bayern.kickner.ruinborn.server.engine.speedup
import bayern.kickner.ruinborn.server.engine.timers
import bayern.kickner.ruinborn.server.engine.train
import bayern.kickner.ruinborn.server.engine.upgrade
import bayern.kickner.ruinborn.server.engine.upgrading
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.TimerDto
import bayern.kickner.ruinborn.shared.dto.TrainRequest
import bayern.kickner.ruinborn.shared.dto.UpgradeRequest
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.DailyTask
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.UnitType
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotnexlib.ResultOf2

/** Old troops become better ones for the difference (E-129). */
class UpgradeTest {
    private val w = TestWorld()
    private val rules get() = w.app.game.rules
    private val barracks = BuildingType.BARRACKS

    @AfterTest
    fun tearDown() = w.close()

    /** Barracks at level 10 train up to tier 3. 1,000 infantry of tier 1 at home and plenty of resources. */
    private fun player(name: String = "anna"): Long {
        val id = w.register(name)
        w.setFixedLevels(id, 10)
        w.run {
            changeTroops(id, UnitType.INFANTRY, 1, 800, 0)
            credit(id, Cost(1_000_000, 1_000_000, 1_000_000))
        }
        return id
    }

    private fun units(pid: Long, tier: Int) = w.state(pid).troops.firstOrNull { it.type == UnitType.INFANTRY && it.tier == tier }?.home ?: 0
    private fun order(pid: Long): TimerDto = w.state(pid).timers.single()
    private fun stock(pid: Long) = Resource.entries.associateWith { w.amount(pid, it) }
    private fun Cost.map() = Resource.entries.associateWith { this[it] }
    private fun start(pid: Long, count: Int = 100, from: Int = 1, to: Int = 3) = w.exec { upgrade(pid, UpgradeRequest(barracks, from, to, count)) }
    private fun paid(before: Map<Resource, Long>, after: Map<Resource, Long>) = before.mapValues { (r, v) -> v - after.getValue(r) }

    @Test
    fun trainingLowAndUpgradingCostsTheSameAsTrainingHigh() = UnitType.entries.forEach { u ->
        for (from in 1 until w.balance.tiers.maxTier) for (to in from + 1..w.balance.tiers.maxTier) {
            val low = rules.trainCost(u, from, 77)
            val step = rules.upgradeCost(u, from, to, 77)
            val high = rules.trainCost(u, to, 77)
            assertEquals(high, Cost(low.food + step.food, low.wood + step.wood, low.steel + step.steel), "$u T$from → T$to")
            assertTrue(step.food >= 0 && step.wood >= 0 && step.steel >= 0 && step.total > 0)
            val time = rules.trainTimeMs(u, from, 77) + rules.upgradeTimeMs(u, from, to, 77)
            assertTrue(time - rules.trainTimeMs(u, to, 77) in 0..1_000, "$u T$from → T$to: nur auf ganze Sekunden gerundet")
        }
    }

    @Test
    fun unitsComeBackInTheNewTier() {
        val pid = player()
        val before = stock(pid)
        val power = w.state(pid).power
        start(pid)
        assertEquals(rules.upgradeCost(UnitType.INFANTRY, 1, 3, 100).map(), paid(before, stock(pid)))
        val t = order(pid)
        assertEquals(listOf(barracks.name, UnitType.INFANTRY, 1, 3, 100), listOf(t.target, t.unitType, t.fromTier, t.tier, t.count))
        assertEquals(rules.upgradeTimeMs(UnitType.INFANTRY, 1, 3, 100, 0.0), t.totalMs)
        assertEquals(900 to 0, units(pid, 1) to units(pid, 3), "bis dahin sind sie weg")
        assertEquals(power, w.state(pid).power, "sie gehören trotzdem noch dazu")
        w.advance(t.endsAt - w.clock.now() - 1)
        assertEquals(0, units(pid, 3))
        w.advance(1)
        assertEquals(900 to 100, units(pid, 1) to units(pid, 3))
        assertTrue(w.state(pid).timers.isEmpty() && w.state(pid).power > power)
    }

    @Test
    fun upgradedUnitsAreNotTrainedAgainButCountForTheDrill() {
        val pid = player()
        val trained = w.exec { ok(player(pid).troopsTrained) }
        fun drill() = w.state(pid).daily.first { it.task == DailyTask.DRILL }.progress
        val before = drill()
        start(pid, 40)
        assertEquals(before + 40, drill())
        w.advance(order(pid).endsAt - w.clock.now())
        assertEquals(trained, w.exec { ok(player(pid).troopsTrained) })
    }

    @Test
    fun cancellingBringsThemBackForHalfTheCosts() {
        val pid = player()
        val before = stock(pid)
        start(pid, 100)
        w.exec { cancelTimer(pid, timers(pid).single().id) }
        assertEquals(1_000 to 0, units(pid, 1) to units(pid, 3))
        val half = rules.upgradeCost(UnitType.INFANTRY, 1, 3, 100).let { c -> Resource.entries.associateWith { c[it] - (c[it] * w.balance.timers.cancelRefundShare).toLong() } }
        assertEquals(half, paid(before, stock(pid)))
        assertTrue(w.state(pid).timers.isEmpty())
    }

    @Test
    fun theyDoNotDefendMeanwhile() {
        val pid = player()
        start(pid, 300)
        val home = w.exec { ok(homeFighter(pid).troops) }
        assertEquals(700, home.sumOf { it.count })
    }

    @Test
    fun speedUpsWorkAndARestartChangesNothing() {
        val pid = player()
        start(pid, 200)
        val end = order(pid).endsAt
        w.restart()
        assertEquals(end to 1, order(pid).let { it.endsAt to it.fromTier })
        w.run { addItem(pid, ItemId.SPEED_8H, 1) }
        w.exec { speedup(pid, timers(pid).single().id, ItemId.SPEED_8H, 1) }
        assertEquals(800 to 200, units(pid, 1) to units(pid, 3))
    }

    @Test
    fun oneQueueForTrainingAndUpgrading() {
        val pid = player()
        start(pid, 10)
        assertRefused(ErrorCode.QUEUE_FULL, w.tryExec { train(pid, TrainRequest(barracks, 1, 10)) }, "In diesem Gebäude läuft bereits eine Ausbildung.")
        assertRefused(ErrorCode.QUEUE_FULL, w.tryExec { upgrade(pid, UpgradeRequest(barracks, 1, 2, 10)) }, "In diesem Gebäude läuft bereits eine Ausbildung.")
        w.exec { createAlliance(pid, AllianceCreateRequest("Allianz", "AAA", JoinMode.OPEN)) }
        assertNotNull(w.exec { ok(allianceIdOf(pid)) })
        assertRefused(ErrorCode.VALIDATION, w.tryExec { requestHelp(pid, timers(pid).single().id) }, "Für Ausbildung gibt es keine Allianzhilfe.")
    }

    @Test
    fun whatDoesNotWorkIsRefusedAndCostsNothing() {
        val pid = player()
        val before = stock(pid)
        val max = rules.orderSize(barracks, 10)
        fun refused(code: ErrorCode, text: String, from: Int = 1, to: Int = 3, count: Int = 10, building: BuildingType = barracks) =
            assertRefused(code, w.tryExec { upgrade(pid, UpgradeRequest(building, from, to, count)) }, text)
        refused(ErrorCode.VALIDATION, "Dieses Gebäude bildet keine Truppen aus.", building = BuildingType.HOSPITAL)
        refused(ErrorCode.REQUIREMENT_NOT_MET, "Stufe T4 erfordert Gebäudestufe ${rules.tierUnlockLevel(4)}.", to = 4)
        refused(ErrorCode.VALIDATION, "Ungültige Truppenstufe.", to = 0)
        refused(ErrorCode.VALIDATION, "Ungültige Truppenstufe.", to = w.balance.tiers.maxTier + 1)
        listOf(3, 4, 0, -1).forEach { refused(ErrorCode.VALIDATION, "Aufwerten geht nur auf eine höhere Stufe.", from = it) }
        listOf(0, -5, max + 1).forEach { refused(ErrorCode.VALIDATION, "Anzahl 1 bis $max.", count = it) }
        refused(ErrorCode.NOT_ENOUGH_TROOPS, "Nicht genug Truppen zu Hause.", from = 2)
        w.setLevels(pid, Plot.KASERNE to 0)
        refused(ErrorCode.REQUIREMENT_NOT_MET, "Das Gebäude ist noch nicht gebaut.")
        assertEquals(before, stock(pid))
        assertTrue(units(pid, 1) == 1_000 && w.state(pid).timers.isEmpty())
    }

    /** Training, upgrading, cancelling and speeding up in any order: every unit is somewhere, and none appears twice. */
    @Test
    fun noUnitGetsLostWhateverIsOrdered() {
        val pid = player()
        val rnd = Random(11)
        var trained = 0L
        val start = w.exec { ok(player(pid).troopsTrained) }
        w.run { addItem(pid, ItemId.SPEED_60M, 60) }
        repeat(250) { step ->
            val from = rnd.nextInt(1, 3)
            val done = w.tryExec {
                val running = timers(pid).firstOrNull()?.id ?: 0
                when (rnd.nextInt(6)) {
                    0 -> train(pid, TrainRequest(barracks, rnd.nextInt(1, 4), rnd.nextInt(1, 60)))
                    1, 2 -> upgrade(pid, UpgradeRequest(barracks, from, rnd.nextInt(from + 1, 4), rnd.nextInt(1, 200)))
                    3 -> cancelTimer(pid, running)
                    4 -> speedup(pid, running, ItemId.SPEED_60M, 1)
                    else -> ok(Unit)
                }
            }
            (done as? ResultOf2.Failure)?.let { assertTrue(it.value.code != ErrorCode.INTERNAL, "Schritt $step: ${it.value}") }
            if (rnd.nextInt(3) == 0) w.advance(rnd.nextLong(1_000, 3_600_000))
            val home = w.state(pid).troops.sumOf { it.home.toLong() }
            trained = w.exec { ok(player(pid).troopsTrained) } - start
            val away = w.exec { ok(upgrading(pid).sumOf { it.count.toLong() }) }
            assertEquals(1_000 + trained, home + away, "Schritt $step")
            assertTrue(w.state(pid).troops.all { it.home >= 0 })
        }
        assertTrue(trained > 0 && units(pid, 3) > 0)
    }

    @Test
    fun withoutResourcesNobodyLeavesTheBase() {
        val pid = w.register("arm")
        w.setFixedLevels(pid, 10)
        val r = w.tryExec { upgrade(pid, UpgradeRequest(barracks, 1, 3, 200)) }
        assertRefused(ErrorCode.NOT_ENOUGH_RESOURCES, r)
        assertEquals(200, units(pid, 1))
    }
}
