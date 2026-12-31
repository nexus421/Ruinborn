package bayern.kickner.ruinborn.client.siege

import bayern.kickner.ruinborn.shared.siege.FIELD_H
import bayern.kickner.ruinborn.shared.siege.FIELD_W
import bayern.kickner.ruinborn.shared.siege.SiegeMap
import bayern.kickner.ruinborn.shared.siege.SiegeRandom
import bayern.kickner.ruinborn.shared.siege.SiegeTile
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A picture without a graphics card: [pixels] are `0xRRGGBB`, rows from top to bottom. Both sides are powers of two. */
class SoilPicture(val width: Int, val height: Int, val pixels: IntArray)

/** Where the field is on the screen: pixels per tile, and the middle of tile (0, 0). Rows count from top to bottom. */
class SiegeView(val width: Int, val height: Int, val tile: Float, val left: Float, val top: Float) {
    fun x(px: Float) = (px - left) / tile
    fun y(py: Float) = (py - top) / tile
}

/**
 * The ground of one run: meadow with bare spots, the road with a gravel edge, worn asphalt, cracks and a faded line. Every pixel knows its distance to
 * the middle of the road, so there are no seams, whatever the roads look like. It is painted once, in parts at the same time ([rows]).
 */
class SiegeGround(private val soil: Soils, map: SiegeMap, seed: Int, private val v: SiegeView) {
    /** The four soils, each 1024 × 512 pixels and without a seam at its edges. */
    class Soils(val grass: SoilPicture, val earth: SoilPicture, val gravel: SoilPicture, val asphalt: SoilPicture)

    private class Spot(val x: Float, val y: Float, val size: Float, val color: Int, val alpha: Float)
    private class Line(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val width: Float) {
        fun near(y: Float, extra: Float) = y > min(y0, y1) - extra && y < max(y0, y1) + extra
    }

    private val r = SiegeRandom(seed xor 0xabcdef)
    private fun next() = r.next().toFloat()
    private val x0 = v.x(0f)
    private val y0 = v.y(0f)

    /** Where each soil begins, so that not every run has the same tuft of grass in the corner. */
    private val shift = FloatArray(8) { next() * 9 }
    private val bare = List(26) { somewhere(0.7f + next() * 1.5f, 0, 0.85f) }
    private val light = List(40) { somewhere(1 + next() * 2, if (next() < 0.5f) 0x181C0C else 0x969660, 0.13f) }
    private val stains = map.tiles.distinct().filter { next() < 0.4f }.map { Spot(it.x + (next() - 0.5f) * 0.5f, it.y + (next() - 0.5f) * 0.5f, 0.16f + next() * 0.24f, 0x100F0D, 0.3f) }
    private val cracks = map.tiles.distinct().filter { next() < 0.3f }.flatMap(::crack)

    /** Lanes begin above the picture. */
    private val lanes = map.lanes.map { lane -> lane.segments.map { s -> Line(s.x.toFloat(), if (s.y < 0) min(y0, -1f) - 1 else s.y.toFloat(), (s.x + s.dx * s.length).toFloat(), (s.y + s.dy * s.length).toFloat(), 2 * HALF_ROAD) } }
    private val road = lanes.flatten().distinctBy { listOf(it.x0, it.y0, it.x1, it.y1) }
    private val dashes = lanes.flatMap(::dashes)

    /** Half a pixel, so that edges are smooth. */
    private val soft = 0.5f / v.tile

    private fun somewhere(size: Float, color: Int, alpha: Float) = Spot(x0 + next() * v.width / v.tile, y0 + next() * v.height / v.tile, size, color, alpha)

    /** Paints the rows [from] until [to] into [out], which holds the whole picture as `0xRRGGBB` from top to bottom. */
    fun rows(from: Int, to: Int, out: IntArray) {
        for (py in from until to) {
            val y = v.y(py + 0.5f)
            // Only what is in this row is looked at for its pixels.
            val rowLight = light.filter { abs(it.y - y) < it.size }.toTypedArray()
            val rowBare = bare.filter { abs(it.y - y) < it.size }.toTypedArray()
            val rowStains = stains.filter { abs(it.y - y) < it.size }.toTypedArray()
            val rowCracks = cracks.filter { it.near(y, 0.03f) }.toTypedArray()
            val rowDashes = dashes.filter { it.near(y, 0.05f) }.toTypedArray()
            val rowRoad = road.filter { it.near(y, SHOULDER) }.toTypedArray()
            for (px in 0 until v.width) out[py * v.width + px] = pixel(v.x(px + 0.5f), y, rowLight, rowBare, rowStains, rowCracks, rowDashes, rowRoad)
        }
    }

