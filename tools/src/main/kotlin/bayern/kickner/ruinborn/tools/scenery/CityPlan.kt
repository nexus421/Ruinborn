package bayern.kickner.ruinborn.tools.scenery

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** What a lot of the city is used for. */
enum class Use { BUILDING, COTTAGES, PARK, CAR_PARK }

/** What a street looks like. For the rules all of them are roads. The strongest one comes last: it goes through where two of them meet. */
enum class StreetKind { ALLEY, RESIDENTIAL, MAIN, BOULEVARD }

/** A square of [size] tiles with its back corner at ([x], [y]). [sprite] stands on it, [variant] changes parks and car parks. */
class Lot(val x: Int, val y: Int, val size: Int, val use: Use, val variant: Int = 0, val sprite: CitySprite? = null) {
    val tiles: List<Pair<Int, Int>> get() = (0 until size).flatMap { a -> (0 until size).map { b -> x + a to y + b } }

    /** Middle of the pond in a third of the parks: where the four tiles meet, so whatever stands on one of them stands beside the water. */
    val pond: P? get() = if (use == Use.PARK && variant % 3 == 0) P(x + 1.0, y + 1.0) else null
}

/**
 * The ruined city in the middle of the map (E-132): streets every five tiles, two boulevards three tiles wide that meet at the government
 * quarter, and between them blocks of 4 × 4 tiles with lots of 2 × 2. The lot at the back of a block stays low or green, a tower there would
 * hide the street behind it.
 */
class CityPlan(private val sprites: CitySprites, seed: Int = SEED) {
    private val r = Random(seed)
    private val turns = mutableMapOf<String, Int>()

    val lots: List<Lot> = BLOCKS.flatMap { bx -> BLOCKS.flatMap { by -> block(bx, by) } }
    private val built: Map<Pair<Int, Int>, Lot> = lots.flatMap { l -> l.tiles.map { it to l } }.toMap()

    fun lotAt(x: Int, y: Int): Lot? = built[x to y]

    private val streets: Set<Pair<Int, Int>> = (0 until MAP).flatMap { x -> (0 until MAP).map { y -> x to y } }
        .filter { (x, y) -> (x in STREETS || y in STREETS) && hasNeighbors(x, y) }.toSet()

    /** A street runs along the houses. Without one on either side it would lead into nowhere. */
    private fun hasNeighbors(x: Int, y: Int): Boolean {
        val reach = if (x in BOULEVARD || y in BOULEVARD) 2 else 1
        return (-reach..reach).any { a -> (-reach..reach).any { b -> x + a to y + b in built } }
    }

    fun isStreet(x: Int, y: Int) = x to y in streets

    /** Two streets meet here, or a street and a boulevard. */
    fun isCrossing(x: Int, y: Int) = x in STREETS && y in STREETS

    /** Pieces of street between two crossings into which a main road from outside leads. */
    private val entrances: Set<Triple<Boolean, Int, Int>> = Land.roads.flatMap { listOf(it.points.first(), it.points.last()) }.map { floor(it.x).toInt() to floor(it.y).toInt() }
        .filter { (x, y) -> isStreet(x, y) && isCrossing(x, y).not() }.map { (x, y) -> piece(x in STREETS, x, y) }.toSet()

    /** The piece of street a tile belongs to: whether it runs along y, its column or row, and the tile where it begins. */
    private fun piece(alongY: Boolean, x: Int, y: Int): Triple<Boolean, Int, Int> = if (alongY) Triple(true, x, STREETS.filter { it < y }.max()) else Triple(false, y, STREETS.filter { it < x }.max())

    /** What the street on a tile between two crossings looks like. `null` where none is. */
    fun kindOf(x: Int, y: Int): StreetKind? {
        if (isStreet(x, y).not() || isCrossing(x, y)) return null
        val alongY = x in STREETS
        val v = if (alongY) x else y
        val piece = piece(alongY, x, y)
        if (v in BOULEVARD) return StreetKind.BOULEVARD
        if (v in RING || piece in entrances) return StreetKind.MAIN
        // Alleys only lead past houses, whoever needs a truck or many cars stands at a real street.
        val beside = (1..4).flatMap { i -> listOf(-1, 1).mapNotNull { s -> if (alongY) lotAt(v + s, piece.third + i) else lotAt(piece.third + i, v + s) } }.distinct()
        val busy = beside.any { l -> l.use == Use.CAR_PARK || l.sprite?.let { s -> BUSY.any { s.name.startsWith(it) } } == true }
        val quiet = Random(piece.hashCode() * 31 + SEED).nextDouble() < if (v in INNER_STREETS) 0.85 else 0.45
        return if (busy.not() && quiet) StreetKind.ALLEY else StreetKind.RESIDENTIAL
    }
    fun contains(x: Int, y: Int) = isStreet(x, y) || x to y in built

