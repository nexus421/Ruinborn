package bayern.kickner.ruinborn.client.render

import kotlin.math.abs

/** Somebody on the way through the gate: [way] tiles before (positive) or behind it, with [speed] tiles per second. [half] = half his length. */
class Passer(val way: Float, val speed: Float, val half: Float)

/**
 * The gate of the base is closed and opens for everybody of the own people. How far it is open only depends on where they are, so it never gets
 * stuck and never closes on anybody.
 */
object Gate {
    /** So long it takes to open or to close, in seconds. */
    const val TIME = 1.5f

    /** Free space between somebody and the leaves when they start to move, in tiles. The leaves turn inwards and need [REACH]. */
    private const val CLEAR = 0.3f
    private const val REACH = 0.95f

    /** 0 = closed, 1 = open. */
    fun open(passers: List<Passer>): Float = passers.maxOfOrNull(::open) ?: 0f

    private fun open(p: Passer): Float {
        // Whoever is inside must not be hit by the leaves, so they have to be out of the way earlier.
        val near = p.half + CLEAR + if (p.way > 0f) REACH else 0f
        val left = (abs(p.way) - near) / p.speed.coerceAtLeast(0.05f)
        return smooth(1f - left / TIME)
    }
}
