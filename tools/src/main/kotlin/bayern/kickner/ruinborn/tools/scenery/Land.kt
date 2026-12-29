package bayern.kickner.ruinborn.tools.scenery

import bayern.kickner.ruinborn.shared.world.WorldPlace
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Shape
import java.awt.geom.Area
import java.awt.geom.Path2D
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Middle of the map in tiles, the corner of the tile (50, 50) plus half a tile. */
val CENTER = P(50.5, 50.5)

fun distance(a: P, b: P) = hypot(a.x - b.x, a.y - b.y)

/** A paved road of [width] tiles. */
class Road(val width: Double, val points: List<P>) {
    fun nearest(p: P): P = points.minBy { distance(it, p) }

    /** Points at even distances with the direction of the road there, for whatever lies along it. */
    fun every(step: Double): List<Pair<P, P>> = buildList {
        var left = step / 2
        points.zipWithNext { a, b ->
            val l = distance(a, b)
            while (left < l) {
                add(P(a.x + (b.x - a.x) * left / l, a.y + (b.y - a.y) * left / l) to P((b.x - a.x) / l, (b.y - a.y) / l))
                left += step
            }
            left -= l
        }
    }
}

/** A row of [spots] parked cars, along x or along y. ([x], [y]) is the corner of the first one. [gate]: asphalt from there to the road. */
class CarPark(val x: Double, val y: Double, val spots: Int, val alongY: Boolean, val gate: Double = 0.02) {
    val width get() = if (alongY) SPOT_DEPTH + maxOf(0.05, gate) else spots * SPOT
    val height get() = if (alongY) spots * SPOT else SPOT_DEPTH + maxOf(0.05, gate)

    /** Middle of the spot [i]. */
    fun spot(i: Int): P = if (alongY) P(x + SPOT_DEPTH / 2, y + SPOT / 2 + i * SPOT) else P(x + SPOT / 2 + i * SPOT, y + SPOT_DEPTH / 2)

    companion object {
        const val SPOT = 0.25
        const val SPOT_DEPTH = 0.45
    }
}

/** A field with furrows, along x or along y. */
class Acre(val x: Double, val y: Double, val w: Double, val h: Double, val color: Color, val alongX: Boolean)

/** What lies around an outpost: the color of its yard, the road to the next main road, cars and fields. [x], [y]: back corner of the yard. */
class Yard(
    val x: Int, val y: Int, val ground: Color, access: List<P>, val park: CarPark? = null, val acres: List<Acre> = emptyList(), val depth: Double = 3.0,
) {
    /** Ends in the middle of the main road, wherever its curve runs. */
    val access: Road? = access.takeIf { it.isNotEmpty() }?.let { Road(0.46, curve(it.dropLast(1) + Land.nearestRoad(it.last()), 24)) }
}

/**
 * The lie of the land: main roads, the river and everything around outposts and special places. All in tiles, a tile spans one unit from its
 * back corner. The painter and the tile plan both read it, so what looks like a road is one for the rules, too.
 */
object Land {
    /** They come from beyond the map and end at the outer streets of the city. */
    val roads: List<Road> = listOf(
        // West to the bridge, behind it on to the city.
        0.66 to listOf(P(-10.0, 13.0), P(6.0, 15.0), P(17.0, 22.6), P(22.5, 27.1), P(24.3, 30.6), P(25.0, 32.0), P(BRIDGE_X0, BRIDGE_Y)),
        0.66 to listOf(P(BRIDGE_X1, BRIDGE_Y), P(32.4, 32.9), P(33.8, 35.6), P(34.6, 38.4), P(36.2, 39.5)),
        0.66 to listOf(P(65.0, 61.5), P(67.6, 62.4), P(69.6, 66.4), P(77.4, 83.2), P(88.0, 90.0), P(110.0, 98.0)),
        0.66 to listOf(P(110.0, 5.0), P(92.0, 11.0), P(83.2, 22.8), P(72.0, 30.0), P(65.4, 32.4), P(61.9, 34.2), P(61.5, 36.6)),
        0.66 to listOf(P(39.5, 64.2), P(39.0, 66.6), P(35.6, 68.6), P(28.0, 72.6), P(22.8, 82.6), P(10.0, 90.0), P(-10.0, 97.0)),
        0.5 to listOf(P(52.8, -10.0), P(54.0, 8.0), P(53.2, 22.0), P(53.1, 27.8), P(51.6, 31.4), P(50.5, 34.6)),
        0.5 to listOf(P(50.5, 66.2), P(50.3, 68.6), P(48.2, 70.6), P(47.1, 74.0), P(47.6, 81.0), P(48.45, 86.0), P(48.45, 90.4), P(47.4, 97.0), P(45.0, 110.0)),
        0.5 to listOf(P(-10.0, 45.0), P(10.0, 48.6), P(24.0, 47.4), P(29.0, 46.7), P(32.0, 45.2), P(35.0, 44.5)),
        0.5 to listOf(P(67.4, 50.5), P(69.6, 51.2), P(71.4, 52.9), P(74.6, 53.05), P(88.0, 52.4), P(110.0, 57.0)),
    ).map { (w, p) -> Road(w, curve(p, 18)) }

