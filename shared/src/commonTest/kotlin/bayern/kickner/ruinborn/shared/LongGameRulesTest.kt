package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.balance.validate
import bayern.kickner.ruinborn.shared.combat.CombatStack
import bayern.kickner.ruinborn.shared.combat.simulateCombat
import bayern.kickner.ruinborn.shared.model.AchievementKind
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import bayern.kickner.ruinborn.shared.rules.MS_PER_SEC
import bayern.kickner.ruinborn.shared.rules.MonsterStats
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Progress to HQ 100 (E-45 to E-51). */
class LongGameRulesTest {
    private val balance = BalanceCodec.default
    private val rules = Rules(balance)

    @Test
    fun levelsUpToTheOldMaximumAreUnchanged() {
        assertEquals(298_815L, rules.buildingCost(BuildingType.HQ, 20).food)
        assertEquals((4 * 3600 + 52 * 60 + 24) * MS_PER_SEC, rules.buildingTimeMs(BuildingType.HQ, 20))
        assertEquals(6_938L, rules.productionPerHour(BuildingType.FARM, 20))
        assertEquals(68_719L, rules.researchCost(10).food)
        assertEquals(20_816L, rules.hospitalCapacity(20))
    }

    @Test
    fun lateLevelsGrowLinearly() {
        val c20 = rules.buildingCost(BuildingType.HQ, 20).food
        assertEquals(3.0, rules.buildingCost(BuildingType.HQ, 21).food.toDouble() / c20, 1e-4)
        assertEquals(161.0, rules.buildingCost(BuildingType.HQ, 100).food.toDouble() / c20, 1e-3)
        assertEquals(161.0, rules.storageCapacity(100).toDouble() / rules.storageCapacity(20), 1e-3)
        assertEquals(1.16, rules.productionPerHour(BuildingType.FARM, 21).toDouble() / rules.productionPerHour(BuildingType.FARM, 20), 1e-3)
        assertEquals(81.0, rules.researchCost(50).food.toDouble() / rules.researchCost(10).food, 1e-2)
        assertEquals(12.2, rules.heroXpForNext(100).toDouble() / rules.heroXpForNext(30), 1e-3)
    }

    @Test
    fun hqTimersStayBearable() {
        assertTrue(rules.buildingTimeMs(BuildingType.HQ, 50, 0.3) <= 4 * MS_PER_DAY)
        assertTrue(rules.buildingTimeMs(BuildingType.HQ, 100, 0.3) <= 9 * MS_PER_DAY)
    }

    @Test
    fun percentageBonusesCountOneFifthAboveTheOldMaximum() {
        fun research(tech: Tech, level: Int, kind: BonusKind) = Bonuses.research(balance, mapOf(tech to level))[kind]
        assertEquals(0.5, research(Tech.AGRICULTURE, 10, BonusKind.PROD_FOOD), 1e-9)
        assertEquals(0.9, research(Tech.AGRICULTURE, 50, BonusKind.PROD_FOOD), 1e-9)
        assertEquals(0.3, Bonuses.hero(balance, HeroId.RHEA, 30)[BonusKind.INFANTRY_ATK], 1e-9)
        assertEquals(0.44, Bonuses.hero(balance, HeroId.RHEA, 100)[BonusKind.INFANTRY_ATK], 1e-9)
        assertEquals(0.4, rules.wallDefenseBonus(20), 1e-9)
        assertEquals(0.72, rules.wallDefenseBonus(100), 1e-9)
    }

    /** Otherwise a player without storage research could never afford the next level. */
    @Test
    fun everyNextLevelFitsIntoTheCurrentWarehouse() {
        for (type in BuildingType.entries) for (level in 1 until rules.building(type).maxLevel) {
            val cost = rules.buildingCost(type, level + 1)
            assertTrue(Resource.entries.all { cost[it] <= rules.storageCapacity(level) }, "$type ${level + 1}")
        }
        val tooSteep = balance.copy(late = balance.late.copy(costPerLevel = 2.5))
        assertTrue(tooSteep.validate().any { "Lagerhaus" in it })
    }

    @Test
    fun hqNeedsWallAndAllUnlockedFixedBuildings() {
        val all = BuildingType.entries.associateWith { 11 }
        assertNull(rules.hqBlocker(all, 12))
        assertEquals(BuildingType.WALL to 11, rules.hqBlocker(all + (BuildingType.WALL to 10), 12))
        assertEquals(BuildingType.HOSPITAL to 7, rules.hqBlocker(all + (BuildingType.HOSPITAL to 6), 12))
        assertEquals(BuildingType.LAB to 7, rules.hqBlocker(all - BuildingType.LAB, 12))
        // Resource plots never block, buildings that are not unlocked yet neither.
        assertNull(rules.hqBlocker(all - BuildingType.FARM, 12))
        assertNull(rules.hqBlocker(mapOf(BuildingType.HQ to 3, BuildingType.WALL to 3), 4))
    }

