package bayern.kickner.ruinborn.client.render

import kotlin.math.floor
import kotlin.math.sin

/** A bird at a moment: place in tiles, height in units, [flap] = moment of its wings from 0 to 1, `null` while it sits. */
class Bird(val x: Float, val y: Float, val height: Float, val yaw: Float, val flap: Float?)

/** Crows on the ground around ([x], [y]). They fly up when somebody comes close, and now and then without any reason. */
class Flock(val x: Float, val y: Float, private val seed: Int) {
    private val size = 4 + (chance(seed) * 4).toInt()

    /** [near] = distance of the closest march in tiles. */
    fun birds(time: Float, near: Float): List<Bird> {
        val t = time / ROUND + chance(seed, 1) * 8f
        val trip = (t - floor(t)) * ROUND
        val alone = smooth(trip / 2.5f) * smooth((TRIP - trip) / 3.5f)
        return List(size) { i ->
            // One after the other, not all at once.
            val up = maxOf(alone, smooth((SCARED - near) / 1.1f + 0.4f * chance(seed, i + 10) - 0.2f))
            val gx = x + 0.5f * Yaw.x(i * 137f + seed) * (0.35f + 0.65f * chance(seed, i))
            val gy = y + 0.5f * Yaw.y(i * 137f + seed) * (0.35f + 0.65f * chance(seed, i))
            if (up <= 0.001f) return@List Bird(gx, gy, 0f, Yaw.norm(i * 77f + seed * 13f), null)
            val round = time * (34f + 9f * chance(seed, i + 20)) + i * 61f
            val far = 1.1f + 0.7f * chance(seed, i + 30)
            val fx = x + far * Yaw.x(round)
            val fy = y + far * Yaw.y(round)
            // It glides for a moment after some beats of its wings.
            val beat = time * 2.6f + chance(seed, i + 40) * 9f
            val glide = up > 0.95f && sin(time * 0.8f + i * 2.1f) > 0.35f
            Bird(gx + (fx - gx) * up, gy + (fy - gy) * up, up * (62f + 26f * chance(seed, i + 50) + 5f * sin(time * 0.9f + i)), Yaw.norm(round + 90f), if (glide) GLIDE else beat - floor(beat))
        }
    }

    companion object {
        /** Closer than this, in tiles, and they are in the air. */
        const val SCARED = 1.7f

        /** Moment of the wings at which they are spread out. */
        const val GLIDE = 0.25f
        private const val ROUND = 48f
        private const val TRIP = 15f
    }
}
