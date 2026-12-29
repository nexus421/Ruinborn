package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.validate
import bayern.kickner.ruinborn.shared.combat.simulateCombat
import bayern.kickner.ruinborn.shared.combat.troopStacks
import bayern.kickner.ruinborn.shared.combat.zombieForecast
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.FightRating
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.Rules
import bayern.kickner.ruinborn.shared.rules.floorSafe
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Combat luck and forecast (E-63, E-64), first wins and HQ gifts (E-65, E-67). */
class LuckAndGiftsRulesTest {
    private val balance = BalanceCodec.default
    private val rules = Rules(balance)
    private val luck = balance.combat.luck

    private fun infantry(count: Int, tier: Int = 3) = listOf(TroopCount(UnitType.INFANTRY, tier, count))

    /** Attack of [own] against [enemy] infantry units of the same tier. */
    private fun fight(own: Int, enemy: Int, ownLuck: Double, enemyLuck: Double, tier: Int = 3) = simulateCombat(
        rules.troopStacks(infantry(own, tier), Bonuses.NONE, vsMonsters = false),
        rules.troopStacks(infantry(enemy, tier), Bonuses.NONE, vsMonsters = false, firstId = 2),
        balance.combat, ownLuck, enemyLuck,
    )

    // ---------------------------------------------------------------- Luck

    @Test
    fun luckOnlyDecidesBetweenNearlyEqualArmies() {
        assertTrue(fight(1000, 1000, 1 + luck, 1 - luck).attackerWon)
        assertFalse(fight(1000, 1000, 1 - luck, 1 + luck).attackerWon)
        assertTrue(fight(1030, 1000, 1.0, 1.0).attackerWon)
        assertFalse(fight(1030, 1000, 1 - luck, 1 + luck).attackerWon, "3 % mehr können mit viel Pech noch verlieren")
    }

    /** Owner's rule: with 10 % more troops the result is certain, for the attacker just as for the defender and at every tier (E-75). */
    @Test
    fun aClearlyLargerArmyAlwaysWins() {
        for (tier in 1..balance.tiers.maxTier) for (size in listOf(100, 1_000, 20_000)) for (more in listOf(1.10, 1.5)) {
            val larger = (size * more).toInt()
            assertTrue(fight(larger, size, 1 - luck, 1 + luck, tier).attackerWon, "T$tier: Angriff mit $larger gegen $size")
            assertFalse(fight(size, larger, 1 + luck, 1 - luck, tier).attackerWon, "T$tier: Angriff mit $size gegen $larger")
        }
    }

    /** With luck on both sides at its average, a few units more are enough at every tier. */
    @Test
    fun theRoundLimitNeverDecidesARealFight() {
        for (tier in 1..balance.tiers.maxTier) {
            val r = fight(20_400, 20_000, 1.0, 1.0, tier)
            assertTrue(r.attackerWon && r.rounds < balance.combat.maxRounds, "T$tier: ${r.rounds} Runden")
        }
    }

    @Test
    fun aHugeArmyHardlyLosesAnyone() {
        val r = fight(100, 10_000, 1 + luck, 1 - luck)
        assertFalse(r.attackerWon)
        assertEquals(100, r.lossOf(1))
        assertTrue(r.lossOf(2) <= 10, "Verluste der 10.000: ${r.lossOf(2)}")
    }

    @Test
    fun withoutAnEnemyThereIsNoFightAndNoLuck() {
        val r = fight(10, 0, 1 - luck, 1 + luck)
        assertTrue(r.attackerWon)
        assertFalse(r.fought)
        assertEquals(emptyMap(), r.losses)
    }

    @Test
    fun tooMuchLuckIsRejected() {
        listOf(-0.01, 0.51, Double.NaN).forEach { v ->
            val problems = balance.copy(combat = balance.combat.copy(luck = v)).validate()
            assertTrue(problems.any { "combat.luck" in it }, "Glück $v: $problems")
        }
    }

    // ---------------------------------------------------------------- Forecast

