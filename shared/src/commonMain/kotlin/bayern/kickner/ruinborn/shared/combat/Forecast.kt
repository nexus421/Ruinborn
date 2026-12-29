package bayern.kickner.ruinborn.shared.combat

import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.FightRating
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.normalized
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.MonsterStats
import bayern.kickner.ruinborn.shared.rules.Rules
import bayern.kickner.ruinborn.shared.rules.floorSafe

/**
 * Troops of one owner as stacks with effective values. Used by the server for real battles and by the client for the
 * forecast, so both always calculate the same. IDs start at [firstId].
 */
fun Rules.troopStacks(
    troops: List<TroopCount>, bonuses: Bonuses, vsMonsters: Boolean, wallBonus: Double = 0.0, firstId: Int = 1, ownerId: Long = 0,
): List<CombatStack> = troops.normalized().mapIndexed { i, t ->
    val s = unitStats(t.type, t.tier)
    val atkBonus = bonuses[BonusKind.atk(t.type)] + if (vsMonsters) bonuses[BonusKind.ZOMBIE_ATK] else 0.0
    CombatStack(firstId + i, ownerId, t.type, t.tier, t.count, s.atk * (1 + atkBonus), s.def * (1 + bonuses[BonusKind.def(t.type)] + wallBonus), s.hp)
}

/** A monster group is a single stack without a type. */
fun monsterStack(id: Int, level: Int, m: MonsterStats) = CombatStack(id, 0, null, level, m.count, m.atk, m.def, m.hp)

/** Expected result of an attack on zombies: rough rating and range of own units that end up in the hospital (E-64, E-126). */
data class FightForecast(val rating: FightRating, val lossMin: Int, val lossMax: Int)

/**
 * Forecast for an attack on zombies of [level]. Zombies have fixed values, so only the luck of both sides is open: the best
 * and the worst case give the range. There is no forecast against players, they can change their troops at any time.
 */
fun Rules.zombieForecast(troops: List<TroopCount>, bonuses: Bonuses, level: Int): FightForecast? = forecast(troops, bonuses, level, zombie(level))

/** The same for the zombies that guard an outpost, they are as strong as a nest of [level] (E-93). */
fun Rules.guardForecast(troops: List<TroopCount>, bonuses: Bonuses, level: Int): FightForecast? = forecast(troops, bonuses, level, nest(level))

/** Expected result of an attack on the boss. Whatever is left of it stays weakened, so [damageMin] and [damageMax] count too: shares of all it had (E-124). */
class BossForecast(val fight: FightForecast, val damageMin: Double, val damageMax: Double)

/** Forecast for an attack on what is left of the boss. */
fun Rules.bossForecast(troops: List<TroopCount>, bonuses: Bonuses, left: MonsterStats, unitsAtStart: Int): BossForecast? {
    var damage = 0.0 to 0.0
    val fight = forecast(troops, bonuses, 0, left) { worst, best -> damage = worst.toDouble() / unitsAtStart to best.toDouble() / unitsAtStart } ?: return null
    return BossForecast(fight, damage.first, damage.second)
}

private fun Rules.forecast(
    troops: List<TroopCount>, bonuses: Bonuses, level: Int, zombies: MonsterStats, kills: (worst: Int, best: Int) -> Unit = { _, _ -> },
): FightForecast? {
    val own = troopStacks(troops, bonuses, vsMonsters = true)
    val units = own.sumOf { it.count }
    if (units == 0) return null
    val enemy = listOf(monsterStack(0, level, zombies))
    val cfg = balance.combat
    val best = simulateCombat(own, enemy, cfg, 1 + cfg.luck, 1 - cfg.luck)
    val worst = simulateCombat(own, enemy, cfg, 1 - cfg.luck, 1 + cfg.luck)
    kills(worst.lossOf(0), best.lossOf(0))
    fun ownLoss(r: CombatResult): Int {
        val share = hospitalShare(own.sumOf { r.lossOf(it.id) }, units)
        return own.sumOf { floorSafe(r.lossOf(it.id) * share).toInt() }
    }
    val rating = when {
        worst.attackerWon -> if (ownLoss(worst) <= units * cfg.rating.superiorLossShare) FightRating.SUPERIOR else FightRating.GOOD
        best.attackerWon -> FightRating.CLOSE
        best.lossOf(0) < zombies.count * cfg.rating.hopelessKillShare -> FightRating.HOPELESS
        else -> FightRating.BAD
    }
    return FightForecast(rating, minOf(ownLoss(best), ownLoss(worst)), maxOf(ownLoss(best), ownLoss(worst)))
}