    // ---------------------------------------------------------------- Supply chests (E-47)

    @Test
    fun lootIsPackedIntoTheFewestChests() {
        val packed = rules.packChests(Cost(food = 58_470, steel = 1_230_005))
        assertEquals(
            mapOf(
                ItemId.RES_FOOD_10K to 5, ItemId.RES_FOOD_1K to 8, ItemId.RES_FOOD_100 to 4, ItemId.RES_FOOD_10 to 7,
                ItemId.RES_STEEL_1M to 1, ItemId.RES_STEEL_100K to 2, ItemId.RES_STEEL_10K to 3,
            ),
            packed,
        )
        assertEquals(emptyMap(), rules.packChests(Cost(food = 9)))
        assertEquals(Cost(food = 58_470, steel = 1_230_000), rules.chestValue(Cost(food = 58_470, steel = 1_230_005)))
    }

    @Test
    fun monsterLootKeepsTodaysValue() {
        assertEquals(Cost(320, 320, 128), rules.zombieReward(1).value)
        assertEquals(Cost(46_781, 46_781, 18_712), rules.zombieReward(20).value)
        assertEquals(Cost(20_000, 20_000, 8_000), rules.nestPot(1, listOf(700)))
        assertEquals(Cost(60_000, 60_000, 24_000), rules.nestPot(1, listOf(700, 700, 700)))
        assertEquals(Cost(60_000, 60_000, 24_000), rules.nestPot(1, List(5) { 700L }), "höchstens drei Anteile")
        assertEquals(Cost(30_000, 30_000, 12_000), rules.nestPot(1, listOf(500, 1_000)), "halbe Kraft, halber Anteil")
        assertEquals(Cost(20_000, 20_000, 8_000), rules.nestPot(1, listOf(0, 0)), "nur Aufklärungswert: ein Anteil")
    }

    @Test
    fun dailyChestsByHq() {
        assertEquals(listOf(1_000L, 10_000L, 50_000L, 300_000L, 1_000_000L), listOf(7, 14, 29, 69, 100).map { rules.dailyChestAmount(it) })
        assertEquals(10_000L, rules.dailyChestAmount(8))
        assertEquals(50_000L, rules.dailyChestAmount(15))
    }

    /** E-48: monsters drop small speed-ups only, an hour is very rare. */
    @Test
    fun monstersDropOnlySmallSpeedups() {
        val chance = balance.zombies.drops.filter { it.item.isSpeedup }.associate { it.item to it.chance }
        assertEquals(mapOf(ItemId.SPEED_1M to 0.5, ItemId.SPEED_5M to 0.1, ItemId.SPEED_60M to 0.005), chance)
        assertEquals(ItemId.SPEED_1M, balance.nests.speedupItem)
    }

    // ---------------------------------------------------------------- Fields and monsters (E-49, E-50)

    @Test
    fun lateFieldsAndTheProductionTheyNeed() {
        assertEquals(7_000.0, rules.gatherRatePerHour(4, Resource.FOOD), 1e-9)
        assertEquals(21_000.0, rules.gatherRatePerHour(5, Resource.FOOD), 1e-9)
        assertEquals(91_000.0, rules.gatherRatePerHour(10, Resource.FOOD), 1e-9)
        assertEquals(15_360_000L, rules.fieldStock(10, Resource.WOOD))
        assertEquals(listOf(0, 0, 0, 0, 30, 40, 50, 60, 70, 80), (1..10).map { rules.fieldNeedsProduction(it) })
        assertEquals(BuildingType.SAWMILL, rules.producerOf(Resource.WOOD))
    }

    @Test
    fun lateMonsterLoot() {
        assertEquals(19.0, rules.zombieReward(30).value.food.toDouble() / rules.zombieReward(20).value.food, 0.1)
        assertEquals(6.0, rules.nestReward(10).value.food.toDouble() / rules.nestReward(5).value.food, 1e-9)
        assertEquals(50, rules.nestReward(10).speedups)
    }

