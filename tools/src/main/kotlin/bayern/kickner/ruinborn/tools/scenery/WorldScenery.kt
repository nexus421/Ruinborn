package bayern.kickner.ruinborn.tools.scenery

import bayern.kickner.ruinborn.shared.world.WorldPlace
import java.awt.Color
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Edge length of the map in tiles and painted border around it. */
const val MAP = 100
const val BORDER = 8

/** The landscape is painted with one pixel per unit. The app gets it at half that size, and the city and all sites also as they are. */
const val WORLD_PX = 1.0
const val WORLD_CHUNK = 928

/**
 * Paints the ground of the world map: meadows, fields and forest outside, dead land with craters, the ruined city in the middle, roads and a
 * dry river. Where the roads run and what stands beside them says [Land], the streets of the city come from [CityPlan].
 */
class WorldScenery(private val city: CityPlan, private val surface: Surface, private val waters: Waters) {
    private val r = Random(77)
    private val grid = DoubleArray(NOISE * NOISE) { r.nextDouble() }

    /** Smooth random hills between 0 and 1. */
    private fun noise(x: Double, y: Double): Double {
        val u = x + 20
        val v = y + 20
        val a = floor(u).toInt()
        val b = floor(v).toInt()
        fun s(t: Double) = t * t * (3 - 2 * t)
        fun at(i: Int, j: Int) = grid[Math.floorMod(i, NOISE) + Math.floorMod(j, NOISE) * NOISE]
        val fx = s(u - a)
        val fy = s(v - b)
        return (at(a, b) * (1 - fx) + at(a + 1, b) * fx) * (1 - fy) + (at(a, b + 1) * (1 - fx) + at(a + 1, b + 1) * fx) * fy
    }

    /** 0 = meadows, 1 = dead land, 2 = ruined city. Follows the zones of the map (radius 32 and 15) with frayed borders. */
    fun zone(x: Double, y: Double): Double {
        val d = hypot(x - CENTER.x, y - CENTER.y) + (noise(x * 0.45, y * 0.45) - 0.5) * 6
        return when {
            d > 30 -> ((34 - d) / 4).coerceIn(0.0, 1.0)
            else -> 1 + ((17 - d) / 3).coerceIn(0.0, 1.0)
        }
    }

    /** Above 0.58 there is forest, above 0.7 dense forest. */
    fun wood(x: Double, y: Double) = noise(x * 0.33 + 20, y * 0.33 + 3)

    private fun near(lines: List<List<P>>, x: Double, y: Double, m: Double) = lines.any { l -> l.any { hypot(it.x - x, it.y - y) < m } }

    private val pavedLines = Land.roads + Land.yards.values.mapNotNull { it.access } + Land.ways.values.flatten()
    private val sites: List<Rectangle2D> = Land.yards.values.map { rect(it.x - CLEARING, it.y - CLEARING, 3 + 2 * CLEARING, it.depth + 2 * CLEARING) } +
        Land.yards.values.mapNotNull { it.park }.map { rect(it.x, it.y, it.width, it.height) } + Land.acres.map { rect(it.x, it.y, it.w, it.h) } + Land.runway +
        Land.rails.map { (a, b) -> rect(a.x, a.y - 0.15, b.x - a.x, 0.3) } + WorldPlace.entries.map { rect(it.x - 1 - CLEARING, it.y - 1 - CLEARING, 3 + 2 * CLEARING, 3 + 2 * CLEARING) } +
        rect(BRIDGE_X0, BRIDGE_Y - 0.4, BRIDGE_X1 - BRIDGE_X0, 0.8)

    /** Whether a tree, a wreck or a crater at ([x], [y]) would reach into a road, a yard, a field or water. [space]: its own half width. */
    fun blocked(x: Double, y: Double, space: Double = 0.35): Boolean = craters.any { (c, q) -> hypot(c.x - x, c.y - y) < q + space } || taken(x, y, space)

    private fun taken(x: Double, y: Double, space: Double): Boolean = pavedLines.any { l -> l.points.any { hypot(it.x - x, it.y - y) < l.width / 2 + space } } ||
        near(Land.river, x, y, 1.15 + space) || sites.any { it.intersects(x - space, y - space, 2 * space, 2 * space) } ||
        listOf(Land.pit, Land.lake).any { it.intersects(x - space, y - space, 2 * space, 2 * space) } || city.contains(floor(x).toInt(), floor(y).toInt())

    private fun any() = -BORDER + r.nextDouble() * (MAP + 2 * BORDER)

