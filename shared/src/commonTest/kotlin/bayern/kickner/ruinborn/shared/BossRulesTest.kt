package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.balance.validate
import bayern.kickner.ruinborn.shared.combat.bossForecast
import bayern.kickner.ruinborn.shared.combat.mirrorOf
import bayern.kickner.ruinborn.shared.combat.monsterStack
import bayern.kickner.ruinborn.shared.combat.simulateCombat
import bayern.kickner.ruinborn.shared.combat.strongestArmy
import bayern.kickner.ruinborn.shared.combat.troopStacks
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.FightRating
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The boss mirrors the strongest march and pays for damage (E-124). */
class BossRulesTest {
    private val balance = BalanceCodec.default
    private val rules = Rules(balance)

    private fun inf(tier: Int, n: Int) = TroopCount(UnitType.INFANTRY, tier, n)
    private fun veh(tier: Int, n: Int) = TroopCount(UnitType.VEHICLE, tier, n)
    private fun sho(tier: Int, n: Int) = TroopCount(UnitType.SHOOTER, tier, n)
    private fun bonuses(v: Double) = Bonuses.of(
        BonusKind.INFANTRY_ATK to v, BonusKind.INFANTRY_DEF to v, BonusKind.VEHICLE_ATK to v, BonusKind.VEHICLE_DEF to v, BonusKind.SHOOTER_ATK to v, BonusKind.SHOOTER_DEF to v,
        BonusKind.ZOMBIE_ATK to v / 2,
    )

    /** From the first week to T8, one kind of troops and mixed ones. */
    private val armies = mapOf(
        "Anfang" to (listOf(inf(1, 200)) to Bonuses.NONE),
        "T1 und T2" to (listOf(inf(2, 300), veh(1, 200), sho(2, 200)) to Bonuses.NONE),
        "nur Fahrzeuge T5" to (listOf(veh(5, 8_000)) to bonuses(0.4)),
        "gemischt T4 und T5" to (listOf(inf(5, 3_000), veh(4, 3_000), sho(4, 2_000)) to bonuses(0.2)),
        "gemischt T8" to (listOf(inf(8, 15_000), veh(8, 15_000), sho(8, 10_000)) to bonuses(0.8)),
    )

    /** At 90 % one march is enough, at 110 % it always takes a second one, and two are always enough. */
    @Test
    fun oneOrTwoMarchesOfTheStrongestPlayerBeatIt() {
        val luck = Random(5)
        fun roll() = 1 + balance.combat.luck * (2 * luck.nextDouble() - 1)
        armies.forEach { (name, a) ->
            val (troops, bonus) = a
            val own = rules.troopStacks(troops, bonus, vsMonsters = true)
            listOf(0.9, 1.0, 1.1).forEach { share ->
                val boss = rules.mirrorOf(own, share)
                repeat(20) {
                    val first = simulateCombat(own, listOf(monsterStack(0, 1, boss)), balance.combat, roll(), roll())
                    if (share == 0.9) assertTrue(first.attackerWon, "$name: 90 %")
                    if (share == 1.1) assertTrue(first.attackerWon.not(), "$name: 110 %")
                    val left = boss.count - first.lossOf(0)
                    if (left > 0) {
                        assertTrue(left < boss.count * 0.55, "$name: noch $left von ${boss.count}")
                        assertTrue(simulateCombat(own, listOf(monsterStack(0, 1, boss.copy(count = left))), balance.combat, roll(), roll()).attackerWon, "$name: der zweite Marsch")
                    }
                }
            }
        }
    }

    @Test
    fun theMirrorHasTheSizeOfTheMarch() {
        val own = rules.troopStacks(listOf(veh(5, 8_000)), bonuses(0.4), vsMonsters = true)
        assertEquals(listOf(7_200, 8_000, 8_800), listOf(0.9, 1.0, 1.1).map { rules.mirrorOf(own, it).count })
        rules.mirrorOf(own, 1.0).let { m -> assertEquals(listOf(own.single().atk, own.single().def, own.single().hp).map { (it * 1e6).toLong() }, listOf(m.atk, m.def, m.hp).map { (it * 1e6 + 0.5).toLong() }) }
        assertEquals(1, rules.mirrorOf(rules.troopStacks(listOf(inf(1, 1)), Bonuses.NONE, true), 0.9).count, "nie leer")
    }

