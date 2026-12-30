package bayern.kickner.ruinborn.tools.scenery

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

/** Smallest valid JSON writer for the data the client reads back with kotlinx.serialization. */
private fun obj(vararg fields: Pair<String, Any>) = fields.joinToString(",", "{", "}") { (k, v) -> "\"$k\":" + json(v) }
private fun json(v: Any): String = when (v) {
    is Raw -> v.text
    is String -> "\"$v\""
    is Double -> String.format(Locale.ROOT, "%.3f", v).trimEnd('0').trimEnd('.')
    is List<*> -> v.joinToString(",", "[", "]") { json(it!!) }
    else -> v.toString()
}

private class Raw(val text: String)

/** Where everything stands in a stage of the base, as JSON for `BaseScene` in the client. */
class BaseStageData(private val layout: BaseLayout, private val stage: Stage) {
    private val r = Random(29 + stage.number)
    private val n = stage.number
    private val sprites = mutableListOf<Raw>()
    private val lights = mutableListOf<Raw>()
    private val fires = mutableListOf<Raw>()
    private val lamps = mutableListOf<Raw>()
    private val people = mutableListOf<Raw>()
    private val guards = mutableListOf<Raw>()

    /** Files of `assets-raw/base` this stage needs, without their ending. */
    val pictures = sortedSetOf<String>()

    private fun sprite(region: String, index: Int, x: Double, y: Double, depth: Double = x + y, z: Double = 0.0, scale: Double = 1.0, wall: Boolean = atWall) {
        sprites += Raw(obj("region" to region, "index" to index, "x" to x, "y" to y, "z" to z, "depth" to depth, "scale" to scale, "wall" to wall))
        if (':' !in region) pictures += "${region}_$index"
    }

    /** While true everything belongs to the wall, a fortress brings its own instead (E-137). */
    private var atWall = false

    private fun light(x: Double, y: Double, z: Double, radius: Double, kind: String) {
        lights += Raw(obj("x" to x, "y" to y, "z" to z, "radius" to radius, "kind" to kind, "wall" to atWall))
    }

    private fun lamp(x: Double, y: Double, z: Double, dx: Double = 0.0) {
        lamps += Raw(obj("x" to x, "y" to y, "z" to z, "dx" to dx, "wall" to atWall))
    }

    private fun standing(unit: String, x: Double, y: Double, dir: String, depth: Double = x + y, z: Double = 0.0) {
        people += Raw(obj("unit" to unit, "path" to listOf(x, y), "dir" to dir, "depth" to depth, "z" to z, "wall" to atWall))
    }

    private fun walking(unit: String, path: List<P>, speed: Double, side: Double, oneWay: Boolean = false, offset: Double = r.nextDouble() * 60) {
        people += Raw(obj("unit" to unit, "path" to path.flatMap { listOf(it.x, it.y) }, "speed" to speed, "side" to side, "offset" to offset, "oneWay" to oneWay))
    }

    /** Somebody who watches from a tower with its middle at ([px], [py]). Behind a window he is not [seen]. */
    private fun guard(px: Double, py: Double, x: Double, y: Double, z: Double, depth: Double, seen: Boolean) {
        val (cx, cy) = layout.wall.sumOf { it.x } / layout.wall.size to layout.wall.sumOf { it.y } / layout.wall.size
        val out = if (px < cx) (if (py < cy) "nw" else "sw") else if (py < cy) "ne" else "se"
        guards += Raw(obj("x" to x, "y" to y, "z" to z, "depth" to depth, "dir" to out, "seen" to seen))
    }

    fun json(): String {
        atWall = true
        wall()
        gate()
        towers()
        atWall = false
        props()
        trees()
        people()
        if (n > 1) pictures += "leaf-${gateName}_0"
        return obj("hq" to stage.hq, "sprites" to sprites, "lights" to lights, "fires" to fires, "lamps" to lamps, "people" to people, "guards" to guards, "gate" to gateName)
    }

    /** Which leaves the gate has, see `GateSprite` in the client. The first camp has none yet. */
    private val gateName = when {
        n == 1 -> ""
        n <= 3 -> "scrap"
        stage.fort != null -> "fort$n"
        else -> "concrete"
    }

