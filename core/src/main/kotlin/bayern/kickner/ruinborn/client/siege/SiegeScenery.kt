package bayern.kickner.ruinborn.client.siege

import bayern.kickner.ruinborn.shared.siege.SiegeMap
import bayern.kickner.ruinborn.shared.siege.SiegeRandom
import bayern.kickner.ruinborn.shared.siege.SiegeTile

/** Something beside the road. [region] is its picture in the atlas `siege`, ([x], [y]) its middle in tiles, [size] a factor. */
class SceneryItem(val region: String, val index: Int, val x: Float, val y: Float, val size: Float)

/** Trees, bushes, rocks, wrecks and ruins on the tiles that are neither road nor plot. Every run has its own, always the same for its number. */
object SiegeScenery {
    /** Half the size of each kind in tiles at size 1, without its shadow. `SiegePictureTest` compares it with the pictures. */
    val REACH = mapOf("tree" to 0.445f, "fir" to 0.275f, "bush" to 0.335f, "rock" to 0.385f, "car" to 0.385f, "ruin" to 0.42f)

    /** Nothing leaves its tile, so nothing ever lies on a road or a plot. */
    private const val ROOM = 0.48f

    /** Tiles from ([x0], [y0]) to ([x1], [y1]), wider than the field where the screen shows more. */
    fun of(map: SiegeMap, seed: Int, x0: Int, y0: Int, x1: Int, y1: Int): List<SceneryItem> {
        val r = SiegeRandom(seed xor 0x51ede)
        fun next() = r.next().toFloat()
        val busy = map.tiles.toSet() + map.spots
        val gaps = map.lanes.map { it.tiles.first().x }.toSet()
        val out = mutableListOf<SceneryItem>()
        fun put(kind: String, pictures: Int, x: Int, y: Int, size: Float) {
            val room = (ROOM - REACH.getValue(kind) * size).coerceAtLeast(0f) * 2
            out += SceneryItem("ground/$kind", r.below(pictures), x + (next() - 0.5f) * room, y + (next() - 0.5f) * room, size)
        }
        for (y in y0..y1) for (x in x0..x1) {
            if (SiegeTile(x, y) in busy || y < 0 && x in gaps) continue
            val z = next()
            when {
                z < 0.30f -> put("tree", 4, x, y, 0.84f + next() * 0.2f)
                z < 0.43f -> put("fir", 2, x, y, 0.95f + next() * 0.25f)
                z < 0.49f -> put("ruin", 3, x, y, 1f)
                z < 0.56f -> put("car", 8, x, y, 1f)
                z < 0.66f -> put("rock", 2, x, y, 0.7f + next() * 0.4f)
                z < 0.86f -> repeat(3) { put("bush", 2, x, y, 0.5f + next() * 0.35f) }
            }
        }
        // Flat things first, crowns of trees last, and from back to front.
        return out.sortedWith(compareBy({ it.region == "ground/tree" || it.region == "ground/fir" }, { it.y }))
    }
}
