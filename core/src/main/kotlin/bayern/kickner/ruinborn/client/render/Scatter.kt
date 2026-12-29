package bayern.kickner.ruinborn.client.render

/** When a thing stands on the map: always, only while an alliance holds the outpost beside it, or only while the zombies do. */
enum class Shown { ALWAYS, HELD, RUIN }

/**
 * A picture that is part of the landscape. [region] is its name in the atlas, empty for a fire. [footprint] = edge length in tiles, [small] =
 * nobody misses it from far away.
 */
data class ScatterKind(val region: String, val footprint: Int, val small: Boolean, val shown: Shown) {
    /** The tiles under it when it is drawn with tile (tx, ty), for a house the left one of the two behind its middle. */
    fun tilesUnder(tx: Int, ty: Int): List<Pair<Int, Int>> =
        if (footprint == 1) listOf(tx to ty)
        else (0 until footprint).flatMap { a -> (0 until footprint).map { b -> tx + 1 - footprint / 2 + a to ty - footprint / 2 + b } }

    companion object {
        /** `assets/world/scatter.txt`: one kind per line, its number in `scatter.bin` is that of the line. */
        fun read(text: String): List<ScatterKind> = text.lines().filter { it.isNotBlank() }.map { line ->
            val (region, footprint, small, shown) = line.split(' ')
            ScatterKind(if (region == FIRE) "" else region, footprint.toInt(), small.toBoolean(), Shown.valueOf(shown))
        }

        private const val FIRE = "fire"
    }
}

/**
 * Trees, rocks, cars and the whole ruined city per tile (`assets/world/scatter.bin`, painted by `:tools:paintScenery`), what the kinds mean
 * says [ScatterKind]. [size] tiles in each direction, [border] of them on every side lie outside the map.
 */
class Scatter(private val bytes: ByteArray, val size: Int, val border: Int) {
    private val start = IntArray(size * size)

    init {
        var i = 0
        for (tile in start.indices) {
            start[tile] = i
            i += 1 + count(i) * BYTES
        }
        require(i == bytes.size) { "scatter.bin passt nicht zu $size × $size Kacheln" }
    }

    private fun count(at: Int) = bytes[at].toInt() and 0xff

    /** Calls [draw] with kind, position in the tile (0 to 1) and size for everything on tile (tx, ty). */
    inline fun each(tx: Int, ty: Int, draw: (kind: Int, dx: Float, dy: Float, scale: Float) -> Unit) {
        val at = indexOf(tx, ty)
        if (at < 0) return
        for (i in 0 until valueAt(at)) {
            val b = at + 1 + i * BYTES
            draw(valueAt(b), valueAt(b + 1) / 255f, valueAt(b + 2) / 255f, valueAt(b + 3) / 100f)
        }
    }

    /** Start of a tile in the data, -1 outside. */
    fun indexOf(tx: Int, ty: Int): Int {
        val x = tx + border
        val y = ty + border
        return if (x in 0 until size && y in 0 until size) start[y * size + x] else -1
    }

    fun valueAt(i: Int): Int = bytes[i].toInt() and 0xff

    companion object {
        const val BYTES = 4
    }
}
