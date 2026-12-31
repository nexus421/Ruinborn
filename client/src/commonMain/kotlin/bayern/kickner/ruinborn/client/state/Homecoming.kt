package bayern.kickner.ruinborn.client.state

import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import bayern.kickner.ruinborn.shared.rules.Rules

/** At [at] (time of the server) these are at home again: [marches] with troops, and [scouts]. */
data class Homecoming(val at: Long, val marches: Int, val scouts: Int)

/** Whoever comes home so soon after the first shares one message with him. */
private const val TOGETHER_MS = 60_000L

/**
 * When the own marches will be home, as far as the app knows today (E-172). It computes with the same formulas as the server. What happens until then it
 * cannot know: a lost fight for a field, a faster way home without the slowest units. Whoever stays somewhere (garrisons, reinforcements, rallies) does
 * not count before he is on his way back.
 */
fun homecomings(player: PlayerState, map: MapData, rules: Rules, now: Long): List<Homecoming> {
    val times = player.marches.mapNotNull { m -> player.homeAt(m, map, rules)?.takeIf { it > now }?.let { it to m } }.sortedBy { it.first }
    val groups = mutableListOf<MutableList<Pair<Long, MarchDto>>>()
    times.forEach { t -> groups.lastOrNull()?.takeIf { t.first - it.first().first <= TOGETHER_MS }?.add(t) ?: groups.add(mutableListOf(t)) }
    return groups.map { g -> g.count { it.second.kind == MarchKind.SCOUT }.let { scouts -> Homecoming(g.last().first, g.size - scouts, scouts) } }
}

/** `null` if nobody knows, or if he stays where he is. */
private fun PlayerState.homeAt(m: MarchDto, map: MapData, rules: Rules): Long? {
    if (m.state == MarchState.RETURNING) return m.arriveAt
    if (m.kind != MarchKind.ATTACK && m.kind != MarchKind.GATHER && m.kind != MarchKind.SCOUT) return null
    val bonus = allBonuses(rules) + (heroes.firstOrNull { it.hero == m.heroId }?.let { Bonuses.hero(rules.balance, it.hero, it.level) } ?: Bonuses.NONE)
    val troops = m.troops.orEmpty().filter { it.count > 0 }
    val pace = if (m.kind == MarchKind.SCOUT) rules.balance.scouting.secPerTile else if (troops.isEmpty()) return null else rules.slowestSecPerTile(troops)
    val back = rules.homeTimeMs(rules.distance(m.toX, m.toY, base.x, base.y), pace, bonus[BonusKind.MARCH_SPEED])
    if (m.state == MarchState.GATHERING) return m.gatherEndAt?.plus(back)
    if (m.state != MarchState.OUTBOUND) return null
    val target = map.byTile[m.toX to m.toY]
    return when (target?.kind) {
        // The winner stays there as a garrison.
        MapObjectKind.OUTPOST -> null
        MapObjectKind.FIELD -> {
            val rate = rules.gatherRatePerHour(target.level, target.resType ?: return null, bonus[BonusKind.GATHER_SPEED] + map.gatherBonus(rules, target, alliance?.id))
            val amount = minOf(rules.load(troops, bonus[BonusKind.LOAD]), target.amount ?: 0)
            m.arriveAt + (amount / rate * MS_PER_HOUR).toLong() + back
        }
        else -> m.arriveAt + back
    }
}
