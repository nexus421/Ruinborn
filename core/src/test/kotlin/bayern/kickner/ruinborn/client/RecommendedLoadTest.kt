package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.greatestLoad
import bayern.kickner.ruinborn.client.render.recommendedLoad
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Whom the app recommends for a field: as few as needed, the weakest first (E-166). */
class RecommendedLoadTest {
    private val rules = Rules(BalanceCodec.default)
    private val each = { t: TroopCount -> rules.unitStats(t.type, t.tier).load }
    private fun inf(tier: Int, n: Int) = TroopCount(UnitType.INFANTRY, tier, n)
    private fun pick(troops: List<TroopCount>, size: Long, amount: Long, bonus: Double = 0.0) = recommendedLoad(troops, size, each) { rules.load(it, bonus) >= amount }

    @Test
    fun theWeakestAreEnough() {
        assertEquals(listOf(inf(1, 500)), pick(listOf(inf(5, 1_000), inf(1, 1_000)), 2_000, 6_000))
        assertEquals(listOf(inf(1, 1)), pick(listOf(inf(1, 1_000)), 2_000, 1))
    }

    @Test
    fun aBonusSavesUnits() = assertEquals(listOf(inf(1, 400)), pick(listOf(inf(1, 1_000)), 2_000, 6_000, bonus = 0.25))

    @Test
    fun strongerOnesFillUpWhereTheWeakRunOut() {
        val army = pick(listOf(inf(1, 100), inf(3, 1_000)), 2_000, 6_000)!!
        assertEquals(100, army.single { it.tier == 1 }.count)
        assertTrue(army.single { it.tier == 3 }.count in 230..240, "$army")
    }

    /** 300 of the weakest carry 3,600. As few of the strong as possible take the places of others. */
    @Test
    fun aSmallMarchTakesSomeOfTheStrong() {
        val army = pick(listOf(inf(1, 1_000), inf(5, 1_000)), 300, 6_000)!!
        assertEquals(300, army.sumOf { it.count })
        assertEquals(108, army.single { it.tier == 5 }.count)
    }

    @Test
    fun notEnoughForTheField() {
        val troops = listOf(inf(1, 100), TroopCount(UnitType.VEHICLE, 2, 100))
        assertNull(pick(troops, 1_000, 1_000_000))
        assertNull(pick(emptyList(), 1_000, 10))
        assertEquals(listOf(inf(1, 100), TroopCount(UnitType.VEHICLE, 2, 50)), greatestLoad(troops, 150, each))
    }

    /** Whatever somebody has: it is enough, one unit less of the weakest would not be, and nobody is sent who is not there. */
    @Test
    fun alwaysEnoughAndNeverTooMany() {
        val r = Random(7)
        repeat(300) {
            val troops = UnitType.entries.flatMap { t -> (1..4).map { TroopCount(t, it, r.nextInt(0, 400)) } }
            val size = r.nextLong(50, 3_000)
            val amount = r.nextLong(1, 60_000)
            val army = pick(troops, size, amount)
            if (army == null) return@repeat assertTrue(rules.load(greatestLoad(troops, size, each)) < amount)
            assertTrue(rules.load(army) >= amount && army.sumOf { it.count } <= size, "$troops $size $amount: $army")
            army.forEach { a -> assertTrue(a.count <= troops.single { it.type == a.type && it.tier == a.tier }.count, "$a") }
            val weakest = army.minBy(each)
            val less = army.map { if (it == weakest) it.copy(count = it.count - 1) else it }
            if (army.sumOf { it.count } < size) assertTrue(rules.load(less) < amount + 40, "far too many: $army for $amount")
        }
    }
}
