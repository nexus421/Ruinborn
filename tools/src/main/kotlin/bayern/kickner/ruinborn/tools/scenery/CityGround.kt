package bayern.kickner.ruinborn.tools.scenery

import java.awt.Color
import java.awt.geom.Path2D
import kotlin.math.hypot
import kotlin.random.Random

/** Streets, squares, parks and lots of the city, painted flat on the ground. Nature takes it back, so a third of it is green. */
class CityGround(private val city: CityPlan) {
    private val r = Random(9)
    private val tiles = (0 until MAP).flatMap { x -> (0 until MAP).map { y -> x to y } }.filter { (x, y) -> city.contains(x, y) }
    private val streets = tiles.filter { (x, y) -> city.isStreet(x, y) }

    private fun inX(x: Int) = x in CityPlan.STREETS
    private fun square(x: Int, y: Int) = x in CityPlan.BOULEVARD && y in CityPlan.BOULEVARD
    private fun boulevard(x: Int, y: Int) = (x in CityPlan.BOULEVARD) != (y in CityPlan.BOULEVARD)

    /** All rectangles in one shape: where two of them touch no seam shines through. */
    private fun shape(rects: List<DoubleArray>): Path2D = Path2D.Double().apply { rects.forEach { (x, y, w, h) -> append(rect(x, y, w, h), false) } }
    private fun box(x: Double, y: Double, w: Double, h: Double) = doubleArrayOf(x, y, w, h)
    private operator fun DoubleArray.component4() = this[3]

    fun paint(p: Paint) = with(p) {
        fill(shape(tiles.filterNot { it in streets.toSet() }.map { (x, y) -> box(x.toDouble(), y.toDouble(), 1.0, 1.0) }), LOTS)
        fill(shape(streets.map { (x, y) -> box(x.toDouble(), y.toDouble(), 1.0, 1.0) }), WALK)
        val side = streets.filterNot { (x, y) -> boulevard(x, y) && crossing(x, y).not() || square(x, y) }
        fill(shape(side.flatMap { (x, y) -> asphalt(x, y) }), ASPHALT)
        side.forEach { (x, y) -> if (boulevard(x, y).not()) lane(x, y) }
        streets.filter { (x, y) -> boulevard(x, y) }.let { all -> all.forEach { (x, y) -> boulevard(this, x, y) } }
        side.forEach { (x, y) -> wear(x, y) }
        plaza()
        city.lots.forEach { lot(it) }
    }

    /** A boulevard is crossed by a side street here. */
    private fun crossing(x: Int, y: Int) = CityPlan.isSideStreet(if (x in CityPlan.BOULEVARD) y else x)

    /** Grass and earth between the city and the dead land, so that it does not end at a straight line. Comes before the main roads. */
    fun surroundings(p: Paint) = repeat(1500) {
        val x = CENTER.x + r.between(-21.0, 21.0)
        val y = CENTER.y + r.between(-21.0, 21.0)
        val near = tiles.minOf { (a, b) -> hypot(a + 0.5 - x, b + 0.5 - y) }
        if (near < 2.2) p.blob(r, x, y, r.between(0.3, 1.3) * (1.3 - near / 3), EARTH.random(r).times(1.0, 0.3))
    }

    private fun asphalt(x: Int, y: Int): List<DoubleArray> = buildList {
        if (boulevard(x, y)) return listOf(box(x.toDouble(), y.toDouble(), 1.0, 1.0))
        if (inX(x)) add(box(x + CURB, y - 0.01, 1 - 2 * CURB, 1.02))
        if (y in CityPlan.STREETS) add(box(x - 0.01, y + CURB, 1.02, 1 - 2 * CURB))
    }

    private fun Paint.lane(x: Int, y: Int) {
        val alongY = inX(x)
        val alongX = y in CityPlan.STREETS
        if (alongX && alongY) for (i in 0..4) {
            val a = 0.24 + i * 0.12
            listOf(0.02, 0.88).forEach { b -> fill(rect(x + a, y + b, 0.06, 0.1), ZEBRA); fill(rect(x + b, y + a, 0.1, 0.06), ZEBRA) }
        } else listOf(0.1, 0.6).forEach { k -> fill(if (alongY) rect(x + 0.485, y + k, 0.03, 0.22) else rect(x + k, y + 0.485, 0.22, 0.03), LINE) }
    }