    private fun wall() = layout.wall.forEachIndexed { i, a ->
        val b = layout.wall[(i + 1) % layout.wall.size]
        val alongX = a.y == b.y
        val lo = if (alongX) min(a.x, b.x) else min(a.y, b.y)
        val hi = if (alongX) max(a.x, b.x) else max(a.y, b.y)
        for (k in 0 until (hi - lo).roundToInt()) {
            val m = lo + k + 0.5
            if (alongX && a.y == layout.gateY && m > layout.gateFrom && m < layout.gateTo) continue
            val kind = stage.walls.random(r)
            val variant = r.nextInt(WALL_VARIANTS / 2) * 2 + k % 2
            // Inside a tower there is no wall: the piece in front of it starts at its side.
            val start = k == 0 && stage.tower >= 3 && layout.towers.any { if (alongX) it.x == lo && it.y == a.y else it.x == a.x && it.y == lo }
            sprite("wall-${stage.wallName(kind)}-${if (alongX) "x" else "y"}${if (start) "-start" else ""}", if (start) 0 else variant, if (alongX) m else a.x, if (alongX) a.y else m, wall = true)
        }
    }

    private fun gate() {
        val y = layout.gateY
        val post = when {
            n == 1 -> "post-logs"
            n <= 3 -> "post-scrap"
            stage.fort != null -> "post-fort$n"
            else -> "post-concrete"
        }
        val height = stage.fort?.let { it.height + 34 } ?: 82.0
        for (x in listOf(layout.gateFrom + 0.05, layout.gateTo - 0.05)) {
            sprite(post, 0, x, y, wall = true)
            if (n > 1) {
                light(x, y, height + 12, 190.0, "lamp")
                lamp(x, y, height + 12)
            }
        }
        if (n > 1) sprite("gate", 0, layout.gateCenter, y, depth = layout.gateCenter + y + 0.3, wall = true)
    }

    private fun towers() {
        val cx = layout.wall.sumOf { it.x } / layout.wall.size
        val cy = layout.wall.sumOf { it.y } / layout.wall.size
        layout.towers.forEachIndexed { i, (px, py) ->
            if (stage.tower == 0 || stage.tower == 1 && i != 3 && i != 4) return@forEachIndexed
            val inset = when (stage.tower) {
                4 -> 0.14
                3 -> 0.12
                else -> 0.5
            }
            val x = px + sign(cx - px) * inset
            val y = py + sign(cy - py) * inset
            when (stage.tower) {
                4 -> {
                    val f = stage.fort!!
                    val left = layout.wall.indices.any { j -> layout.wall[j].let { p -> layout.wall[(j + 1) % layout.wall.size].let { q -> p.x == q.x && p.x == px && min(p.y, q.y) == py } } }
                    val right = layout.wall.indices.any { j -> layout.wall[j].let { p -> layout.wall[(j + 1) % layout.wall.size].let { q -> p.y == q.y && p.y == py && min(p.x, q.x) == px } } }
                    sprite("tower-fort$n", (if (left) 1 else 0) + (if (right) 2 else 0), x, y, depth = x + y + 0.2, wall = true)
                    // At the front corner of the roof, 13 units above the wall of the tower.
                    guard(px, py, x + 0.4, y + 0.4, (f.tower + 13) * RISE, depth = x + y + 0.21, seen = true)
                    light(x, y, f.tower, 230.0, "lamp")
                    lamp(x + 0.6, y + 0.6, f.tower + 4)
                }
                3 -> {
                    sprite("tower-concrete", 0, x, y, depth = x + y + 0.2, wall = true)
                    guard(px, py, x - 0.2, y - 0.2, 90 * RISE, depth = x + y + 0.21, seen = true)
                    sprite("tower-concrete-front", 0, x, y, depth = x + y + 0.22, wall = true)
                    light(x, y, 98.0, 210.0, "lamp")
                    lamp(x + 0.52, y + 0.52, 108.0)
                }
                else -> {
                    sprite("house:watchtower", 1, x, y)
                    guard(px, py, x + 0.1, y + 0.1, 84.0, depth = x + y + 0.01, seen = false)
                    light(x, y, 88.0, 200.0, "lamp")
                }
            }
        }
    }

