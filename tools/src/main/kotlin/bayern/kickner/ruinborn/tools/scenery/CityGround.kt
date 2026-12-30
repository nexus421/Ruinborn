package bayern.kickner.ruinborn.tools.scenery

import java.awt.Color
import java.awt.geom.Path2D
import kotlin.math.hypot
import kotlin.random.Random

/** Boulevards, squares, parks and lots of the city, painted flat on the ground, with the other streets of [CityStreets]. Nature takes it back, so a third of it is green. */
class CityGround(private val city: CityPlan) {
    private val r = Random(9)
    private val tiles = (0 until MAP).flatMap { x -> (0 until MAP).map { y -> x to y } }.filter { (x, y) -> city.contains(x, y) }
    private val wide = tiles.filter { (x, y) -> city.isStreet(x, y) && (x in CityPlan.BOULEVARD || y in CityPlan.BOULEVARD) }

    private fun square(x: Int, y: Int) = x in CityPlan.BOULEVARD && y in CityPlan.BOULEVARD

    /** All rectangles in one shape: where two of them touch no seam shines through. */
    private fun shape(tiles: List<Pair<Int, Int>>): Path2D = Path2D.Double().apply { tiles.forEach { (x, y) -> append(rect(x.toDouble(), y.toDouble(), 1.0, 1.0), false) } }

    fun paint(p: Paint) = with(p) {
        fill(shape(tiles.filterNot { (x, y) -> city.isStreet(x, y) }), LOTS)
        CityStreets(city, Random(12)).paint(this)
        val (crossed, open) = wide.filterNot { (x, y) -> square(x, y) }.partition { (x, y) -> crossing(x, y) }
        fill(shape(wide), CityStreets.WALK)
        fill(shape(crossed), ASPHALT)
        (open + crossed).forEach { (x, y) -> boulevard(this, x, y) }
        plaza()
        city.lots.forEach { lot(it) }
    }

    /** Another street crosses the boulevard here. An alley only ends at it, the green strip goes on. */
    private fun crossing(x: Int, y: Int): Boolean {
        val alongY = x in CityPlan.BOULEVARD
        if (CityPlan.isSideStreet(if (alongY) y else x).not()) return false
        val ends = if (alongY) listOf(48 to y, 52 to y) else listOf(x to 48, x to 52)
        return ends.any { (a, b) -> city.kindOf(a, b).let { it != null && it != StreetKind.ALLEY } }
    }

    /** Grass and earth between the city and the dead land, so that it does not end at a straight line. Comes before the main roads. */
    fun surroundings(p: Paint) = repeat(1500) {
        val x = CENTER.x + r.between(-21.0, 21.0)
        val y = CENTER.y + r.between(-21.0, 21.0)
        val near = tiles.minOf { (a, b) -> hypot(a + 0.5 - x, b + 0.5 - y) }
        if (near < 2.2) p.blob(r, x, y, r.between(0.3, 1.3) * (1.3 - near / 3), EARTH.random(r).times(1.0, 0.3))
    }

    /** Two lanes with a green strip and a path between them. */
    private fun boulevard(p: Paint, x: Int, y: Int) = with(p) {
        val alongY = x in CityPlan.BOULEVARD
        val across = (if (alongY) x else y) - CENTER.x.toInt()
        fun strip(a: Double, b: Double, w: Double, l: Double, c: Color) = fill(if (alongY) rect(x + a, y + b, w, l) else rect(x + b, y + a, l, w), c)
        if (crossing(x, y)) {
            if (across != 0) for (i in 0..4) listOf(0.03, 0.87).forEach { k -> strip(0.12 + i * 0.16, k, 0.08, 0.1, CityStreets.ZEBRA) }
        } else if (across == 0) {
            strip(0.0, -0.01, 1.0, 1.02, rgb(124, 121, 112))
            strip(0.05, -0.01, 0.9, 1.02, GRASS)
            repeat(4) { blob(r, x + r.between(0.15, 0.85), y + r.between(0.15, 0.85), r.between(0.1, 0.28), LAWN.random(r).times(1.0, 0.47)) }
            strip(0.44, -0.01, 0.12, 1.02, rgb(140, 129, 106, 0.75))
        } else {
            strip(0.0, -0.01, 1.0, 1.02, ASPHALT)
            val out = if (across < 0) 0.0 else 1 - CURB
            strip(out, -0.01, CURB, 1.02, CityStreets.WALK)
            for (k in 0..7) strip(out, k / 8.0, CURB, 0.012, rgb(74, 72, 66, 0.42))
            // The kerb and what collects along it, on both sides of the lanes.
            listOf(if (across < 0) CURB - 0.022 else 1 - CURB, if (across < 0) 0.978 else 0.0).forEach { strip(it, -0.01, 0.022, 1.02, CityStreets.STONE) }
            listOf(if (across < 0) CURB else 1 - CURB - 0.03, if (across < 0) 0.948 else 0.022).forEach { strip(it, -0.01, 0.03, 1.02, rgb(48, 46, 44, 0.42)) }
            listOf(0.1, 0.6).forEach { k -> strip(if (across < 0) 0.56 else 0.42, k, 0.025, 0.22, LINE) }
            repeat(3) { blob(r, x + r.nextDouble(), y + r.nextDouble(), r.between(0.05, 0.2), CityStreets.STAINS.random(r).times(1.0, 0.31)) }
            if (r.nextDouble() < 0.5) weeds(r, x + listOf(0.1, 0.9).random(r), y + r.nextDouble(), r.between(0.1, 0.24), CityStreets.TUFTS.random(r).times(1.0, 0.6))
        }
    }

