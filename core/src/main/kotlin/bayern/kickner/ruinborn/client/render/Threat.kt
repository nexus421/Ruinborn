package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.shared.combat.strongestArmy
import bayern.kickner.ruinborn.shared.combat.zombieForecast
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.model.FightRating
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.normalized
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.Rules
import com.badlogic.gdx.graphics.Color

/** Fills a march of [size] units with the highest tiers first. */
fun strongest(available: List<TroopCount>, size: Long): List<TroopCount> = strongestArmy(available, size)

/**
 * The smallest army for which [enough] holds, chosen like [strongest], or `null` if not even the biggest one is enough. More of the same
 * troops never makes a fight worse, so it can halve its way to the limit.
 */
fun recommended(available: List<TroopCount>, size: Long, enough: (List<TroopCount>) -> Boolean): List<TroopCount>? {
    val most = strongest(available, size).sumOf { it.count.toLong() }
    if (most == 0L || enough(strongest(available, most)).not()) return null
    return strongest(available, smallest(1, most) { enough(strongest(available, it)) })
}

/**
 * As few units as carry everything, the lowest tiers first, so that the strong ones stay free (E-166). Only if the march would get too big, those who
 * carry the most take the place of the weakest, as few of them as possible. `null` if even [greatestLoad] is not enough.
 */
fun recommendedLoad(available: List<TroopCount>, size: Long, loadOf: (TroopCount) -> Double, enough: (List<TroopCount>) -> Boolean): List<TroopCount>? {
    val weakest = available.sortedWith(compareBy<TroopCount> { it.tier }.thenByDescending(loadOf))
    val most = minOf(size, available.sumOf { it.count.toLong() })
    if (most == 0L || enough(greatestLoad(available, most, loadOf)).not()) return null
    if (enough(weakest.first(most))) return weakest.first(smallest(1, most) { enough(weakest.first(it)) })
    fun mixed(strong: Long): List<TroopCount> {
        val carriers = greatestLoad(available, strong, loadOf)
        val rest = weakest.map { t -> t.copy(count = t.count - (carriers.firstOrNull { it.type == t.type && it.tier == t.tier }?.count ?: 0)) }
        return (carriers + rest.first(most - strong)).normalized()
    }
    return mixed(smallest(1, most) { enough(mixed(it)) })
}

/** The march of at most [size] units that carries the most. */
fun greatestLoad(available: List<TroopCount>, size: Long, loadOf: (TroopCount) -> Double): List<TroopCount> = available.sortedByDescending(loadOf).first(size)

/** The first [units] of these troops. */
private fun List<TroopCount>.first(units: Long): List<TroopCount> {
    var left = units
    return mapNotNull { t -> minOf(left, t.count.toLong()).toInt().takeIf { it > 0 }?.let { n -> left -= n; t.copy(count = n) } }
}

/** The smallest number from [from] to [to] for which [fits] holds. It holds for [to] and for everything above the smallest. */
private fun smallest(from: Long, to: Long, fits: (Long) -> Boolean): Long {
    var low = from
    var high = to
    while (low < high) {
        val middle = (low + high) / 2
        if (fits(middle)) high = middle else low = middle + 1
    }
    return high
}

/** All healthy troops of the player, at home and on the way. */
fun PlayerState.healthyTroops(): List<TroopCount> =
    (troops.map { TroopCount(it.type, it.tier, it.home) } + marches.flatMap { it.troops.orEmpty() }).normalized()

fun FightRating?.color(): Color = when (this) {
    FightRating.SUPERIOR, FightRating.GOOD -> EASY
    FightRating.CLOSE -> CLOSE
    FightRating.BAD -> HARD
    FightRating.HOPELESS, null -> HOPELESS
}

private val EASY = Color(0.44f, 0.79f, 0.38f, 1f)
private val CLOSE = Color(0.91f, 0.78f, 0.29f, 1f)
private val HARD = Color(0.91f, 0.56f, 0.29f, 1f)
private val HOPELESS = Color(0.89f, 0.31f, 0.24f, 1f)

/** How hard each zombie level is for the strongest march the player has (E-64). Remembered until troops or bonuses change. */
class ThreatLevels {
    private var key: Any? = null
    private var march: List<TroopCount> = emptyList()
    private var bonuses: Bonuses = Bonuses.NONE
    private val ratings = HashMap<Int, FightRating?>()

    fun update(p: PlayerState, rules: Rules, bonuses: Bonuses) {
        val next = Triple(p.healthyTroops(), p.limits.marchSize, bonuses.toMap())
        if (next == key) return
        key = next
        march = strongest(next.first, next.second)
        this.bonuses = bonuses
        ratings.clear()
    }

    /** `null` without any troops. */
    fun of(level: Int, rules: Rules): FightRating? {
        // Not getOrPut: it would calculate again for every zombie in every frame as long as there are no troops.
        if (level !in ratings) ratings[level] = rules.zombieForecast(march, bonuses, level)?.rating
        return ratings[level]
    }
}
