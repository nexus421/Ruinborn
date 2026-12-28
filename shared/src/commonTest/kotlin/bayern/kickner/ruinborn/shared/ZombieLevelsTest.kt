package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.combat.CombatStack
import bayern.kickner.ruinborn.shared.combat.simulateCombat
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MonsterStats
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 30 zombie levels: 1 to 20 as before, 21 to 30 in place of the old 21 to 50 (E-122). */
class ZombieLevelsTest {
    private val balance = BalanceCodec.default
    private val rules = Rules(balance)

    /** Zombies before version 0.5.0: from level 20 on linear, 17 % of level 20 more per level. */
    private fun old(level: Int): MonsterStats {
        val exponent = minOf(level, 20) - 1
        val late = 1 + 0.17 * maxOf(0, level - 20)
        val s = 1.12.pow(exponent) * late
        return MonsterStats(floor(60 * 1.25.pow(exponent) * late + 1e-6).toInt(), 9 * s, 8 * s, 90 * s)
    }

    private fun assertClose(expected: Double, actual: Double, share: Double, what: String) =
        assertTrue(abs(actual / expected - 1) <= share, "$what: $actual statt $expected")

    @Test
    fun thereAreThirtyLevels() {
        assertEquals(30, balance.zombies.maxLevel)
        val zones = balance.spawn.zones.associate { it.zone to it.zombies }
        assertEquals(listOf(1 to 7, 6 to 18, 13 to 30), (1..3).map { zones.getValue(it).let { r -> r.minLevel to r.maxLevel } })
        assertEquals(160, zones.getValue(3).count)
    }

    @Test
    fun theFirstTwentyLevelsStayAsTheyAre() = (1..20).forEach { l ->
        val (o, n) = old(l) to rules.zombie(l)
        assertEquals(o.count, n.count, "Stufe $l")
        listOf(o.atk to n.atk, o.def to n.def, o.hp to n.hp).forEach { (a, b) -> assertEquals(a, b, 1e-6, "Stufe $l") }
        assertClose(400 * 1.3.pow(l - 1), rules.zombieReward(l).value.food.toDouble(), 0.01, "Beute Stufe $l")
    }

    @Test
    fun theLastLevelIsTheOldFiftieth() {
        val (o, n) = old(50) to rules.zombie(30)
        assertClose(o.count.toDouble(), n.count.toDouble(), 0.003, "Anzahl")
        assertClose(o.atk, n.atk, 0.003, "Angriff")
        assertClose(o.def, n.def, 0.003, "Verteidigung")
        assertClose(o.hp, n.hp, 0.003, "Lebenspunkte")
        assertClose(400 * 1.3.pow(19) * 19, rules.zombieReward(30).value.food.toDouble(), 0.005, "Beute")
        assertClose(50 * 1.25.pow(19) * 5.8, rules.zombieReward(30).heroXp.toDouble(), 0.005, "Erfahrung")
    }

    /** Units of infantry T5 that beat the zombies of a level without luck. */
    private fun needed(level: Int): Int {
        val z = rules.zombie(level)
        val s = rules.unitStats(UnitType.INFANTRY, 5)
        fun wins(n: Int) = simulateCombat(
            listOf(CombatStack(1, 1, UnitType.INFANTRY, 5, n, s.atk, s.def, s.hp)), listOf(CombatStack(2, 0, null, level, z.count, z.atk, z.def, z.hp)), balance.combat,
        ).attackerWon
        var low = 1
        var high = 1_000_000
        while (low < high) ((low + high) / 2).let { if (wins(it)) high = it else low = it + 1 }
        return low
    }

    /** No level is a wall and none is a gift. */
    @Test
    fun everyStepAsksForAboutHalfAsManyTroopsMore() {
        val units = (20..30).map { needed(it) }
        units.zipWithNext().forEachIndexed { i, (a, b) -> assertTrue(b.toDouble() / a in 1.45..1.56, "Stufe ${21 + i}: ${b.toDouble() / a}") }
    }

    @Test
    fun rewardsFollowTheLevels() {
        val first = (1..30).groupBy { l -> rules.firstWinReward(l).map { it.item } }
        assertEquals(
            mapOf(
                listOf(ItemId.SPEED_15M, ItemId.HERO_XP_S) to (1..9).toList(), listOf(ItemId.SPEED_60M, ItemId.HERO_XP_S) to (10..19).toList(),
                listOf(ItemId.SPEED_3H, ItemId.HERO_XP_L) to (20..26).toList(), listOf(ItemId.SPEED_8H, ItemId.HERO_XP_L) to (27..30).toList(),
            ),
            first,
        )
        val targets = balance.achievements.associate { it.id to it.target }
        assertEquals(listOf(25L, 28L, 30L), listOf(AchievementId.ZOMBIE_30, AchievementId.ZOMBIE_40, AchievementId.ZOMBIE_50).map { targets.getValue(it) })
    }
}
