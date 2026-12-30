package bayern.kickner.ruinborn.tools.scenery

import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.io.File
import java.util.stream.IntStream
import javax.imageio.ImageIO
import kotlin.math.exp
import kotlin.math.floor

/**
 * Turns the painted landscape into real ground. The painting says with its colors where meadow, earth, asphalt, concrete or water are, the
 * structure comes from the pictures of `tools/sprites/surfaces.py` (`assets-raw/ground`). They only hold the difference to their mean color, so
 * roads, yards, tints and markings stay exactly where they were painted.
 */
class Surface(root: File) {
    private class Tile(val w: Int, val h: Int, val rgb: IntArray)

    private val tiles = listOf("grass", "dry", "earth", "gravel", "asphalt", "concrete", "dead").map { name ->
        val img = ImageIO.read(File(root, "assets-raw/ground/$name.png"))
        Tile(img.width, img.height, img.getRGB(0, 0, img.width, img.height, null, 0, img.width))
    }

    /** Lays the structures over [img], which has one pixel per unit. */
    fun lay(img: BufferedImage, seed: Int = 0) {
        val px = (img.raster.dataBuffer as DataBufferInt).data
        val w = img.width
        val h = img.height
        val rows = BAND + 2 * EDGE
        val source = IntArray(w * rows)          // painted rows of this band and a little around it
        val soft = IntArray(w * rows)
        var before = IntArray(0)                 // the painted rows right above, they are already overwritten in the picture
        var top = 0
        while (top < h) {
            for (r in 0 until rows) {
                val y = (top - EDGE + r).coerceIn(0, h - 1)
                if (y < top && before.isNotEmpty()) System.arraycopy(before, (y - (top - EDGE)) * w, source, r * w, w) else System.arraycopy(px, y * w, source, r * w, w)
            }
            val next = source.copyOfRange(BAND * w, (BAND + EDGE) * w)
            blur(source, soft, w, rows)
            val first = top
            IntStream.range(0, minOf(BAND, h - top)).parallel().forEach { r -> row(px, source, soft, w, first + r, r + EDGE, rows, seed) }
            before = next
            top += BAND
        }
    }

    private fun row(out: IntArray, source: IntArray, soft: IntArray, w: Int, y: Int, r: Int, rows: Int, seed: Int) {
        val weight = DoubleArray(tiles.size)
        for (x in 0 until w) {
            // Borders between soft grounds are ragged, not drawn with a ruler.
            val nx = noise(x / 7.0, y / 5.0, seed + 1) - 0.5
            val ny = noise(x / 7.0, y / 5.0, seed + 2) - 0.5
            fun at(k: Double): Int = source[(r + (ny * k * 0.6).toInt()).coerceIn(0, rows - 1) * w + (x + (nx * k).toInt()).coerceIn(0, w - 1)]
            var c = at(9.0)
            if (hard(c) > 0.5 || hard(source[r * w + x]) > 0.5) c = at(1.6)
            val red = c shr 16 and 255
            val green = c shr 8 and 255
            val blue = c and 255
            val max = maxOf(red, green, blue, 1)
            val sat = (max - minOf(red, green, blue)).toDouble() / max
            val lum = 0.3 * red + 0.59 * green + 0.11 * blue
            val q = green / maxOf(red, 1).toDouble()
            val water = step(11.0, 20.0, (blue - red).toDouble())
            val firm = (1 - step(0.10, 0.17, sat)) * (1 - water)
            val meadow = step(0.955, 1.045, q)
            val hay = step(0.865, 0.94, q) * (1 - meadow)
            val bare = (1 - meadow - hay).coerceAtLeast(0.0)
            val stony = 1 - step(0.27, 0.33, sat)
            val live = (1 - firm) * (1 - water)
            val dead = 1 - step(94.0, 120.0, lum)
            weight[0] = live * meadow
            weight[1] = live * hay * (1 - stony) + live * bare * 0.12
            weight[2] = live * bare * (1 - stony) * (1 - dead)
            weight[3] = live * (hay + bare) * stony * (1 - dead)
            weight[4] = firm * (1 - step(94.0, 108.0, lum))
            weight[5] = firm * step(94.0, 108.0, lum)
            weight[6] = live * bare * dead + live * hay * stony * dead
            // The same picture from two places, mixed in large patches, hides that it repeats.
            val other = noise(x / 150.0, y / 95.0, seed + 5) + 0.30 * (noise(x / 9.0, y / 7.0, seed + 6) - 0.5) > 0.5
            var sum = 0.0
            var tr = 0.0
            var tg = 0.0
            var tb = 0.0
            for (i in weight.indices) {
                if (weight[i] < 0.02) continue
                val t = tiles[i]
                val v = t.rgb[Math.floorMod(if (other) y + 203 else y, t.h) * t.w + Math.floorMod(if (other) x + 371 else x, t.w)]
                val a = (v shr 16 and 255) / 128.0
                val b = (v shr 8 and 255) / 128.0
                val d = (v and 255) / 128.0
                val k = weight[i] * exp(3.2 * (b - 1))         // stones and blades on top win against the hollows of the other ground
                sum += k
                tr += a * k
                tg += b * k
                tb += d * k
            }
            if (sum < 1e-6) { sum = 1.0; tr = 1.0; tg = 1.0; tb = 1.0 }
            val s = soft[(r + (ny * 9).toInt()).coerceIn(0, rows - 1) * w + (x + (nx * 14).toInt()).coerceIn(0, w - 1)]
            val sharp = maxOf(firm, 0.45)
            val hill = 1 + RELIEF * live * (relief(x - 3.0, y + 2.0, seed) - relief(x + 3.0, y - 2.0, seed)) + 0.10 * live * (noise(x / 260.0, y / 160.0, seed + 9) - 0.5)
            val glint = if (water > 0) water * (18 * noise(x / 40.0, y / 9.0, seed + 11) - 4) else 0.0
            fun mix(shift: Int, t: Double): Int {
                val base = (c shr shift and 255) * sharp + (s shr shift and 255) * (1 - sharp)
                return ((base * (1 - water) * t / sum + base * water) * hill + glint).toInt().coerceIn(0, 255) shl shift
            }
            out[y * w + x] = mix(16, tr) or mix(8, tg) or mix(0, tb)
        }
    }