    fun nearestRoad(p: P): P = roads.map { it.nearest(p) }.minBy { distance(it, p) }

    /** Long dry. It crosses the main road under the bridge, and the ship lies in it. */
    val river: List<List<P>> = listOf(
        listOf(P(-10.0, 34.0), P(4.0, 32.6), P(14.0, 36.6), P(22.0, 38.2), P(27.2, 37.4), P(28.5, 34.4), P(28.5, 30.4), P(30.6, 26.4), P(38.4, 20.4), P(40.0, 11.0), P(46.0, 3.0), P(47.0, -10.0)),
        listOf(P(110.0, 72.0), P(96.0, 69.0), P(86.0, 64.0), P(76.0, 67.4), P(70.6, 77.0), P(61.0, 83.0), P(57.0, 94.0), P(61.0, 110.0)),
    ).map { curve(it, 22) }

    /** By the name of the pictures in `tools/sprites/outposts.py`. */
    val yards: Map<String, Yard> = mapOf(
        "farm" to Yard(
            19, 19, rgb(118, 106, 84), listOf(P(21.93, 21.3), P(22.55, 21.36), P(22.98, 22.0), P(23.0, 24.0), P(22.5, 27.0)), CarPark(20.75, 21.35, 4, false, 0.0),
            listOf(Acre(16.7, 18.8, 2.1, 3.2, rgb(98, 112, 62), true), Acre(18.8, 16.8, 3.2, 1.9, rgb(112, 122, 66), true), Acre(19.75, 22.4, 2.4, 1.75, rgb(136, 124, 76), false)),
        ),
        "timber_port" to Yard(79, 19, rgb(108, 92, 70), listOf(P(81.93, 21.29), P(83.2, 21.29), P(84.6, 21.27)), CarPark(82.45, 20.6, 6, false)),
        "steel_works" to Yard(79, 79, rgb(92, 86, 80), listOf(P(81.93, 81.04), P(82.65, 81.12), P(83.05, 81.8), P(83.02, 84.6), P(82.6, 87.55)), CarPark(82.36, 82.45, 6, true)),
        "field_hospital" to Yard(19, 79, rgb(126, 124, 117), listOf(P(21.93, 80.96), P(23.0, 80.96), P(24.1, 80.96)), CarPark(22.35, 80.27, 6, false)),
        "builders_yard" to Yard(49, 25, rgb(124, 106, 80), listOf(P(51.93, 26.59), P(52.5, 26.59), P(53.05, 26.6)), CarPark(52.32, 27.0, 5, true, 0.3)),
        "university" to Yard(73, 49, rgb(100, 114, 70), listOf(P(75.93, 50.45), P(76.6, 50.52), P(76.98, 51.1), P(76.95, 52.7)), CarPark(73.2, 52.17, 9, false, 0.3)),
        "barracks" to Yard(49, 73, rgb(114, 108, 92), listOf(P(51.93, 75.34), P(52.45, 75.4), P(52.72, 75.9), P(52.4, 76.65), P(51.5, 76.86), P(49.4, 76.86), P(47.2, 76.86)), CarPark(48.75, 76.17, 8, false)),
        "airfield" to Yard(25, 49, rgb(122, 121, 115), listOf(P(27.93, 50.32), P(28.65, 50.26), P(29.0, 49.6), P(29.02, 48.2), P(29.05, 46.7)), CarPark(29.27, 47.75, 6, true), depth = 1.95),
        "government" to Yard(49, 49, rgb(126, 122, 114), emptyList()),
    )

    /** Runway of the airfield and the way to it from the hangars. */
    val runway = listOf(rect(21.8, 51.35, 9.6, 1.0), rect(26.195, 50.9, 0.55, 0.56))

