package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.test.Test
import kotlin.test.assertTrue

/** Hermes comes at HQ 75, when logistics already makes marches three times as fast. His bonus is added to that and must still be felt (E-117). */
class HermesTest {
    private val rules = Rules(BalanceCodec.default)

    /** How much faster the same march is with Hermes, at the best logistics possible with a laboratory of level [lab]. */
    private fun faster(heroLevel: Int, lab: Int): Double {
        val logistics = (1..rules.balance.research.maxLevel).last { rules.labRequiredFor(it) <= lab }
        val own = Bonuses.research(rules.balance, mapOf(Tech.LOGISTICS to logistics))
        val hermes = own + Bonuses.hero(rules.balance, HeroId.HERMES, heroLevel)
        fun time(b: Bonuses) = rules.marchTimeMs(50.0, 12.0, b[BonusKind.MARCH_SPEED]).toDouble()
        return time(own) / time(hermes) - 1
    }

    @Test
    fun hermesIsClearlyFasterWhenHeArrives() = assertTrue(faster(30, 75) > 0.3, "nur ${faster(30, 75)}")

    @Test
    fun heStaysWorthItWithFullLogistics() = assertTrue(faster(100, 100) > 0.4, "nur ${faster(100, 100)}")
}
