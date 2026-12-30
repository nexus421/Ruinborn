package bayern.kickner.ruinborn.tools.scenery

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/** Something that is painted into the ground outside of the wall. [ruin] = number of the picture for what is left of a house, -1 for a decoration. */
class Outdoor(val name: String, val x: Double, val y: Double, val size: Double, val ruin: Int = -1) {
    /** Nobody walks through this circle, in tiles. */
    val radius: Double
        get() = when (name) {
            "dead_tree" -> 0.16 * size
            "rock" -> 0.24 * size
            "wreck" -> 0.62
            "bush" -> 0.22 * size
            else -> 1.05
        }
}

/**
 * Dead trees, wrecks and rubble around a base. The painter draws them into the ground, and whoever strays outside walks around them. Close to the front
 * walls nothing stands, because the wall is drawn over the ground, and nothing in the way of the patrol.
 */
fun outside(layout: BaseLayout, stage: Stage, ruins: Int): List<Outdoor> {
    val r = Random(41 + stage.number)
    val kept = mutableListOf<Outdoor>()
    repeat(420) {
        val x = -9 + r.nextDouble() * 38
        val y = -9 + r.nextDouble() * 40
        val k = r.nextDouble()
        val size = r.nextDouble()
        val ruin = r.nextInt(ruins)
        val d = distance(layout.wall, x, y)
        val inFront = inside(layout.wall, x - 1.6, y) || inside(layout.wall, x, y - 1.6)
        if (d !in 0.9..8.0 || inFront || abs(x - layout.gateCenter) < 1.6 && y > layout.gateY) return@repeat
        val thing = when {
            k < 0.5 -> Outdoor("dead_tree", x, y, 1.4 + size * 0.9)
            k < 0.68 -> Outdoor("rock", x, y, 1 + size * 0.7)
            k < 0.76 -> Outdoor("wreck", x, y, 1.3)
            k < 0.82 -> Outdoor("bush", x, y, 1.2)
            k < 0.9 && d > 1.8 -> Outdoor("ruin", x, y, 1.0, ruin)
            else -> return@repeat
        }
        if (toWay(layout.patrol, x, y) < thing.radius + 0.7) return@repeat
        // Two of them never stand in each other.
        if (kept.any { hypot(it.x - x, it.y - y) < it.radius + thing.radius + 0.1 }) return@repeat
        kept += thing
    }
    return kept.sortedBy { it.x + it.y }
}
