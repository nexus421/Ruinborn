package bayern.kickner.ruinborn.tools.scenery

import java.awt.Color
import java.awt.geom.Path2D
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * The streets between the boulevards, from the wide main street down to the cobbled alley ([StreetKind]). A tile holds one street or a crossing of
 * two. A crossing consists of four arms from the edges of the tile to its middle, each as wide as the street it belongs to.
 */
class CityStreets(private val city: CityPlan, private val r: Random) {
    /** One street from the edge of a tile to its other edge, or to the middle of a crossing. [from] and [to] along the street, 0 to 1. */
    private class Arm(val x: Int, val y: Int, val alongY: Boolean, val from: Double, val to: Double, val kind: StreetKind) {
        /** Half the width of the roadway in tiles. */
        val half get() = halfOf(kind)
    }

    private class Cross(val x: Int, val y: Int, val north: Arm?, val south: Arm?, val west: Arm?, val east: Arm?) {
        val arms get() = listOfNotNull(north, south, west, east)
        val strongest get() = arms.maxOf { it.kind }
    }

    private val tiles = (0 until MAP).flatMap { x -> (0 until MAP).map { y -> x to y } }.filter { (x, y) -> city.isStreet(x, y) && x !in CityPlan.BOULEVARD && y !in CityPlan.BOULEVARD }
    private val crossings: List<Cross> = tiles.filter { (x, y) -> city.isCrossing(x, y) }.map { (x, y) ->
        fun arm(dx: Int, dy: Int): Arm? {
            // The street on the other side of the edge gives the arm its look.
            val kind = city.kindOf(x + dx, y + dy) ?: return null
            return Arm(x, y, dy != 0, if (dx + dy < 0) 0.0 else 0.5, if (dx + dy < 0) 0.5 else 1.0, kind)
        }
        Cross(x, y, arm(0, -1), arm(0, 1), arm(-1, 0), arm(1, 0))
    }
    private val straight: List<Arm> = tiles.mapNotNull { (x, y) -> city.kindOf(x, y)?.let { Arm(x, y, x in CityPlan.STREETS, 0.0, 1.0, it) } }
    private val arms: List<Arm> = straight + crossings.flatMap { it.arms }

    /** A piece of an arm: [a] across the street from its left edge, [b] along it. */
    private fun Arm.box(a: Double, b: Double, w: Double, l: Double) = if (alongY) rect(x + a, y + b, w, l) else rect(x + b, y + a, l, w)

    /** All in one shape: where two of them touch no seam shines through. */
    private fun all(shapes: List<java.awt.Shape>) = Path2D.Double().apply { shapes.forEach { append(it, false) } }

    fun paint(p: Paint) = with(p) {
        ground()
        val (alleys, paved) = arms.partition { it.kind == StreetKind.ALLEY }
        alleys.forEach { cobbles(it) }
        kerbs(paved)
        listOf(StreetKind.RESIDENTIAL to QUIET, StreetKind.MAIN to BUSY).forEach { (kind, color) ->
            fill(all(paved.filter { it.kind == kind }.map { it.box(0.5 - it.half, it.from - SEAM, 2 * it.half, it.to - it.from + 2 * SEAM) }), color)
        }
        crossings.forEach { c -> corners(c).forEach { (at, sx, sy) -> fill(fillet(at, sx, sy), if (c.strongest == StreetKind.MAIN) BUSY else QUIET) } }
        paved.forEach { arm ->
            gutter(arm)
            if (arm.kind == StreetKind.MAIN) mainStreet(arm) else quietStreet(arm)
        }
        crossings.forEach { zebras(it) }
        arms.forEach { wear(it) }
        straight.forEach { buriedEnds(it) }
    }

    /** Where a street leaves the city and no main road goes on, earth has crept over it: it gets lost instead of ending at a line. */
    private fun Paint.buriedEnds(a: Arm) = listOf(-1, 1).forEach { way ->
        val (nx, ny) = if (a.alongY) a.x to a.y + way else a.x + way to a.y
        val edge = if (way > 0) 1.0 else 0.0
        val end = if (a.alongY) P(a.x + 0.5, a.y + edge) else P(a.x + edge, a.y + 0.5)
        if (city.contains(nx, ny) || Land.roads.any { road -> road.points.any { distance(it, end) < 0.9 } }) return@forEach
        repeat(90) {
            // Dense at the end, only a few spots half a tile before it.
            val deep = 1.05 * r.nextDouble() * r.nextDouble() - 0.12
            val across = r.between(-0.08, 1.08)
            val along = edge - way * deep
            val q = if (a.alongY) P(a.x + across, a.y + along) else P(a.x + along, a.y + across)
            blob(r, q.x, q.y, r.between(0.05, 0.19) * (1.15 - 0.6 * deep.coerceAtLeast(0.0)), SOIL.random(r).times(r.between(0.92, 1.08), 0.8))
        }
        repeat(5) { weeds(r, end.x + r.between(-0.45, 0.45), end.y + r.between(-0.45, 0.45), r.between(0.08, 0.2), TUFTS.random(r).times(1.0, 0.6)) }
    }

