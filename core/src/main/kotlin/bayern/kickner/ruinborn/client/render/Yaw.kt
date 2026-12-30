package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.Dir
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Where somebody looks, in degrees: 0 = to the lower right on the screen (world +x, [Dir.SE]), 90 = to the lower left (world +y, [Dir.SW]).
 * The same angle as `yaw` in `tools/sprites`.
 */
object Yaw {
    /** Number of headings a figure can have pictures for. */
    const val HEADINGS = 16
    private const val STEP = 360f / HEADINGS

    /** From 0 to 360. */
    fun norm(yaw: Float): Float = ((yaw % 360f) + 360f) % 360f

    /** The short way from one angle to the other, -180 to 180. */
    fun between(from: Float, to: Float): Float = norm(to - from + 180f) - 180f

    /** The part [share] (0 to 1) of the short way from [from] to [to]. */
    fun turn(from: Float, to: Float, share: Float): Float = norm(from + between(from, to) * share)

    /** Of a movement in tiles. */
    fun of(dx: Float, dy: Float): Float = norm(atan2(dy, dx) * 180f / PI.toFloat())

    fun x(yaw: Float): Float = cos(yaw * PI.toFloat() / 180f)
    fun y(yaw: Float): Float = sin(yaw * PI.toFloat() / 180f)

    /** Closest of [count] headings (4, 8 or 16) around the circle, counted in sixteenths. */
    fun heading(yaw: Float, count: Int = HEADINGS): Int = (norm(yaw) / (360f / count)).roundToInt() % count * (HEADINGS / count)

    fun dir(yaw: Float): Dir = Dir.entries[heading(yaw, 4) / 4]

    fun of(dir: Dir): Float = dir.ordinal * 90f

    /** Whether [yaw] is exactly one of [count] headings. */
    fun isHeading(yaw: Float, count: Int): Boolean = abs(between(heading(yaw, count) * STEP, yaw)) < 0.01f
}

/** Smooth start and end, 0 to 1. */
fun smooth(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** A number between 0 and 1 that always is the same for the same input and looks random. */
fun chance(a: Int, b: Int = 0): Float {
    var h = a * -0x61c88647 + b * 0x5bd1e995
    h = h xor (h ushr 15)
    h *= -0x7a143589
    h = h xor (h ushr 13)
    h *= -0x3d4d51cb
    h = h xor (h ushr 16)
    return (h ushr 8) / 16_777_216f
}