    private fun pixel(x: Float, y: Float, light: Array<Spot>, bare: Array<Spot>, stains: Array<Spot>, cracks: Array<Line>, dashes: Array<Line>, road: Array<Line>): Int {
        // Behind the wall it is dark, with the shadow of the wall on the ground.
        if (y > WALL_Y) return mix(mix(sample(soil.gravel, x, y, 4), 0x0E0E0B, 0.45f), 0x080806, 0.75f * (1 - (y - WALL_Y - 0.1f) / 0.52f).coerceIn(0f, 1f))
        var near = SHOULDER * SHOULDER
        for (s in road) near = min(near, distance2(x, y, s))
        val d = sqrt(near)
        val on = edge(HALF_ROAD - d, soft)
        var c = if (on < 1) meadow(x, y, light, bare) else 0
        if (d < SHOULDER && on < 1) {
            c = mix(c, sample(soil.gravel, x, y, 4), 0.83f * ((SHOULDER - d) / (SHOULDER - HALF_ROAD)).coerceIn(0f, 1f))
            c = mix(c, 0x141411, 0.5f * edge(HALF_ROAD + 0.025f - d, soft))
        }
        return if (on > 0) mix(c, asphalt(x, y, d, stains, cracks, dashes), on) else c
    }

    private fun meadow(x: Float, y: Float, light: Array<Spot>, bare: Array<Spot>): Int {
        var c = sample(soil.grass, x, y, 0)
        var green = 1f
        for (s in bare) s.at(x, y).let { q -> if (q < 1) green *= 1 - s.alpha * (if (q < 0.5f) 1 - q * 0.82f else (1 - q) * 1.18f) }
        if (green < 1) c = mix(c, sample(soil.earth, x, y, 2), 1 - green)
        for (s in light) s.at(x, y).let { q -> if (q < 1) c = mix(c, s.color, s.alpha * (1 - q)) }
        return c
    }

    private fun asphalt(x: Float, y: Float, d: Float, stains: Array<Spot>, cracks: Array<Line>, dashes: Array<Line>): Int {
        // Lighter where the tyres were.
        var a = mix(sample(soil.asphalt, x, y, 6), 0xE6E2D6, 0.16f * ((0.4f - d) / 0.35f).coerceIn(0f, 1f))
        for (s in stains) s.at(x, y).let { q -> if (q < 1) a = mix(a, s.color, s.alpha * (1 - q)) }
        for (l in cracks) {
            a = mix(a, 0xFFFFFF, 0.05f * edge(l.width / 2 - sqrt(distance2(x - 0.012f, y - 0.014f, l)), soft))
            a = mix(a, 0x0F0F10, 0.5f * edge(l.width / 2 - sqrt(distance2(x, y, l)), soft))
        }
        for (l in dashes) if (inside(l, x, y)) a = mix(a, 0xCEBE84, 0.5f)
        return a
    }

    /** 0 in the middle of a spot, 1 at its edge. */
    private fun Spot.at(px: Float, py: Float): Float {
        val dx = px - x
        val dy = py - y
        return sqrt(dx * dx + dy * dy) / size
    }

