package bayern.kickner.ruinborn.tools.scenery

import java.awt.Color
import java.awt.LinearGradientPaint
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Area
import java.awt.geom.Path2D
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * A bit of water the app lets light drift over: its middle, half its length and half its width in tiles, the direction in degrees and the way the
 * water makes there in tiles per second, 0 = it stands.
 */
class WaterSpot(val x: Double, val y: Double, val long: Double, val wide: Double, val yaw: Double, val flow: Double)

/** All water of the map: ponds in the parks, the lake and what is left of the rivers, a thin stream that winds through their dry beds. */
class Waters(city: CityPlan) {
    private val r = Random(19)

    private class Pond(val m: P, val size: Double, val shape: Path2D)

    private val ponds: List<Pond> = city.lots.mapNotNull { it.pond }.map { m ->
        val turn = r.nextDouble() * 2 * PI
        Pond(m, POND, path(List(48) { val a = 2 * PI * it / 48; val q = POND * (1 + 0.13 * sin(3 * a + turn) + 0.06 * sin(5 * a + 2 * turn)); P(m.x + cos(a) * q, m.y + sin(a) * q * 0.86) }, closed = true))
    } + Pond(P(36.0, 92.15), 1.42, Land.lake)

    /** [half]: half the width of the water at every point of its middle line. */
    private class Stream(val middle: List<P>, val half: List<Double>) {
        val shape: Path2D = path(side(1.0) + side(-1.0).reversed(), closed = true)

