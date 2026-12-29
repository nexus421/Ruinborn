package bayern.kickner.ruinborn.server.engine

import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.MarchT
import bayern.kickner.ruinborn.server.db.RallyT
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.RallyState
import bayern.kickner.ruinborn.shared.world.Tile
import bayern.kickner.ruinborn.shared.world.WorldPlan
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random

/*
 * What may stand where on the map (concept section 6, E-131 and E-133). The landscape says which tile is a road, a house or a special place,
 * and whatever spawns keeps one free tile to everything else, so that a tap always means one thing.
 */

typealias Spot = Pair<Int, Int>

private fun Spot.around(): List<Spot> = (-1..1).flatMap { a -> (-1..1).map { b -> first + a to second + b } }

/** Outposts and the boss take 3 × 3 tiles, everything else one. */
private fun MapObjectRow.tiles(): List<Spot> = (x to y).let { if (kind == MapObjectKind.OUTPOST || kind == MapObjectKind.BOSS) it.around() else listOf(it) }

/** The map at one moment. [take] and [free] keep it up to date while things are placed. */
class Ground(objects: Collection<MapObjectRow>) {
    /** How many things claim a tile, by [key]. The jobs ask for thousands of tiles, so nothing is created for a question. */
    private val taken = HashMap<Int, Int>()

    /** A server may have outposts of its own, away from the painted yards. Their land is blocked as well (E-134). */
    private val yards = HashSet<Int>()

    init {
        objects.forEach { o ->
            take(o)
            if (o.kind == MapObjectKind.OUTPOST) o.tiles().forEach { (x, y) -> yards += key(x, y) }
        }
    }

    private fun key(x: Int, y: Int) = x * ROW + y

    private inline fun anyAround(x: Int, y: Int, reach: Int, wanted: (Int, Int) -> Boolean): Boolean {
        for (a in x - reach..x + reach) for (b in y - reach..y + reach) if (wanted(a, b)) return true
        return false
    }

    fun take(o: MapObjectRow) = o.tiles().forEach { (x, y) -> taken.merge(key(x, y), 1, Int::plus) }
    fun take(kind: MapObjectKind, x: Int, y: Int) = (if (kind == MapObjectKind.BOSS) (x to y).around() else listOf(x to y)).forEach { (a, b) -> taken.merge(key(a, b), 1, Int::plus) }
    fun free(o: MapObjectRow) = o.tiles().forEach { (x, y) -> taken.computeIfPresent(key(x, y)) { _, n -> (n - 1).takeIf { it > 0 } } }

    fun isTaken(x: Int, y: Int) = key(x, y) in taken

    /** Whether the land suits [kind], whoever stands there already. */
    fun suits(kind: MapObjectKind, x: Int, y: Int): Boolean {
        if (key(x, y) in yards) return false
        val tile = WorldPlan.at(x, y)
        return when (kind) {
            MapObjectKind.BASE -> tile.base
            MapObjectKind.FIELD -> tile.fields
            MapObjectKind.ZOMBIE, MapObjectKind.NEST -> tile.monsters
            MapObjectKind.BOSS -> anyAround(x, y, 1) { a, b -> WorldPlan.at(a, b) != Tile.OPEN || key(a, b) in yards }.not()
            MapObjectKind.OUTPOST -> true
        }
    }

    /** Whether something new fits here. Bases only need their own tile, alliances like to stand close together. */
    fun fits(kind: MapObjectKind, x: Int, y: Int): Boolean = suits(kind, x, y) && when (kind) {
        MapObjectKind.BASE -> isTaken(x, y).not()
        MapObjectKind.BOSS -> anyAround(x, y, 2, ::isTaken).not()
        else -> anyAround(x, y, 1, ::isTaken).not()
    }

    /** Whether the boss has its nine tiles for itself, even if something stands right beside them. */
    fun bossHasRoom(x: Int, y: Int): Boolean = suits(MapObjectKind.BOSS, x, y) && anyAround(x, y, 1, ::isTaken).not()

    /**
     * A random one of the [tiles] that fit. Guessing is fast as long as there is room, and every fitting tile is as likely as any other. When
     * it gets tight, all of them are looked at: whatever still has a place finds it.
     */
    fun randomSpot(kind: MapObjectKind, tiles: List<Spot>, random: Random): Spot? {
        if (tiles.isEmpty()) return null
        repeat(GUESSES) { tiles[random.nextInt(tiles.size)].let { if (fits(kind, it.first, it.second)) return it } }
        return tiles.filter { (x, y) -> fits(kind, x, y) }.randomOrNull(random)
    }

    /** Whether [o] stands where it could not be placed today. */
    fun standsWrong(o: MapObjectRow): Boolean {
        free(o)
        return fits(o.kind, o.x, o.y).not().also { take(o) }
    }

    private companion object {
        /** More than any map is high, so that every tile has a key of its own. */
        const val ROW = 100_000
        const val GUESSES = 40
    }
}

