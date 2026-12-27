package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Rules
import bayern.kickner.ruinborn.shared.rules.Stock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What happens at the edges: nothing built yet, last level, border of the map, exactly on the limit. */
class RuleLimitsTest {
    private val b = BalanceCodec.default
    private val rules = Rules(b)

    @Test
    fun aMissingBuildingDoesNothing() {
        listOf(0, -1).forEach { l ->
            BuildingType.RESOURCE_TYPES.forEach { assertEquals(0L, rules.productionPerHour(it, l)) }
            assertEquals(0L, rules.storageCapacity(l))
            assertEquals(0, rules.orderSize(BuildingType.BARRACKS, l))
            assertEquals(0L, rules.hospitalCapacity(l))
            assertEquals(0L, rules.marchSize(l))
            assertEquals(0L, rules.reinforceCapacity(l))
            assertEquals(b.alliance.helpsWithoutCenter, rules.helpMax(l))
            assertEquals(0, rules.maxTierFor(l))
        }
        assertEquals(0.0, rules.wallDefenseBonus(0))
    }

    @Test
    fun theFirstLevelGivesTheBaseValue() {
        fun of(t: BuildingType) = b.buildings.getValue(t)
        assertEquals(of(BuildingType.BARRACKS).orderBase, rules.orderSize(BuildingType.BARRACKS, 1))
        assertEquals(of(BuildingType.HOSPITAL).capacityBase!!.toLong(), rules.hospitalCapacity(1))
        assertEquals(of(BuildingType.RALLY_POINT).marchBase!!.toLong(), rules.marchSize(1))
        assertEquals(of(BuildingType.ALLIANCE_CENTER).let { it.reinforceBase!!.toLong() }, rules.reinforceCapacity(1))
        assertEquals(of(BuildingType.ALLIANCE_CENTER).let { it.reinforceBase!!.toLong() + 4 * it.reinforcePerLevel!! }, rules.reinforceCapacity(5))
        assertEquals(1, rules.maxTierFor(b.tiers.unlockLevels.first()))
    }

    @Test
    fun everyResourceHasItsProducer() {
        Resource.entries.forEach { assertEquals(it, rules.producedResource(rules.producerOf(it))) }
        assertNull(rules.producedResource(BuildingType.HQ))
    }

    @Test
    fun theMapEndsAtItsBorder() {
        val (w, h) = b.map.width to b.map.height
        listOf(0 to 0, w - 1 to 0, 0 to h - 1, w - 1 to h - 1).forEach { (x, y) -> assertTrue(rules.inBounds(x, y), "$x/$y") }
        listOf(-1 to 0, 0 to -1, w to 0, 0 to h).forEach { (x, y) -> assertFalse(rules.inBounds(x, y), "$x/$y") }
    }

    @Test
    fun zonesIncludeTheirOwnRadius() {
        val m = b.map
        fun zone(d: Double) = rules.zoneOf(m.centerX + d.toInt(), m.centerY)
        assertEquals(3, rules.zoneOf(m.centerX, m.centerY))
        assertEquals(3, zone(m.zone3MaxR.toDouble()))
        assertEquals(2, zone(m.zone3MaxR + 1.0))
        assertEquals(2, zone(m.zone2MaxR.toDouble()))
        assertEquals(1, zone(m.zone2MaxR + 1.0))
    }

    @Test
    fun playerPowerAddsUpItsParts() {
        val r = b.rankings
        val troops = listOf(TroopCount(UnitType.INFANTRY, 1, 10), TroopCount(UnitType.VEHICLE, 2, 5))
        assertEquals(rules.power(troops.take(1)) + rules.power(troops.drop(1)), rules.power(troops))
        assertEquals(rules.power(troops), rules.playerPower(troops, 0, 0, 0))
        assertEquals(rules.power(troops) + 3L * r.powerPerBuildingLevel + 5L * r.powerPerResearchLevel + 7L * r.powerPerHeroLevel, rules.playerPower(troops, 3, 5, 7))
        assertEquals(0L, rules.playerPower(emptyList(), 0, 0, 0))
    }

    @Test
    fun aGroupIsAsSlowAsItsSlowestPresentUnit() {
        val byPace = UnitType.entries.sortedBy { b.units.getValue(it).secPerTile }
        val pace = { t: UnitType -> b.units.getValue(t).secPerTile }
        assertEquals(pace(byPace.last()), rules.slowestSecPerTile(byPace.map { TroopCount(it, 1, 1) }))
        assertEquals(pace(byPace.first()), rules.slowestSecPerTile(listOf(TroopCount(byPace.first(), 1, 1), TroopCount(byPace.last(), 1, 0))))
    }

    @Test
    fun theMissingExperienceLeadsExactlyToTheLastLevel() {
        val max = b.heroes.maxLevel
        listOf(1 to 0L, 1 to 40L, 57 to 1_000L, max - 1 to 5L).forEach { (level, xp) ->
            val missing = rules.heroXpToMax(level, xp)
            assertEquals(max to 0L, rules.applyHeroXp(level, xp, missing))
            assertEquals(max - 1, rules.applyHeroXp(level, xp, missing - 1).first, "von Stufe $level")
        }
        assertEquals(0L, rules.heroXpToMax(max, 0))
    }

    @Test
    fun heroesStopAtTheLastLevel() {
        val max = b.heroes.maxLevel
        val next = rules.heroXpForNext(1)
        assertEquals(1 to next - 1, rules.applyHeroXp(1, 0, next - 1))
        assertEquals(2 to 0L, rules.applyHeroXp(1, 0, next))
        assertEquals(2 to 0L, rules.applyHeroXp(1, next - 1, 1))
        assertEquals(3 to 4L, rules.applyHeroXp(1, 0, next + rules.heroXpForNext(2) + 4))
        assertEquals(max to 0L, rules.applyHeroXp(max - 1, 0, rules.heroXpForNext(max - 1) + 5))
        assertEquals(max to 0L, rules.applyHeroXp(max, 0, 1_000_000))
        HeroId.entries.forEach { assertTrue(rules.heroUnlockHq(it) in 1..b.buildings.getValue(BuildingType.HQ).maxLevel) }
    }

    @Test
    fun plunderNeverTouchesTheProtectedPart() {
        val b1 = Rules(b, 1.0)
        val cap = b1.storageCapacity(5)
        val safe = b1.protectedAmount(cap)
        assertTrue(safe in 1 until cap)
        val stock = Stock(safe + 7.0, safe.toDouble(), safe - 1.0, 0)
        assertEquals(Cost(7, 0, 0), stock.plunderable(safe))
    }

    @Test
    fun shortestTimesAreOneSecond() {
        val fast = Rules(b, 1_000_000.0)
        assertEquals(1_000L, fast.buildingTimeMs(BuildingType.HQ, 2))
        assertEquals(1_000L, fast.rallyWaitMs(1))
        assertEquals(1_000L, fast.marchTimeMs(0.0, 10.0))
        assertEquals(60_000L, rules.rallyWaitMs(1))
    }
}
