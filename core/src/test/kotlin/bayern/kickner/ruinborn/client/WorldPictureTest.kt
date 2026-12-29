package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.Scatter
import bayern.kickner.ruinborn.client.render.ScatterKind
import bayern.kickner.ruinborn.client.render.Shown
import bayern.kickner.ruinborn.client.render.SpriteMap
import bayern.kickner.ruinborn.client.render.gfx.BuildingSprite
import bayern.kickner.ruinborn.client.render.gfx.CitySprite
import bayern.kickner.ruinborn.client.render.gfx.DecoSprite
import bayern.kickner.ruinborn.client.render.gfx.Dir
import bayern.kickner.ruinborn.client.render.gfx.FortressSprite
import bayern.kickner.ruinborn.client.render.gfx.OutpostSprite
import bayern.kickner.ruinborn.client.render.gfx.PlaceSprite
import bayern.kickner.ruinborn.client.render.gfx.SpriteDef
import bayern.kickner.ruinborn.client.render.gfx.UnitAction
import bayern.kickner.ruinborn.client.render.middleOf
import bayern.kickner.ruinborn.client.render.zombieGroup
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.MapObjectDto
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.world.Tile
import bayern.kickner.ruinborn.shared.world.WorldPlace
import bayern.kickner.ruinborn.shared.world.WorldPlan
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The painted landscape and what stands on it: nothing overlaps in the wrong order, and nothing stands where the rules say it cannot (E-132). */
class WorldPictureTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "assets/world/scatter.bin").isFile }
    private val scatter = Scatter(File(root, "assets/world/scatter.bin").readBytes(), 116, 8)
    private val kinds = ScatterKind.read(File(root, "assets/world/scatter.txt").readText())
    private val defs: Map<String, SpriteDef> = (DecoSprite.entries.map { it.def } + CitySprite.entries.map { it.def }).associateBy { it.region }

    /** A thing in the order the app draws it. [x] and [y] = middle of its foot in tiles. */
    private inner class Thing(val kind: ScatterKind, val tx: Int, val ty: Int, val x: Float, val y: Float, scale: Float) {
        private val def = defs[kind.region]
        private val k = if (def == null) 0f else scale / def.scale
        val half = kind.footprint / 2f
        val house get() = kind.footprint > 1 || "cottage" in kind.region
        private val sx = (x - y) * 64
        private val sy = -(x + y) * 32

        // Edge of the picture on the screen, a little smaller because its corners are empty.
        val left = sx - (def?.anchorX ?: 0) * k * 0.8f
        val right = sx + ((def?.width ?: 0) - (def?.anchorX ?: 0)) * k * 0.8f
        val bottom = sy - (def?.anchorY ?: 0) * k * 0.8f
        val top = sy + ((def?.height ?: 0) - (def?.anchorY ?: 0)) * k * 0.9f

        fun overlaps(o: Thing) = left < o.right && o.left < right && bottom < o.top && o.bottom < top

        /** Whether this stands behind [o], seen from the camera: houses have an extent, everything else is a point. */
        fun behind(o: Thing): Boolean = when {
            house && o.house -> x + half <= o.x - o.half + EDGE || y + half <= o.y - o.half + EDGE
            o.house -> x < o.x - o.half * WALL || y < o.y - o.half * WALL
            house -> o.x > x + half * WALL || o.y > y + half * WALL
            else -> x + y < o.x + o.y - 0.02f
        }

        override fun toString() = "${kind.region} ${"%.2f/%.2f".format(x, y)}"
    }

    /** Everything in drawing order: line by line, see `MapRenderer.render`. */
    private val drawn: List<Thing> = buildList {
        for (sum in -16..214) for (tx in -8..107) scatter.each(tx, sum - tx) { kind, dx, dy, scale -> add(Thing(kinds[kind], tx, sum - tx, tx + dx, sum - tx + dy, scale)) }
    }

    @Test
    fun everythingHasAPicture() {
        assertEquals(emptyList(), kinds.map { it.region }.filter { it.isNotEmpty() && it !in defs })
        assertTrue(drawn.size > 10_000 && drawn.any { it.kind.region.isEmpty() }, "auch die Feuer sind dabei")
        // The city shows every kind of building.
        val missing = CitySprite.entries.filter { it.footprint > 1 }.map { it.def.region } - drawn.map { it.kind.region }.toSet()
        assertTrue(missing.size <= 4, "ungenutzt: $missing")
        CitySprite.entries.forEach { s -> kinds.filter { it.region == s.def.region }.forEach { assertEquals(s.footprint to s.small, it.footprint to it.small) } }
    }

    @Test
    fun nothingBehindIsDrawnOverSomethingInFront() {
        val byColumn = drawn.withIndex().groupBy { (_, t) -> ((t.left + t.right) / 2 / 256).toInt() }
        val wrong = mutableListOf<String>()
        byColumn.forEach { (column, list) ->
            val near = list + byColumn[column + 1].orEmpty()
            list.forEach { (i, a) ->
                near.forEach { (j, b) ->
                    if (i != j && a.overlaps(b)) {
                        val (first, second) = if (i < j) a to b else b to a
                        if (second.behind(first) && first.kind.shown.let { s -> s == Shown.ALWAYS || second.kind.shown == Shown.ALWAYS || s == second.kind.shown }) wrong += "$second über $first"
                    }
                }
            }
        }
        assertEquals(emptyList(), wrong.distinct().take(20), "${wrong.size} falsche Überlappungen")
    }

    @Test
    fun treesOfOneTileKeepADistance() {
        val trees = drawn.filter { it.kind.region in setOf("deco/pine", "deco/tree", "deco/dead_tree") }.groupBy { it.tx to it.ty }
        assertTrue(trees.values.count { it.size > 2 } > 1_000)
        trees.values.forEach { l -> l.forEachIndexed { i, a -> l.drop(i + 1).forEach { b -> assertTrue((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y) > 0.1f, "$a neben $b") } } }
    }

    @Test
    fun housesStandOnTheirTilesAndNothingOnYardsAndPlaces() {
        drawn.filter { it.house && WorldPlan.at(it.tx, it.ty) != Tile.OPEN || it.kind.footprint > 1 }.forEach { h ->
            h.kind.tilesUnder(h.tx, h.ty).forEach { (x, y) -> assertEquals(Tile.HOUSE, WorldPlan.at(x, y), "$h bei $x/$y") }
            // The tile it is drawn with lies behind its middle.
            if (h.kind.footprint > 1) assertEquals(h.x + h.y - 1, (h.tx + h.ty).toFloat(), 0.02f, "$h")
        }
        drawn.forEach { t -> assertTrue(WorldPlan.at(t.tx, t.ty).let { it != Tile.PLACE && it != Tile.OUTPOST }, "$t auf ${WorldPlan.at(t.tx, t.ty)}") }
    }

    @Test
    fun carParksFillUpWhereAnAllianceLives() {
        val sites = BalanceCodec.default.outposts.sites
        val near = sites.associateWith { s -> drawn.filter { max(abs(it.tx - s.x), abs(it.ty - s.y)) <= 6 }.groupingBy { it.kind.shown }.eachCount() }
        val withCarPark = near.filterValues { it[Shown.HELD] != null }
        assertEquals(sites.size - 2, withCarPark.size, "alle außer der Farm, deren Autos im Hof stehen, und dem Regierungsviertel")
        // Nobody else is close enough to be mixed up with them.
        assertTrue(drawn.filter { it.kind.shown != Shown.ALWAYS }.all { t -> sites.count { s -> max(abs(t.tx - s.x), abs(t.ty - s.y)) <= 6 } == 1 })
    }

    @Test
    fun newPicturesMatchTheCatalog() {
        val atlases = listOf("game", "world").flatMap { TextureAtlas.TextureAtlasData(FileHandle(File(root, "assets/atlas/$it.atlas")), FileHandle(File(root, "assets/atlas")), false).let { a ->
            assertTrue(a.pages.all { p -> p.width <= 2048 && p.height <= 2048 }, "Seiten höchstens 2048 × 2048 (Android)")
            a.regions.toList()
        } }.groupBy { it.name }
        (CitySprite.entries.map { it.def } + FortressSprite.entries.map { it.def }).forEach { d ->
            val r = atlases[d.region]?.single() ?: error("${d.region} fehlt")
            assertEquals(d.width to d.height, r.originalWidth to r.originalHeight, d.region)
        }
        (OutpostSprite.entries.flatMap { listOf(it.ruin, it.held) } + PlaceSprite.entries.map { it.def }).forEach { d ->
            val (w, h) = java.io.DataInputStream(File(root, "assets/${d.region}.png").inputStream()).use { it.skipBytes(16); it.readInt() to it.readInt() }
            assertEquals(d.width to d.height, w to h, d.region)
            // They must stay on their 3 × 3 tiles, whatever stands beside them would be covered.
            assertTrue(max(d.anchorX, d.width - d.anchorX) / d.scale <= 192 && d.anchorY / d.scale <= 96, d.region)
        }
        assertEquals(PlaceSprite.entries.map { it.name }, WorldPlace.entries.map { it.name })
        assertEquals(Cosmetic.entries.filter { it.isSkin && it != Cosmetic.SKIN_DEFAULT }.size, Cosmetic.entries.mapNotNull { SpriteMap.fortress(it) }.distinct().size)
    }

    /** Whatever stands still on the map comes from one picture, so drawing it from back to front never switches textures. */
    @Test
    fun theMapNeedsOnlyOneAtlasForEverythingThatStandsStill() {
        val world = TextureAtlas.TextureAtlasData(FileHandle(File(root, "assets/atlas/world.atlas")), FileHandle(File(root, "assets/atlas")), false)
        assertEquals(1, world.pages.size)
        val names = world.regions.map { it.name }.toSet()
        val needed = kinds.map { it.region }.filter { it.isNotEmpty() } + FortressSprite.entries.map { it.def.region } + BuildingSprite.entries.flatMap { b -> b.looks.map { it.def.region } } +
            (1..30).flatMap { l -> zombieGroup(l).flatMap { z -> Dir.entries.map { z.unit.region(UnitAction.IDLE, it) } } }
        assertEquals(emptyList(), needed.distinct().filter { it !in names })
    }

    /** The landscape has two sizes of ground, both lists have to fit their files. */
    @Test
    fun theFineGroundLiesWhereSomethingIsToSee() {
        val files = File(root, "assets/world").list()!!.filter { it.startsWith("fine-") }.toSet()
        assertEquals(files, File(root, "assets/world/fine.txt").readLines().filter { it.isNotBlank() }.toSet())
        assertTrue(files.size in 15..45, "${files.size}")
    }

    @Test
    fun everyTileOfAYardAndOfAPlaceMeansItsMiddle() {
        val farm = MapObjectDto(7, MapObjectKind.OUTPOST, 20, 20, 1)
        for (a in -1..1) for (b in -1..1) {
            assertEquals(20 to 20, middleOf(20 + a to 20 + b, listOf(farm)))
            assertEquals(88 to 42, middleOf(88 + a to 42 + b, listOf(farm)))
        }
        assertEquals(22 to 20, middleOf(22 to 20, listOf(farm)))
        // The far end of the pit still is the pit.
        val edge = (0 until 100).flatMap { x -> (0 until 100).map { y -> x to y } }.first { (x, y) -> WorldPlan.placeAt(x, y) == WorldPlace.PIT_EXCAVATOR }
        assertEquals(9 to 80, middleOf(edge, emptyList()))
        assertEquals(50 to 3, middleOf(50 to 3, emptyList()))
    }

    private companion object {
        /** Walls stand a little inside their lot, and a tree at the corner stands beside them. */
        const val WALL = 0.8f
        const val EDGE = 0.05f
    }
}