fun Ctx.mapObjects(): List<MapObjectRow> = MapObjectT.selectAll().map { it.toMapObject() }

/** The map for whatever spawns or moves by itself. The place that was announced for the boss stays free. */
internal fun Ctx.groundFor(objects: List<MapObjectRow>): Ground = Ground(objects).also { g ->
    currentBoss()?.takeIf { it.objectId == null }?.let { g.take(MapObjectKind.BOSS, it.x, it.y) }
}

fun Ctx.ground(): Ground = groundFor(mapObjects())

/** Why no base can stand here, for a relocation. The app shows the same text beforehand. */
fun Ctx.baseProblem(x: Int, y: Int): ResultFailure? {
    WorldPlan.baseProblem(x, y)?.let { return fail(ErrorCode.TARGET_INVALID, it) }
    val ground = Ground(mapObjects())
    return when {
        ground.suits(MapObjectKind.BASE, x, y).not() -> fail(ErrorCode.TARGET_INVALID, "Hier ist Platz für einen Außenposten.")
        // The only thing beside outposts that takes more than its own tile.
        ground.isTaken(x, y) -> fail(ErrorCode.TARGET_INVALID, "Hier steht der Boss.")
        else -> null
    }
}

/** Whatever somebody marches to or gathers on must neither disappear nor move. */
fun Ctx.marchTargets(): Set<Long> =
    MarchT.selectAll().mapNotNull { it[MarchT.targetId] }.toHashSet() +
        RallyT.selectAll().where { RallyT.state inList listOf(RallyState.WAITING, RallyState.MARCHING) }.map { it[RallyT.targetId] }

/** Puts an object somewhere else. */
fun Ctx.moveObject(o: MapObjectRow, x: Int, y: Int) {
    MapObjectT.update({ MapObjectT.id eq o.id }) {
        it[MapObjectT.x] = x
        it[MapObjectT.y] = y
        it[zone] = rules.zoneOf(x, y)
    }
    changedObjects += o.id
}

/** The same for something marches belong to: those to it and from it follow and keep their times. */
private fun Ctx.moveWithMarches(o: MapObjectRow, x: Int, y: Int) {
    moveObject(o, x, y)
    MarchT.update({ (MarchT.toX eq o.x) and (MarchT.toY eq o.y) }) { it[toX] = x; it[toY] = y }
    MarchT.update({ (MarchT.fromX eq o.x) and (MarchT.fromY eq o.y) }) { it[fromX] = x; it[fromY] = y }
    changedMarches += MarchT.selectAll().where { (MarchT.toX eq x) and (MarchT.toY eq y) }.map { it[MarchT.id] }
}

private fun Ctx.removeObject(o: MapObjectRow) {
    MapObjectT.deleteWhere { MapObjectT.id eq o.id }
    removedObjects += o.id
}

/** A base that is in the way of the landscape moves to the closest place in its zone, for free and with a report that says why. */
private fun Ctx.moveBase(ground: Ground, base: MapObjectRow, reason: String) {
    val zone = rules.zoneTiles.getValue(rules.zoneOf(base.x, base.y))
    val (x, y) = zone.filter { (x, y) -> ground.fits(MapObjectKind.BASE, x, y) }.minByOrNull { (x, y) -> rules.distance(base.x, base.y, x, y) } ?: return
    ground.free(base)
    ground.take(MapObjectKind.BASE, x, y)
    moveWithMarches(base, x, y)
    val pid = base.playerId ?: return
    addReport(
        pid, SystemReport("Deine Basis steht jetzt woanders", "$reason Deshalb steht deine Basis jetzt bei $x/$y, gleich neben ihrem alten Platz. Der Umzug war kostenlos, und deine Märsche finden zurück."),
        "Deine Basis steht jetzt woanders",
    )
    dirty(pid)
}

/**
 * Zombies, nests and fields that stand on a road, in a house or side by side move within their zone. Without a place they disappear, the next
 * round of the spawn brings new ones. Targets of marches stay until nobody is on the way any more.
 */
fun Ctx.moveMisplaced() = ground().let { g -> placeAnew { g.standsWrong(it) } }

/** Gives every spawned object that is meant by [which] a new place, those with the least room first. */
private fun Ctx.placeAnew(which: (MapObjectRow) -> Boolean) {
    val objects = mapObjects()
    val ground = groundFor(objects)
    val targets = marchTargets()
    val moving = objects.filter { it.kind in SPAWNED && it.occupiedBy == null && it.id !in targets && which(it) }
        .sortedWith(compareByDescending<MapObjectRow> { it.zone }.thenBy { SPAWNED.indexOf(it.kind) })
    moving.forEach { ground.free(it) }
    // Somebody may still stand where another one moves to, and no two objects can share a tile.
    val places = moving.map { o ->
        ground.randomSpot(o.kind, rules.zoneTiles[o.zone].orEmpty(), random)?.also { (x, y) -> ground.take(o.kind, x, y) }
    }
    moving.zip(places).forEach { (o, spot) -> if (spot == null) removeObject(o) }
    val rest = moving.zip(places).mapNotNull { (o, spot) -> spot?.let { o to it } }
    rest.forEach { (o, _) -> MapObjectT.update({ MapObjectT.id eq o.id }) { it[x] = -o.id.toInt() } }
    rest.forEach { (o, spot) -> moveObject(o, spot.first, spot.second) }
}