    /** What lies between the roadway and the houses. */
    private fun Paint.ground() {
        val kinds = straight.map { Triple(it.x, it.y, it.kind) } + crossings.filter { it.arms.isNotEmpty() }.map { Triple(it.x, it.y, it.strongest) }
        fun tilesOf(k: StreetKind) = all(kinds.filter { it.third == k }.map { (x, y, _) -> rect(x.toDouble(), y.toDouble(), 1.0, 1.0) })
        fill(tilesOf(StreetKind.ALLEY), YARD)
        fill(tilesOf(StreetKind.RESIDENTIAL), VERGE)
        fill(tilesOf(StreetKind.MAIN), WALK)
        kinds.filter { it.third == StreetKind.ALLEY }.forEach { (x, y, _) -> repeat(7) { blob(r, x + r.nextDouble(), y + r.nextDouble(), r.between(0.06, 0.24), YARDS.random(r).times(1.0, 0.45)) } }
        straight.filter { it.kind == StreetKind.RESIDENTIAL }.forEach { a -> repeat(6) { fill(a.box(listOf(0.15, 0.78).random(r) + r.nextDouble() * 0.05, r.nextDouble() * 0.9, 0.05, r.between(0.05, 0.2)), LAWN.random(r).times(1.0, 0.5)) } }
        // Slabs along the houses, on the main street up to the kerb.
        crossings.filter { it.strongest == StreetKind.RESIDENTIAL }.forEach { fill(rect(it.x.toDouble(), it.y.toDouble(), 1.0, 1.0), WALK) }
        straight.filter { it.kind == StreetKind.RESIDENTIAL }.forEach { a -> listOf(0.0, 1 - PATH).forEach { fill(a.box(it, -SEAM, PATH, 1 + 2 * SEAM), WALK) } }
        arms.filter { it.kind != StreetKind.ALLEY }.forEach { a ->
            val wide = if (a.kind == StreetKind.MAIN) 0.5 - a.half else PATH
            var b = a.from
            while (b < a.to) {
                listOf(0.0, 1 - wide).forEach { fill(a.box(it, b, wide, 0.012), JOINT) }
                b += 0.125
            }
        }
    }

    /** The inner corners of a crossing where two paved streets meet: the point and the direction away from the middle. */
    private fun corners(c: Cross): List<Triple<P, Int, Int>> = listOf(-1, 1).flatMap { sx -> listOf(-1, 1).mapNotNull { sy ->
        val v = (if (sy < 0) c.north else c.south)?.takeIf { it.kind != StreetKind.ALLEY }
        val h = (if (sx < 0) c.west else c.east)?.takeIf { it.kind != StreetKind.ALLEY }
        if (v == null || h == null) null else Triple(P(c.x + 0.5 + sx * v.half, c.y + 0.5 + sy * h.half), sx, sy)
    } }

    private fun fillet(at: P, sx: Int, sy: Int, radius: Double = ROUND) = Path2D.Double().apply {
        moveTo(at.x - sx * SEAM, at.y - sy * SEAM)
        lineTo(at.x + sx * radius, at.y - sy * SEAM)
        lineTo(at.x + sx * radius, at.y)
        quadTo(at.x, at.y, at.x, at.y + sy * radius)
        lineTo(at.x - sx * SEAM, at.y + sy * radius)
        closePath()
    }

    /** Bright stones on both sides of the asphalt. The roadway comes on top and leaves only their outer half. */
    private fun Paint.kerbs(paved: List<Arm>) {
        fill(all(paved.map { it.box(0.5 - it.half - KERB, it.from, 2 * (it.half + KERB), it.to - it.from) }), STONE)
        crossings.forEach { c -> corners(c).forEach { (at, sx, sy) -> fill(fillet(P(at.x + sx * KERB, at.y + sy * KERB), sx, sy), STONE) } }
    }

    /** Dirt and water collect along the kerb. */
    private fun Paint.gutter(a: Arm) {
        // In a crossing only as far as the corner.
        val (from, to) = if (a.to - a.from > 0.9) 0.0 to 1.0 else if (a.from == 0.0) 0.0 to 0.12 else 0.88 to 1.0
        listOf(0.5 - a.half, 0.5 + a.half - 0.03).forEach { fill(a.box(it, from, 0.03, to - from), DIRT) }
    }