    /** The square in front of the government. */
    private fun Paint.plaza() {
        fill(rect(49.0, 49.0, 3.0, 3.0), rgb(126, 122, 114))
        for (i in 0..5) for (j in 0..5) fill(rect(49 + i * 0.5, 49 + j * 0.5, 0.47, 0.47), if ((i + j) % 2 == 1) rgb(134, 130, 121) else rgb(120, 116, 108))
    }

    private fun Paint.lot(l: Lot) {
        val x = l.x.toDouble()
        val y = l.y.toDouble()
        val n = l.size.toDouble()
        when (l.use) {
            Use.PARK, Use.COTTAGES -> {
                fill(rect(x + 0.06, y + 0.06, 1.88, 1.88), rgb(96, 108, 68, 0.94))
                repeat(9) { blob(r, x + r.between(0.2, 1.8), y + r.between(0.2, 1.8), r.between(0.15, 0.5), MEADOW.random(r).times(1.0, 0.43)) }
                if (l.use == Use.PARK) {
                    // With a pond in the middle the path goes around it.
                    val path = if (l.pond != null) listOf(P(x + 0.1, y + 0.4), P(x + 0.75, y + 0.33), P(x + 1.45, y + 0.42), P(x + 1.7, y + 0.95), P(x + 1.62, y + 1.9))
                    else listOf(P(x + 0.1, y + 0.4 + 0.2 * (l.variant % 3)), P(x + 0.9, y + 1), P(x + 1.9, y + 1.3))
                    stroke(path(curve(path, 8)), rgb(142, 130, 106, 0.82), 0.12)
                }
            }
            Use.CAR_PARK -> {
                fill(rect(x + 0.05, y + 0.05, 1.9, 1.9), rgb(88, 88, 90))
                for (i in 0..7) listOf(0.12, 1.42).forEach { b -> fill(rect(x + 0.12 + i * 0.25, y + b, 0.018, 0.42), rgb(188, 186, 176, 0.6)) }
            }
            Use.BUILDING -> {
                fill(rect(x + 0.03, y + 0.03, n - 0.06, n - 0.06), rgb(98, 102, 84, 0.9))
                repeat(5 * l.size) { blob(r, x + r.between(0.1, n - 0.1), y + r.between(0.1, n - 0.1), r.between(0.1, 0.4), YARD.random(r).times(1.0, 0.39)) }
            }
        }
    }

    private companion object {
        /** Width of a sidewalk. */
        const val CURB = 0.15
        val EARTH = listOf(rgb(92, 98, 68), rgb(104, 106, 74), rgb(82, 88, 62))
        val LOTS = rgb(102, 104, 88, 0.92)
        val ASPHALT = rgb(84, 86, 82)
        val LINE = rgb(204, 201, 188, 0.62)
        val GRASS = rgb(92, 108, 62)
        val LAWN = listOf(rgb(86, 100, 60), rgb(104, 116, 72), rgb(112, 106, 78))
        val MEADOW = listOf(rgb(86, 100, 60), rgb(108, 116, 74), rgb(118, 108, 78))
        val YARD = listOf(rgb(88, 84, 78), rgb(114, 108, 98), rgb(92, 98, 70))
    }
}
