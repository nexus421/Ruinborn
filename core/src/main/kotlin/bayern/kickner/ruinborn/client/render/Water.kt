package bayern.kickner.ruinborn.client.render

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A bit of water on the map: its middle, half its length and half its width in tiles, where the length points to, and the way the water makes there
 * in tiles per second, 0 = it stands. Written by `:tools:paintScenery` into `assets/world/water.txt`.
 */
class Water(val x: Float, val y: Float, private val long: Float, private val wide: Float, private val yaw: Float, private val flow: Float) {
    /** How much light lies on it at once. */
    val count = (sqrt(long * wide) * 14f).toInt().coerceIn(1, 14)

    /** Calls [draw] for every spot of light at the moment [time]: place in tiles and strength, 0 to 1. It fades in, drifts along and fades out. */
    inline fun each(time: Float, draw: (x: Float, y: Float, strength: Float) -> Unit) {
        for (i in 0 until count) {
            val t = time / LIFE + chance(seed, i) * 7f
            val round = floor(t).toInt()
            val age = t - round
            draw(placeX(i, round, age), placeY(i, round, age), sin(age * PI.toFloat()).pow(1.6f))
        }
    }

    val seed get() = (x * 100).toInt() * 31 + (y * 100).toInt()

    fun placeX(i: Int, round: Int, age: Float) = x + along(i, round, age) * Yaw.x(yaw) + aside(i, round) * Yaw.x(yaw + 90f)
    fun placeY(i: Int, round: Int, age: Float) = y + along(i, round, age) * Yaw.y(yaw) + aside(i, round) * Yaw.y(yaw + 90f)

    /** Evenly spread over an ellipse. */
    private fun along(i: Int, round: Int, age: Float) =
        long * 0.9f * sqrt(chance(seed + i, round)) * cos(chance(seed - i, round) * 2 * PI.toFloat()) + (age - 0.5f) * (if (flow > 0f) flow * LIFE else DRIFT * (chance(i, round) - 0.5f))

    private fun aside(i: Int, round: Int) = wide * 0.9f * sqrt(chance(seed + i, round)) * sin(chance(seed - i, round) * 2 * PI.toFloat())

    /** Whether the point (px, py) lies in it. */
    fun covers(px: Float, py: Float): Boolean {
        val a = ((px - x) * Yaw.x(yaw) + (py - y) * Yaw.y(yaw)) / long
        val b = ((px - x) * Yaw.x(yaw + 90f) + (py - y) * Yaw.y(yaw + 90f)) / wide
        return a * a + b * b < 1f
    }

    companion object {
        const val LIFE = 2.6f

        /** Way of a spot on standing water, in tiles. */
        const val DRIFT = 0.12f

        fun read(text: String): List<Water> = text.lines().filter { it.isNotBlank() }.map { line ->
            val v = line.split(' ').map { it.toFloat() }
            Water(v[0], v[1], v[2], v[3], v[4], v[5])
        }
    }
}