/** [site] itself, or the closest tile whose yard does not touch the one of another outpost. */
fun Ctx.outpostSpot(site: Spot): Spot? {
    val others = mapObjects().filter { it.kind == MapObjectKind.OUTPOST }
    fun free(x: Int, y: Int) = others.none { max(abs(it.x - x), abs(it.y - y)) <= 2 }
    if (others.none { it.x to it.y == site }) return site
    return rules.zoneTiles.values.flatten().filter { (x, y) -> free(x, y) }.minByOrNull { (x, y) -> rules.distance(site.first, site.second, x, y) }
}

/** Whatever comes and goes by itself, those with the fewest suitable tiles first. */
val SPAWNED = listOf(MapObjectKind.FIELD, MapObjectKind.NEST, MapObjectKind.ZOMBIE)

/** Clears the 3 × 3 tiles of an outpost: bases move aside, and nothing may stand in its very middle. */
fun Ctx.clearYard(site: Spot) {
    val objects = mapObjects()
    val ground = Ground(objects)
    // Nobody may move to a tile of the yard itself.
    val yard = site.around().toSet()
    yard.forEach { (x, y) -> ground.take(MapObjectKind.ZOMBIE, x, y) }
    objects.filter { it.x to it.y in yard && it.kind != MapObjectKind.OUTPOST }.forEach { o ->
        if (o.kind == MapObjectKind.BASE) return@forEach moveBase(ground, o, "Hier ist jetzt Platz für einen Außenposten.")
        if (o.x to o.y != site) return@forEach
        val spot = rules.zoneTiles.getValue(rules.zoneOf(o.x, o.y)).filter { (x, y) -> ground.fits(o.kind, x, y) }.minByOrNull { (x, y) -> rules.distance(o.x, o.y, x, y) }
        if (spot == null) removeObject(o) else moveWithMarches(o, spot.first, spot.second)
    }
}

/**
 * Once, at the first start with the new landscape (E-133): everything finds its place in it and nobody loses anything. Outposts go to their
 * painted yards, bases step off roads and special places, the city loses what is too much for it, and the rest moves to where it fits.
 */
fun Ctx.arrangeWorld() {
    if (metaValue(WORLD_PLAN_KEY) != null) return
    setMeta(WORLD_PLAN_KEY, "1")
    val sites = balance.outposts.sites.associate { it.id to (it.x to it.y) }
    val outposts = allOutposts().mapNotNull { row -> mapObject(row.objectId)?.let { o -> sites[row.site]?.let { o to it } } }.toMutableList()
    // Where another outpost still stands, the next one waits until it has gone. Two that would have to swap stay where they are.
    while (true) {
        val next = outposts.firstOrNull { (o, site) -> outposts.none { (other, _) -> other.id != o.id && other.x to other.y == site } } ?: break
        val (o, site) = next
        outposts -= next
        clearYard(site)
        if (o.x to o.y != site) moveWithMarches(o, site.first, site.second)
    }
    val ground = Ground(mapObjects())
    mapObjects().filter { it.kind == MapObjectKind.BASE }.forEach { b ->
        if (ground.suits(MapObjectKind.BASE, b.x, b.y).not()) moveBase(ground, b, WorldPlan.baseProblem(b.x, b.y) ?: "Hier ist jetzt Platz für einen Außenposten.")
    }
    removeSurplus()
    // The city is a new one. Only if all of it finds its place at once, there is room for everything.
    val city = balance.spawn.zones.maxOf { it.zone }
    val now = ground()
    placeAnew { it.zone == city || now.standsWrong(it) }
}

/** Zones that got smaller targets lose the levels they have most of first, but never anything somebody marches to. */
private fun Ctx.removeSurplus() {
    val targets = marchTargets()
    val objects = mapObjects()
    balance.spawn.zones.forEach { z ->
        listOf(MapObjectKind.ZOMBIE to z.zombies, MapObjectKind.NEST to z.nests, MapObjectKind.FIELD to z.fields).forEach { (kind, range) ->
            val here = objects.filter { it.kind == kind && it.zone == z.zone }.toMutableList()
            while (here.size > range.count) {
                val perLevel = here.groupBy { it.level }.mapValues { (_, l) -> l.filter { it.occupiedBy == null && it.id !in targets } to l.size }
                val o = perLevel.values.filter { it.first.isNotEmpty() }.maxByOrNull { it.second }?.first?.first() ?: break
                here -= o
                removeObject(o)
            }
        }
    }
}

private const val WORLD_PLAN_KEY = "world_plan"