        private fun side(s: Double) = middle.indices.map { i ->
            val a = middle[maxOf(0, i - 1)]
            val b = middle[minOf(middle.size - 1, i + 1)]
            val d = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1e-6)
            P(middle[i].x + (a.y - b.y) / d * half[i] * s, middle[i].y + (b.x - a.x) / d * half[i] * s)
        }
    }

    private val streams: List<Stream> = Land.river.mapIndexed { n, bed -> stream(bed, n * 2.1) }

    /** Winds between the banks. It passes the stranded ship on the side that can be seen. */
    private fun stream(bed: List<P>, turn: Double): Stream {
        val fine = Road(2.0, bed).every(0.12)
        val ship = fine.minBy { (p, _) -> hypot(p.x - SHIP.x, p.y - SHIP.y) }.first.takeIf { hypot(it.x - SHIP.x, it.y - SHIP.y) < 1.5 }
        val middle = fine.mapIndexed { i, (p, along) ->
            val s = i * 0.12
            val free = 0.42 * sin(0.9 * s + turn) + 0.2 * sin(2.3 * s + 2 * turn)
            val beside = ship?.let { ((2.9 - hypot(p.x - it.x, p.y - it.y)) / 1.2).coerceIn(0.0, 1.0) } ?: 0.0
            val aside = free + (0.95 - free) * beside * beside * (3 - 2 * beside)
            P(p.x - along.y * aside, p.y + along.x * aside)
        }
        val pools = generateSequence(3.0 + turn) { it + 5.5 + 3 * abs(sin(it * 7.3)) }.takeWhile { it < fine.size * 0.12 }.toList()
        val half = fine.indices.map { i ->
            val s = i * 0.12
            0.085 + 0.03 * sin(1.7 * s + turn) + 0.015 * sin(5.1 * s) + pools.sumOf { 0.17 * exp(-((s - it) / 0.42) * ((s - it) / 0.42)) }
        }
        return Stream(middle, half)
    }

    /** The streams and their wet sand. They come right after the river bed, so every road crosses over them. */
    fun streams(p: Paint) = streams.forEach { s ->
        p.stroke(s.shape, rgb(110, 96, 70, 0.55), 0.34)
        p.stroke(s.shape, rgb(84, 74, 56, 0.6), 0.14)
        p.fill(s.shape, WATER)
    }

    /** Ponds and the lake with their shores. */
    fun ponds(p: Paint) = ponds.forEach { w ->
        val k = if (w.size > 1) 1.0 else 0.62
        p.stroke(w.shape, rgb(122, 110, 78, 0.55), 0.30 * k)
        p.stroke(w.shape, rgb(84, 76, 54, 0.8), 0.15 * k)
        p.fill(w.shape, WATER)
        if (w.size > 1) listOf(0.78, 0.55).forEach { q -> p.fill(scaled(w, q), rgb(38, 56, 63, 0.5)) }
    }

    private fun scaled(w: Pond, q: Double): Shape = AffineTransform(q, 0.0, 0.0, q, w.m.x * (1 - q), w.m.y * (1 - q)).createTransformedShape(w.shape)

    /** What makes it look like water, on top of the finished ground: the far bank darkens it, the sky lights it up, reed at the shore. In units. */
    fun gloss(p: Paint, tiles: AffineTransform, units: AffineTransform) {
        val roads = Area(Land.asphalt(Land.roads, 0.42))
        fun onScreen(s: Shape) = AffineTransform(TILE_X, TILE_Y, -TILE_X, TILE_Y, 0.0, 0.0).createTransformedShape(s)
        p.g.transform = units
        streams.forEach { s -> shine(p, onScreen(Area(s.shape).apply { subtract(roads) }), 1.6) }
        ponds.forEach { shine(p, onScreen(it.shape), if (it.size > 1) 7.0 else 3.5) }
        p.g.transform = tiles
        ponds.forEach { w -> repeat((30 * w.size + 12).toInt()) { reed(p, w) } }
    }

    private fun shine(p: Paint, water: Shape, bank: Double) = p.saved {
        val all = Area(water)
        fun shifted(dy: Double) = AffineTransform.getTranslateInstance(0.0, dy).createTransformedShape(water)
        for (k in 1..4) fill(Area(all).apply { subtract(Area(shifted(bank * k / 4))) }, rgb(18, 22, 20, 0.13))
        fill(Area(all).apply { subtract(Area(shifted(-1.4))) }, rgb(192, 200, 200, 0.26))
        g.clip(water)
        val b = water.bounds2D
        if (b.height > 12 && b.height < 400) {
            g.paint = LinearGradientPaint(0f, b.minY.toFloat(), 0f, b.maxY.toFloat(), floatArrayOf(0.25f, 1f), arrayOf(rgb(150, 162, 168, 0.0), rgb(150, 162, 168, 0.30)))
            g.fill(b)
            repeat((b.width * b.height / 900).toInt()) {
                val c = if (r.nextDouble() < 0.6) rgb(184, 196, 202, 0.10) else rgb(14, 22, 26, 0.16)
                fill(oval(r.between(b.minX, b.maxX), r.between(b.minY, b.maxY), r.between(4.0, 13.0), r.between(0.5, 1.1)), c)
            }
        }
    }

    /** A few blades that stand up from the shore. */
    private fun reed(p: Paint, w: Pond) {
        val a = r.nextDouble() * 2 * PI
        // In clumps, not all around.
        if (sin(3 * a + w.m.x) < 0.1) return
        val on = AffineTransform(1.06, 0.0, 0.0, 1.06, -w.m.x * 0.06, -w.m.y * 0.06).createTransformedShape(w.shape).getPathIterator(null, 0.02)
        val edge = mutableListOf<P>()
        val c = DoubleArray(6)
        while (on.isDone.not()) { if (on.currentSegment(c) != java.awt.geom.PathIterator.SEG_CLOSE) edge += P(c[0], c[1]); on.next() }
        val q = edge.minBy { abs(((atan2(it.y - w.m.y, it.x - w.m.x) - a) % (2 * PI) + 3 * PI) % (2 * PI) - PI) }
        repeat(4) {
            val x = q.x + r.between(-0.03, 0.03)
            val y = q.y + r.between(-0.03, 0.03)
            val k = r.between(0.05, 0.10)
            p.stroke(line(P(x, y), P(x - k + r.between(-0.015, 0.015), y - k + r.between(-0.015, 0.015))), listOf(REED, REED.times(0.75), REED.times(1.35)).random(r), 0.013)
        }
    }

    /** Every pond and the lake, for whatever must leave their water alone. */
    fun covers(x: Double, y: Double): Boolean = ponds.any { hypot(it.m.x - x, it.m.y - y) < it.size * 1.5 && it.shape.contains(x, y) }

    /** Where light can drift, one line each: x, y, half length, half width, direction, flow. */
    fun text(): String {
        val roads = Land.roads + Land.yards.values.mapNotNull { it.access }
        val spots = ponds.map { WaterSpot(it.m.x, it.m.y, it.size * 0.72, it.size * 0.62, 0.0, 0.0) } + streams.flatMap { s ->
            (3 until s.middle.size - 3 step 4).filter { i -> s.middle[i].let { m -> m.x in 0.0..MAP.toDouble() && m.y in 0.0..MAP.toDouble() && roads.none { w -> w.points.any { hypot(it.x - m.x, it.y - m.y) < w.width / 2 + 0.3 } } } }.map { i ->
                val a = s.middle[i - 3]
                val b = s.middle[i + 3]
                WaterSpot(s.middle[i].x, s.middle[i].y, 0.22, s.half[i] * 0.6, (atan2(b.y - a.y, b.x - a.x) * 180 / PI + 360) % 360, if (s.half[i] > 0.16) 0.05 else 0.16)
            }
        }
        return spots.joinToString("\n") { String.format(Locale.ROOT, "%.2f %.2f %.2f %.3f %.0f %.2f", it.x, it.y, it.long, it.wide, it.yaw, it.flow) }
    }

    private companion object {
        const val POND = 0.36
        val WATER: Color = rgb(44, 61, 67)
        val REED: Color = rgb(84, 92, 48)

        /** The stranded ship: middle of its hull on the ground. */
        val SHIP = P(39.1, 13.0)
    }
}
