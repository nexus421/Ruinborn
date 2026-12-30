package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.model.MarchState
import kotlin.math.max

/**
 * Which places of the [FORMATION] the figures of every march take. Whoever falls leaves a gap: those who walk home start where they have stood, so
 * nobody appears out of nothing or stands on the fallen. The marches of a rally have the same way at the same time and are drawn as one group.
 */
class Ranks {
    private val places = HashMap<Long, IntRange>()

    /** Figures of the whole group a march attacks with. */
    private val strength = HashMap<Long, Int>()

    /** Where a march has come from. A rally leaves the base of its leader, but everybody returns to his own. */
    private val origins = HashMap<Long, Pair<Int, Int>>()

    /** Before anything is drawn. [fighting] = marches of the battles that are still shown, they may already be gone. */
    fun update(marches: List<MarchDto>, fighting: Set<Long> = emptySet()) {
        val ids = marches.mapTo(HashSet()) { it.id }
        places.keys.retainAll(ids)
        strength.keys.retainAll(ids + fighting)
        origins.keys.retainAll(ids + fighting)
        marches.filter { it.state == MarchState.OUTBOUND }.groupBy { listOf(it.fromX, it.fromY, it.toX, it.toY, it.arriveAt) }.values.forEach { group ->
            val n = max(figuresOf(group.sumOf { it.troopCount }), group.size).coerceAtMost(FORMATION.size)
            group.forEachIndexed { i, m ->
                strength[m.id] = n
                origins[m.id] = m.fromX to m.fromY
                places[m.id] = if (i == 0) 0 until n else IntRange.EMPTY
            }
        }
    }

    /** The tile the first known one of these marches has come from. */
    fun origin(ids: List<Long>): Pair<Int, Int>? = ids.firstNotNullOfOrNull { origins[it] }

    fun of(m: MarchDto): IntRange = places.getOrPut(m.id) { 0 until figuresOf(m.troopCount) }

    /** How many figures attack in a battle of the marches [ids], and how many of them fall. [home] = those of them that are already on their way back. */
    fun battle(ids: List<Long>, home: List<MarchDto>, won: Boolean): Pair<Int, Int> {
        val left = home.sumOf { figuresOf(it.troopCount) }
        val all = ids.firstNotNullOfOrNull { strength[it] } ?: if (home.isEmpty()) 3 else (left + if (won) 0 else 1).coerceIn(1, FORMATION.size)
        val fallen = when {
            won -> 0
            home.isEmpty() -> all
            else -> all - left.coerceIn(1, max(1, all - 1))
        }
        home.forEachIndexed { i, m ->
            val first = (fallen + i).coerceAtMost(FORMATION.lastIndex)
            places[m.id] = if (i == home.lastIndex) first until max(all, first + 1) else first..first
        }
        return all to fallen
    }
}
