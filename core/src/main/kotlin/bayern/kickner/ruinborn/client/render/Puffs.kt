package bayern.kickner.ruinborn.client.render

import kotlin.math.floor
import kotlin.math.sin

/** What a column of soft puffs looks like. Sizes in units of the screen, colors from 0 to 1. */
enum class Smoke(val count: Int, val life: Float, val rise: Float, val drift: Float, val from: Float, val to: Float, val alpha: Float, val gray: Float) {
    /** From a chimney. */
    CHIMNEY(9, 6.5f, 78f, 40f, 11f, 50f, 0.50f, 0.74f),
    STEAM(8, 6.5f, 66f, 28f, 18f, 68f, 0.42f, 0.95f),

    /** From a fire or a wreck that burns. */
    FIRE(10, 5.5f, 96f, 42f, 15f, 62f, 0.62f, 0.13f),

    /** What is left of a fight or a wreck that went out long ago. */
    THREAD(8, 6.5f, 74f, 32f, 7f, 34f, 0.38f, 0.60f),

    /** Behind wheels. */
    DUST(7, 1.6f, 8f, 6f, 9f, 28f, 0.34f, 0.68f),
}

/**
 * Smoke as a few soft pictures that rise, grow, drift away with the wind and fade. Computed from the time alone: nothing to update, nothing that
 * could pile up, and after a break it looks as if it had never stopped.
 */
object Puffs {
    const val KINDS = 4

    /** Calls [draw] for every puff over the point (0, 0): place in units, size, how dense it is, rotation in degrees and which picture. Oldest first. */
    inline fun each(smoke: Smoke, seed: Int, time: Float, draw: (x: Float, y: Float, size: Float, alpha: Float, turn: Float, kind: Int) -> Unit) {
        val start = time / smoke.life + chance(seed) * 16f
        // The oldest and largest puff lies behind the young ones.
        for (k in smoke.count - 1 downTo 0) {
            val t = start * smoke.count - k
            val born = floor(t)
            val age = (t - born + k) / smoke.count
            val id = born.toInt()
            val alpha = smoke.alpha * smooth(age / 0.05f) * (1f - smooth((age - 0.35f) / 0.65f))
            if (alpha < 0.004f) continue
            // It is fast at first and slows down, the wind takes it along more and more.
            val up = smoke.rise * (1.45f * age - 0.45f * age * age)
            val side = smoke.drift * (0.25f * age + 0.75f * age * age) + (chance(seed, id) - 0.5f) * smoke.to * 0.24f * age + 1.6f * sin(time * 0.7f + id * 1.3f) * age
            draw(side, up, smoke.from + (smoke.to - smoke.from) * (1f - (1f - age) * (1f - age)), alpha, chance(seed + 1, id) * 360f + age * 40f * (chance(seed + 2, id) - 0.5f), (chance(seed + 3, id) * KINDS).toInt())
        }
    }
}
