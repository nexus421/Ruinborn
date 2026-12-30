package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.UnitAction
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import kotlin.math.floor

/** One figure of a fight at a moment. [time] = since its action began, in seconds. [fade] 1 = there, 0 = gone. */
class Fighter(val unit: UnitSprite, val action: UnitAction, val yaw: Float, val x: Float, val y: Float, val time: Float, val fade: Float = 1f)

/** Dark stain on the ground, [size] 1 = fully spread, [fade] as in [Fighter]. */
class Stain(val x: Float, val y: Float, val size: Float, val fade: Float, val kind: Int)

/** Somebody of a march: [back] tiles closer to its home than the first one, and [aside] of him. [falls] = to which side he goes down. */
class InLine(val back: Float, val aside: Float, val falls: Float)

/**
 * One to four figures for a march, up to nine for a rally: rows of three, one behind the other. The same for walking and for fighting, so nobody
 * jumps in between.
 */
val FORMATION = listOf(
    InLine(0f, 0f, 0f), InLine(0.1f, 0.36f, 1f), InLine(0.06f, -0.36f, -1f),
    InLine(0.56f, 0.16f, 0.6f), InLine(0.60f, -0.26f, -1f), InLine(0.63f, 0.56f, 1f),
    InLine(1.08f, 0f, 0f), InLine(1.14f, 0.38f, 1f), InLine(1.12f, -0.38f, -1f),
)

/** How many figures a march of [troops] units has. */
fun figuresOf(troops: Int): Int = 1 + listOf(20, 200, 2_000).count { troops > it }

/**
 * A battle on the map and what is left of it (concept section 12). The server decides everything at once, this shows it as a small scene of four
 * seconds: both sides fight, those who lose fall one after the other. They lie there for a while, then only smoke is left.
 *
 * ([x], [y]) = the middle of the target. The attackers stand at ([ax], [ay]) and came from the direction [yaw]. All times in seconds since the start.
 */
