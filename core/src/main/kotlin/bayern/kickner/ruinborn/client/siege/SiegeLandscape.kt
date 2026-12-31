package bayern.kickner.ruinborn.client.siege

import bayern.kickner.ruinborn.shared.siege.FIELD_W
import bayern.kickner.ruinborn.shared.siege.SiegeMap
import com.badlogic.gdx.graphics.g2d.TextureAtlas.AtlasRegion
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** The own wall grows with the HQ. */
fun siegeWall(hq: Int): String = when {
    hq >= 75 -> "steel"
    hq >= 20 -> "concrete"
    hq >= 5 -> "scrap"
    else -> "logs"
}

/** Pictures of the atlas `siege` that lie in memory: [pixels] are `0xRRGGBBAA`, rows from top to bottom. */
class PixelPage(val width: Int, private val pixels: IntArray) {
    /** Color at a place inside of [r] between the pixels, as opacity and colors that are multiplied by it. Outside of the picture is nothing. */
    fun sample(r: AtlasRegion, x: Float, y: Float, out: FloatArray) {
        val fx = x - 0.5f
        val fy = y - 0.5f
        val ix = floor(fx).toInt()
        val iy = floor(fy).toInt()
        for (j in 0..1) for (i in 0..1) {
            val px = ix + i
            val py = iy + j
            if (px !in 0 until r.regionWidth || py !in 0 until r.regionHeight) continue
            val share = (if (i == 0) 1 - (fx - ix) else fx - ix) * (if (j == 0) 1 - (fy - iy) else fy - iy)
            val c = pixels[(r.regionY + py) * width + r.regionX + px]
            val alpha = (c and 255) / 255f * share
            if (alpha == 0f) continue
            out[0] += alpha
            out[1] += (c ushr 24) * alpha
            out[2] += (c ushr 16 and 255) * alpha
            out[3] += (c ushr 8 and 255) * alpha
        }
    }
}

/**
 * Everything of a run that never moves, painted into one picture: meadow and road, trees, wrecks and ruins, and the own wall with its gate. So the
 * field costs a single picture per frame, however much stands on it. [region] gives a picture of the atlas, [page] its pixels.
 */
class SiegeLandscape(private val ground: SiegeGround, map: SiegeMap, seed: Int, hq: Int, private val v: SiegeView, private val page: PixelPage, private val region: (String, Int) -> AtlasRegion) {
    /** A picture with its middle at ([x], [y]) in tiles, and where it ends to the left and right. */
    private class Stamp(val r: AtlasRegion, val x: Float, val y: Float, val size: Float, val from: Float = -1e6f, val to: Float = 1e6f)

    private val firstTile = floor(v.x(0f)).toInt() - 1
    private val lastTile = ceil(v.x(v.width.toFloat())).toInt() + 1
    private val scenery = SiegeScenery.of(map, seed, firstTile, floor(v.y(0f)).toInt() - 1, lastTile, LAST_ROW).map { Stamp(region(it.region, it.index), it.x, it.y, it.size) }
    private val gate = map.gateX.toFloat()
    private val wall: List<Stamp>
    private val door: List<Stamp>

    init {
        val kind = siegeWall(hq)
        val piece = region("wall/$kind/wall", -1)
        val right = generateSequence(gate + 1.6f) { it + 2 }.takeWhile { it < lastTile + 2 }.map { Stamp(piece, it, WALL, 1f, from = gate + 0.6f) }
        val left = generateSequence(gate - 1.6f) { it - 2 }.takeWhile { it > firstTile - 2 }.map { Stamp(piece, it, WALL, 1f, to = gate - 0.6f) }
        wall = (right + left).toList()
        door = listOf(Stamp(region("wall/$kind/door", -1), gate, WALL, 1f)) + listOf(-1, 1).map { Stamp(region("wall/$kind/post", -1), gate + it * 0.84f, WALL - 0.02f, 1f) }
    }

    /** Paints the rows [from] until [to] into [out]. Different rows can be painted at the same time. */
    fun rows(from: Int, to: Int, out: IntArray) {
        ground.rows(from, to, out)
        scenery.forEach { stamp(it, from, to, out) }
        wall.forEach { stamp(it, from, to, out) }
        // The dark gap below the door.
        for (py in max(from, pixelY(WALL - 0.1f)) until min(to, pixelY(WALL + 0.2f))) for (px in max(0, pixelX(gate - 0.6f)) until min(v.width, pixelX(gate + 0.6f))) {
            val at = py * v.width + px
            out[at] = blend(out[at], 0.55f, 12f * 0.55f, 12f * 0.55f, 10f * 0.55f)
        }
        door.forEach { stamp(it, from, to, out) }
    }

    private fun pixelX(tx: Float) = (v.left + tx * v.tile).toInt()
    private fun pixelY(ty: Float) = (v.top + ty * v.tile).toInt()

    private fun stamp(s: Stamp, from: Int, to: Int, out: IntArray) {
        val r = s.r
        val k = v.tile / PIXELS * s.size
        // The atlas has cut off empty edges, its offset counts from below.
        val left = v.left + s.x * v.tile + (r.offsetX - r.originalWidth / 2) * k
        val top = v.top + s.y * v.tile + (r.originalHeight - r.regionHeight - r.offsetY - r.originalHeight / 2) * k
        val x0 = max(max(0, floor(left).toInt()), if (s.from < -1e5f) 0 else pixelX(s.from))
        val x1 = min(min(v.width, ceil(left + r.regionWidth * k).toInt()), if (s.to > 1e5f) v.width else pixelX(s.to))
        val sum = FloatArray(4)
        for (py in max(from, floor(top).toInt()) until min(to, ceil(top + r.regionHeight * k).toInt())) for (px in x0 until x1) {
            sum.fill(0f)
            // Four samples per pixel: the pictures are larger than they are shown.
            for (j in 0..1) for (i in 0..1) page.sample(r, (px + 0.25f + i * 0.5f - left) / k, (py + 0.25f + j * 0.5f - top) / k, sum)
            if (sum[0] == 0f) continue
            val at = py * v.width + px
            out[at] = blend(out[at], sum[0] / 4, sum[1] / 4, sum[2] / 4, sum[3] / 4)
        }
    }

    private fun blend(below: Int, alpha: Float, r: Float, g: Float, b: Float): Int {
        val rest = 1 - alpha
        fun channel(old: Int, new: Float) = (old * rest + new + 0.5f).toInt().coerceIn(0, 255)
        return (channel(below shr 16 and 255, r) shl 16) or (channel(below shr 8 and 255, g) shl 8) or channel(below and 255, b)
    }

    companion object {
        /** All pictures of the minigame have so many pixels per tile. */
        const val PIXELS = 144f

        /** Middle of the wall. */
        const val WALL = 12.72f

        /** Below there is no room between road and wall. */
        private const val LAST_ROW = 11
    }
}