    private fun near(x: Double, y: Double, distance: Double) =
        layout.plots.any { it.hq <= stage.lastHq && hypot(it.x + 1 - x, it.y + 1 - y) < distance }

    /** Later a house stands in its place. */
    private val campfire = n <= 4

    private val homes = when {
        stage.home == 0 -> emptyList()
        n > 4 -> layout.homes
        else -> layout.homes.take(3)
    }

    /** The camp has no buildings yet where they stand. */
    private val moreTents = if (n == 1) listOf(P(7.6, 4.7), P(5.0, 7.6), P(9.7, 12.0)) else emptyList()

    private fun props() {
        layout.props.forEach { p ->
            val from = mapOf("watertank" to 2, "jeep" to 3, "lamp" to 4)[p.type] ?: if (p.type.startsWith("container")) 3 else 1
            if (n < from || p.type == "pad" || p.type == "tent" && stage.home > 0 || p.type == "fire" && campfire.not()) return@forEach
            if ((p.type == "crates" || p.type == "logs") && near(p.x, p.y, 2.6).not()) return@forEach
            prop(p)
        }
        homes.forEach { (x, y) ->
            sprite("house:home", stage.home, x, y)
            light(x + 0.5, y + 0.5, 14.0, 110.0, "window")
        }
        moreTents.forEach { prop(Prop("tent", it.x, it.y)) }
    }

    private fun prop(p: Prop) {
        val (x, y) = P(p.x, p.y)
        when (p.type) {
            "fire" -> {
                sprite("firepit", 0, x, y)
                fires += Raw(obj("x" to x, "y" to y, "z" to 2.0, "scale" to 1.25))
                light(x, y, 8.0, 240.0, "fire")
            }
            "barrel" -> {
                sprite("barrel", 0, x, y)
                fires += Raw(obj("x" to x, "y" to y, "z" to 17.0, "scale" to 1.0))
                light(x, y, 20.0, 170.0, "fire")
            }
            "lamp" -> {
                sprite("lamp", 0, x, y)
                light(x + 0.2, y - 0.1, 62.0, 200.0, "lamp")
                lamp(x, y, 70.0, dx = 12.0)
            }
            "jeep" -> standing("jeep", x, y, "ne")
            "tent" -> sprite("tent", r.nextInt(2), x, y)
            else -> {
                val parts = p.type.split("-")
                sprite(parts[0], parts.getOrNull(1)?.toInt() ?: 0, x, y)
            }
        }
    }

    /** Free ground for a tree: away from plots, huts, small things and roads. */
    private fun free(x: Double, y: Double, margin: Double) =
        layout.plots.none { x > it.x - margin && y > it.y - margin && x < it.x + it.size + margin && y < it.y + it.size + margin } &&
            homes.none { hypot(it.x - x, it.y - y) < 1 } && layout.props.none { hypot(it.x - x, it.y - y) < 0.8 } &&
            moreTents.none { hypot(it.x - x, it.y - y) < 0.9 }

    private fun trees() {
        val roads = layout.paths.flatMap { curve(it.points, 6) }
        val planted = mutableListOf<P>()
        repeat(1500) {
            val x = 0.5 + r.nextDouble() * 18
            val y = 0.5 + r.nextDouble() * 19
            if (planted.size >= stage.wild || distance(layout.wall, x, y) > -0.8 || free(x, y, 0.35).not()) return@repeat
            if (roads.any { hypot(it.x - x, it.y - y) < 0.8 } || toWay(layout.patrol, x, y) < 0.7) return@repeat
            if ((planted + layout.trees).any { hypot(it.x - x, it.y - y) < 0.55 }) return@repeat
            planted += P(x, y)
            val name = listOf("pine", "pine", "pine", "pine", "tree", "tree", "tree", "bush", "rock").random(r)
            sprite("deco:$name", 0, x, y, scale = 1.3 + r.nextDouble() * 0.6)
        }
        layout.trees.filter { t -> (homes + moreTents).none { hypot(it.x - t.x, it.y - t.y) < 0.9 } }.forEach { (x, y) ->
            sprite("deco:" + listOf("pine", "pine", "tree", "tree", "bush").random(r), 0, x, y, scale = 1.35 + r.nextDouble() * 0.5)
        }
    }

