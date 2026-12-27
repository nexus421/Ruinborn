package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.EmergencyRecallBalance
import bayern.kickner.ruinborn.shared.balance.validate
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.test.Test
import kotlin.test.assertEquals

/** App and server decide with the same rule whom the emergency recall brings home (E-98). */
class EmergencyRecallRulesTest {
    private val balance = BalanceCodec.default
    private val rules = Rules(balance)

    private fun kinds(state: MarchState, arriveAt: Long = 100_000) = MarchKind.entries.filter { rules.emergencyRecallable(it, state, arriveAt, now = 50_000) }.toSet()

    @Test
    fun onlyOwnBusinessIsBrokenOff() {
        assertEquals(setOf(MarchKind.ATTACK, MarchKind.GATHER), kinds(MarchState.OUTBOUND))
        assertEquals(setOf(MarchKind.ATTACK, MarchKind.GATHER), kinds(MarchState.GATHERING))
        assertEquals(emptySet(), kinds(MarchState.STATIONED))
        assertEquals(emptySet(), kinds(MarchState.WAITING))
    }

    @Test
    fun onTheWayBackEverybodyComesExceptScoutsAndWhoIsNearlyThere() {
        assertEquals(MarchKind.entries.toSet() - MarchKind.SCOUT, kinds(MarchState.RETURNING))
        assertEquals(MarchKind.entries.toSet() - MarchKind.SCOUT, kinds(MarchState.RETURNING, arriveAt = 53_001))
        assertEquals(emptySet(), kinds(MarchState.RETURNING, arriveAt = 53_000))
    }

    @Test
    fun readyAgainAfterFourHours() {
        assertEquals(0L, rules.emergencyRecallReadyAt(0))
        assertEquals(1_000 + 4 * MS_PER_HOUR, rules.emergencyRecallReadyAt(1_000))
    }

    @Test
    fun impossibleValuesAreRefused() {
        fun problems(e: EmergencyRecallBalance) = balance.copy(marches = balance.marches.copy(emergencyRecall = e)).validate().map { it.substringBefore(" ") }
        val good = balance.marches.emergencyRecall
        assertEquals(listOf("marches.emergencyRecall.unlockHq"), problems(good.copy(unlockHq = 0)))
        assertEquals(listOf("marches.emergencyRecall.cooldownHours"), problems(good.copy(cooldownHours = -1.0)))
        assertEquals(listOf("marches.emergencyRecall.returnSec"), problems(good.copy(returnSec = 0.0)))
        // A test server may switch the cooldown off.
        assertEquals(emptyList(), problems(good.copy(cooldownHours = 0.0)))
    }
}