    /** Two wide lanes with markings, solid in front of a crossing. */
    private fun Paint.mainStreet(a: Arm) {
        if (a.to - a.from < 0.9) return
        listOf(0.5 - a.half + 0.045, 0.5 + a.half - 0.06).forEach { fill(a.box(it, 0.0, 0.015, 1.0), PAINT.times(1.0, 0.34)) }
        val (x, y) = a.x to a.y
        val before = if (a.alongY) city.isCrossing(x, y - 1) else city.isCrossing(x - 1, y)
        val after = if (a.alongY) city.isCrossing(x, y + 1) else city.isCrossing(x + 1, y)
        if (before || after) {
            fill(a.box(0.4875, 0.0, 0.025, 1.0), PAINT)
            // Where the lane ends at the crossing: a line to stop at and an arrow.
            val lane = if (a.alongY == after) 0.5 - a.half + 0.08 else 0.53
            fill(a.box(lane, if (after) 0.93 else 0.03, a.half - 0.11, 0.045), PAINT)
            arrow(a, lane + (a.half - 0.11) / 2, if (after) 0.62 else 0.38, if (after) 1 else -1)
        } else listOf(0.05, 0.55).forEach { fill(a.box(0.4875, it, 0.025, 0.28), PAINT) }
    }

    private fun Paint.arrow(a: Arm, across: Double, along: Double, way: Int) {
        fun at(u: Double, v: Double) = if (a.alongY) P(a.x + u, a.y + v) else P(a.x + v, a.y + u)
        fill(a.box(across - 0.01, along - 0.1, 0.02, 0.2), PAINT.times(1.0, 0.55))
        fill(path(listOf(at(across - 0.04, along + way * 0.08), at(across + 0.04, along + way * 0.08), at(across, along + way * 0.2)), closed = true), PAINT.times(1.0, 0.55))
    }

    /** Narrow, without markings, often mended, with ways to the houses across the green. */
    private fun Paint.quietStreet(a: Arm) {
        if (a.to - a.from < 0.9) return
        repeat(2) {
            if (r.nextDouble() < 0.7) {
                val w = r.between(0.08, 0.2)
                val l = r.between(0.1, 0.32)
                val b = r.between(0.02, 0.98 - l)
                val u = 0.5 - a.half + 0.03 + r.nextDouble() * (2 * a.half - 0.06 - w)
                fill(a.box(u - 0.008, b - 0.008, w + 0.016, l + 0.016), rgb(58, 58, 60, 0.5))
                fill(a.box(u, b, w, l), listOf(rgb(78, 79, 80), rgb(100, 100, 97)).random(r).times(1.0, 0.85))
            }
        }
        listOf(PATH, 0.5 + a.half + KERB).forEach { side -> if (r.nextDouble() < 0.55) fill(a.box(side, r.between(0.1, 0.7), 0.5 - a.half - KERB - PATH, 0.16), rgb(124, 121, 113)) }
        if (r.nextDouble() < 0.35) manhole(a, 0.5 + r.between(-0.1, 0.1), r.between(0.2, 0.8))
    }

    private fun Paint.manhole(a: Arm, across: Double, along: Double) {
        val (x, y) = if (a.alongY) a.x + across to a.y + along else a.x + along to a.y + across
        fill(oval(x, y, 0.045, 0.045), rgb(112, 110, 105))
        fill(oval(x, y, 0.035, 0.035), rgb(56, 56, 58))
    }

    /** Stripes to walk on, only across a main street and only where people can go on at the other side. */
    private fun Paint.zebras(c: Cross) = c.arms.filter { it.kind == StreetKind.MAIN }.forEach { a ->
        val n = 7
        for (i in 0 until n) fill(a.box(0.5 - a.half + 0.03 + i * (2 * a.half - 0.06) / n, if (a.from == 0.0) 0.012 else 0.888, (2 * a.half - 0.06) / n * 0.55, 0.1), ZEBRA)
    }

    /** Large old stones in rows, sunk in the middle where the water runs, with gaps where some are missing. */
    private fun Paint.cobbles(a: Arm) {
        val h = a.half
        fill(a.box(0.5 - h - 0.03, a.from - SEAM, 2 * h + 0.06, a.to - a.from + 2 * SEAM), rgb(66, 64, 60))
        val rows = ((a.to - a.from) / ROW).toInt()
        for (k in 0 until rows) {
            val b = a.from + k * ROW
            // A row of bricks: every other one is moved by half a stone.
            var u = 0.5 - h - (if (k % 2 == 0) 0.0 else STONE_WIDE / 2)
            while (u < 0.5 + h) {
                val w = STONE_WIDE * r.between(0.86, 1.0)
                val from = maxOf(u, 0.5 - h)
                val to = minOf(u + w, 0.5 + h)
                if (to - from > 0.014 && r.nextDouble() > 0.035) {
                    val middle = 1 - 0.22 * maxOf(0.0, 1 - kotlin.math.abs((from + to) / 2 - 0.5) / 0.05)
                    fill(a.box(from + 0.004, b + 0.005, to - from - 0.009, ROW - 0.011), COBBLE.times(r.between(0.84, 1.17) * middle))
                }
                u += STONE_WIDE
            }
        }
        // Border stones along both sides.
        listOf(0.5 - h - 0.03, 0.5 + h).forEach { side ->
            var b = a.from
            while (b < a.to - 0.02) {
                fill(a.box(side, b + 0.005, 0.03, 0.085), rgb(116, 113, 106).times(r.between(0.85, 1.08)))
                b += 0.095
            }
        }
    }

