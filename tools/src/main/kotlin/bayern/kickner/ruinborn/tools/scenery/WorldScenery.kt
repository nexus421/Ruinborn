package bayern.kickner.ruinborn.tools.scenery

import java.awt.Color
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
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
const val WORLD_PX = 0.5
const val WORLD_CHUNK = 928

private val CENTER = P(50.5, 50.5)

/** Things that stand on the map without being objects of the game. The order is the kind number in `scatter.bin`. */
enum class Scatter { PINE, TREE, BUSH, ROCK, DEAD_TREE, WRECK, RUIN_0, RUIN_1, RUIN_2, RUIN_3, FIRE }

private class ScatterItem(val kind: Scatter, val dx: Double, val dy: Double, val scale: Double)

/**
 * Paints the world map: meadows, fields and forest outside, dead land with craters, the ruined city in the middle, roads and a dry river.
 * All of it is decoration. The client leaves out the scatter of a tile as soon as an object of the game stands on it.
 */
class WorldScenery(private val outposts: List<P>) {
    private val r = Random(77)
    private val grid = DoubleArray(NOISE * NOISE) { r.nextDouble() }

    private val roads = listOf(
        listOf(P(-10.0, 13.0), P(6.0, 15.0), P(17.0, 22.6), P(26.0, 30.0), P(34.0, 38.0), P(42.0, 45.0), P(48.0, 53.4), P(58.0, 57.0), P(67.0, 66.0), P(77.4, 83.2), P(88.0, 90.0), P(110.0, 98.0)),
        listOf(P(110.0, 5.0), P(92.0, 11.0), P(83.2, 22.8), P(72.0, 30.0), P(63.0, 36.0), P(55.6, 43.0), P(53.4, 47.4), P(48.0, 53.4), P(43.0, 57.0), P(36.0, 64.0), P(28.0, 72.0), P(22.8, 82.6), P(10.0, 90.0), P(-10.0, 97.0)),
        listOf(P(52.8, -10.0), P(54.0, 8.0), P(53.0, 26.0), P(55.0, 35.0), P(55.6, 43.0)),
        listOf(P(48.0, 53.4), P(47.4, 64.0), P(47.0, 74.0), P(48.4, 88.0), P(45.0, 110.0)),
        listOf(P(-10.0, 45.0), P(10.0, 48.6), P(26.0, 47.2), P(35.0, 45.6), P(42.0, 45.0)),
        listOf(P(58.0, 57.0), P(66.0, 54.0), P(74.0, 53.0), P(88.0, 52.4), P(110.0, 57.0)),
    ).map { curve(it, 18) }

    private val river = listOf(
        listOf(P(-10.0, 34.0), P(4.0, 32.6), P(14.0, 36.6), P(24.0, 36.0), P(31.0, 27.0), P(38.4, 20.4), P(40.0, 11.0), P(46.0, 3.0), P(47.0, -10.0)),
        listOf(P(110.0, 72.0), P(96.0, 69.0), P(86.0, 64.0), P(76.0, 67.4), P(70.6, 77.0), P(61.0, 83.0), P(57.0, 94.0), P(61.0, 110.0)),
    ).map { curve(it, 22) }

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
    private fun zone(x: Double, y: Double): Double {
        val d = hypot(x - CENTER.x, y - CENTER.y) + (noise(x * 0.45, y * 0.45) - 0.5) * 6
        return when {
            d > 30 -> ((34 - d) / 4).coerceIn(0.0, 1.0)
            else -> 1 + ((17 - d) / 3).coerceIn(0.0, 1.0)
        }
    }

    private fun near(lines: List<List<P>>, x: Double, y: Double, m: Double) = lines.any { l -> l.any { hypot(it.x - x, it.y - y) < m } }

    private fun any() = -BORDER + r.nextDouble() * (MAP + 2 * BORDER)