    /** Rails: from the steel works to the east and under the derailed train. Middle of the track. */
    val rails = listOf(82.0 to 90.0, 58.0 to 76.0).zip(listOf(80.585, 10.33)) { (from, to), y -> P(from, y) to P(to, y) }

    /** Unpaved ways to the special places, from the back corner of their tiles. */
    val ways: Map<WorldPlace, List<Road>> = mapOf(
        WorldPlace.FUNFAIR to listOf(0.3 to listOf(P(2.9, 2.4), P(4.4, 3.0), P(7.5, 3.2), P(12.0, 3.0), P(22.0, 3.6))),
        WorldPlace.TRAIN to listOf(0.26 to listOf(P(0.8, 0.95), P(0.4, -1.0), P(1.0, -4.0), P(1.0, -9.0), P(0.6, -18.0))),
        WorldPlace.VILLAGE to listOf(
            0.3 to listOf(P(-20.0, 0.6), P(-9.0, 1.2), P(-3.0, 1.8), P(0.3, 1.6), P(1.5, 1.75), P(3.2, 1.6), P(6.0, 2.2), P(12.0, 2.0)),
            0.3 to listOf(P(1.9, -17.0), P(1.6, -9.0), P(1.55, -2.6), P(1.0, 0.6), P(1.4, 1.7), P(1.6, 3.2), P(1.2, 5.0), P(1.6, 11.0)),
        ),
        WorldPlace.RADIO_TELESCOPE to listOf(0.3 to listOf(P(2.9, 1.78), P(4.4, 2.0), P(8.0, 1.2), P(13.0, 1.0), P(22.0, 1.6))),
        WorldPlace.CAMP_SITE to listOf(0.24 to listOf(P(0.95, 0.35), P(0.9, 1.6), P(1.0, 2.8), P(1.5, 5.0), P(1.4, 11.0), P(1.8, 20.0))),
    ).mapValues { (p, l) -> l.map { (w, points) -> Road(w, curve(points.map { P(p.x - 1 + it.x, p.y - 1 + it.y) }, 18)) } }

    /** Fields around the farm and the wind farm. */
    val acres: List<Acre> = yards.values.flatMap { it.acres } + (WorldPlace.WIND_FARM.x - 1 to WorldPlace.WIND_FARM.y - 1).let { (x, y) ->
        listOf(
            Acre(x - 2.7, y - 0.6, 2.3, 2.1, rgb(124, 128, 74), true), Acre(x + 3.3, y + 0.5, 2.2, 1.8, rgb(142, 132, 84), false),
            Acre(x - 0.2, y + 3.3, 2.6, 1.6, rgb(108, 118, 66), true),
        )
    }

    val pit = ellipse(P(9.5, 80.7), 3.45, 2.7)
    val lake = wobbly(P(36.0, 92.15), 1.42)

    fun ellipse(m: P, rx: Double, ry: Double): Path2D = path(List(60) { val a = 2 * PI * it / 60; P(m.x + cos(a) * rx, m.y + sin(a) * ry) }, closed = true)

    /** The shore of the lake. */
    fun wobbly(m: P, q: Double): Path2D = path(
        List(90) { val a = 2 * PI * it / 90; P(m.x + cos(a) * q * (1 + 0.13 * sin(3 * a)) * 0.98, m.y + sin(a) * q * (1 + 0.1 * cos(2 * a)) * 1.25) }, closed = true,
    )

    /** The asphalt of [lines], all in one shape so that nothing is painted twice where two of them meet. */
    fun asphalt(lines: List<Road>, more: Double = 0.0): Area = Area().apply { lines.forEach { add(Area(it.shape(more))) } }

    private fun Road.shape(more: Double): Shape =
        BasicStroke((width + more).toFloat(), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND).createStrokedShape(path(points))

    /** Everything a base must not stand on, as shapes: roads, ways to the outposts, car parks, runway and rails. */
    fun paved(): List<Shape> = (roads + yards.values.mapNotNull { it.access }).map { it.shape(0.0) } +
        yards.values.mapNotNull { it.park }.map { rect(it.x, it.y, it.width, it.height) } + runway +
        rails.map { (a, b) -> rect(a.x, a.y - 0.15, b.x - a.x, 0.3) }
}

/** The bridge stands at the special place `BRIDGE`, its picture carries the road from [BRIDGE_X0] to [BRIDGE_X1]. */
const val BRIDGE_X0 = 25.88
const val BRIDGE_X1 = 31.12
const val BRIDGE_Y = 32.436