    private fun hard(c: Int): Double {
        val max = maxOf(c shr 16 and 255, c shr 8 and 255, c and 255, 1)
        return 1 - step(0.10, 0.17, (max - minOf(c shr 16 and 255, c shr 8 and 255, c and 255)).toDouble() / max)
    }

    private fun relief(x: Double, y: Double, seed: Int) = 0.6 * noise(x / 34.0, y / 20.0, seed + 7) + 0.4 * noise(x / 13.0, y / 8.0, seed + 8)

    /** Mean of the pixels around, first along the rows, then along the columns. */
    private fun blur(from: IntArray, to: IntArray, w: Int, rows: Int) {
        val half = IntArray(from.size)
        IntStream.range(0, rows).parallel().forEach { r ->
            var a = 0; var b = 0; var c = 0
            fun add(x: Int, k: Int) { val v = from[r * w + x.coerceIn(0, w - 1)]; a += k * (v shr 16 and 255); b += k * (v shr 8 and 255); c += k * (v and 255) }
            for (x in -SOFT..SOFT) add(x, 1)
            for (x in 0 until w) {
                half[r * w + x] = (a / SIZE shl 16) or (b / SIZE shl 8) or c / SIZE
                add(x + SOFT + 1, 1)
                add(x - SOFT, -1)
            }
        }
        IntStream.range(0, rows).parallel().forEach { r ->
            for (x in 0 until w) {
                var a = 0; var b = 0; var c = 0
                for (k in -SOFT / 2..SOFT / 2) { val v = half[(r + k).coerceIn(0, rows - 1) * w + x]; a += v shr 16 and 255; b += v shr 8 and 255; c += v and 255 }
                val n = SOFT / 2 * 2 + 1
                to[r * w + x] = (a / n shl 16) or (b / n shl 8) or c / n
            }
        }
    }

    private companion object {
        const val BAND = 256
        const val EDGE = 24
        const val SOFT = 8
        const val SIZE = 2 * SOFT + 1
        const val RELIEF = 0.55

        fun step(a: Double, b: Double, x: Double): Double = ((x - a) / (b - a)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

        private fun hash(x: Int, y: Int, s: Int): Double {
            var h = x * 374_761_393 + y * 668_265_263 + s * 1_274_126_177
            h = (h xor (h ushr 13)) * 1_103_515_245
            return ((h xor (h ushr 16)) and 0xFFFFFF) / 16_777_216.0
        }

        /** Smooth random values between 0 and 1. */
        fun noise(x: Double, y: Double, s: Int): Double {
            val a = floor(x).toInt()
            val b = floor(y).toInt()
            val u = (x - a).let { it * it * (3 - 2 * it) }
            val v = (y - b).let { it * it * (3 - 2 * it) }
            return (hash(a, b, s) * (1 - u) + hash(a + 1, b, s) * u) * (1 - v) + (hash(a, b + 1, s) * (1 - u) + hash(a + 1, b + 1, s) * u) * v
        }
    }
}