    /** A crack that branches and gets thinner. It never leaves the tile, so it never leaves the road either. */
    private fun crack(tile: SiegeTile): List<Line> {
        val out = mutableListOf<Line>()
        fun grow(fromX: Float, fromY: Float, direction: Float, length: Float, width: Float) {
            var x = fromX
            var y = fromY
            var a = direction
            val n = (length / CRACK_STEP).roundToInt()
            for (i in 0 until n) {
                a += (next() - 0.5f) * 0.9f
                val nx = x + cos(a) * CRACK_STEP
                val ny = y + sin(a) * CRACK_STEP
                if (max(abs(nx - tile.x), abs(ny - tile.y)) > 0.41f) return
                val w = width * (1 - 0.75f * i / n)
                out += Line(x, y, nx, ny, w)
                x = nx
                y = ny
                if (width > 0.014f && next() < 0.16f) grow(x, y, a + (if (next() < 0.5f) 1 else -1) * (0.6f + next() * 0.5f), length * 0.4f, w * 0.7f)
            }
        }
        grow(tile.x + (next() - 0.5f) * 0.4f, tile.y + (next() - 0.5f) * 0.4f, next() * 6.283f, 0.25f + next() * 0.25f, 0.018f)
        return out
    }

    /** The middle line, dash by dash along a lane. */
    private fun dashes(lane: List<Line>): List<Line> {
        val out = mutableListOf<Line>()
        var way = 0f
        for (p in lane) {
            val length = abs(p.x1 - p.x0) + abs(p.y1 - p.y0)
            val dx = (p.x1 - p.x0) / length
            val dy = (p.y1 - p.y0) / length
            var at = -(way % (DASH + GAP))
            while (at < length) {
                val from = max(0f, at)
                val to = min(length, at + DASH)
                if (to > from) out += Line(p.x0 + dx * from, p.y0 + dy * from, p.x0 + dx * to, p.y0 + dy * to, LINE)
                at += DASH + GAP
            }
            way += length
        }
        return out
    }

    private fun inside(l: Line, x: Float, y: Float): Boolean =
        if (l.y0 == l.y1) abs(y - l.y0) <= l.width / 2 && x in min(l.x0, l.x1)..max(l.x0, l.x1) else abs(x - l.x0) <= l.width / 2 && y in min(l.y0, l.y1)..max(l.y0, l.y1)

    private companion object {
        const val HALF_ROAD = 0.45f

        /** The gravel ends so far from the middle of the road. */
        const val SHOULDER = 0.65f
        const val DASH = 0.27f
        const val GAP = 0.29f
        const val LINE = 0.045f
        const val CRACK_STEP = 0.06f

        /** Middle of the wall. */
        const val WALL_Y = FIELD_H - 0.28f

        /** 1 inside, 0 outside, in between over the width of a pixel. */
        fun edge(d: Float, soft: Float): Float = ((d + soft) / (2 * soft)).coerceIn(0f, 1f)

        /** Squared distance to a line. */
        fun distance2(x: Float, y: Float, l: Line): Float {
            val dx = l.x1 - l.x0
            val dy = l.y1 - l.y0
            val t = (((x - l.x0) * dx + (y - l.y0) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
            val ex = x - l.x0 - t * dx
            val ey = y - l.y0 - t * dy
            return ex * ex + ey * ey
        }

        fun mix(a: Int, b: Int, t: Float): Int {
            if (t <= 0) return a
            val k = (t.coerceAtMost(1f) * 256).toInt()
            val r = ((a shr 16 and 255) * (256 - k) + (b shr 16 and 255) * k) shr 8
            val g = ((a shr 8 and 255) * (256 - k) + (b shr 8 and 255) * k) shr 8
            val l = ((a and 255) * (256 - k) + (b and 255) * k) shr 8
            return (r shl 16) or (g shl 8) or l
        }
    }

    /** Color of a soil at a place in tiles, smooth between its pixels. One picture covers the width of the field. */
    private fun sample(p: SoilPicture, x: Float, y: Float, soil: Int): Int {
        val scale = p.width / FIELD_W.toFloat()
        val fx = (x + shift[soil]) * scale + p.width * 8
        val fy = (y + shift[soil + 1]) * scale + p.height * 8
        val ix = fx.toInt()
        val iy = fy.toInt()
        val left = ix and p.width - 1
        val right = ix + 1 and p.width - 1
        val upper = (iy and p.height - 1) * p.width
        val lower = (iy + 1 and p.height - 1) * p.width
        return mix(mix(p.pixels[upper + left], p.pixels[upper + right], fx - ix), mix(p.pixels[lower + left], p.pixels[lower + right], fx - ix), fy - iy)
    }
}