    fun ground(): BufferedImage {
        val span = MAP + 2 * BORDER
        val p = Paint((span * 2 * TILE_X * WORLD_PX).toInt(), (span * 2 * TILE_Y * WORLD_PX).toInt(), opaque = true)
        with(p) {
            fill(rect(0.0, 0.0, image.width.toDouble(), image.height.toDouble()), rgb(91, 95, 66))
            inTiles(span * TILE_X, 2 * BORDER * TILE_Y, WORLD_PX)
            land()
            farmland()
            city()
            river.forEach { riverBed(it) }
            roads.forEachIndexed { i, road -> road(road, if (i < 2) 0.66 else 0.5) }
            grit()
        }
        shade(p.image, span)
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
        if (zone(x, y) > 0.3 || near(river + roads, x, y, 2.4)) return@repeat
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

    private fun Paint.city() = repeat(1100) {
        val x = CENTER.x - 19 + r.nextDouble() * 38
        val y = CENTER.y - 19 + r.nextDouble() * 38
        if (zone(x, y) < 1.7) return@repeat
        val s = rect(x, y, 0.6 + r.nextDouble() * 1.4, 0.6 + r.nextDouble() * 1.4)
        fill(s, if (r.nextBoolean()) rgb(104, 100, 96, 0.4) else rgb(52, 50, 54, 0.4))
        stroke(s, rgb(30, 28, 32, 0.4), 0.03)
    }

    private fun Paint.riverBed(p: List<P>) {
        val s = path(p)
        stroke(s, rgb(70, 64, 46, 0.35), 3.0)
        stroke(s, rgb(58, 52, 40, 0.6), 2.5)
        stroke(s, rgb(141, 127, 98), 2.1)
        stroke(s, rgb(156, 141, 110), 1.3)
        p.forEachIndexed { i, (x, y) ->
            repeat(5) { blob(r, x + (r.nextDouble() - 0.5) * 2, y + (r.nextDouble() - 0.5) * 2, 0.05 + r.nextDouble() * 0.16, if (r.nextBoolean()) rgb(74, 66, 52, 0.5) else rgb(182, 168, 136, 0.45)) }
            if (i % 23 < 5) blob(r, x + (r.nextDouble() - 0.5) * 0.4, y + (r.nextDouble() - 0.5) * 0.4, 0.3 + r.nextDouble() * 0.3, rgb(84, 104, 108, 0.65))
        }
    }

    private fun Paint.road(p: List<P>, w: Double) {
        val s = path(p)
        stroke(s, rgb(96, 84, 60, 0.3), w + 0.5)
        stroke(s, rgb(110, 97, 72, 0.55), w + 0.2)
        stroke(s, rgb(77, 77, 80), w)
        stroke(s, rgb(214, 188, 106, 0.55), 0.05, round = false, dash = listOf(0.34, 0.5))
        p.forEach { (x, y) ->
            repeat(2) {
                val a = r.nextDouble() * 2 * PI
                blob(r, x + cos(a) * w * 0.5, y + sin(a) * w * 0.5, 0.05 + r.nextDouble() * 0.12, rgb(112, 100, 74, 0.7))
            }
            if (r.nextDouble() < 0.3) blob(r, x + (r.nextDouble() - 0.5) * w, y + (r.nextDouble() - 0.5) * w, 0.06 + r.nextDouble() * 0.14, rgb(34, 34, 38, 0.5))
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
        repeat(330) {
            val x = any()
            val y = any()
            if (zone(x, y) < 1) return@repeat
            val s = 0.3 + r.nextDouble() * 0.5
            blob(r, x, y, s * 1.25, rgb(120, 108, 88, 0.35), 1.0)
            blob(r, x, y, s, rgb(34, 30, 30, 0.55), 1.0)
            blob(r, x + 0.06, y + 0.06, s * 0.6, rgb(20, 18, 20, 0.55), 1.0)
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

    /**
     * Trees, rocks and ruins per tile, border included, rows of x inside rows of y. Per tile one byte with the number of things, per thing
     * four bytes: kind, position in the tile (0 to 255 for x and y), size in percent.
     */
    fun scatter(): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        val taken = outposts.flatMap { o -> (-1..1).flatMap { a -> (-1..1).map { b -> (o.x.toInt() + a) to (o.y.toInt() + b) } } }.toSet()
        for (ty in -BORDER until MAP + BORDER) for (tx in -BORDER until MAP + BORDER) {
            val items = if (tx to ty in taken) emptyList() else tile(tx, ty)
            out.writeByte(items.size)
            items.forEach {
                out.writeByte(it.kind.ordinal)
                out.writeByte((it.dx * 255).toInt())
                out.writeByte((it.dy * 255).toInt())
                out.writeByte((it.scale * 100).toInt())
            }
        }
        return bytes.toByteArray()
    }

    private fun tile(tx: Int, ty: Int): List<ScatterItem> {
        val x = tx + 0.5
        val y = ty + 0.5
        val z = zone(x, y)
        val f = noise(x * 0.33 + 20, y * 0.33 + 3)
        fun some(kind: Scatter, from: Double, more: Double) = ScatterItem(kind, r.nextDouble(), r.nextDouble(), from + r.nextDouble() * more)
        fun middle(kind: Scatter, scale: Double) = ScatterItem(kind, 0.5, 0.5, scale)
        return when {
            z < 0.75 -> when {
                near(roads, x, y, 0.7) || near(river, x, y, 1.6) -> emptyList()
                f > 0.58 -> List(if (f > 0.7) 5 else 3) { some(if (r.nextDouble() < 0.72) Scatter.PINE else Scatter.TREE, 1.0, 0.5) }
                r.nextDouble() < 0.1 -> listOf(some(listOf(Scatter.BUSH, Scatter.BUSH, Scatter.TREE, Scatter.ROCK).random(r), 0.9, 0.4))
                else -> emptyList()
            }
            z < 1.6 -> when {
                near(roads, x, y, 0.7) || near(river, x, y, 1.5) -> if (r.nextDouble() < 0.06) listOf(middle(Scatter.WRECK, 1.05)) else emptyList()
                f > 0.55 -> List(3) { some(Scatter.DEAD_TREE, 1.1, 0.6) }
                r.nextDouble() < 0.16 -> listOf(some(if (r.nextBoolean()) Scatter.ROCK else Scatter.DEAD_TREE, 0.9, 0.5))
                r.nextDouble() < 0.05 -> listOf(middle(Scatter.RUIN_3, 0.42))
                else -> emptyList()
            }
            near(roads, x, y, 0.85) -> if (r.nextDouble() < 0.18) listOf(middle(Scatter.WRECK, 1.05)) else emptyList()
            Math.floorMod(tx + ty * 3, 5) == 0 || r.nextDouble() < 0.1 -> when {
                r.nextDouble() < 0.3 -> listOf(middle(Scatter.DEAD_TREE, 1.2))
                r.nextDouble() < 0.4 -> listOf(middle(Scatter.FIRE, 0.9))
                else -> emptyList()
            }
            else -> listOf(middle(listOf(Scatter.RUIN_0, Scatter.RUIN_1, Scatter.RUIN_2, Scatter.RUIN_3).random(r), 0.46 + r.nextDouble() * 0.1))
        }
    }

    companion object {
        private const val NOISE = 140

        /** Factor per color channel at a distance from the center in tiles, also used by `WorldScenery` in the client. */
        fun gloom(d: Double): DoubleArray {
            val stops = listOf(doubleArrayOf(0.0, 0.50, 0.44, 0.44), doubleArrayOf(15.0, 0.74, 0.68, 0.64), doubleArrayOf(34.0, 1.0, 1.0, 1.0))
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