    /** Holes in the dead land and their size, away from everything that is built and from each other. */
    private val craters: List<Pair<P, Double>> = Random(78).let { r ->
        buildList {
            repeat(330) {
                val p = P(-BORDER + r.nextDouble() * (MAP + 2 * BORDER), -BORDER + r.nextDouble() * (MAP + 2 * BORDER))
                val size = r.between(0.3, 0.8)
                if (zone(p.x, p.y) in 0.9..1.4 && taken(p.x, p.y, size * 1.25).not() && none { (q, s) -> distance(p, q) < s + size + 0.3 }) add(p to size)
            }
        }
    }

    fun ground(): BufferedImage {
        val span = MAP + 2 * BORDER
        val p = Paint((span * 2 * TILE_X * WORLD_PX).toInt(), (span * 2 * TILE_Y * WORLD_PX).toInt(), opaque = true)
        with(p) {
            fill(rect(0.0, 0.0, image.width.toDouble(), image.height.toDouble()), rgb(91, 95, 66))
            inTiles(span * TILE_X, 2 * BORDER * TILE_Y, WORLD_PX)
            land()
            farmland()
            grit()
            Land.river.forEach { riverBed(it) }
            waters.streams(this)
            val streets = CityGround(city)
            streets.surroundings(this)
            roads()
            SiteGround().paint(this)
            streets.paint(this)
            waters.ponds(this)
        }
        surface.lay(p.image)
        with(p) {
            craters()
            val tiles = g.transform
            inUnits(span * TILE_X, 2 * BORDER * TILE_Y, WORLD_PX)
            waters.gloss(this, tiles, g.transform)
        }
        shade(p.image, span)
        calm(p.image, span)
        return p.image
    }

    private fun Paint.land() {
        val colors = listOf(
            listOf(rgb(100, 108, 66), rgb(116, 118, 74), rgb(88, 98, 58), rgb(126, 116, 80)),
            listOf(rgb(104, 86, 64), rgb(118, 98, 72), rgb(88, 74, 58), rgb(96, 88, 70)),
            listOf(rgb(72, 69, 68), rgb(84, 80, 76), rgb(58, 56, 58), rgb(92, 84, 76)),
        )
        for (pass in 0..1) repeat(34_000) {
            val x = any()
            val y = any()
            val z = (zone(x, y) + (r.nextDouble() - 0.5) * 0.7).roundToInt().coerceIn(0, 2)
            blob(r, x, y, if (pass == 0) 0.8 + r.nextDouble() * 1.6 else 0.15 + r.nextDouble() * 0.8, colors[z].random(r).times(1.0, if (pass == 0) 0.55 else 0.3))
        }
    }

    /** Old fields outside. */
    private fun Paint.farmland() = repeat(300) { i ->
        val x = any()
        val y = any()
        if (zone(x, y) > 0.3 || near(Land.river + Land.roads.map { it.points }, x, y, 2.4) || blocked(x, y, 1.6)) return@repeat
        val w = 1.4 + r.nextDouble() * 2.2
        val h = 1.2 + r.nextDouble() * 1.6
        val lengthwise = r.nextBoolean()
        saved {
            g.translate(x, y)
            g.rotate((r.nextDouble() - 0.5) * 0.3)
            val s = rect(-w / 2, -h / 2, w, h)
            fill(s, listOf(rgb(132, 122, 72, 0.42), rgb(92, 80, 54, 0.4), rgb(112, 126, 66, 0.42))[i % 3])
            var k = -2.0
            while (k < 2) {
                if (lengthwise && k > -h / 2 && k < h / 2) stroke(line(P(-w / 2, k), P(w / 2, k)), rgb(60, 54, 34, 0.3), 0.05)
                if (lengthwise.not() && k > -w / 2 && k < w / 2) stroke(line(P(k, -h / 2), P(k, h / 2)), rgb(60, 54, 34, 0.3), 0.05)
                k += 0.16
            }
        }
    }

    private fun Paint.riverBed(p: List<P>) {
        val s = path(p)
        stroke(s, rgb(70, 64, 46, 0.35), 3.0)
        stroke(s, rgb(58, 52, 40, 0.6), 2.5)
        stroke(s, rgb(141, 127, 98), 2.1)
        stroke(s, rgb(156, 141, 110), 1.3)
        p.forEachIndexed { i, (x, y) ->
            repeat(5) { blob(r, x + (r.nextDouble() - 0.5) * 2, y + (r.nextDouble() - 0.5) * 2, 0.05 + r.nextDouble() * 0.16, if (r.nextBoolean()) rgb(74, 66, 52, 0.5) else rgb(182, 168, 136, 0.45)) }
            // Dried mud where the last pools have been.
            if (i % 23 < 5) blob(r, x + (r.nextDouble() - 0.5) * 1.1, y + (r.nextDouble() - 0.5) * 1.1, 0.2 + r.nextDouble() * 0.25, rgb(112, 98, 72, 0.4))
        }
    }

