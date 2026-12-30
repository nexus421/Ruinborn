package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.Dir
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.render.gfx.Mark
import bayern.kickner.ruinborn.client.render.gfx.MarkKind
import kotlin.math.abs

/** Somebody who practises at a moment. [way] = how far the streak of his shot has come, 0 to 1, NaN = none. [dust] = 1 right after a hit, 0 = it has settled. */
class PracticeShot(val fires: Boolean, val way: Float, val dust: Float)

/**
 * A shooter at the range who stands at ([x], [y]) and looks to [yaw]. The pictures of the range know where their targets are ([MarkKind.TARGET]), he only
 * fires if one of them is right in front of his muzzle (E-149).
 */
class Practice(val x: Float, val y: Float, private val yaw: Float) {
    private val dx = Yaw.x(yaw)
    private val dy = Yaw.y(yaw)

    /** Tip of the rifle on the screen. */
    val muzzleX: Float = Iso.screenX(x + dx * FORWARD - dy * SIDE, y + dy * FORWARD + dx * SIDE)
    val muzzleY: Float = Iso.screenY(x + dx * FORWARD - dy * SIDE, y + dy * FORWARD + dx * SIDE) + UP

    /** Tiles from the muzzle to a point of the screen on the height of the muzzle, if it lies in the direction he looks to. */
    private fun way(tx: Float): Float = (tx - muzzleX) / Iso.screenX(dx, dy)

    fun targetX(m: Mark, plot: PlotLayout): Float = Iso.screenX(plot.cx, plot.cy) + m.x
    fun targetY(m: Mark, plot: PlotLayout): Float = Iso.screenY(plot.cx, plot.cy) + m.y

    /** Tiles from him to a target. */
    fun distance(m: Mark, plot: PlotLayout): Float = FORWARD + way(targetX(m, plot))

    /** What he hits, null = nothing there he could aim at. */
    fun target(marks: List<Mark>, plot: PlotLayout): Mark? {
        fun off(m: Mark) = abs(targetY(m, plot) - muzzleY - Iso.screenY(dx, dy) * way(targetX(m, plot)))
        return marks.filter { it.kind == MarkKind.TARGET && way(targetX(it, plot)) > 0f && off(it) < CLOSE }.minByOrNull(::off)
    }

    /** Three shots, then he takes aim again. */
    fun shot(time: Float): PracticeShot {
        val t = moment(time)
        val since = t % SHOT - FLASH
        val fires = t < SHOTS * SHOT
        val hits = (0 until SHOTS).map { it * SHOT + FLASH + FLIES }.lastOrNull { it <= t }
        return PracticeShot(fires, if (fires && since >= 0f && since < FLIES) since / FLIES else Float.NaN, if (hits == null) 0f else (1f - (t - hits) / DUST).coerceAtLeast(0f))
    }

    /** Moment in the round that belongs to [time], the pictures of the attack begin with it. Whoever stands beside him has another one. */
    fun moment(time: Float): Float = (time + y * 1.7f).mod(ROUND)

    companion object {
        fun of(x: Float, y: Float, dir: Dir) = Practice(x, y, Yaw.of(dir))

        /** The muzzle of the figure that aims: tiles in front of his feet and beside them, and units of the screen above the ground. */
        private const val FORWARD = 0.238f
        private const val SIDE = -0.022f
        private const val UP = 25.8f

        /** So far a target may lie beside the line of the barrel, in units of the screen. */
        private const val CLOSE = 4f

        /** Seconds from one round to the next, from shot to shot (as long as the pictures of the attack), until the flash, until it hits and until the dust has settled. */
        private const val ROUND = 2.6f
        private const val SHOT = 0.27f
        private const val SHOTS = 3
        private const val FLASH = 0.09f
        private const val FLIES = 0.14f
        private const val DUST = 0.5f
    }
}