    /** Two lanes with a green strip and a path between them. */
    private fun boulevard(p: Paint, x: Int, y: Int) = with(p) {
        val alongY = x in CityPlan.BOULEVARD
        val across = (if (alongY) x else y) - CENTER.x.toInt()
        fun strip(a: Double, b: Double, w: Double, l: Double, c: Color) = fill(if (alongY) rect(x + a, y + b, w, l) else rect(x + b, y + a, l, w), c)
        if (crossing(x, y)) {
            if (across != 0) for (i in 0..4) listOf(0.03, 0.87).forEach { k -> strip(0.12 + i * 0.16, k, 0.08, 0.1, ZEBRA) }
        } else if (across == 0) {
            strip(0.0, -0.01, 1.0, 1.02, rgb(124, 121, 112))
            strip(0.05, -0.01, 0.9, 1.02, GRASS)
            repeat(4) { blob(r, x + r.between(0.15, 0.85), y + r.between(0.15, 0.85), r.between(0.1, 0.28), LAWN.random(r).times(1.0, 0.47)) }
            strip(0.44, -0.01, 0.12, 1.02, rgb(140, 129, 106, 0.75))
        } else {
            strip(0.0, -0.01, 1.0, 1.02, ASPHALT)
            strip(if (across < 0) 0.0 else 1 - CURB, -0.01, CURB, 1.02, WALK)
            listOf(0.1, 0.6).forEach { k -> strip(if (across < 0) 0.56 else 0.42, k, 0.03, 0.22, LINE) }
            repeat(3) { blob(r, x + r.nextDouble(), y + r.nextDouble(), r.between(0.05, 0.2), STAINS.random(r).times(1.0, 0.31)) }
            if (r.nextDouble() < 0.5) blob(r, x + listOf(0.1, 0.9).random(r), y + r.nextDouble(), r.between(0.1, 0.24), TUFTS.random(r).times(1.0, 0.75))
        }
    }

    /** Stains, cracks and grass that breaks through. */
    private fun Paint.wear(x: Int, y: Int) {
        repeat(3) { blob(r, x + r.nextDouble(), y + r.nextDouble(), r.between(0.05, 0.22), STAINS.random(r).times(1.0, 0.35)) }
        if (r.nextDouble() < 0.55) {
            var q = P(x + r.nextDouble(), y + r.nextDouble())
            val points = mutableListOf(q)
            repeat(5) { q = P(q.x + r.between(-0.22, 0.22), q.y + r.between(-0.22, 0.22)); points += q }
            stroke(path(points), rgb(48, 48, 52, 0.67), 0.018)
        }
        if (r.nextDouble() < 0.7) blob(r, x + listOf(0.1, 0.9).random(r), y + r.nextDouble(), r.between(0.1, 0.28), TUFTS.random(r).times(1.0, 0.78))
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
                    stroke(path(curve(listOf(P(x + 0.1, y + 0.4 + 0.2 * (l.variant % 3)), P(x + 0.9, y + 1), P(x + 1.9, y + 1.3)), 8)), rgb(142, 130, 106, 0.82), 0.13)
                    if (l.variant % 3 == 0) blob(r, x + 1.35, y + 0.6, 0.38, rgb(74, 92, 96, 0.94))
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
        val WALK = rgb(118, 115, 108)
        val ASPHALT = rgb(84, 86, 82)
        val ZEBRA = rgb(190, 188, 180, 0.47)
        val LINE = rgb(196, 184, 132, 0.59)
        val GRASS = rgb(92, 108, 62)
        val LAWN = listOf(rgb(86, 100, 60), rgb(104, 116, 72), rgb(112, 106, 78))
        val MEADOW = listOf(rgb(86, 100, 60), rgb(108, 116, 74), rgb(118, 108, 78))
        val YARD = listOf(rgb(88, 84, 78), rgb(114, 108, 98), rgb(92, 98, 70))
        val STAINS = listOf(rgb(58, 58, 62), rgb(100, 98, 94), rgb(70, 66, 60))
        val TUFTS = listOf(rgb(88, 108, 60), rgb(100, 116, 66))
    }
}
