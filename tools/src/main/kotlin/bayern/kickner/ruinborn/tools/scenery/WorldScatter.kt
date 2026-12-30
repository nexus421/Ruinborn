package bayern.kickner.ruinborn.tools.scenery

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.random.Random

/** When a thing is there: always, or only while an alliance holds the outpost beside it, or only while the zombies do. */
enum class Shown { ALWAYS, HELD, RUIN }

/** A picture that can stand on the map. [region] is its name in the atlas, empty for a fire. */
data class ScatterKind(val region: String, val footprint: Int = 1, val small: Boolean = false, val shown: Shown = Shown.ALWAYS)

/** A thing on the map: its foot at ([x], [y]) in tiles. */
class Thing(val kind: ScatterKind, val x: Double, val y: Double, val scale: Double = 1.0) {
    val depth get() = x + y
}

/**
 * Trees, rocks, wrecks and the whole city: pictures that stand on the map without being objects of the game (E-72). The app leaves out
 * whatever is on a tile as soon as something of the game stands there.
 *
 * The app draws line by line from back to front and never sorts. So every thing belongs to the line of tiles its foot is closest to: in a
 * tile it stands neither at the very back nor at the very front, and a house of two tiles belongs to the line behind its middle.
 */
class WorldScatter(private val land: WorldScenery, private val city: CityPlan, sprites: CitySprites) {
    private val r = Random(4)
    private val things = HashMap<Pair<Int, Int>, MutableList<Thing>>()
    private val tree = kind(sprites.first("city_tree"))
    private val wrecks = sprites.variants("cottage").map { kind(it) }

    private val parkedX = sprites.variants("car_x")
    private val parkedY = sprites.variants("car_y")
    private val leftX = sprites.variants("left_x")
    private val leftY = sprites.variants("left_y")
    private val buses = listOf(sprites.first("bus_x"), sprites.first("bus_y"))

    private fun kind(s: CitySprite, shown: Shown = Shown.ALWAYS) = ScatterKind(s.region, s.footprint, s.small, shown)

    /** The tile whose line a thing is drawn in. Buildings of several tiles take the left one of the two that lie behind their middle. */
    private fun tileOf(t: Thing): Pair<Int, Int> = when (val n = t.kind.footprint) {
        1 -> floor(t.x).toInt() to floor(t.y).toInt()
        else -> floor(t.x).toInt() - 1 to floor(t.y).toInt()
    }.also { require(t.kind.footprint > 1 || t.x - it.first in 0.0..1.0) }

    private fun add(t: Thing) {
        things.getOrPut(tileOf(t)) { mutableListOf() } += t
    }

    /** Whether the line of a tile fits the depth of something at ([dx], [dy]) in it. */
    private fun inLine(dx: Double, dy: Double) = dx + dy in 0.5..1.5

    /** The tile to the left comes first in the same line. Nothing of it may stand in front of something here if both overlap. */
    private fun crossesNeighbor(tx: Int, ty: Int, q: P): Boolean = things[tx + 1 to ty - 1].orEmpty().any { overlap(it, tx + q.x, ty + q.y) && it.depth < tx + ty + q.x + q.y } ||
        things[tx - 1 to ty + 1].orEmpty().any { overlap(it, tx + q.x, ty + q.y) && it.depth > tx + ty + q.x + q.y }

    private fun overlap(o: Thing, x: Double, y: Double) = abs((o.x - o.y) - (x - y)) < 0.75

    /** Up to [n] trees of a tile that keep a distance to each other. */
    private fun forest(tx: Int, ty: Int, n: Int, kinds: () -> ScatterKind, from: Double, more: Double) {
        val placed = mutableListOf<P>()
        var tries = 0
        while (placed.size < n && tries++ < 60) {
            val q = P(r.between(0.08, 0.92), r.between(0.08, 0.92))
            if (inLine(q.x, q.y).not() || placed.any { distance(it, q) < 0.34 } || crossesNeighbor(tx, ty, q) || land.blocked(tx + q.x, ty + q.y)) continue
            placed += q
            add(Thing(kinds(), tx + q.x, ty + q.y, from + r.nextDouble() * more))
        }
    }

