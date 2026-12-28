package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.combat.simulateCombat
import bayern.kickner.ruinborn.shared.combat.troopStacks
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** "Infantry beats shooters, shooters beat vehicles, vehicles beat infantry" (concept section 6). Marches are limited by units, so equal numbers count (E-111). */
class CounterTriangleTest {
    private val rules = Rules(BalanceCodec.default)

    private fun attackerWins(attacker: UnitType, units: Int, defender: UnitType, tier: Int) = simulateCombat(
        rules.troopStacks(listOf(TroopCount(attacker, tier, units)), Bonuses.NONE, vsMonsters = false, firstId = 1),
        rules.troopStacks(listOf(TroopCount(defender, tier, 10_000)), Bonuses.NONE, vsMonsters = false, firstId = 100), rules.balance.combat,
    ).attackerWon

    @Test
    fun everyTypeBeatsTheOneItCountersWithFewerUnits() = everyTier { tier ->
        rules.balance.combat.counters.forEach { (type, prey) ->
            assertTrue(attackerWins(type, 9_600, prey, tier), "9.600 $type gegen 10.000 $prey, T$tier")
        }
    }

    @Test
    fun nobodyBeatsTheOwnCounterWithEqualNumbers() = everyTier { tier ->
        rules.balance.combat.counters.forEach { (type, prey) ->
            assertFalse(attackerWins(prey, 10_000, type, tier), "10.000 $prey gegen 10.000 $type, T$tier")
        }
    }

    private fun everyTier(check: (Int) -> Unit) = (1..rules.balance.tiers.maxTier).forEach(check)
}
