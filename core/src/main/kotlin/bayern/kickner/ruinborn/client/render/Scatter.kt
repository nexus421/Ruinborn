package bayern.kickner.ruinborn.client.render

/**
 * Trees, rocks and ruins of the world map per tile (`assets/world/scatter.bin`, painted by `:tools:paintScenery`). [size] tiles in each
 * direction, [border] of them on every side lie outside the map.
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
