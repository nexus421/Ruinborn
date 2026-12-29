package bayern.kickner.ruinborn.tools.scenery

import bayern.kickner.ruinborn.shared.world.WorldPlace
import java.awt.Color
import java.awt.Shape
import java.awt.geom.Area
import kotlin.random.Random

/** The ground around outposts and special places: yards, car parks, fields, ways, the pit and the lake. Comes after the main roads. */
class SiteGround {
    private val r = Random(31)

    /** Everything but the main roads, so that nothing covers their edges. */
    private val besideRoads: Shape = Area(rect(-20.0, -20.0, 140.0, 140.0)).apply { subtract(Land.asphalt(Land.roads)) }

    fun paint(p: Paint) = with(p) {
        rails()
        Land.acres.forEach { acre(it) }
        Land.ways.values.flatten().forEach { way(it) }
        WorldPlace.entries.forEach { place(it) }
        Land.yards.filterKeys { it != "government" }.values.forEach { yard(it) }
    }

    private inline fun Paint.beside(block: Paint.() -> Unit) = saved {
        g.clip(besideRoads)
        block()
    }

    private fun Paint.yard(y: Yard) {
        if (y.depth < 3) runway()
        y.access?.let { road -> beside { road(road) } }
        court(y.x.toDouble(), y.y.toDouble(), 3.0, y.depth, y.ground)
        // Weeds: the yard is the same whether an alliance or the zombies hold the outpost.
        repeat(8) { spot(P(y.x + r.between(0.2, 2.8), y.y + r.between(0.2, y.depth - 0.2)), r.between(0.08, 0.26), rgb(88, 102, 62), 0.4) }
        y.park?.let { beside { carPark(it) } }
        if (y === Land.yards["university"]) listOf(
            listOf(P(1.25, 1.15), P(1.66, 1.8), P(1.66, 2.95)), listOf(P(1.66, 1.8), P(3.0, 1.45)), listOf(P(0.55, 2.0), P(1.66, 1.9)),
        ).forEach { way -> stroke(path(way.map { P(y.x + it.x, y.y + it.y) }), rgb(140, 131, 108), 0.16) }
        if (y === Land.yards["barracks"]) fill(rect(y.x + 1.55, y.y + 1.9, 1.0, 0.85), rgb(124, 122, 114))
    }

    private fun Paint.court(x: Double, y: Double, w: Double, h: Double, c: Color) {
        fill(rect(x - 0.1, y - 0.1, w + 0.2, h + 0.2), c.times(0.82, 0.59))
        fill(rect(x + 0.05, y + 0.05, w - 0.1, h - 0.1), c.times(1.0, 0.96))
        repeat((26 * w * h / 9).toInt()) {
            val color = listOf(c.times(0.86), c.times(1.1), rgb(92, 88, 78)).random(r)
            blob(r, x + r.between(0.2, w - 0.2), y + r.between(0.2, h - 0.2), r.between(0.08, 0.4) * minOf(1.0, h / 2), color.times(1.0, 0.31))
        }
    }

    /** A road that ends at a gate: shoulder, asphalt and a broken line. */
    private fun Paint.road(road: Road) {
        val s = path(road.points)
        stroke(s, rgb(96, 84, 60, 0.35), road.width + 0.36, round = false)
        stroke(s, rgb(110, 97, 72, 0.6), road.width + 0.14, round = false)
        stroke(s, ROAD, road.width, round = false)
        stroke(s, rgb(214, 188, 106, 0.55), 0.045, round = false, dash = listOf(0.34, 0.5))
    }

    private fun Paint.carPark(p: CarPark) {
        fill(rect(p.x - 0.1, p.y - 0.1, p.width + 0.15, p.height + 0.15), rgb(110, 97, 72, 0.5))
        fill(rect(p.x - 0.05, p.y - 0.05, p.width + 0.05, p.height + 0.05), rgb(84, 84, 87))
        for (i in 0..p.spots) {
            val a = i * CarPark.SPOT - 0.01
            fill(if (p.alongY) rect(p.x, p.y + a, CarPark.SPOT_DEPTH, 0.02) else rect(p.x + a, p.y, 0.02, CarPark.SPOT_DEPTH), rgb(206, 204, 194, 0.7))
        }
    }

    private fun Paint.acre(a: Acre) {
        fill(rect(a.x, a.y, a.w, a.h), a.color.times(1.0, 0.86))
        for (k in 0 until ((if (a.alongX) a.h else a.w) / 0.22).toInt()) {
            val v = 0.1 + k * 0.22
            fill(if (a.alongX) rect(a.x + 0.05, a.y + v, a.w - 0.1, 0.08) else rect(a.x + v, a.y + 0.05, 0.08, a.h - 0.1), a.color.times(if (k % 2 == 0) 1.14 else 0.78, 0.6))
        }
    }

