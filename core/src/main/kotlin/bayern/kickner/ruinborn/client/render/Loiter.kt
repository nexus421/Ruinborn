package bayern.kickner.ruinborn.client.render

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

/**
 * Somebody who stands around: looks one way for a few seconds and then turns to another one. The seed makes everybody different, so no two groups on
 * the map turn at the same moment.
 */
object Loiter {
    /** One look and one turn, in seconds. */
    private const val ROUND = 7.5f

    /** Degrees per second. */
    private const val SPEED = 95f

    /** Where [seed] looks at [time]. At rest it is always one of the four main headings. */
    fun yaw(seed: Int, time: Float): Float {
        val t = time / ROUND + chance(seed) * 64f
        val round = floor(t).toInt()
        val from = rest(seed, round - 1)
        val way = Yaw.between(from, rest(seed, round))
        if (way == 0f) return from
        val length = abs(way) / SPEED / ROUND
        val start = chance(seed + 7, round) * (1f - length)
        // Half around works in both directions.
        val sign = if (abs(way) > 179f && chance(seed + 11, round) < 0.5f) -1f else 1f
        return Yaw.norm(from + way * sign * smooth((t - round - start) / length))
    }

    private fun rest(seed: Int, round: Int) = (chance(seed, round) * 4).toInt() * 90f

    /** Slow swaying of somebody who stands, in degrees around the feet. Fills the time between two pictures. */
    fun sway(seed: Int, time: Float): Float = 0.9f * sin(time * 1.15f + chance(seed) * 6.28f) + 0.4f * sin(time * 2.3f + chance(seed + 3) * 6.28f)

    /** Breathing: how much higher than usual the figure is, 1 = nothing. */
    fun breath(seed: Int, time: Float): Float = 1f + 0.008f * sin(time * 1.9f + chance(seed + 5) * 6.28f)
}