    @Test
    fun theStrongestArmyTakesTheHighestTiersFirst() {
        val all = listOf(inf(2, 500), veh(4, 300), sho(4, 100), inf(5, 50))
        assertEquals(listOf(inf(5, 50), veh(4, 300), sho(4, 50)), strongestArmy(all, 400))
        assertEquals(950, strongestArmy(all, 5_000).sumOf { it.count })
        assertEquals(emptyList(), strongestArmy(emptyList(), 400))
    }

    // ---------------------------------------------------------------- Forecast

    @Test
    fun theForecastSaysHowMuchAMarchWeakensTheBoss() {
        val army = listOf(veh(5, 8_000))
        val boss = rules.mirrorOf(rules.troopStacks(army, Bonuses.NONE, true), 1.1)
        val half = rules.bossForecast(listOf(veh(5, 4_400)), Bonuses.NONE, boss, boss.count)!!
        assertTrue(half.damageMin in 0.10..0.16 && half.damageMax in 0.14..0.20 && half.damageMin < half.damageMax, "${half.damageMin} bis ${half.damageMax}")
        assertEquals(4_400, half.fight.lossMax, "ein verlorener Kampf kostet den ganzen Marsch")
        // What is left of it counts, but damage is always a part of the whole.
        val rest = rules.bossForecast(army, Bonuses.NONE, boss.copy(count = boss.count / 4), boss.count)!!
        assertEquals(FightRating.SUPERIOR, rest.fight.rating)
        assertEquals(0.25, rest.damageMax, 1e-3)
        assertNull(rules.bossForecast(emptyList(), Bonuses.NONE, boss, boss.count))
    }

    // ---------------------------------------------------------------- Loot

    @Test
    fun allOfTheDamageIsWorthTenGroupsAndTenHours() {
        val group = rules.zombieReward(20)
        val all = rules.bossLoot(20, 1.0)
        assertEquals(group.value.scaled(10.0), all.value)
        assertEquals(mapOf(ItemId.SPEED_60M to 10), rules.packSpeedups(all.speedupMinutes))
        assertEquals(group.heroXp * 10, all.heroXp)
    }

    @Test
    fun aPartOfTheDamageIsWorthThatPart() {
        val group = rules.zombieReward(20)
        val part = rules.bossLoot(20, 0.301)
        assertEquals(group.value.scaled(3.01), part.value)
        assertEquals(mapOf(ItemId.SPEED_60M to 3), rules.packSpeedups(part.speedupMinutes), "180 Minuten")
        assertEquals(mapOf(ItemId.SPEED_60M to 1, ItemId.SPEED_15M to 2, ItemId.SPEED_5M to 1, ItemId.SPEED_1M to 3), rules.packSpeedups(rules.bossLoot(20, 98.4 / 600).speedupMinutes))
        val nothing = rules.bossLoot(20, 0.0)
        assertEquals(Triple(Cost.ZERO, 0L, 0L), Triple(nothing.value, nothing.speedupMinutes, nothing.heroXp))
    }

    // ---------------------------------------------------------------- Balance file

    @Test
    fun theValidatorKnowsTheBoss() {
        assertEquals(emptyList(), balance.validate())
        val b = balance.boss
        listOf(
            b.copy(daysPerWeek = 8), b.copy(fromHour = 21), b.copy(toHour = 24), b.copy(durationMin = 0), b.copy(zone = 4), b.copy(minShare = 0.0), b.copy(maxShare = 0.5),
            b.copy(lootGroups = -1.0), b.copy(speedupMinutes = -1), b.copy(lastHit = emptyList()), b.copy(trophyMinShare = 1.5),
        ).forEach { assertTrue(balance.copy(boss = it).validate().isNotEmpty(), "$it") }
    }
}
