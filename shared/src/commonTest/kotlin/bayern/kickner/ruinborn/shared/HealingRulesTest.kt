package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.balance.validate
import bayern.kickner.ruinborn.shared.combat.zombieForecast
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.FightRating
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Healing costs time instead of resources, and against zombies only heavy losses fill the hospital (E-125, E-126). */
class HealingRulesTest {
    private val balance = BalanceCodec.default
    private val rules = Rules(balance)
    private fun inf(count: Int, tier: Int = 1) = listOf(TroopCount(UnitType.INFANTRY, tier, count))

    @Test
    fun healingCostsAThirdAndResearchMakesItCheaper() {
        assertEquals(Cost(1_050, 700, 175), rules.healCost(inf(100)))
        assertEquals(Cost(525, 350, 87), rules.healCost(inf(100), costBonus = 0.5))
        assertEquals(Cost.ZERO, rules.healCost(inf(100), costBonus = 1.7), "nie negativ")
        assertEquals(Cost.ZERO, rules.healCost(emptyList()))
        fun lessWith(level: Int) = Bonuses.research(balance, mapOf(Tech.FIELD_MEDICINE to level))[BonusKind.HEAL_COST]
        assertEquals(0.05, lessWith(1), 1e-9)
        assertEquals(0.5, lessWith(10), 1e-9)
        assertEquals(0.9, lessWith(50), 1e-9)
    }

    @Test
    fun everyTierHealsEquallyFast() {
        (1..balance.tiers.maxTier).forEach { t -> assertEquals(1_000_000L, rules.healTimeMs(inf(100, t)), "T$t") }
        UnitType.entries.forEach { u -> assertEquals(1_000_000L, rules.healTimeMs(listOf(TroopCount(u, 3, 100)))) }
    }

    @Test
    fun aBetterHospitalHealsFasterAndBonusesAddUp() {
        fun sec(speed: Double) = ceil(1_000 / speed - 1e-9).toLong() * 1_000
        assertEquals(sec(1.9), rules.healTimeMs(inf(100), hospitalLevel = 10))
        assertEquals(sec(2.4), rules.healTimeMs(inf(100), hospitalLevel = 10, healSpeedBonus = 0.5))
        assertEquals(sec(1.0), rules.healTimeMs(inf(100), hospitalLevel = 0), "ohne Lazarett nicht langsamer als auf Stufe 1")
        val times = (1..100).map { rules.healTimeMs(inf(1_000), it) }
        assertEquals(times.sortedDescending(), times)
    }

    /** Nobody should be better off by letting the wounded lie and training new units, not even right at the start. */
    @Test
    fun healingIsNeverSlowerOrMoreExpensiveThanTraining() = UnitType.entries.forEach { u ->
        (1..balance.tiers.maxTier).forEach { t ->
            assertTrue(rules.healTimeMs(listOf(TroopCount(u, t, 100))) <= rules.trainTimeMs(u, t, 100), "$u T$t Zeit")
            assertTrue(rules.healCost(listOf(TroopCount(u, t, 100))).total < rules.trainCost(u, t, 100).total, "$u T$t Kosten")
        }
    }

    @Test
    fun onlyHeavyLossesFillTheHospital() {
        assertEquals(0.0, rules.hospitalShare(0, 1_000), 1e-9)
        assertEquals(0.1, rules.hospitalShare(30, 1_000), 1e-9)
        assertEquals(0.5, rules.hospitalShare(150, 1_000), 1e-9)
        listOf(300, 301, 1_000).forEach { assertEquals(1.0, rules.hospitalShare(it, 1_000), 1e-9, "$it") }
        assertEquals(1.0, rules.hospitalShare(0, 0), 1e-9, "niemand geschickt")
    }

    @Test
    fun superiorMeansHardlyAnybodyInTheHospital() {
        val army = inf(2_000, 2)
        val superior = (1..balance.zombies.maxLevel).mapNotNull { l -> rules.zombieForecast(army, Bonuses.NONE, l)?.takeIf { it.rating == FightRating.SUPERIOR } }
        assertTrue(superior.isNotEmpty())
        superior.forEach { assertTrue(it.lossMax <= 2_000 * balance.combat.rating.superiorLossShare, "$it") }
    }

    @Test
    fun wrongNumbersAreRefused() {
        fun problems(cost: Double = 0.35, sec: Double = 10.0, perLevel: Double = 0.1, full: Double = 0.3) = balance.copy(
            hospital = balance.hospital.copy(healCostShare = cost, healSecPerUnit = sec, healSpeedPerLevel = perLevel),
            combat = balance.combat.copy(fullWoundsFrom = full),
        ).validate()
        assertEquals(emptyList(), problems())
        assertTrue(problems(cost = 1.5).any { "hospital.healCostShare" in it })
        assertTrue(problems(sec = 0.0).any { "hospital.healSecPerUnit" in it })
        assertTrue(problems(perLevel = -0.1).any { "hospital.healSpeedPerLevel" in it })
        assertTrue(problems(full = 0.0).any { "combat.fullWoundsFrom" in it })
        assertTrue(problems(full = 1.1).any { "combat.fullWoundsFrom" in it })
    }
}