    /** The jeep comes out of the fog, turns in front of the headquarters without stopping and leaves again. */
    private val jeepWay = run {
        val m = layout.turn
        val way = curve(layout.paths[0].points, 8).filter { it.y > m.y + layout.turnRadius + 0.9 }
        way + (0..18).map { val a = PI / 2 - 2 * PI * it / 18; P(m.x + cos(a) * layout.turnRadius, m.y + sin(a) * layout.turnRadius) } + way.reversed()
    }

    /** Where people may walk: inside the wall, not in front of the gate and never where the jeep drives. */
    private fun walkable(p: P): Boolean {
        val gate = p.x > layout.gateFrom - 0.4 && p.x < layout.gateTo + 0.4 && p.y > layout.gateY - 2.2
        val turning = hypot(p.x - layout.turn.x, p.y - layout.turn.y) < layout.turnRadius + 0.24 + 0.45
        return distance(layout.wall, p.x, p.y) < -0.6 && gate.not() && (n < 2 || toWay(layout.patrol, p.x, p.y) > 0.5) && (n < JEEP_FROM || turning.not() && toWay(layout.paths[0].points, p.x, p.y) > 0.7)
    }

    private fun people() {
        (layout.walkers + layout.walkers).take(stage.walkers).groupBy({ it.second }, { it.first }).toSortedMap().forEach { (path, units) ->
            // Where several ways meet nobody stands and waits, so all of them end a little earlier.
            val whole = curve(layout.paths[path].points, 6).filter(::walkable)
            val p = whole.filter { whole.size > 1 && distance(it, whole.first()) > 0.4 && distance(it, whole.last()) > 0.4 }
            if (p.size < 2) return@forEach
            // All of one way are equally fast and set out one after the other. Whoever comes back walks on the other side, so nobody ever walks into somebody else.
            val speed = if (units.first() == "soldier") 0.22 else 0.29 + r.nextDouble() * 0.04
            val round = 2 * (p.windowed(2).sumOf { (a, b) -> distance(a, b) } / speed + PAUSE)
            val first = r.nextDouble() * round
            units.forEachIndexed { i, unit -> walking(unit, p, speed, side = 0.13, offset = first + round * i / units.size) }
        }
        // The settlers stand around the fire, without it they have no business there.
        layout.standing.filter { campfire || it.unit.startsWith("settler").not() }.forEach { standing(it.unit, it.x, it.y, it.dir) }
        if (n >= JEEP_FROM) walking("jeep", jeepWay, speed = 0.8, side = LANE, oneWay = true)
        if (n >= 2) patrol()
        strays()
    }

    /** Two soldiers, one always a step behind the other: his way is the same, only a little earlier. On the way back he is the first. */
    private fun patrol() {
        val way = layout.patrol
        val (first, last) = way.first() to way.last()
        fun cut(a: P, b: P) = distance(a, b).let { P(a.x + (b.x - a.x) * STEP / it, a.y + (b.y - a.y) * STEP / it) }
        walking("soldier", listOf(cut(first, way[1])) + way.drop(1), speed = 0.24, side = 0.15, offset = 20.0)
        walking("soldier", way.dropLast(1) + cut(last, way[way.size - 2]), speed = 0.24, side = 0.15, offset = 20.0)
    }