    /** All main roads layer by layer, so that where two of them meet no shoulder lies on the asphalt of the other. */
    private fun Paint.roads() {
        fill(Land.asphalt(Land.roads, 0.5), rgb(96, 84, 60, 0.3))
        fill(Land.asphalt(Land.roads, 0.2), rgb(110, 97, 72, 0.55))
        fill(Land.asphalt(Land.roads), rgb(77, 77, 80))
        Land.roads.forEach { road ->
            // Lines along both edges and a broken one in the middle.
            stroke(path(road.points), rgb(200, 197, 184, 0.42), road.width - 0.07, round = false)
            stroke(path(road.points), rgb(77, 77, 80), road.width - 0.105, round = false)
            stroke(path(road.points), rgb(204, 200, 184, 0.62), 0.035, round = false, dash = listOf(0.34, 0.5))
            road.every(0.5).forEach { (p, _) ->
                val (x, y) = p
                repeat(2) {
                    val a = r.nextDouble() * 2 * PI
                    blob(r, x + cos(a) * road.width * 0.5, y + sin(a) * road.width * 0.5, 0.05 + r.nextDouble() * 0.12, rgb(112, 100, 74, 0.7))
                }
                if (r.nextDouble() < 0.3) blob(r, x + (r.nextDouble() - 0.5) * road.width, y + (r.nextDouble() - 0.5) * road.width, 0.06 + r.nextDouble() * 0.14, rgb(34, 34, 38, 0.5))
            }
        }
    }

    private fun Paint.grit() {
        repeat(62_000) {
            val x = any()
            val y = any()
            if (zone(x, y) < 0.8) {
                val k = 0.06 + r.nextDouble() * 0.07
                stroke(line(P(x - k, y - k * 1.2), P(x, y), P(x - k * 1.2, y - k * 0.5)), if (r.nextBoolean()) rgb(60, 76, 38, 0.7) else rgb(158, 158, 98, 0.55), 0.022)
            } else {
                blob(r, x, y, 0.02 + r.nextDouble() * 0.05, if (r.nextBoolean()) rgb(34, 30, 28, 0.5) else rgb(156, 146, 128, 0.35))
            }
        }
        repeat(1700) {
            var p = P(any(), any())
            if (zone(p.x, p.y) < 0.8) return@repeat
            val points = mutableListOf(p)
            repeat(6) {
                p = P(p.x + (r.nextDouble() - 0.5) * 0.8, p.y + (r.nextDouble() - 0.5) * 0.8)
                points += p
            }
            stroke(path(points), rgb(30, 24, 22, 0.55), 0.025)
        }
        craters.forEach { (p, s) ->
            blob(r, p.x, p.y, s * 1.35, rgb(120, 106, 86, 0.40), 1.0)
            blob(r, p.x, p.y, s * 0.9, rgb(70, 60, 52, 0.55), 1.0)
        }
    }

    /** Light and shadow of the craters: the sun comes from the front left, so it hits the rim there from outside and the slope opposite. */
    private fun Paint.craters() = craters.forEach { (p, s) ->
        val dx = 0.10 * s
        val dy = 0.24 * s
        for (k in 0..7) {
            val q = s * (1.22 - k * 0.028)
            fill(ragged(p.x + dx * 0.7, p.y + dy * 0.7, q), rgb(236, 214, 176, 0.045))
        }
        for (k in 0..11) fill(ragged(p.x + dx * (1 - k / 11.0), p.y + dy * (1 - k / 11.0), s * (0.98 - k * 0.055)), rgb(14, 11, 10, 0.085))
        for (k in 0..7) fill(ragged(p.x - dx * 1.9, p.y - dy * 1.7, s * (0.56 - k * 0.055)), rgb(214, 186, 148, 0.040))
    }

    /** A circle with a frayed edge that always looks the same around one place. */
    private fun ragged(x: Double, y: Double, radius: Double) = path(
        List(26) {
            val a = it / 26.0 * 2 * PI
            val k = radius * (0.88 + 0.24 * noise(x.toInt() * 3.1 + cos(a) * 1.6, y.toInt() * 2.3 + sin(a) * 1.6))
            P(x + cos(a) * k, y + sin(a) * k)
        },
        closed = true,
    )