    private fun block(bx: Int, by: Int): List<Lot> {
        LANDMARKS[bx to by]?.takeIf { sprites.first(it).footprint == 4 }?.let { return listOf(Lot(bx, by, 4, Use.BUILDING, 0, sprites.first(it))) }
        return listOf(0, 2).flatMap { a -> listOf(0, 2).mapNotNull { b -> lot(bx + a, by + b, back = a + b == 0) } }
    }

    private fun lot(x: Int, y: Int, back: Boolean): Lot? {
        if ((0..1).any { a -> (0..1).any { b -> inCity(x + a, y + b).not() } }) return null
        LANDMARKS[x to y]?.let { return Lot(x, y, 2, Use.BUILDING, 0, sprites.first(it)) }
        val d = hypot(x + 1 - CENTER.x, y + 1 - CENTER.y)
        val luck = r.nextDouble()
        return when {
            back && luck < 0.55 -> if (r.nextDouble() < 0.62) open(x, y, Use.PARK) else open(x, y, Use.CAR_PARK)
            back -> building(x, y, LOW)
            luck < GREEN -> open(x, y, Use.PARK)
            luck < GREEN + 0.1 -> open(x, y, Use.CAR_PARK)
            else -> building(x, y, if (d < 7) INNER else if (d < 13) MIDDLE else OUTER)
        }
    }

    private fun open(x: Int, y: Int, use: Use) = Lot(x, y, 2, use, r.nextInt(9))

    private fun building(x: Int, y: Int, kinds: List<String>): Lot {
        val kind = kinds.random(r)
        if (kind == COTTAGES) return Lot(x, y, 2, Use.COTTAGES, r.nextInt(9))
        val all = sprites.variants(kind)
        val turn = turns.getOrElse(kind) { r.nextInt(all.size) }
        turns[kind] = turn + 1
        return Lot(x, y, 2, Use.BUILDING, 0, all[turn % all.size])
    }

    companion object {
        /** Among a few hundred plans one with every kind of building and the most room for zombies, see `TilePlan`. */
        const val SEED = 324

        /** Columns and rows of tiles with a street. */
        val STREETS = setOf(29, 34, 39, 44, 49, 50, 51, 56, 61, 66, 71)
        val BOULEVARD = 49..51

        /** The main streets around the inner city, and the two old streets on both sides of every boulevard. */
        private val RING = setOf(39, 61)
        private val INNER_STREETS = setOf(44, 56)

        /** Pictures of buildings that many cars drive to. */
        private val BUSY = listOf("gas_station", "supermarket", "factory", "parking_garage", "building_site", "stadium")
        private val BLOCKS = listOf(30, 35, 40, 45, 52, 57, 62, 67)
        private const val GREEN = 0.3
        private const val COTTAGES = "cottages"

        /** They stand only once, so everybody can say "at the stadium". */
        private val LANDMARKS = mapOf((40 to 57) to "stadium", (47 to 52) to "tv_tower", (52 to 47) to "church")
        private val INNER = listOf("office_tower", "slab_block", "old_town", "parking_garage", "old_town", "slab_block", "debris", "building_site")
        private val MIDDLE = listOf("old_town", "slab_block", "terraces", "supermarket", "debris", "old_town", "debris", "terraces")
        private val OUTER = listOf("terraces", "factory", "debris", "gas_station", COTTAGES, COTTAGES)
        private val LOW = listOf("debris", "terraces", "supermarket", "debris", "terraces")

        /** The city ends in a wavy line about 17 tiles from the middle. */
        fun inCity(x: Int, y: Int): Boolean =
            hypot(x + 0.5 - CENTER.x, y + 0.5 - CENTER.y) + 1.6 * sin((x + 0.5) * 1.3) * cos((y + 0.5) * 0.9) < 17.6

        /** Streets that cross the boulevards. */
        fun isSideStreet(v: Int) = v in STREETS && v !in BOULEVARD
    }
}