    private fun wilderness(tx: Int, ty: Int) {
        val z = land.zone(tx + 0.5, ty + 0.5)
        val wood = land.wood(tx + 0.5, ty + 0.5)
        val luck = r.nextDouble()
        when {
            z < 0.75 -> when {
                wood > 0.58 -> forest(tx, ty, if (wood > 0.7) 5 else 3, { if (r.nextDouble() < 0.72) PINE else TREE }, 1.0, 0.5)
                luck < 0.1 -> forest(tx, ty, 1, { listOf(BUSH, BUSH, TREE, ROCK).random(r) }, 0.9, 0.4)
            }
            wood > 0.55 -> forest(tx, ty, 3, { DEAD_TREE }, 1.1, 0.6)
            luck < 0.16 -> forest(tx, ty, 1, { if (r.nextBoolean()) ROCK else DEAD_TREE }, 0.9, 0.5)
            luck < 0.2 -> if (land.blocked(tx + 0.5, ty + 0.5, 0.75).not()) add(Thing(wrecks.random(r), tx + 0.5, ty + 0.5, 0.9))
        }
    }

    /** Cars that were left on the main roads of the dead land, in their lane. */
    private fun leftOnRoads() = Land.roads.forEach { road ->
        road.every(1.6).forEach { (p, along) ->
            val lane = listOf(-0.13, 0.13).random(r)
            val q = P(p.x - along.y * lane, p.y + along.x * lane)
            val atBridge = q.x in BRIDGE_X0 - 1..BRIDGE_X1 + 1 && abs(q.y - BRIDGE_Y) < 1
            if (land.zone(q.x, q.y) !in 0.75..1.6 || r.nextDouble() > 0.3 || atBridge || city.contains(floor(q.x).toInt(), floor(q.y).toInt())) return@forEach
            if (inLine(q.x - floor(q.x), q.y - floor(q.y))) add(Thing(kind((if (abs(along.x) > abs(along.y)) leftX else leftY).random(r)), q.x, q.y))
        }
    }

    private fun lot(l: Lot) {
        val x = l.x.toDouble()
        val y = l.y.toDouble()
        when (l.use) {
            Use.BUILDING -> {
                add(Thing(kind(l.sprite!!), x + l.size / 2.0, y + l.size / 2.0))
                // Trees at the corners, where they stand clearly beside the house: right, left and front.
                if (l.size == 2 && r.nextDouble() < 0.7) listOf(P(1.88, 0.16), P(0.16, 1.88), P(1.86, 1.86)).random(r).let { tree(x + it.x, y + it.y) }
            }
            Use.COTTAGES -> {
                add(Thing(wrecks[l.variant % wrecks.size], x + 0.5, y + 0.5))
                add(Thing(wrecks[(l.variant + 2) % wrecks.size], x + 1.5, y + 1.5))
                tree(x + 1.5, y + 0.5)
            }
            Use.PARK -> {
                val placed = mutableListOf<P>()
                repeat(60) {
                    val q = P(r.between(0.2, 1.8), r.between(0.2, 1.8))
                    if (placed.size < 5 && inLine(q.x % 1, q.y % 1) && placed.none { distance(it, q) < 0.38 } && (l.pond?.let { distance(P(x + q.x, y + q.y), it) > 0.62 } ?: true)) {
                        placed += q
                        tree(x + q.x, y + q.y)
                    }
                }
            }
            Use.CAR_PARK -> for (i in 0 until 7) for (row in listOf(0.33, 1.63)) {
                val q = P(0.255 + i * 0.25, row)
                if (inLine(q.x % 1, q.y % 1) && r.nextDouble() < 0.4) add(Thing(kind(parkedY.random(r)), x + q.x, y + q.y))
            }
        }
    }

    private fun tree(x: Double, y: Double, size: Double = 1.0) = add(Thing(tree, x, y, size * listOf(0.7, 0.85, 1.0).random(r)))

    private fun boulevards() = (0 until MAP).filter { it !in CityPlan.BOULEVARD && CityPlan.isSideStreet(it).not() }.forEach { v ->
        listOf(50 to v, v to 50).forEach { (tx, ty) ->
            val side = listOf(-0.22, 0.22).random(r)
            if (city.isStreet(tx, ty) && r.nextDouble() < 0.5) if (ty == v) tree(tx + 0.5 + side, ty + 0.5) else tree(tx + 0.5, ty + 0.5 + side)
        }
    }

    /** Trees on the green between the road and the houses of a quiet street. */
    private fun verges() = (0 until MAP).flatMap { x -> (0 until MAP).map { y -> x to y } }.filter { (x, y) -> city.kindOf(x, y) == StreetKind.RESIDENTIAL }.forEach { (tx, ty) ->
        listOf(0.19, 0.81).forEach { side ->
            val along = r.between(0.25, 0.75)
            if (r.nextDouble() < 0.38 && inLine(side, along)) if (tx in CityPlan.STREETS) tree(tx + side, ty + along, 0.75) else tree(tx + along, ty + side, 0.75)
        }
    }