class Battlefield(
    val x: Float, val y: Float, val ax: Float, val ay: Float, val yaw: Float,
    private val attacker: UnitSprite, private val attackers: Int, private val defenders: List<GroupMember>,
    /** How many of the attackers fall, and whether the defenders do. */
    private val attackersFall: Int, private val defendersFall: Boolean, private val seed: Int,
    /** Whether those who are left have no place on the map after the fight: they go inside, or work there from now on. They fade away. */
    private val attackersGo: Boolean = false, private val defendersGo: Boolean = false,
) {
    /** Whether they still fight. Kept up to date by whoever draws it. */
    var running = true

    /** Everybody who fights or lies there at [t]. Whoever is left belongs to the map again after [FIGHT]. */
    fun fighters(t: Float, dead: Boolean): List<Fighter> = buildList {
        repeat(attackers) { i ->
            val m = FORMATION[i % FORMATION.size]
            // They look at the target: the way home is behind them.
            val px = ax + Yaw.x(yaw) * m.back + Yaw.x(yaw + 90f) * m.aside
            val py = ay + Yaw.y(yaw) * m.back + Yaw.y(yaw + 90f) * m.aside
            side(attacker, px, py, Yaw.norm(yaw + 180f), i, attackersFall, t, dead, away = -m.falls)?.let(::add)
        }
        val lunge = lunge(defenders, yaw, t)
        // Everybody goes down away from the middle of the group.
        val middle = defenders.sumOf { aside(it).toDouble() }.toFloat() / defenders.size.coerceAtLeast(1)
        defenders.forEachIndexed { i, z ->
            side(z.unit, x + z.dx + Yaw.x(yaw) * lunge, y + z.dy + Yaw.y(yaw) * lunge, yaw, attackers + i, if (defendersFall) Int.MAX_VALUE else 0, t, dead, away = (aside(z) - middle) * 2f)?.let(::add)
        }
    }

    private fun aside(z: GroupMember) = z.dx * Yaw.x(yaw + 90f) + z.dy * Yaw.y(yaw + 90f)

    /** One figure. [falling] = how many of its side fall, the first ones of the list. [away]: to which side it goes down, so nobody lies on the others. */
    private fun side(unit: UnitSprite, px: Float, py: Float, look: Float, i: Int, falling: Int, t: Float, dead: Boolean, away: Float): Fighter? {
        val own = if (i < attackers) i else i - attackers
        if (own >= falling) {
            val there = if (t < FIGHT) 1f else if (if (i < attackers) attackersGo else defendersGo) 1f - smooth((t - FIGHT) / GONE) else 0f
            return if (there > 0f) Fighter(unit, UnitAction.ATTACK, look, px, py, attackTime(unit, i, t), there) else null
        }
        val fall = fallsAt(i)
        if (t < fall) return Fighter(unit, UnitAction.ATTACK, look, px, py, attackTime(unit, i, t))
        val since = t - fall
        // Without the dead they are gone as soon as they are on the ground.
        val fade = if (dead) 1f - smooth((t - LIE_UNTIL + FADE) / FADE) else 1f - smooth((since - DOWN) / 0.4f)
        if (fade <= 0f) return null
        val aside = away.coerceIn(-1f, 1f) * 0.3f * smooth(since / DOWN)
        return Fighter(unit, UnitAction.DIE, look, px + Yaw.x(look + 90f) * aside, py + Yaw.y(look + 90f) * aside, since, fade)
    }

    /** Below everybody who lies there. */
    fun stains(t: Float): List<Stain> = buildList {
        fun stain(i: Int, unit: UnitSprite, px: Float, py: Float, look: Float) {
            val since = t - fallsAt(i) - DOWN * 0.7f
            val fade = smooth(since / 0.3f) * (1f - smooth((t - STAIN_UNTIL + FADE) / FADE))
            // They fall on their back, the stain is where the chest lies.
            if (fade > 0f) add(Stain(px - Yaw.x(look) * 0.2f, py - Yaw.y(look) * 0.2f, (0.35f + 0.65f * smooth(since / 2.5f)) * if (unit.high > 60f) 1.5f else 1f, fade, (chance(seed, i + 20) * STAINS).toInt()))
        }
        fighters(LIE_UNTIL - FADE, dead = true).forEachIndexed { k, f -> stain(if (attackersFall > 0) k else attackers + k, f.unit, f.x, f.y, f.yaw) }
    }

    private fun fallsAt(i: Int): Float {
        val (own, count) = if (i < attackers) i to attackersFall.coerceAtMost(attackers) else i - attackers to defenders.size
        return FIRST_FALL + (LAST_FALL - FIRST_FALL) * (own + 0.2f + 0.6f * chance(seed, i)) / count.coerceAtLeast(1)
    }

    /** Soldiers fire in bursts, in between they only aim. Everybody else fights on and on. */
    private fun attackTime(unit: UnitSprite, i: Int, t: Float): Float {
        if (unit != UnitSprite.SOLDIER) return t + chance(seed, i) * 0.7f
        val burst = t / BURST + chance(seed, i)
        val inside = burst - floor(burst)
        return if (inside < 0.55f) inside * BURST else 0f
    }

    companion object {
        const val FIGHT = 4f
        const val LIE_UNTIL = 12f
        const val STAIN_UNTIL = 16f
        const val SMOKE_UNTIL = 60f
        const val STAINS = 3

        /** So long whoever has nothing more to do there takes to vanish, and whoever comes instead to appear. */
        const val GONE = 0.6f
        private const val FIRST_FALL = 1.1f
        private const val LAST_FALL = 3.5f
        private const val FADE = 2f

        /** Until somebody lies on the ground. */
        private const val DOWN = 0.6f
        private const val BURST = 0.9f

        /** How far the defenders run towards the attackers at most, and how close they get to the line from the target to them, in tiles. */
        private const val LUNGE = 0.34f
        private const val REACH = 0.48f

        /** The way a [group] has run towards attackers in the direction [yaw], all of them together, and back again if they have won. */
        fun lunge(group: List<GroupMember>, yaw: Float, t: Float): Float {
            val far = (REACH - (group.maxOfOrNull { it.dx * Yaw.x(yaw) + it.dy * Yaw.y(yaw) } ?: 0f)).coerceIn(0f, LUNGE)
            return far * smooth(t / 0.9f) * (1f - smooth((t - FIGHT) / 1.2f))
        }

        /** Strength of the smoke over the place, 0 to 1. */
        fun smoke(t: Float): Float = smooth((t - 1f) / 2f) * (1f - smooth((t - SMOKE_UNTIL + 25f) / 25f))
    }
}