    @Test
    fun theForecastCoversEveryPossibleResult() {
        val level = 5
        for (count in listOf(50, 150, 300, 600, 2_000)) {
            val troops = infantry(count, 2)
            val f = assertNotNull(rules.zombieForecast(troops, Bonuses.NONE, level))
            val z = rules.zombie(level)
            for (a in listOf(-luck, 0.0, luck)) for (d in listOf(-luck, 0.0, luck)) {
                val r = simulateCombat(
                    rules.troopStacks(troops, Bonuses.NONE, vsMonsters = true),
                    listOf(bayern.kickner.ruinborn.shared.combat.monsterStack(0, level, z)), balance.combat, 1 + a, 1 + d,
                )
                // Whoever is only lightly wounded marches on and does not count (E-126).
                val lost = floorSafe(r.lossOf(1) * rules.hospitalShare(r.lossOf(1), count)).toInt()
                assertTrue(lost in f.lossMin..f.lossMax, "$count Einheiten, Glück $a/$d: $lost nicht in ${f.lossMin}..${f.lossMax}")
                when (f.rating) {
                    FightRating.GOOD, FightRating.SUPERIOR -> assertTrue(r.attackerWon, "$count: ${f.rating}")
                    FightRating.BAD, FightRating.HOPELESS -> assertFalse(r.attackerWon, "$count: ${f.rating}")
                    FightRating.CLOSE -> {}
                }
            }
        }
    }

    @Test
    fun moreTroopsNeverMakeTheRatingWorse() {
        val order = listOf(FightRating.HOPELESS, FightRating.BAD, FightRating.CLOSE, FightRating.GOOD, FightRating.SUPERIOR)
        val ratings = (10..3_000 step 10).map { order.indexOf(rules.zombieForecast(infantry(it), Bonuses.NONE, 10)!!.rating) }
        assertEquals(ratings.sorted(), ratings)
        assertEquals(order.indices.toSet(), ratings.toSet(), "alle fünf Stufen kommen vor")
    }

    @Test
    fun bonusesAgainstZombiesCountInTheForecast() {
        val troops = infantry(300)
        val without = rules.zombieForecast(troops, Bonuses.NONE, 8)!!
        val with = rules.zombieForecast(troops, Bonuses.of(mapOf(BonusKind.ZOMBIE_ATK to 0.5)), 8)!!
        assertTrue(with.lossMax < without.lossMax)
    }

    @Test
    fun withoutTroopsThereIsNoForecast() {
        assertNull(rules.zombieForecast(emptyList(), Bonuses.NONE, 1))
        assertNull(rules.zombieForecast(infantry(0), Bonuses.NONE, 1))
    }

    // ---------------------------------------------------------------- First wins and gifts

    @Test
    fun everyZombieLevelHasAFirstWinReward() {
        (1..balance.zombies.maxLevel).forEach { assertTrue(rules.firstWinReward(it).isNotEmpty(), "Stufe $it") }
        assertEquals(emptyList(), rules.firstWinReward(balance.zombies.maxLevel + 1))
    }

    @Test
    fun everyHqLevelBringsChestsOfAllResourcesAndAnItem() {
        for (hq in 2..100) {
            val gift = rules.hqGift(hq)
            assertEquals(Resource.entries.toSet(), gift.mapNotNull { it.chest }.toSet(), "HQ $hq")
            assertTrue(gift.any { it.item != null }, "HQ $hq")
            // The gift window lists every item once.
            val items = gift.mapNotNull { it.item }
            assertEquals(items.toSet().size, items.size, "HQ $hq: $items")
        }
    }

    @Test
    fun chestsInGiftsNeverGetSmaller() {
        val amounts = (2..100).map { hq -> rules.hqGift(hq).first { it.chest != null }.chestAmount!! }
        assertEquals(amounts.sorted(), amounts)
    }

    @Test
    fun levels50And75And100AreSpecial() {
        fun speedups(hq: Int) = rules.hqGift(hq).filter { it.item == ItemId.SPEED_8H }.sumOf { it.count }
        for (hq in listOf(50, 75, 100)) {
            assertTrue(speedups(hq) > speedups(hq - 1) && speedups(hq) > speedups(hq - 10), "HQ $hq")
            assertTrue(rules.hqGift(hq).any { it.item == ItemId.HERO_XP_L }, "HQ $hq")
        }
        assertTrue(speedups(100) > speedups(75) && speedups(75) > speedups(50))
    }

    @Test
    fun relocationIsLockedForFiveMinutesAfterAnAttackOnly() {
        assertEquals(0, rules.relocationLockedUntil(0))
        assertEquals(1_000 + 5 * 60_000L, rules.relocationLockedUntil(1_000))
    }
}