    /** Zombies come out of the fog towards the wall, look around there and go away again. */
    private fun strays() {
        val things = outside(layout, stage, BaseGround.RUINS.size)
        val taken = mutableListOf<List<P>>()
        repeat(4_000) {
            if (taken.size >= STRAYS) return@repeat
            val x = -5 + r.nextDouble() * 30
            val y = -5 + r.nextDouble() * 31
            if (distance(layout.wall, x, y) !in 2.8..4.2) return@repeat
            val a = r.nextDouble() * 2 * PI
            val b = a + (r.nextDouble() - 0.5) * 1.4
            val middle = P(x + cos(a) * 1.3, y + sin(a) * 1.3)
            val way = listOf(P(x, y), middle, P(middle.x + cos(b) * 1.2, middle.y + sin(b) * 1.2))
            if (distance(layout.wall, way[2].x, way[2].y) !in 1.2..2.0 || distance(layout.wall, middle.x, middle.y) < 1.2) return@repeat
            val dense = curve(way, 6)
            val free = dense.all { p -> things.all { hypot(it.x - p.x, it.y - p.y) > it.radius + 0.2 } && toWay(layout.patrol, p.x, p.y) > 1.0 && (p.y < layout.gateY || abs(p.x - layout.gateCenter) > 1.6) }
            if (free.not() || taken.any { o -> o.any { q -> dense.any { hypot(q.x - it.x, q.y - it.y) < 0.6 } } }) return@repeat
            taken += dense
            walking("zombie", way, speed = 0.13 + r.nextDouble() * 0.06, side = 0.0)
        }
        require(taken.size == STRAYS) { "Stufe $n: nur ${taken.size} streunende Zombies finden einen Weg" }
    }

    private companion object {
        const val STRAYS = 15

        /** First stage with a jeep, and how far it keeps to the right, in tiles from the middle of the road. */
        const val JEEP_FROM = 3
        const val LANE = 0.24

        /** Distance of the two soldiers who look around outside. */
        const val STEP = 0.42

        /** So long somebody stands at the end of his way, as `Walker` in the client. */
        const val PAUSE = 4.0

        /** Units on the screen for one unit of height. */
        const val RISE = 0.866
    }
}

/**
 * Where the pieces of a fortress stand (E-137): one tile of wall after the other, towers at the corners and the gate. The place is the same for
 * all eight, their pictures come from `tools/sprites/fortress_base.py`. A piece belongs to the depth of its end that is closer to the camera if
 * the yard lies behind it, otherwise to its other end, so nothing in the yard is ever drawn over the wall in front of it.
 */
fun fortressData(layout: BaseLayout): String {
    val sprites = mutableListOf<Raw>()
    fun sprite(region: String, index: Int, x: Double, y: Double, depth: Double) {
        sprites += Raw(obj("region" to region, "index" to index, "x" to x, "y" to y, "z" to 0.0, "depth" to depth, "scale" to 1.0, "wall" to true))
    }
    layout.wall.forEachIndexed { i, a ->
        val b = layout.wall[(i + 1) % layout.wall.size]
        val alongX = a.y == b.y
        val lo = if (alongX) min(a.x, b.x) else min(a.y, b.y)
        val hi = if (alongX) max(a.x, b.x) else max(a.y, b.y)
        fun end(v: Double) = if (layout.towers.any { if (alongX) it.x == v && it.y == a.y else it.x == a.x && it.y == v }) "tower" else "corner"
        for (k in 0 until (hi - lo).roundToInt()) {
            val m = lo + k + 0.5
            if (alongX && a.y == layout.gateY && m > layout.gateFrom && m < layout.gateTo) continue
            val (part, index) = when {
                k == 0 -> "-from-${end(lo)}" to 0
                m + 0.5 == hi -> "-to-${end(hi)}" to 0
                alongX && a.y == layout.gateY && m - 0.5 == layout.gateTo -> "-from-gate" to 0
                else -> "" to (m.toInt() * 3 + i) % 4
            }
            val x = if (alongX) m else a.x
            val y = if (alongX) a.y else m
            val yardBehind = inside(layout.wall, if (alongX) x else x - 0.3, if (alongX) y - 0.3 else y)
            sprite("wall-${if (alongX) "x" else "y"}$part", index, x, y, x + y + if (yardBehind) 0.45 else -0.45)
        }
    }
    layout.towers.forEach { (x, y) ->
        // Where a wall starts at the tower it runs towards the camera and covers its foot. At the front corner both end there.
        val starts = layout.wall.indices.any { j -> val p = layout.wall[j]; val q = layout.wall[(j + 1) % layout.wall.size]; if (p.y == q.y) p.y == y && min(p.x, q.x) == x else p.x == x && min(p.y, q.y) == y }
        sprite("tower", 0, x, y, x + y + if (starts) 0.02 else 0.6)
    }
    sprite("gate", 0, layout.gateCenter, layout.gateY, layout.gateCenter + layout.gateY + 0.4)
    return obj("sprites" to sprites)
}