    /**
     * The app lays its grain ([detail]) over the whole ground, and on smooth water every spot of it can be seen. So the water gets the opposite of it
     * beforehand.
     */
    private fun calm(img: BufferedImage, span: Int) {
        val px = (img.raster.dataBuffer as DataBufferInt).data
        val grain = detail()
        val n = grain.width
        IntStream.range(0, img.height).parallel().forEach { row ->
            for (col in 0 until img.width) {
                val sx = (col + 0.5) / WORLD_PX - span * TILE_X
                val sy = (row + 0.5) / WORLD_PX - 2 * BORDER * TILE_Y
                if (waters.covers(sx / (2 * TILE_X) + sy / (2 * TILE_Y), -sx / (2 * TILE_X) + sy / (2 * TILE_Y)).not()) continue
                // One pixel of the grain is one unit, see `Assets.DETAIL`.
                val k = 128.0 / (grain.getRGB(Math.floorMod(floor(sx).toInt(), n), Math.floorMod(floor(sy).toInt(), n)) and 255).coerceAtLeast(60)
                val c = px[row * img.width + col]
                fun mix(shift: Int) = ((c shr shift and 255) * k).toInt().coerceIn(0, 255) shl shift
                px[row * img.width + col] = mix(16) or mix(8) or mix(0)
            }
        }
    }

    /** Gloom towards the center and darkness beyond the border of the map. */
    private fun shade(img: BufferedImage, span: Int) {
        val px = (img.raster.dataBuffer as DataBufferInt).data
        IntStream.range(0, img.height).parallel().forEach { row ->
            for (col in 0 until img.width) {
                val sx = (col + 0.5) / WORLD_PX - span * TILE_X
                val sy = (row + 0.5) / WORLD_PX - 2 * BORDER * TILE_Y
                val x = sx / (2 * TILE_X) + sy / (2 * TILE_Y)
                val y = -sx / (2 * TILE_X) + sy / (2 * TILE_Y)
                val out = maxOf(-x, x - MAP, -y, y - MAP) / (BORDER - 1)
                val dark = out.coerceIn(0.0, 1.0)
                val c = gloom(hypot(x - CENTER.x, y - CENTER.y))
                val i = row * img.width + col
                fun mix(shift: Int, k: Double, to: Int): Int {
                    val v = (px[i] shr shift and 255) * k
                    return (v + (to - v) * dark).toInt().coerceIn(0, 255) shl shift
                }
                px[i] = mix(16, c[0], DARKNESS.red) or mix(8, c[1], DARKNESS.green) or mix(0, c[2], DARKNESS.blue)
            }
        }
    }

    companion object {
        private const val NOISE = 140

        /** Free space around yards and places, so that no wood hides them. */
        private const val CLEARING = 0.45

        /** Factor per color channel at a distance from the center in tiles. The city has its own muted colors and stays as it is. */
        fun gloom(d: Double): DoubleArray {
            val stops = listOf(doubleArrayOf(0.0, 1.0, 1.0, 1.0), doubleArrayOf(17.5, 1.0, 1.0, 1.0), doubleArrayOf(20.5, 0.82, 0.76, 0.73), doubleArrayOf(34.0, 1.0, 1.0, 1.0))
            val i = stops.indexOfLast { it[0] <= d }
            if (i == stops.size - 1) return doubleArrayOf(1.0, 1.0, 1.0)
            val t = (d - stops[i][0]) / (stops[i + 1][0] - stops[i][0])
            return DoubleArray(3) { stops[i][it + 1] + (stops[i + 1][it + 1] - stops[i][it + 1]) * t }
        }

        /** Seamless gray texture that is laid over the ground when zoomed in. 128 changes nothing, darker and brighter spots give detail. */
        fun detail(): BufferedImage {
            val r = Random(5)
            val size = 512
            val p = Paint(size, size, opaque = true)
            p.fill(rect(0.0, 0.0, size.toDouble(), size.toDouble()), Color(128, 128, 128))
            repeat(9000) {
                val x = r.nextDouble() * size
                val y = r.nextDouble() * size
                val big = it < 500
                val c = if (r.nextBoolean()) rgb(255, 255, 255, 0.03 + r.nextDouble() * 0.10) else rgb(0, 0, 0, 0.03 + r.nextDouble() * 0.12)
                val s = if (big) 8 + r.nextDouble() * 26 else 0.7 + r.nextDouble() * 2.6
                val a = r.nextDouble() * 0.6 - 0.3
                val k = if (big) c.times(1.0, 0.03) else c
                for (ox in listOf(-size, 0, size)) for (oy in listOf(-size, 0, size)) {
                    if (x + ox < -40 || x + ox > size + 40 || y + oy < -40 || y + oy > size + 40) continue
                    p.fill(p.oval(x + ox, y + oy, s, s * 0.5, a), k)
                }
            }
            return p.image
        }
    }
}
