package bayern.kickner.ruinborn.shared.combat

import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.rules.MonsterStats
import bayern.kickner.ruinborn.shared.rules.Rules
import bayern.kickner.ruinborn.shared.rules.floorSafe
import kotlin.math.max

/** The biggest army that fits into a march of [size] units: highest tier first. */
fun strongestArmy(available: List<TroopCount>, size: Long): List<TroopCount> {
    var left = size
    return available.filter { it.count > 0 }.sortedByDescending { it.tier }.mapNotNull { t ->
        val n = minOf(left, t.count.toLong()).toInt()
        left -= n
        t.copy(count = n).takeIf { n > 0 }
    }
}

/**
 * Monsters that fight like the whole army [stacks], with [share] of its units (E-124). Attack and hit points are the average per unit. The
 * defense lets through as much damage as the army does: enemies split their damage by hit points, so those are the weights.
 */
fun Rules.mirrorOf(stacks: List<CombatStack>, share: Double): MonsterStats {
    val constant = balance.combat.defenseConstant
    val units = stacks.sumOf { it.count }
    val hp = stacks.sumOf { it.count * it.hp }
    val through = stacks.sumOf { it.count * it.hp / hp * constant / (constant + it.def) }
    return MonsterStats(max(1, floorSafe(units * share).toInt()), stacks.sumOf { it.count * it.atk } / units, constant / through - constant, hp / units)
}

/** What an army is worth in battle. Two armies with the same value are an even match, and twice the units are worth four times as much. */
fun Rules.fightingValue(stacks: List<CombatStack>): Double {
    if (stacks.sumOf { it.count } == 0) return 0.0
    val m = mirrorOf(stacks, 1.0)
    return m.count * m.atk * m.count * m.hp * (balance.combat.defenseConstant + m.def)
}
