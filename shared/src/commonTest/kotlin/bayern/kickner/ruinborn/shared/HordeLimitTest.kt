package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.validate
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Hordes stop growing, so an outpost can be held for good (E-94). */
class HordeLimitTest {
    private val balance = BalanceCodec.default

    private fun threats(rules: Rules, level: Int) =
        rules.balance.outposts.sites.first { it.level == level }.let { s -> listOf(0, 1, 2, 3, 50).map { rules.outpostThreat(s, it) } }

    @Test
    fun everyOutpostLevelHasItsOwnLimit() {
        val rules = Rules(balance)
        assertEquals(listOf(1, 2, 3, 3, 3), threats(rules, 1))
        assertEquals(listOf(3, 4, 5, 5, 5), threats(rules, 2))
        assertEquals(listOf(5, 6, 7, 8, 8), threats(rules, 3))
    }

    @Test
    fun theLimitForAllStillCounts() {
        val rules = Rules(balance.copy(outposts = balance.outposts.copy(maxThreat = 6)))
        assertEquals(listOf(1, 2, 3, 3, 3), threats(rules, 1))
        assertEquals(listOf(5, 6, 6, 6, 6), threats(rules, 3))
    }

    @Test
    fun aLimitBelowTheFirstHordeIsRefused() {
        val o = balance.outposts
        val problems = balance.copy(outposts = o.copy(levels = o.levels.mapValues { (l, v) -> if (l == 2) v.copy(maxThreat = 2) else v })).validate()
        assertTrue(problems.single().startsWith("outposts.levels.2.maxThreat"), problems.toString())
    }
}
