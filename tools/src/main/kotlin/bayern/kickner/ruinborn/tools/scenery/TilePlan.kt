package bayern.kickner.ruinborn.tools.scenery

import bayern.kickner.ruinborn.shared.rules.Rules
import bayern.kickner.ruinborn.shared.world.Tile
import bayern.kickner.ruinborn.shared.world.WorldPlace
import java.awt.Color
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.awt.image.DataBufferByte
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random

/**
 * Turns the painted landscape into the signs of `shared/world/tiles.txt` (E-131), measured with the real pictures: a zombie group must
 * never vanish behind a tower, nor its level plate.
 */
class TilePlan(private val rules: Rules, private val city: CityPlan, private val sprites: CitySprites) {
    /** Something tall: picture and the middle of its footprint in tiles. */
    private class Tall(val picture: CitySprite, val x: Double, val y: Double) {
        val depth get() = x + y
    }

    private val tall: List<Tall> = city.lots.mapNotNull { l -> l.sprite?.let { Tall(it, l.x + l.size / 2.0, l.y + l.size / 2.0) } } +
        WorldPlace.entries.map { p -> Tall(sprites.places.first { it.name.uppercase() == p.name }, p.x + 0.5, p.y + 0.5) } +
        Land.yards.flatMap { (name, y) -> sprites.outposts.getValue(name).map { Tall(it, y.x + 1.5, y.y + 1.5) } }

    /** Share of a group on the tile, or of its plate in front of it, that something nearer covers. The plate is small, so it counts more. */
    private fun covered(x: Int, y: Int): Double = tall.maxOf { t ->
        if (t.depth <= x + y + 1.0 || t.picture.height < TALL) return@maxOf 0.0
        val sx = (x - y) * TILE_X - (t.x - t.y) * TILE_X
        val sy = (x + y + 1) * TILE_Y - (t.x + t.y) * TILE_Y
        if (abs(sx) > 400 || sy < -400) return@maxOf 0.0
        max(t.picture.covers(sx - 30, sy - 50, sx + 30, sy + 2), t.picture.covers(sx - 24, sy + 15, sx + 24, sy + 37) * 2.2)
    }

    /** Pixels of paved ground in the middle of every tile. */
    private val paved: BooleanArray = BufferedImage(MAP * FINE, MAP * FINE, BufferedImage.TYPE_BYTE_GRAY).let { img ->
        val g = img.createGraphics()
        g.transform = AffineTransform.getScaleInstance(FINE.toDouble(), FINE.toDouble())
        g.color = Color.WHITE
        Land.paved().forEach { g.fill(it) }
        val px = (img.raster.dataBuffer as DataBufferByte).data
        BooleanArray(MAP * MAP) { i ->
            val x0 = i % MAP * FINE + EDGE
            val y0 = i / MAP * FINE + EDGE
            (0 until FINE - 2 * EDGE).sumOf { b -> (0 until FINE - 2 * EDGE).count { a -> px[(y0 + b) * MAP * FINE + x0 + a] < 0 } } > 8
        }
    }

    private val yards = Land.yards.values.flatMap { y -> (0..2).flatMap { a -> (0..2).map { b -> y.x + a to y.y + b } } }.toSet()

    /**
     * The name of an outpost lies right in front of its yard, on top of everything. Whoever stood on these tiles would lose the plate with the
     * level under it.
     */
    private val named = Land.yards.values.flatMap { y -> (0..3).flatMap { i -> listOf(y.x + 4 to y.y + 1 + i, y.x + 1 + i to y.y + 4) } }.toSet()
    private val places = WorldPlace.entries.flatMap { p -> (-1..1).flatMap { a -> (-1..1).map { b -> p.x + a to p.y + b } } }.toSet() +
        (BRIDGE_X0.toInt()..BRIDGE_X1.toInt()).map { it to BRIDGE_Y.toInt() }

    private fun tile(x: Int, y: Int): Tile {
        if (x to y in yards) return Tile.OUTPOST
        if (x to y in places || Land.pit.contains(x + 0.5, y + 0.5) || Land.lake.contains(x + 0.5, y + 0.5)) return Tile.PLACE
        val free = covered(x, y) < HIDDEN && x to y !in named
        val road = if (city.contains(x, y)) city.isStreet(x, y) else paved[y * MAP + x]
        val built = city.lotAt(x, y)?.let { it.use == Use.BUILDING || it.use == Use.COTTAGES } ?: false
        return when {
            road -> if (free) Tile.ROAD else Tile.HIDDEN_ROAD
            free && built.not() -> Tile.OPEN
            else -> Tile.HOUSE
        }
    }

    val tiles: List<List<Tile>> = List(MAP) { y -> List(MAP) { x -> tile(x, y) } }

    /** How many groups and nests fit into a zone beside its fields, in the worst of many random orders. The server places them the same way. */
    fun room(zone: Int, fields: Int, orders: Int = 300): Int = (1..orders).minOf { seed ->
        val r = Random(seed)
        val used = yards.toHashSet()
        fun fits(q: Pair<Int, Int>) = (-1..1).none { a -> (-1..1).any { b -> q.first + a to q.second + b in used } }
        fun fill(limit: Int, ok: (Tile) -> Boolean): Int {
            var n = 0
            tiles.indices.flatMap { y -> tiles.indices.map { x -> x to y } }.filter { (x, y) -> rules.zoneOf(x, y) == zone && ok(tiles[y][x]) }.shuffled(r)
                .forEach { if (n < limit && fits(it)) { used += it; n++ } }
            return n
        }
        if (fill(fields) { it.fields } < fields) 0 else fill(Int.MAX_VALUE) { it.monsters }
    }

    /** Places for the boss in a zone: 3 × 3 open tiles. */
    fun bossPlaces(zone: Int): Int = (1 until MAP - 1).sumOf { y ->
        (1 until MAP - 1).count { x -> rules.zoneOf(x, y) == zone && (-1..1).all { a -> (-1..1).all { b -> tiles[y + b][x + a] == Tile.OPEN } } }
    }

    fun text(): String = tiles.joinToString("\n", postfix = "\n") { row -> row.joinToString("") { it.sign.toString() } }

    companion object {
        /** Covered share from which a tile counts as hidden, and the height in units from which something can hide anything. */
        private const val HIDDEN = 0.16
        private const val TALL = 45.0

        /** Pixels per tile and the edge of a tile that a road may touch without blocking it. */
        private const val FINE = 25
        private const val EDGE = 4
    }
}