    /** Cars and a few buses in the streets, never on the green strip. In a narrow street they stand closer to its middle, in an alley there are none. */
    private fun traffic() = (0 until MAP).flatMap { x -> (0 until MAP).map { y -> x to y } }
        .filter { (x, y) -> city.isStreet(x, y) && x != 50 && y != 50 && (x in CityPlan.BOULEVARD && y in CityPlan.BOULEVARD).not() }
        .filter { (x, y) -> x in CityPlan.BOULEVARD || y in CityPlan.BOULEVARD || (city.kindOf(x, y) ?: StreetKind.ALLEY) != StreetKind.ALLEY }
        .shuffled(r).take(70).forEach { (x, y) ->
            val alongY = x in CityPlan.STREETS
            val quiet = city.kindOf(x, y) == StreetKind.RESIDENTIAL
            val lane = if (quiet) listOf(0.385, 0.615) else listOf(0.31, 0.69)
            val picture = if (quiet.not() && r.nextDouble() < 0.13) buses[if (alongY) 1 else 0] else (if (alongY) leftY else leftX).random(r)
            if (alongY) add(Thing(kind(picture), x + lane.random(r), y + r.between(0.32, 0.68)))
            else add(Thing(kind(picture), x + r.between(0.32, 0.68), y + lane.random(r)))
        }

    /** Fires in barrels, the only light in the city at night. */
    private fun fires() = city.lots.filter { it.use == Use.CAR_PARK }.shuffled(r).take(9).forEach { l ->
        add(Thing(FIRE, l.x + 1.0 + 0.5, l.y + 0.5, 0.9))
    }

    /** On the car park of an outpost stand cars while people live there, and a few wrecks while they do not. */
    private fun carParks() = Land.yards.forEach { (name, y) ->
        if (name == "farm" || y.park == null) return@forEach
        for (i in 0 until y.park.spots) {
            val p = y.park.spot(i)
            val pictures = if (y.park.alongY) parkedX else parkedY
            if (r.nextDouble() < 0.66) add(Thing(kind(pictures.random(r), Shown.HELD), p.x, p.y))
            if (r.nextDouble() < 0.2) add(Thing(kind(pictures.filterIndexed { k, _ -> k % 4 == 0 }.random(r), Shown.RUIN), p.x, p.y))
        }
    }

    init {
        for (ty in -BORDER until MAP + BORDER) for (tx in -BORDER until MAP + BORDER) if (city.contains(tx, ty).not()) wilderness(tx, ty)
        leftOnRoads()
        city.lots.forEach { lot(it) }
        boulevards()
        verges()
        traffic()
        fires()
        carParks()
    }

    private val all: List<ScatterKind> = things.values.flatten().map { it.kind }.distinct().sortedWith(compareBy({ it.region }, { it.shown }))

    /** What the numbers of the kinds in [bytes] mean, one line each: region, footprint, whether it is small, when it is there. */
    fun kinds(): String = all.joinToString("\n") { "${it.region.ifEmpty { "fire" }} ${it.footprint} ${it.small} ${it.shown}" }

    /**
     * Per tile, border included, rows of x inside rows of y: one byte with the number of things, per thing four bytes: kind, position in the
     * tile (0 to 255 for x and y), size in percent.
     */
    fun bytes(): ByteArray {
        require(all.size < 256) { "${all.size} Sorten passen nicht in ein Byte" }
        val index = all.withIndex().associate { (i, k) -> k to i }
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        for (ty in -BORDER until MAP + BORDER) for (tx in -BORDER until MAP + BORDER) {
            val items = things[tx to ty].orEmpty().sortedBy { it.depth }
            out.writeByte(items.size)
            items.forEach {
                out.writeByte(index.getValue(it.kind))
                out.writeByte(((it.x - tx) * 255).toInt().coerceIn(0, 255))
                out.writeByte(((it.y - ty) * 255).toInt().coerceIn(0, 255))
                out.writeByte((it.scale * 100).toInt())
            }
        }
        println("Kulisse: ${things.values.sumOf { it.size }} Dinge, ${all.size} Sorten, in der Stadt ${things.filterKeys { (x, y) -> hypot(x - 50.0, y - 50.0) < 18 }.values.sumOf { it.size }}")
        return bytes.toByteArray()
    }

    private companion object {
        val PINE = ScatterKind("deco/pine")
        val TREE = ScatterKind("deco/tree")
        val BUSH = ScatterKind("deco/bush", small = true)
        val ROCK = ScatterKind("deco/rock", small = true)
        val DEAD_TREE = ScatterKind("deco/dead_tree")
        val FIRE = ScatterKind("")
    }
}