    /** A player with everything at level [l]: tier, march size, research and Viktor as hero. */
    private fun army(l: Int, participants: Int = 1): List<CombatStack> {
        val research = Tech.entries.associateWith { minOf(balance.research.maxLevel, (l + 1) / 2) }
        val b = Bonuses.research(balance, research) + Bonuses.hero(balance, HeroId.VIKTOR, minOf(l, balance.heroes.maxLevel))
        val tier = rules.maxTierFor(l)
        val each = (rules.marchSize(l, b[BonusKind.MARCH_SIZE]) / 3).toInt() * participants
        return UnitType.entries.mapIndexed { i, t ->
            val s = rules.unitStats(t, tier)
            CombatStack(i, 1, t, tier, each, s.atk * (1 + b[BonusKind.atk(t)] + b[BonusKind.ZOMBIE_ATK]), s.def * (1 + b[BonusKind.def(t)]), s.hp)
        }
    }

    /** Share of the army lost, or `null` for a defeat. */
    private fun lossShare(army: List<CombatStack>, m: MonsterStats): Double? {
        val r = simulateCombat(army, listOf(CombatStack(99, 0, null, 1, m.count, m.atk, m.def, m.hp)), balance.combat)
        return if (r.attackerWon) army.sumOf { r.lossOf(it.id) }.toDouble() / army.sumOf { it.count } else null
    }

    @Test
    fun zombieStrengthFitsTheProgress() {
        // The same strengths as with 50 levels: 20, 25, 30, 35, 40, 45 and 50 are now these (E-122).
        (40..100 step 10).zip(listOf(20, 23, 25, 27, 28, 29, 30)).forEach { (l, zombies) ->
            val loss = lossShare(army(l), rules.zombie(zombies))
            assertTrue(loss != null && loss < 0.25, "HQ $l gegen Zombies $zombies: $loss")
        }
        assertNull(lossShare(army(80), rules.zombie(30)), "Stufe 30 ist nichts für HQ 80")
    }

    @Test
    fun strongNestsNeedAnAlliance() {
        assertNull(lossShare(army(100), rules.nest(10)), "nicht einmal HQ 100 schafft es allein")
        assertTrue(lossShare(army(100, participants = 3), rules.nest(10)) != null)
        assertTrue(lossShare(army(90, participants = 5), rules.nest(10)) != null)
    }

    // ---------------------------------------------------------------- Milestones (E-51)

    @Test
    fun aMilestoneEveryTenHqLevels() {
        val hq = balance.achievements.filter { it.kind == AchievementKind.HQ_LEVEL }.associateBy { it.target }
        for (level in 10L..100L step 10) {
            assertTrue(hq.containsKey(level), "HQ $level")
            // The rewards themselves are gifts since E-67.
            assertTrue(level.toInt() in balance.hqGifts.milestones, "Geschenk für HQ $level")
        }
        // Every cosmetic except the defaults can be earned, and only once.
        val earned = (balance.achievements.flatMap { it.rewards } + balance.hqGifts.milestones.values.flatten()).mapNotNull { it.cosmetic }
        assertEquals(Cosmetic.entries.toSet() - balance.cosmetics.defaultSkin - balance.cosmetics.defaultFrame, earned.toSet())
        assertEquals(earned.size, earned.toSet().size)
    }

    @Test
    fun lateTiersUnlockWithTheTrainingBuilding() {
        assertEquals(listOf(5, 5, 6, 7, 8), listOf(20, 34, 35, 60, 90).map { rules.maxTierFor(it) })
        assertEquals(268.4, rules.unitStats(UnitType.INFANTRY, 8).atk, 0.1)
    }

    // ---------------------------------------------------------------- Validator

    @Test
    fun validatorRejectsBalancesThatBlockPlayers() {
        fun withMax(t: BuildingType, max: Int) = balance.copy(buildings = balance.buildings + (t to balance.buildings.getValue(t).copy(maxLevel = max)))
        assertTrue(withMax(BuildingType.HOSPITAL, 94).validate().isNotEmpty(), "HQ 100 braucht Lazarett 95")
        assertTrue(withMax(BuildingType.HOSPITAL, 95).validate().isEmpty())
        assertTrue(withMax(BuildingType.WALL, 98).validate().isNotEmpty(), "HQ 100 braucht Mauer 99")
        val zones = balance.spawn.zones.map { if (it.zone == 1) it.copy(zombies = it.zombies.copy(count = 6)) else it }
        assertTrue(balance.copy(spawn = balance.spawn.copy(zones = zones)).validate().isNotEmpty(), "7 Stufen, nur 6 Zombies")
        // Buildings that unlock with the last HQ level never hold the HQ back.
        val late = balance.buildings.getValue(BuildingType.ALLIANCE_CENTER).copy(unlockHq = 100, maxLevel = 5)
        assertEquals(emptyList(), balance.copy(buildings = balance.buildings + (BuildingType.ALLIANCE_CENTER to late)).validate())
    }
}
