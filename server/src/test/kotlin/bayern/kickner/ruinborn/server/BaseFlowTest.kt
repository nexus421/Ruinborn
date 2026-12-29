package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.engine.GameError
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.addDaily
import bayern.kickner.ruinborn.server.engine.addItem
import bayern.kickner.ruinborn.server.engine.build
import bayern.kickner.ruinborn.server.engine.buildings
import bayern.kickner.ruinborn.server.engine.cancelTimer
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.claimAchievement
import bayern.kickner.ruinborn.server.engine.claimDaily
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.demolish
import bayern.kickner.ruinborn.server.engine.heal
import bayern.kickner.ruinborn.server.engine.hero
import bayern.kickner.ruinborn.server.engine.heroes
import bayern.kickner.ruinborn.server.engine.insertAchievement
import bayern.kickner.ruinborn.server.engine.itemCount
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openChests
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.player
import bayern.kickner.ruinborn.server.engine.register
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.research
import bayern.kickner.ruinborn.server.engine.setHeroLevel
import bayern.kickner.ruinborn.server.engine.setResearch
import bayern.kickner.ruinborn.server.engine.speedup
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.timers
import bayern.kickner.ruinborn.server.engine.train
import bayern.kickner.ruinborn.server.engine.troops
import bayern.kickner.ruinborn.server.engine.useItem
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.BuildRequest
import bayern.kickner.ruinborn.shared.dto.HealRequest
import bayern.kickner.ruinborn.shared.dto.ItemUseRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.TrainRequest
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.DailyTask
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.ReportKind
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotnexlib.ResultOf2

class BaseFlowTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun <T> expectError(code: ErrorCode, r: bayern.kickner.ruinborn.server.engine.Res<T>) {
        assertIs<ResultOf2.Failure<*>>(r, "Fehler $code erwartet, war $r")
        assertEquals(code, (r.value as bayern.kickner.ruinborn.server.engine.GameError).code)
    }

    @Test
    fun startStateMatchesConcept() {
        val pid = w.register("max")
        val s = w.state(pid)
        assertEquals(listOf(2000L, 2000L, 1000L), s.resources.map { it.amount })
        assertEquals(5000L, s.resources.first().capacity)
        assertEquals(1250L, s.resources.first().protectedAmount)
        assertEquals(listOf(100L, 100L, 50L), s.resources.map { it.perHour })
        val levels = s.buildings.associate { it.plot to (it.type to it.level) }
        assertEquals(BuildingType.FARM to 1, levels[Plot.R1])
        assertEquals(BuildingType.SAWMILL to 1, levels[Plot.R2])
        assertEquals(BuildingType.STEEL_MILL to 1, levels[Plot.R3])
        assertEquals(setOf(Plot.HQ, Plot.MAUER, Plot.LAGER, Plot.KASERNE, Plot.LAZARETT, Plot.SAMMELPUNKT, Plot.R1, Plot.R2, Plot.R3), levels.keys)
        assertEquals(200, s.troops.single { it.type == UnitType.INFANTRY && it.tier == 1 }.home)
        assertEquals(listOf(HeroId.RHEA), s.heroes.filter { it.unlocked }.map { it.hero })
        assertEquals(5, s.items.single { it.item == ItemId.SPEED_5M }.count)
        assertEquals(T0 + 168 * MS_PER_HOUR, s.protectionUntil)
        assertEquals(1, w.app.game.rules.zoneOf(s.base.x, s.base.y))
        assertEquals(AchievementId.HQ_2, s.achievements.first { it.completed.not() }.id)
        assertEquals(6400L + 50 * 9 + 200, s.power)
    }

    @Test
    fun buildQueuesCostsAndCompletion() {
        val pid = w.register("max")
        w.setLevels(pid, Plot.HQ to 3, Plot.MAUER to 2)
        w.exec { build(pid, BuildRequest(Plot.MAUER)) }
        w.exec { build(pid, BuildRequest(Plot.LAGER)) }
        // Wall 3 costs 588/784/392, warehouse 2 costs 280/420/140
        assertEquals(2000L - 588 - 280, w.amount(pid, Resource.FOOD))
        expectError(ErrorCode.QUEUE_FULL, w.tryExec { build(pid, BuildRequest(Plot.KASERNE)) })
        expectError(ErrorCode.QUEUE_FULL, w.tryExec { build(pid, BuildRequest(Plot.MAUER)) })
        // Wall 3 takes ⌈152.1⌉ = 153 s, warehouse 2 78 s
        w.advance(78_000)
        assertEquals(1, w.state(pid).timers.size)
        w.advance(75_000)
        val s = w.state(pid)
        assertEquals(3, s.buildings.single { it.plot == Plot.MAUER }.level)
        assertEquals(2, s.buildings.single { it.plot == Plot.LAGER }.level)
        assertTrue(s.timers.isEmpty())
    }

    @Test
    fun firstHqUpgradeBringsItsGiftAtOnce() {
        val pid = w.register("max")
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { build(pid, BuildRequest(Plot.LAGER)) })
        w.exec { build(pid, BuildRequest(Plot.HQ)) }
        w.exec { build(pid, BuildRequest(Plot.R4, BuildingType.FARM)) }
        assertEquals(2000L - 700 - 120, w.amount(pid, Resource.FOOD))
        w.advance(156_000)
        val s = w.state(pid)
        assertEquals(2, s.buildings.single { it.plot == Plot.HQ }.level)
        assertEquals(BuildingType.FARM, s.buildings.single { it.plot == Plot.R4 }.type)
        assertTrue(s.achievements.single { it.id == AchievementId.HQ_2 }.completed)
        // 5 at the start and 2 as the gift for level 2, nothing to claim (E-67).
        assertEquals(7, w.state(pid).items.single { it.item == ItemId.SPEED_5M }.count)
        expectError(ErrorCode.VALIDATION, w.tryExec { claimAchievement(pid, AchievementId.HQ_2) })
    }

    @Test
    fun hqRequiresWallAndBuildingsCannotExceedHq() {
        val pid = w.register("max")
        w.setLevels(pid, Plot.HQ to 2)
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { build(pid, BuildRequest(Plot.HQ)) })
        w.setLevels(pid, Plot.MAUER to 2)
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { build(pid, BuildRequest(Plot.MAUER)) })
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { build(pid, BuildRequest(Plot.R5, BuildingType.FARM)) })
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { build(pid, BuildRequest(Plot.LABOR)) })
        w.exec { build(pid, BuildRequest(Plot.FABRIK)) }
        w.exec { build(pid, BuildRequest(Plot.R4, BuildingType.FARM)) }
        expectError(ErrorCode.VALIDATION, w.tryExec { build(pid, BuildRequest(Plot.R6, BuildingType.HQ)) })
    }

    @Test
    fun cancelRefundsHalf() {
        val pid = w.register("max")
        w.exec { build(pid, BuildRequest(Plot.HQ)) }
        val t = w.state(pid).timers.single()
        w.exec { cancelTimer(pid, t.id) }
        assertEquals(2000L - 700 + 350, w.amount(pid, Resource.FOOD))
        assertEquals(1000L - 350 + 175, w.amount(pid, Resource.STEEL))
    }

    @Test
    fun speedupShortensAndOverflowIsLost() {
        val pid = w.register("max")
        w.exec { build(pid, BuildRequest(Plot.HQ)) }
        val t = w.state(pid).timers.single()
        w.exec { speedup(pid, t.id, ItemId.SPEED_5M, 1) }
        val s = w.state(pid)
        assertTrue(s.timers.isEmpty(), "5 min > 156 s: Timer sofort fertig")
        assertEquals(2, s.buildings.single { it.plot == Plot.HQ }.level)
        assertEquals(5 - 1 + 2, s.items.single { it.item == ItemId.SPEED_5M }.count, "einer verbraucht, 2 als Geschenk für HQ 2")
        expectError(ErrorCode.NOT_FOUND, w.tryExec { speedup(pid, 999, ItemId.SPEED_5M, 1) })
        expectError(ErrorCode.VALIDATION, w.tryExec { speedup(pid, 999, ItemId.SHIELD_8H, 1) })
    }

    @Test
    fun offlineDaysStopAtCapacityAndProcessTimersInOrder() {
        val pid = w.register("max")
        w.setLevels(pid, Plot.HQ to 2)
        w.exec { build(pid, BuildRequest(Plot.LAGER)) }
        w.exec { build(pid, BuildRequest(Plot.R1)) }
        // 3 days offline: warehouse 2 = 6,600, farm 2 = 125/h
        w.advance(72 * MS_PER_HOUR)
        val s = w.state(pid)
        assertEquals(6600L, s.resources.first().capacity)
        // Steel: 1,000 − 140 (warehouse 2) − 70 (farm 2) + 50 × 72
        assertEquals(listOf(6600L, 6600L, 4390L), s.resources.map { it.amount })
        assertEquals(125L, s.resources.first().perHour)
    }

    @Test
    fun productionIsExactAcrossTimerCompletion() {
        val pid = w.register("max")
        w.setLevels(pid, Plot.HQ to 2)
        w.exec { build(pid, BuildRequest(Plot.R1)) } // farm 2 after 58.5 s → 59 s
        val food0 = w.amount(pid, Resource.FOOD)
        w.advance(MS_PER_HOUR)
        // 59 s at 100/h, rest of the hour at 125/h
        val expected = food0 + (100.0 * 59 / 3600 + 125.0 * (3600 - 59) / 3600).toLong()
        assertEquals(expected, w.amount(pid, Resource.FOOD))
    }

    @Test
    fun demolishOnlyResourcePlots() {
        val pid = w.register("max")
        w.exec { demolish(pid, Plot.R1) }
        assertTrue(w.state(pid).buildings.none { it.plot == Plot.R1 })
        expectError(ErrorCode.VALIDATION, w.tryExec { demolish(pid, Plot.HQ) })
        w.exec { build(pid, BuildRequest(Plot.R1, BuildingType.SAWMILL)) }
        // New construction running, no building on the slot yet
        expectError(ErrorCode.NOT_FOUND, w.tryExec { demolish(pid, Plot.R1) })
    }

    @Test
    fun researchNeedsLab() {
        val pid = w.register("max")
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { research(pid, Tech.AGRICULTURE) })
        w.setLevels(pid, Plot.HQ to 3, Plot.LABOR to 1)
        w.run { credit(pid, Cost(10_000, 10_000, 10_000)) }
        w.exec { research(pid, Tech.AGRICULTURE) }
        expectError(ErrorCode.QUEUE_FULL, w.tryExec { research(pid, Tech.DRILL) })
        w.advance(300_000)
        val s = w.state(pid)
        assertEquals(1, s.research.single { it.tech == Tech.AGRICULTURE }.level)
        assertEquals(105L, s.resources.first().perHour)
        // Level 2 requires lab 3
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { research(pid, Tech.AGRICULTURE) })
        assertTrue(s.achievements.single { it.id == AchievementId.FIRST_RESEARCH }.completed)
    }

    @Test
    fun trainingAndDrillDailyTask() {
        val pid = w.register("max")
        expectError(ErrorCode.VALIDATION, w.tryExec { train(pid, TrainRequest(BuildingType.BARRACKS, 1, 101)) })
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { train(pid, TrainRequest(BuildingType.BARRACKS, 2, 10)) })
        w.exec { train(pid, TrainRequest(BuildingType.BARRACKS, 1, 50)) }
        assertEquals(2000L - 50 * 30, w.amount(pid, Resource.FOOD))
        assertEquals(50, w.state(pid).daily.single { it.task == DailyTask.DRILL }.progress)
        w.advance(500_000)
        assertEquals(250, w.state(pid).troops.single().home)
    }

    @Test
    fun healingCostsAThirdAndReturnsUnits() {
        val pid = w.register("max")
        w.run { changeTroops(pid, UnitType.INFANTRY, 1, -20, 20) }
        w.exec { heal(pid, HealRequest(listOf(TroopCount(UnitType.INFANTRY, 1, 20)))) }
        assertEquals(2000L - 210, w.amount(pid, Resource.FOOD))
        expectError(ErrorCode.QUEUE_FULL, w.tryExec { heal(pid, HealRequest(listOf(TroopCount(UnitType.INFANTRY, 1, 1)))) })
        w.advance(200_000)
        val t = w.state(pid).troops.single()
        assertEquals(200, t.home)
        assertEquals(0, t.wounded)
    }

    /** Wounded can neither attack nor defend, so they only count again once they are healed (concept section 11). */
    @Test
    fun woundedDoNotCountForPower() {
        val pid = w.register("max")
        val healthy = w.state(pid).power
        w.run { changeTroops(pid, UnitType.INFANTRY, 1, -20, 20) }
        val without = healthy - w.app.game.rules.power(listOf(TroopCount(UnitType.INFANTRY, 1, 20)))
        assertEquals(without, w.state(pid).power)
        w.exec { heal(pid, HealRequest(listOf(TroopCount(UnitType.INFANTRY, 1, 20)))) }
        assertEquals(without, w.state(pid).power, "während der Heilung")
        w.advance(200_000)
        assertEquals(healthy, w.state(pid).power, "nach der Heilung")
    }

    @Test
    fun itemsChestsShieldsBooks() {
        val pid = w.register("max")
        w.run {
            addItem(pid, ItemId.RES_FOOD_10K, 10)
            addItem(pid, ItemId.SHIELD_8H, 1)
            addItem(pid, ItemId.HERO_XP_S, 1)
        }
        w.exec { useItem(pid, ItemUseRequest(ItemId.RES_FOOD_10K, 10)) }
        assertEquals(102_000L, w.amount(pid, Resource.FOOD), "Kisten dürfen die Kapazität überschreiten")
        w.exec { useItem(pid, ItemUseRequest(ItemId.SHIELD_8H)) }
        assertEquals(T0 + 8 * MS_PER_HOUR, w.state(pid).shieldUntil)
        w.exec { useItem(pid, ItemUseRequest(ItemId.HERO_XP_S, heroId = HeroId.RHEA)) }
        // 500 XP: 100 + 125 + 156 → level 4, 119 left
        val rhea = w.state(pid).heroes.single { it.hero == HeroId.RHEA }
        assertEquals(4, rhea.level)
        assertEquals(119L, rhea.xp)
        w.run { setHeroLevel(pid, HeroId.RHEA, 100, 0); addItem(pid, ItemId.HERO_XP_S, 1) }
        expectError(ErrorCode.VALIDATION, w.tryExec { useItem(pid, ItemUseRequest(ItemId.HERO_XP_S, heroId = HeroId.RHEA)) })
        expectError(ErrorCode.VALIDATION, w.tryExec { useItem(pid, ItemUseRequest(ItemId.SPEED_5M)) })
    }

    @Test
    fun openAllChestsOfOneResource() {
        val pid = w.register("max")
        w.run { addItem(pid, ItemId.RES_FOOD_10, 7); addItem(pid, ItemId.RES_FOOD_1K, 2); addItem(pid, ItemId.RES_WOOD_1K, 1) }
        w.exec { openChests(pid, Resource.FOOD) }
        assertEquals(4_070L, w.amount(pid, Resource.FOOD))
        assertEquals(listOf(ItemId.RES_WOOD_1K), w.state(pid).items.map { it.item }.filter { it.isChest })
        expectError(ErrorCode.NOT_ENOUGH_ITEMS, w.tryExec { openChests(pid, Resource.FOOD) })
    }

    @Test
    fun openAllChestsOfAllResources() {
        val pid = w.register("max")
        w.run { addItem(pid, ItemId.RES_FOOD_10, 7); addItem(pid, ItemId.RES_WOOD_1K, 2); addItem(pid, ItemId.RES_STEEL_10K, 1); addItem(pid, ItemId.SHIELD_3D, 3) }
        w.exec { openChests(pid, null) }
        assertEquals(2_070L, w.amount(pid, Resource.FOOD))
        assertEquals(4_000L, w.amount(pid, Resource.WOOD))
        assertEquals(11_000L, w.amount(pid, Resource.STEEL))
        val left = w.state(pid).items.associate { it.item to it.count }
        assertEquals(emptySet(), left.keys.filter { it.isChest }.toSet())
        assertEquals(3, left[ItemId.SHIELD_3D])
        expectError(ErrorCode.NOT_ENOUGH_ITEMS, w.tryExec { openChests(pid, null) })
    }

    @Test
    fun dailyTaskClaimAndBonus() {
        val pid = w.register("max")
        w.exec { build(pid, BuildRequest(Plot.HQ)) }
        w.exec { claimDaily(pid, DailyTask.BUILDER) }
        assertEquals(1, w.state(pid).items.single { it.item == ItemId.RES_FOOD_1K }.count, "HQ 1: 1.000 Nahrung")
        expectError(ErrorCode.VALIDATION, w.tryExec { claimDaily(pid, DailyTask.BUILDER) })
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { claimDaily(pid, DailyTask.BONUS) })
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { claimDaily(pid, DailyTask.ZOMBIE_HUNT) })
    }

    /** E-46: nobody can rush the HQ with an empty base. */
    @Test
    fun hqNeedsAllFixedBuildings() {
        val pid = w.register("max")
        w.setFixedLevels(pid, 9)
        w.setLevels(pid, Plot.LABOR to 4)
        w.run { credit(pid, Cost(100_000, 100_000, 100_000)) }
        val error = (w.tryExec { build(pid, BuildRequest(Plot.HQ)) } as ResultOf2.Failure).value
        assertEquals(ErrorCode.REQUIREMENT_NOT_MET, error.code)
        assertEquals("HQ 10 erfordert Forschungslabor 5.", error.message)
        w.setLevels(pid, Plot.LABOR to 5)
        w.exec { build(pid, BuildRequest(Plot.HQ)) }
    }

    @Test
    fun newbieProtectionEndsAtHq10() {
        val pid = w.register("max")
        w.setFixedLevels(pid, 9)
        w.run { credit(pid, Cost(100_000, 100_000, 100_000)) }
        w.exec { build(pid, BuildRequest(Plot.HQ)) }
        w.advance(2 * MS_PER_HOUR)
        val s = w.state(pid)
        assertTrue(s.protectionUntil < w.clock.now())
        assertTrue(s.heroes.single { it.hero == HeroId.VIKTOR }.unlocked)
    }

    private fun count(pid: Long, item: ItemId) = w.exec { ok(itemCount(pid, item)) }

    @Test
    fun usedItemsAreGone() {
        val pid = w.register("max")
        val items = listOf(ItemId.RES_FOOD_1K, ItemId.SHIELD_8H, ItemId.HERO_XP_S, ItemId.RELOCATE, ItemId.SPEED_1M)
        w.run { items.forEach { addItem(pid, it, 3) } }
        w.exec { useItem(pid, ItemUseRequest(ItemId.RES_FOOD_1K, 2)) }
        w.exec { useItem(pid, ItemUseRequest(ItemId.SHIELD_8H)) }
        w.exec { useItem(pid, ItemUseRequest(ItemId.HERO_XP_S, 2, heroId = HeroId.RHEA)) }
        w.exec { build(pid, BuildRequest(Plot.HQ)) }
        val timer = w.state(pid).timers.single()
        w.exec { speedup(pid, timer.id, ItemId.SPEED_1M, 2) }
        assertEquals(timer.endsAt - 120_000, w.state(pid).timers.single().endsAt)
        val (x, y) = w.exec {
            ok((0 until balance.map.width).flatMap { x -> (0 until balance.map.height).map { x to it } }.first { (x, y) -> rules.zoneOf(x, y) == 1 && mapObjectAt(x, y) == null })
        }
        w.exec { useItem(pid, ItemUseRequest(ItemId.RELOCATE, x = x, y = y)) }
        assertEquals(x to y, w.state(pid).base.let { it.x to it.y })
        assertEquals(listOf(1, 2, 1, w.balance.start.items.getValue(ItemId.RELOCATE) + 2, 1), items.map { count(pid, it) })
        // 2 books of 500 XP: 100 + 125 + 156 + 195 + 244 → level 6, 180 left
        assertEquals(6 to 180L, w.state(pid).heroes.single { it.hero == HeroId.RHEA }.let { it.level to it.xp })
    }

    @Test
    fun refusedItemsStayInTheInventory() {
        val pid = w.register("max")
        w.run { listOf(ItemId.RES_FOOD_1K, ItemId.SHIELD_8H, ItemId.HERO_XP_S, ItemId.RELOCATE, ItemId.SPEED_1M).forEach { addItem(pid, it, 2) } }
        w.exec { build(pid, BuildRequest(Plot.HQ)) }
        val timer = w.state(pid).timers.single().id
        val before = w.state(pid).items
        fun use(item: ItemId, n: Int = 1, hero: HeroId? = null, x: Int? = null, y: Int? = null) = w.tryExec { useItem(pid, ItemUseRequest(item, n, hero, x, y)) }
        expectError(ErrorCode.NOT_ENOUGH_ITEMS, use(ItemId.RES_FOOD_1K, 3))
        listOf(0, -5).forEach { n ->
            expectError(ErrorCode.VALIDATION, use(ItemId.RES_FOOD_1K, n))
            expectError(ErrorCode.VALIDATION, w.tryExec { speedup(pid, timer, ItemId.SPEED_1M, n) })
        }
        expectError(ErrorCode.NOT_ENOUGH_ITEMS, w.tryExec { speedup(pid, timer, ItemId.SPEED_1M, 3) })
        expectError(ErrorCode.VALIDATION, use(ItemId.SHIELD_8H, 2))
        expectError(ErrorCode.VALIDATION, use(ItemId.HERO_XP_S))
        expectError(ErrorCode.REQUIREMENT_NOT_MET, use(ItemId.HERO_XP_S, hero = HeroId.VIKTOR))
        expectError(ErrorCode.VALIDATION, use(ItemId.RELOCATE, 2, x = 1, y = 1))
        expectError(ErrorCode.VALIDATION, use(ItemId.RELOCATE))
        assertEquals(before, w.state(pid).items)
    }

    @Test
    fun shieldsRunSideBySideNotOneAfterTheOther() {
        val pid = w.register("max")
        w.run { addItem(pid, ItemId.SHIELD_8H, 1); addItem(pid, ItemId.SHIELD_24H, 1) }
        w.exec { useItem(pid, ItemUseRequest(ItemId.SHIELD_24H)) }
        w.advance(MS_PER_HOUR)
        w.exec { useItem(pid, ItemUseRequest(ItemId.SHIELD_8H)) }
        assertEquals(T0 + 24 * MS_PER_HOUR, w.state(pid).shieldUntil, "der längere Schild zählt")
        fun ended() = w.exec { ok(reportList(pid, null, 20)) }.count { it.title == "Schild beendet" }
        w.advance(22 * MS_PER_HOUR)
        assertEquals(0, ended())
        w.advance(2 * MS_PER_HOUR)
        assertEquals(1, ended())
    }

    @Test
    fun trainingLimits() {
        val pid = w.register("max")
        w.run { credit(pid, Cost(500_000, 500_000, 500_000)) }
        fun order(b: BuildingType, tier: Int = 1, n: Int = 1, type: UnitType? = null) = w.tryExec { train(pid, TrainRequest(b, tier, n, type)) }
        expectError(ErrorCode.VALIDATION, order(BuildingType.FARM))
        expectError(ErrorCode.REQUIREMENT_NOT_MET, order(BuildingType.FACTORY))
        expectError(ErrorCode.VALIDATION, order(BuildingType.BARRACKS, type = UnitType.VEHICLE))
        listOf(0, w.balance.tiers.maxTier + 1).forEach { expectError(ErrorCode.VALIDATION, order(BuildingType.BARRACKS, tier = it)) }
        listOf(0, -1, 101).forEach { expectError(ErrorCode.VALIDATION, order(BuildingType.BARRACKS, n = it)) }
        w.setLevels(pid, Plot.HQ to 5, Plot.FABRIK to 5)
        assertIs<ResultOf2.Success<*>>(order(BuildingType.BARRACKS, n = 100, type = UnitType.INFANTRY))
        expectError(ErrorCode.QUEUE_FULL, order(BuildingType.BARRACKS))
        assertIs<ResultOf2.Success<*>>(order(BuildingType.FACTORY, n = 10), "jedes Gebäude hat seine eigene Warteschlange")
        w.advance(MS_PER_HOUR)
        val s = w.state(pid)
        assertEquals(mapOf(UnitType.INFANTRY to 300, UnitType.VEHICLE to 10), s.troops.associate { it.type to it.home })
        assertEquals(110L, w.exec { ok(player(pid).troopsTrained) })
        assertIs<ResultOf2.Success<*>>(order(BuildingType.BARRACKS), "nach dem Ende ist wieder Platz")
    }

    @Test
    fun healingLimits() {
        val pid = w.register("max")
        w.run {
            changeTroops(pid, UnitType.INFANTRY, 1, 0, 30)
            changeTroops(pid, UnitType.INFANTRY, 2, 0, 5)
        }
        fun order(vararg units: TroopCount) = w.tryExec { heal(pid, HealRequest(units.toList())) }
        fun inf(tier: Int, n: Int) = TroopCount(UnitType.INFANTRY, tier, n)
        expectError(ErrorCode.VALIDATION, order())
        expectError(ErrorCode.VALIDATION, order(inf(1, 0)))
        expectError(ErrorCode.VALIDATION, order(inf(1, 10), inf(2, -1)))
        expectError(ErrorCode.NOT_ENOUGH_TROOPS, order(inf(1, 31)))
        expectError(ErrorCode.NOT_ENOUGH_TROOPS, order(inf(2, 6)))
        expectError(ErrorCode.NOT_ENOUGH_TROOPS, order(inf(1, 20), inf(1, 20)))
        expectError(ErrorCode.NOT_ENOUGH_TROOPS, order(TroopCount(UnitType.VEHICLE, 1, 1)))
        assertIs<ResultOf2.Success<*>>(order(inf(1, 30)))
        w.advance(MS_PER_HOUR)
        assertEquals(mapOf(1 to (230 to 0), 2 to (0 to 5)), w.state(pid).troops.associate { it.tier to (it.home to it.wounded) })
    }

    @Test
    fun buildingLimits() {
        val pid = w.register("max")
        w.run { credit(pid, Cost(500_000, 500_000, 500_000)) }
        fun order(plot: Plot, type: BuildingType? = null) = w.tryExec { build(pid, BuildRequest(plot, type)) }
        expectError(ErrorCode.VALIDATION, order(Plot.R1, BuildingType.SAWMILL))
        w.setLevels(pid, Plot.HQ to 5)
        val free = Plot.entries.first { it.isResourcePlot && w.state(pid).buildings.none { b -> b.plot == it } }
        expectError(ErrorCode.VALIDATION, order(free))
        expectError(ErrorCode.VALIDATION, order(free, BuildingType.HQ))
        val late = Plot.entries.filter { it.isResourcePlot }.maxBy { w.balance.resourcePlots.getValue(it) }
        expectError(ErrorCode.REQUIREMENT_NOT_MET, order(late, BuildingType.FARM))
        assertIs<ResultOf2.Success<*>>(order(Plot.R1))
        expectError(ErrorCode.QUEUE_FULL, order(Plot.R1))
        expectError(ErrorCode.VALIDATION, w.tryExec { demolish(pid, Plot.R1) })
        assertIs<ResultOf2.Success<*>>(order(Plot.LAGER))
        expectError(ErrorCode.QUEUE_FULL, order(Plot.KASERNE))
        w.advance(MS_PER_HOUR)
        assertEquals(0, w.state(pid).timers.size)
        w.setLevels(pid, Plot.HQ to w.balance.buildings.getValue(BuildingType.HQ).maxLevel, Plot.LAGER to w.balance.buildings.getValue(BuildingType.WAREHOUSE).maxLevel)
        expectError(ErrorCode.MAX_LEVEL, order(Plot.HQ))
        expectError(ErrorCode.MAX_LEVEL, order(Plot.LAGER))
    }

    @Test
    fun researchStopsAtTheMaximum() {
        val pid = w.register("max")
        w.setFixedLevels(pid, 100)
        w.run { credit(pid, Cost(900_000_000_000, 900_000_000_000, 900_000_000_000)); setResearch(pid, Tech.DRILL, balance.research.maxLevel - 1) }
        w.exec { research(pid, Tech.DRILL) }
        w.advance(w.state(pid).timers.single().endsAt - w.clock.now())
        assertEquals(w.balance.research.maxLevel, w.state(pid).research.single { it.tech == Tech.DRILL }.level)
        expectError(ErrorCode.MAX_LEVEL, w.tryExec { research(pid, Tech.DRILL) })
    }

    @Test
    fun onlyTheOwnerControlsATimer() {
        val a = w.register("anna")
        val b = w.register("bert")
        w.run { addItem(b, ItemId.SPEED_1M, 5) }
        w.exec { train(a, TrainRequest(BuildingType.BARRACKS, 1, 50)) }
        val t = w.state(a).timers.single()
        expectError(ErrorCode.NOT_FOUND, w.tryExec { cancelTimer(b, t.id) })
        expectError(ErrorCode.NOT_FOUND, w.tryExec { speedup(b, t.id, ItemId.SPEED_1M, 1) })
        assertEquals(t, w.state(a).timers.single())
        // Half of the price comes back, the order is gone for good.
        w.exec { cancelTimer(a, t.id) }
        assertEquals(2000L - 1500 + 750, w.amount(a, Resource.FOOD))
        expectError(ErrorCode.NOT_FOUND, w.tryExec { cancelTimer(a, t.id) })
        w.advance(MS_PER_HOUR)
        assertEquals(200, w.state(a).troops.single().home)
    }

    @Test
    fun rewardsOnlyOnce() {
        val pid = w.register("max")
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { claimAchievement(pid, AchievementId.FIRST_RESEARCH) })
        w.run { insertAchievement(pid, AchievementId.FIRST_RESEARCH) }
        val before = w.state(pid).items
        w.exec { claimAchievement(pid, AchievementId.FIRST_RESEARCH) }
        val after = w.state(pid)
        assertTrue(after.items != before)
        assertTrue(after.achievements.single { it.id == AchievementId.FIRST_RESEARCH }.claimed)
        expectError(ErrorCode.VALIDATION, w.tryExec { claimAchievement(pid, AchievementId.FIRST_RESEARCH) })
        assertEquals(after.items, w.state(pid).items)
        // The daily bonus needs all other tasks claimed, not just done.
        val tasks = DailyTask.entries.filter { it != DailyTask.BONUS }
        w.run { tasks.forEach { addDaily(pid, it, balance.daily.tasks.getValue(it).target) } }
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { claimDaily(pid, DailyTask.BONUS) })
        tasks.take(w.balance.daily.tasks.getValue(DailyTask.BONUS).target.toInt()).forEach { t -> w.exec { claimDaily(pid, t) } }
        w.exec { claimDaily(pid, DailyTask.BONUS) }
        expectError(ErrorCode.VALIDATION, w.tryExec { claimDaily(pid, DailyTask.BONUS) })
        w.advance(24 * MS_PER_HOUR)
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { claimDaily(pid, DailyTask.BONUS) })
        assertTrue(w.state(pid).daily.all { it.progress == 0L && it.claimed.not() }, "neuer Tag, neue Aufgaben")
    }

    @Test
    fun everyQueueRunsOnItsOwn() {
        val pid = w.register("max")
        w.setLevels(pid, Plot.HQ to 10, Plot.MAUER to 9, Plot.LAGER to 10, Plot.LABOR to 5, Plot.KASERNE to 5, Plot.FABRIK to 5, Plot.LAZARETT to 5)
        w.run {
            credit(pid, Cost(500_000, 500_000, 500_000))
            changeTroops(pid, UnitType.INFANTRY, 1, 0, 30)
        }
        val orders: List<() -> Res<*>> = listOf(
            { w.tryExec { build(pid, BuildRequest(Plot.R1)) } },
            { w.tryExec { research(pid, Tech.AGRICULTURE) } },
            { w.tryExec { train(pid, TrainRequest(BuildingType.BARRACKS, 1, 10)) } },
            { w.tryExec { train(pid, TrainRequest(BuildingType.FACTORY, 1, 10)) } },
            { w.tryExec { heal(pid, HealRequest(listOf(TroopCount(UnitType.INFANTRY, 1, 10)))) } },
            { w.tryExec { build(pid, BuildRequest(Plot.R2)) } },
            // The third queue is there from HQ 10 on.
            { w.tryExec { build(pid, BuildRequest(Plot.R4, BuildingType.FARM)) } },
        )
        // In both directions, so that each order meets all the others already running.
        listOf(orders, orders.reversed()).forEach { round ->
            round.forEachIndexed { i, order -> assertIs<ResultOf2.Success<*>>(order(), "Auftrag $i") }
            assertEquals(7, w.state(pid).timers.size)
            expectError(ErrorCode.QUEUE_FULL, w.tryExec { build(pid, BuildRequest(Plot.R3)) })
            expectError(ErrorCode.QUEUE_FULL, w.tryExec { research(pid, Tech.DRILL) })
            expectError(ErrorCode.QUEUE_FULL, w.tryExec { train(pid, TrainRequest(BuildingType.FACTORY, 1, 1)) })
            expectError(ErrorCode.QUEUE_FULL, w.tryExec { heal(pid, HealRequest(listOf(TroopCount(UnitType.INFANTRY, 1, 1)))) })
            w.state(pid).timers.forEach { t -> w.exec { cancelTimer(pid, t.id) } }
        }
    }

    @Test
    fun luckAndDropsFollowTheirChances() {
        fun win(chance: Double) = w.balance.zombies.let { z ->
            TestWorld(balance = w.balance.copy(zombies = z.copy(luckyChance = chance, drops = z.drops.map { it.copy(chance = chance) }))).use { t ->
                val pid = t.register("max")
                t.setLevels(pid, Plot.SAMMELPUNKT to 5)
                repeat(2) {
                    val (x, y) = t.placeObject(pid, MapObjectKind.ZOMBIE, 1)
                    t.exec { startMarch(pid, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 1, 150)), x, y)) }
                    t.advance(MS_PER_HOUR)
                }
                assertEquals(2L, t.exec { ok(player(pid).zombiesDefeated) })
                assertEquals(2, t.state(pid).daily.single { it.task == DailyTask.ZOMBIE_HUNT }.progress)
                val id = t.exec { ok(reportList(pid, null, 10)) }.first { it.kind == ReportKind.BATTLE }
                assertEquals("Sieg gegen Zombies Stufe 1", id.title)
                t.exec { openReport(pid, id.id) }.payload as BattleReport
            }
        }
        val z = w.balance.zombies
        val (never, always) = win(0.0) to win(1.0)
        assertTrue(never.lucky.not() && never.drops.isEmpty())
        assertTrue(always.lucky)
        // Relocation vouchers only drop from HQ 20 on (E-65).
        assertEquals(z.drops.filter { it.minHq == 1 }.map { it.item }, always.drops.map { it.item })
        assertTrue(z.drops.single { it.item == ItemId.RELOCATE }.minHq == 20)
        assertTrue(always.rewards.total > 2 * never.rewards.total, "${always.rewards} statt ${never.rewards}")
    }
}