    private fun Paint.runway() {
        val (strip, link) = Land.runway
        fill(rect(strip.x, strip.y, strip.width, strip.height), rgb(96, 96, 96, 0.5))
        fill(rect(strip.x + 0.2, strip.y + 0.1, strip.width - 0.4, strip.height - 0.2), rgb(70, 71, 75))
        fill(rect(link.x, link.y, link.width, link.height), rgb(84, 84, 87))
        val m = strip.y + strip.height / 2
        repeat(16) { spot(P(strip.x + r.between(0.7, 9.0), m + r.between(-0.3, 0.3)), r.between(0.06, 0.22), rgb(54, 54, 58), 0.4) }
        for (k in 0..9) fill(rect(strip.x + 1.0 + k * 0.75, m - 0.03, 0.4, 0.06), PAINT)
        listOf(strip.x + 0.28, strip.x + 9.0).forEach { x -> for (k in 0..5) fill(rect(x, m - 0.33 + k * 0.12, 0.32, 0.06), PAINT) }
    }

    private fun Paint.rails() = Land.rails.forEach { (a, b) ->
        var x = a.x
        while (x < b.x) {
            stroke(line(P(x, a.y - 0.08), P(x, a.y + 0.08)), rgb(85, 71, 59, 0.88), 0.035, round = false)
            x += 0.1
        }
        listOf(-0.037, 0.037).forEach { d -> stroke(line(P(a.x, a.y + d), P(b.x, b.y + d)), rgb(131, 133, 137), 0.02, round = false) }
    }

    /** A soft spot without an edge. */
    private fun Paint.spot(p: P, radius: Double, c: Color, alpha: Double) = listOf(1.2, 1.0, 0.75).forEach { k -> blob(r, p.x, p.y, radius * k, c.times(1.0, alpha / 2.2), 0.85) }

    /** An unpaved way. */
    private fun Paint.way(road: Road) = path(road.points).let { s ->
        stroke(s, WAY.times(0.8, 0.42), road.width + 0.12)
        stroke(s, WAY.times(1.0, 0.85), road.width)
    }

    /** [at]: from the back corner of the 3 × 3 tiles. */
    private fun Paint.place(p: WorldPlace) {
        val x = p.x - 1.0
        val y = p.y - 1.0
        fun at(vararg points: P) = points.map { P(x + it.x, y + it.y) }
        when (p) {
            WorldPlace.PLANE_WRECK -> {
                for (k in 0..19) spot(P(x - 3.6 + k * 0.24, y - 2.55 + k * 0.235), 0.34, rgb(66, 56, 46), 0.42)
                listOf(P(2.35, 2.3) to 0.55, P(1.4, 2.6) to 0.4, P(2.75, 1.5) to 0.35, P(0.7, 1.95) to 0.5).forEach { (q, s) -> spot(P(x + q.x, y + q.y), s, rgb(64, 55, 47), 0.6) }
            }
            WorldPlace.FUNFAIR -> court(x, y, 3.0, 3.0, rgb(126, 120, 106))
            WorldPlace.WIND_FARM -> at(P(0.66, 0.77), P(2.1, 0.66), P(1.33, 2.2)).forEach { spot(it, 0.26, WAY, 0.8) }
            WorldPlace.CHECKPOINT -> court(x + 1.95, y + 0.28, 1.0, 0.72, rgb(112, 100, 80))
            WorldPlace.PIT_EXCAVATOR -> {
                listOf(3.0 to rgb(108, 92, 72), 2.7 to rgb(92, 76, 59), 2.35 to rgb(114, 95, 73), 2.0 to rgb(102, 84, 65)).forEach { (q, c) ->
                    fill(Land.ellipse(P(x + 1.5, y + 1.7), q * 1.15, q * 0.9), c.times(1.0, 0.95))
                }
                repeat(26) { spot(P(x + r.between(-0.3, 3.3), y + r.between(0.4, 3.0)), r.between(0.08, 0.3), rgb(88, 73, 57), 0.5) }
            }
            WorldPlace.RADIO_TELESCOPE -> court(x, y, 3.0, 3.0, rgb(122, 118, 106))
            WorldPlace.CAMP_SITE -> listOf(1.42 to rgb(150, 138, 104), 1.25 to rgb(92, 122, 128), 1.05 to rgb(78, 108, 118), 0.7 to rgb(68, 98, 110))
                .forEach { (q, c) -> fill(Land.wobbly(P(x + 3.0, y + 1.15), q), c) }
            // The ship lies in the river, the bridge crosses it. The others stand on open land.
            WorldPlace.SHIP, WorldPlace.BRIDGE, WorldPlace.TRAIN, WorldPlace.VILLAGE -> {}
        }
    }

    private companion object {
        val ROAD = rgb(77, 77, 80)
        val WAY = rgb(118, 106, 84)
        val PAINT = rgb(206, 204, 196, 0.85)
    }
}