    /** Stains, cracks, holes and grass that breaks through. */
    private fun Paint.wear(a: Arm) {
        fun at(across: Double, along: Double) = if (a.alongY) P(a.x + across, a.y + along) else P(a.x + along, a.y + across)
        fun along() = r.between(a.from, a.to)
        if (a.kind != StreetKind.ALLEY) {
            repeat(3) { at(0.5 + r.between(-a.half, a.half) * 0.85, along()).let { blob(r, it.x, it.y, r.between(0.04, 0.17), STAINS.random(r).times(1.0, 0.33)) } }
            if (r.nextDouble() < 0.45) {
                var q = at(0.5 + r.between(-a.half, a.half) * 0.8, along())
                val points = mutableListOf(q)
                repeat(5) { q = P(q.x + r.between(-0.18, 0.18), q.y + r.between(-0.18, 0.18)); points += q }
                stroke(path(points), rgb(48, 48, 52, 0.67), 0.016)
            }
            if (r.nextDouble() < 0.16) at(0.5 + r.between(-a.half, a.half) * 0.7, along()).let { q ->
                blob(r, q.x, q.y, 0.075, rgb(58, 57, 58), 0.8)
                blob(r, q.x + 0.008, q.y + 0.012, 0.055, rgb(98, 88, 70), 0.8)
            }
        }
        if (r.nextDouble() < 0.7) at(0.5 + listOf(-1, 1).random(r) * (a.half + 0.01), along()).let { weeds(r, it.x, it.y, r.between(0.08, 0.22), TUFTS.random(r).times(1.0, 0.62)) }
    }

    companion object {
        /** Neighbours overlap by this much, so that no gap opens between them. */
        private const val SEAM = 0.01

        /** Way along the houses of a quiet street, stones beside the roadway and radius of a corner, in tiles. */
        private const val PATH = 0.12
        private const val KERB = 0.022
        private const val ROUND = 0.1

        /** Cobbles: depth of a row and width of a stone. */
        private const val ROW = 0.05
        private const val STONE_WIDE = 0.072

        fun halfOf(kind: StreetKind): Double = when (kind) {
            StreetKind.ALLEY -> 0.18
            StreetKind.RESIDENTIAL -> 0.235
            StreetKind.MAIN, StreetKind.BOULEVARD -> 0.38
        }

        val WALK = rgb(122, 119, 111)
        val STONE = rgb(158, 154, 144)
        private val BUSY = rgb(76, 77, 79)
        private val QUIET = rgb(91, 91, 87)
        private val VERGE = rgb(92, 106, 62)
        private val YARD = rgb(104, 102, 82)
        private val YARDS = listOf(rgb(94, 102, 66), rgb(112, 102, 78), rgb(86, 96, 62))
        private val LAWN = listOf(rgb(82, 98, 56), rgb(106, 116, 72), rgb(116, 108, 78))
        private val COBBLE = rgb(104, 101, 95)
        private val SOIL = listOf(rgb(100, 90, 66), rgb(92, 84, 62), rgb(98, 98, 70))
        private val JOINT = rgb(74, 72, 66, 0.42)
        private val DIRT = rgb(48, 46, 44, 0.42)
        private val PAINT = rgb(204, 201, 188, 0.68)
        val ZEBRA = rgb(200, 198, 190, 0.6)
        val STAINS = listOf(rgb(58, 58, 62), rgb(100, 98, 94), rgb(70, 66, 60))
        val TUFTS = listOf(rgb(88, 108, 60), rgb(100, 116, 66))
    }
}

/** Grass that breaks through the ground: many small tufts, densest in the middle, instead of one smooth spot. */
fun Paint.weeds(r: Random, x: Double, y: Double, size: Double, c: Color) = repeat(34) {
    val a = r.nextDouble() * 2 * PI
    val d = r.nextDouble() * r.nextDouble().pow(0.4) * size * 1.5
    blob(r, x + cos(a) * d, y + sin(a) * d, r.between(0.012, 0.045), c.times(r.between(0.85, 1.1)))
}
