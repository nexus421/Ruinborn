package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.Assets
import bayern.kickner.ruinborn.client.dialog.bonuses
import bayern.kickner.ruinborn.client.render.gfx.BossSprite
import bayern.kickner.ruinborn.client.render.gfx.BuildingSprite
import bayern.kickner.ruinborn.client.render.gfx.CitySprite
import bayern.kickner.ruinborn.client.render.gfx.DecoSprite
import bayern.kickner.ruinborn.client.render.gfx.FxSprite
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.render.gfx.MarkKind
import bayern.kickner.ruinborn.client.render.gfx.OutpostSprite
import bayern.kickner.ruinborn.client.render.gfx.PlaceSprite
import bayern.kickner.ruinborn.client.render.gfx.SpriteDef
import bayern.kickner.ruinborn.client.render.gfx.TileSprite
import bayern.kickner.ruinborn.client.render.gfx.UnitAction
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import bayern.kickner.ruinborn.client.render.gfx.drawAnchored
import bayern.kickner.ruinborn.client.render.gfx.drawAt
import bayern.kickner.ruinborn.client.render.gfx.drawCentered
import bayern.kickner.ruinborn.client.render.gfx.drawFigure
import bayern.kickner.ruinborn.client.render.gfx.drawPuff
import bayern.kickner.ruinborn.client.render.gfx.drawSprite
import bayern.kickner.ruinborn.client.render.gfx.drawStrip
import bayern.kickner.ruinborn.client.state.BattleFlash
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.state.MapData
import bayern.kickner.ruinborn.client.state.lasting
import bayern.kickner.ruinborn.client.state.runningBattles
import bayern.kickner.ruinborn.client.state.territory
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.bossPercent
import bayern.kickner.ruinborn.client.ui.isHere
import bayern.kickner.ruinborn.client.ui.leftShare
import bayern.kickner.ruinborn.client.ui.onBase
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.dto.BossDto
import bayern.kickner.ruinborn.shared.dto.MapObjectDto
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.rules.Rules
import bayern.kickner.ruinborn.shared.world.Tile
import bayern.kickner.ruinborn.shared.world.WorldPlace
import bayern.kickner.ruinborn.shared.world.WorldPlan
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureAtlas.AtlasRegion
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.utils.Disposable
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Relation of a map object or march to the viewer (concept section 12: green, blue, red). */
enum class Relation { OWN, ALLY, ENEMY, NEUTRAL }

fun relationOf(playerId: Long?, allianceId: Long?, me: Long, myAlliance: Long?): Relation = when {
    playerId == null -> Relation.NEUTRAL
    playerId == me -> Relation.OWN
    myAlliance != null && allianceId == myAlliance -> Relation.ALLY
    else -> Relation.ENEMY
}

/** Outposts belong to an alliance, not to a player: blue for the own one, red for others, gray for zombies. */
fun outpostRelation(holder: Long?, myAlliance: Long?): Relation = when (holder) {
    null -> Relation.NEUTRAL
    myAlliance -> Relation.ALLY
    else -> Relation.ENEMY
}

fun Relation.color(): Color = when (this) {
    Relation.OWN -> OWN
    Relation.ALLY -> ALLY
    Relation.ENEMY -> ENEMY
    Relation.NEUTRAL -> NEUTRAL
}

private val OWN = Color(0.37f, 0.82f, 0.48f, 1f)
private val ALLY = Color(0.35f, 0.66f, 0.93f, 1f)
private val ENEMY = Color(0.93f, 0.42f, 0.34f, 1f)
private val NEUTRAL = Color(0.73f, 0.72f, 0.66f, 1f)

/** Current position of a march in world tiles (tile center). */
fun positionOf(m: MarchDto, now: Long): Pair<Float, Float> {
    val total = (m.arriveAt - m.departAt).coerceAtLeast(1)
    val f = ((now - m.departAt).toFloat() / total).coerceIn(0f, 1f)
    return (m.fromX + (m.toX - m.fromX) * f + 0.5f) to (m.fromY + (m.toY - m.fromY) * f + 0.5f)
}

/**
 * Draws the world map (concept section 12, E-73): one painted landscape, on it trees and ruins, the objects of the game, marches and
 * battles sorted from back to front, then light, shields and labels. Only what is visible gets drawn.
 */
class MapRenderer(private val assets: Assets) : Disposable {
    private val sprites = assets.sprites
    private val pictures = assets.pictures
    private val labels = Labels(assets)
    private val glow = sprites.shape("glow").keyFrames[0]
    private val white = sprites.white
    private val ring = sprites.shape("ring").keyFrames[0]
    private val dome = sprites.shape("dome").keyFrames[0]
    private val trample = sprites.shape("trample").keyFrames[0]
    private val chevron = sprites.shape("chevron").keyFrames[0]
    private val stains = sprites.shape("stain", Battlefield.STAINS)
    private val puffs = sprites.anim(FxSprite.PUFF.def).keyFrames
    private val light = LightMap(glow, white)
    private val disc = sprites.shape("disc").keyFrames[0]
    private val scatter = Scatter(Gdx.files.internal("world/scatter.bin").readBytes(), SIZE, BORDER)
    private val kinds = ScatterKind.read(Gdx.files.internal("world/scatter.txt").readString("UTF-8")).toTypedArray()

    /** Pictures of the kinds in the scatter, `null` is a fire. */
    private val scatterDefs = kinds.map { k -> k.region.takeIf { it.isNotEmpty() }?.let(LANDSCAPE::getValue) }
    private val scatterFrames = scatterDefs.map { it?.let(sprites::frame) }
    private val groundTiles = listOf("tiles", "fine").flatMap { Gdx.files.internal("world/$it.txt").readString("UTF-8").lines() }.filter { it.isNotBlank() }.toSet()
    private val waters = Water.read(Gdx.files.internal("world/water.txt").readString("UTF-8"))
    private val threats = ThreatLevels()

    // ---- Prepared once per change of the map
    private var map: MapData? = null
    private var width = 0
    private var height = 0
    private var objects: Array<MapObjectDto?> = emptyArray()
    private var covered = BooleanArray(SIZE * SIZE)

    /** Tiles around groups, nests and fields: only what would stand in their figures makes room, see [inTheWay]. */
    private var beside = BooleanArray(SIZE * SIZE)

    /** Tiles something of the game stands on, and those around outposts that an alliance holds. */
    private var standing = BooleanArray(SIZE * SIZE)
    private var lively = BooleanArray(SIZE * SIZE)
    private val places = arrayOfNulls<WorldPlace>(SIZE * SIZE).also { a -> WorldPlace.entries.forEach { a[index(it.x, it.y)] = it } }
    private var borders = TerritoryBorders(emptyMap())
    private var outposts: List<MapObjectDto> = emptyList()

    // ---- Visible area of the current frame as sums (depth) and differences (sideways) of tile coordinates. The part of it in which small
    // things can be seen is a little smaller than the one for houses and places.
    private var sumFrom = 0
    private var sumTo = 0
    private var sideFrom = 0
    private var sideTo = 0
    private var smallSums = 0..0
    private var smallSides = 0..0

    private fun tileAt(sx: Float, sy: Float): Pair<Int, Int> = floor(Iso.worldX(sx, sy)).toInt() to floor(Iso.worldY(sx, sy)).toInt()

    /**
     * The tile a tap means: labels are on top of everything, then come the figures and last the ground. Outposts and special places take
     * several tiles, all of them mean the one in the middle. Their pictures are wide and full of gaps. Whoever stands behind them comes first,
     * and so does open ground: they only count where nothing else could be meant.
     */
    fun tapped(sx: Float, sy: Float, s: GameState): Pair<Int, Int> {
        labels.plates.lastOrNull { it.covers(sx, sy) }?.let { return it.tile }
        val rules = s.rules
        rules?.let { r -> s.map.objects.values.filter { it.kind != MapObjectKind.OUTPOST }.figureAt(sx, sy, r) }?.let { return it.x to it.y }
        val tile = tileAt(sx, sy)
        val ground = middleOf(tile, s.map.outposts)
        if (ground != tile || WorldPlan.at(tile.first, tile.second).let { it == Tile.OPEN || it == Tile.ROAD }) return ground
        return listOfNotNull(rules?.let { s.map.outposts.figureAt(sx, sy, it) }?.let { it.x to it.y }, placeAt(sx, sy)?.let { it.x to it.y }).maxByOrNull { it.first + it.second } ?: tile
    }

    /** For tests: only figures and ground are left to tap. */
    internal fun forgetLabels() = labels.plates.clear()

    /** Someone who moves or fights, drawn between the fixed things of the map. [turn] and [stretch] as in [drawFigure]. */
    private class Figure(val unit: UnitSprite, val frame: AtlasRegion, val x: Float, val y: Float, val fade: Float = 1f, val turn: Float = 0f, val stretch: Float = 1f, val depth: Float = x + y)

    private val figures = ArrayList<Figure>()
    private val later = Later<Batch, Figure>(::draw)

    /** [f] comes next, but it can wait for others from its page. A little room for its breath and sway. */
    private fun hold(f: Figure) {
        val k = 1f / f.unit.scale
        val h = f.frame.regionHeight * k
        val room = 1f + 0.05f * h
        later.add(f, Iso.screenX(f.x, f.y) + (f.frame.offsetX - f.unit.anchorX) * k - room, Iso.screenY(f.x, f.y) + (f.frame.offsetY - f.unit.anchorY) * k - room, f.frame.regionWidth * k + 2 * room, h + 2 * room)
    }

    /** Something of the landscape, after the figures it stands in front of. [k] = units per pixel. */
    private fun landscape(batch: Batch, region: AtlasRegion, def: SpriteDef, x: Float, y: Float, k: Float) {
        later.touch(batch, x + (region.offsetX - def.anchorX) * k, y + (region.offsetY - def.anchorY) * k, region.regionWidth * k, region.regionHeight * k)
        batch.drawAnchored(region, x, y, def.anchorX, def.anchorY, k)
    }

    /** Figures with all their pictures, smoke and birds: only close up, and not in the saver mode. */
    private var close = false
    private var moves = true

    // ---- Battles of the last minute, by their event. Who fights where is only decided once.
    private val fields = LinkedHashMap<BattleFlash, Battlefield>()
    private var battles: List<Pair<Battlefield, BattleFlash>> = emptyList()
    private val paths = Paths({ x, y, tx, ty -> if (isTaken(x, y, tx, ty)) 4f else if (isTree(x, y) || waters.any { it.covers(x, y) }) 1f else 0f }) { things }

    /** Whatever a march walks around. */
    private var things: List<Thing> = emptyList()
    private val ranks = Ranks()
    private var known: GameState? = null

    /** All marches, and those that are on their way. */
    private var marches: List<MarchDto> = emptyList()
    private var moving: List<MarchDto> = emptyList()

    /** Who held an outpost before it changed hands. A battle for it is announced when it has already happened. */
    private val holders = HashMap<Long, Long?>()

    /** Tiles somebody is about to attack: where he comes from and the seconds until he is there. */
    private val alerts = HashMap<Int, Pair<Float, Float>>()

    /** Crows sit beside heaps of rubble. */
    private val flocks: List<Flock> = buildList {
        for (ty in 0 until SIZE - 2 * BORDER) for (tx in 0 until SIZE - 2 * BORDER) scatter.each(tx, ty) { kind, _, _, _ ->
            if (kinds[kind].region.startsWith("city/debris") && chance(tx, ty) < FLOCKS) add(Flock(tx + 1.75f, ty + 0.75f, tx * 131 + ty))
        }
    }

    private fun isTree(x: Float, y: Float): Boolean {
        val cx = floor(x).toInt()
        val cy = floor(y).toInt()
        for (tx in cx - 1..cx + 1) for (ty in cy - 1..cy + 1) scatter.each(tx, ty) { kind, dx, dy, _ -> if (kinds[kind].footprint == 1 && hypot(tx + dx - x, ty + dy - y) < 0.3f) return true }
        return false
    }

    /** Whether something of the game other than on the tile (tx, ty) stands at this point. */
    private fun isTaken(x: Float, y: Float, tx: Int, ty: Int): Boolean {
        val cx = floor(x).toInt()
        val cy = floor(y).toInt()
        for (a in cx - 1..cx + 1) for (b in cy - 1..cy + 1) if ((a != tx || b != ty) && objectAt(a, b) != null && hypot(a + 0.5f - x, b + 0.5f - y) < 0.95f) return true
        return false
    }

    /**
     * How much is to be seen of somebody who walks in a straight line to his target: nothing inside of a house, an outpost, a special place or a base.
     * Next to the wall he fades.
     */
    private fun seen(x: Float, y: Float): Float {
        // In the saver mode the map stays as simple as possible.
        if (moves.not()) return 1f
        val tx = floor(x).toInt()
        val ty = floor(y).toInt()
        fun solid(a: Int, b: Int) = onGround(a, b) && when (WorldPlan.at(a, b)) {
            Tile.HOUSE -> standing[index(a, b)].not()
            Tile.PLACE, Tile.OUTPOST -> true
            else -> false
        }
        var inside = 0f
        if (solid(tx, ty)) {
            val u = x - tx
            val v = y - ty
            inside = 0.5f
            if (solid(tx - 1, ty).not()) inside = min(inside, u)
            if (solid(tx + 1, ty).not()) inside = min(inside, 1f - u)
            if (solid(tx, ty - 1).not()) inside = min(inside, v)
            if (solid(tx, ty + 1).not()) inside = min(inside, 1f - v)
        }
        for (a in tx - 1..tx + 1) for (b in ty - 1..ty + 1) if (objectAt(a, b)?.kind == MapObjectKind.BASE) inside = max(inside, HIDDEN_BY_BASE - hypot(a + 0.5f - x, b + 0.5f - y))
        return 1f - smooth(inside / 0.16f)
    }

    private fun load(s: GameState, rules: Rules) {
        if (map === s.map) return
        // Ways that were chosen without knowing what stands there are chosen again.
        if (map?.objects.isNullOrEmpty()) paths.keep(emptySet(), emptySet())
        map = s.map
        width = s.map.width
        height = s.map.height
        objects = arrayOfNulls(width * height)
        covered = BooleanArray(SIZE * SIZE)
        beside = BooleanArray(SIZE * SIZE)
        standing = BooleanArray(SIZE * SIZE)
        lively = BooleanArray(SIZE * SIZE)
        s.map.objects.values.forEach { o ->
            if (o.x !in 0 until width || o.y !in 0 until height) return@forEach
            objects[o.y * width + o.x] = o
            // The yard of an outpost is a whole one, also where a server has put it into the middle of the city.
            standing.mark(o.x, o.y, if (o.kind == MapObjectKind.OUTPOST) 1 else 0)
            val whole = o.kind == MapObjectKind.BASE || o.kind == MapObjectKind.OUTPOST || o.kind == MapObjectKind.BOSS
            (if (whole) covered else beside).mark(o.x, o.y, 1)
            if (o.kind == MapObjectKind.OUTPOST && o.allianceId != null) lively.mark(o.x, o.y, YARD_REACH)
        }
        things = s.map.objects.values.map { Thing(it.x + 0.5f, it.y + 0.5f, roomFor(it.kind)) } + WorldPlace.entries.map { Thing(it.x + 0.5f, it.y + 0.5f, roomFor(MapObjectKind.OUTPOST)) }
        if (outposts != s.map.outposts) {
            s.map.outposts.forEach { o -> outposts.firstOrNull { it.id == o.id && it.allianceId != o.allianceId }?.let { holders[o.id] = it.allianceId } }
            outposts = s.map.outposts
            borders = TerritoryBorders(s.map.territory(rules))
        }
    }

    /** Distance in which a march passes, in tiles. */
    private fun roomFor(kind: MapObjectKind) = when (kind) {
        MapObjectKind.OUTPOST -> 2.05f
        MapObjectKind.BOSS -> 1.6f
        MapObjectKind.BASE -> 1.4f
        MapObjectKind.ZOMBIE, MapObjectKind.NEST, MapObjectKind.FIELD -> 1.2f
    }

    private fun index(tx: Int, ty: Int) = (ty + BORDER) * SIZE + tx + BORDER
    private fun onGround(tx: Int, ty: Int) = tx + BORDER in 0 until SIZE && ty + BORDER in 0 until SIZE

    private fun BooleanArray.mark(tx: Int, ty: Int, reach: Int) {
        for (dx in -reach..reach) for (dy in -reach..reach) if (onGround(tx + dx, ty + dy)) this[index(tx + dx, ty + dy)] = true
    }

    /**
     * Whether a tree, a car or a house of the landscape is there right now. Trees make room for whatever stands beside them, a house only
     * for something that stands on its own tiles (E-132).
     */
    private fun isThere(kind: Int, tx: Int, ty: Int, dx: Float, dy: Float): Boolean {
        val k = kinds[kind]
        if (k.shown != Shown.ALWAYS && lively[index(tx, ty)] != (k.shown == Shown.HELD)) return false
        if (k.footprint == 1) return covered[index(tx, ty)].not() && (beside[index(tx, ty)].not() || inTheWay(tx + dx, ty + dy).not())
        val x0 = tx + 1 - k.footprint / 2
        val y0 = ty - k.footprint / 2
        for (x in x0 until x0 + k.footprint) for (y in y0 until y0 + k.footprint) if (onGround(x, y) && standing[index(x, y)]) return false
        return true
    }

    /** Whether zombies, a nest or a field stand at this point of the landscape. */
    private fun inTheWay(x: Float, y: Float): Boolean {
        val tx = floor(x).toInt()
        val ty = floor(y).toInt()
        for (a in tx - 1..tx + 1) for (b in ty - 1..ty + 1) if (objectAt(a, b) != null) {
            val dx = x - a - 0.5f
            val dy = y - b - 0.5f
            // Right in front of somebody the crown of a tree would hide him.
            val room = if (dx + dy > 0.5f && abs(dx - dy) < 0.6f) ROOM_IN_FRONT else ROOM
            if (dx * dx + dy * dy < room * room) return true
        }
        return false
    }

    private fun objectAt(tx: Int, ty: Int): MapObjectDto? = if (tx in 0 until width && ty in 0 until height) objects[ty * width + tx] else null

    private fun look(cam: OrthographicCamera) {
        val w = cam.viewportWidth * cam.zoom / 2
        val h = cam.viewportHeight * cam.zoom / 2
        // Things rise up from their tile, so tiles below the screen can still be visible.
        fun sums(up: Float, down: Float) = ceil(-(cam.position.y + h + down) / (Iso.TILE_H / 2) - 1).toInt()..floor(-(cam.position.y - h - up) / (Iso.TILE_H / 2) - 1).toInt()
        fun sides(reach: Float) = floor((cam.position.x - w - reach) / (Iso.TILE_W / 2)).toInt()..ceil((cam.position.x + w + reach) / (Iso.TILE_W / 2)).toInt()
        smallSums = sums(190f, 70f)
        smallSides = sides(120f)
        sums(REACH_UP, REACH_DOWN).let { sumFrom = it.first; sumTo = it.last }
        sides(REACH_SIDE).let { sideFrom = it.first; sideTo = it.last }
    }

    private fun visible(tx: Int, ty: Int) = tx + ty in sumFrom..sumTo && tx - ty in sideFrom..sideTo

    /** Every tile of one line across the screen, all of them have the same depth. */
    private inline fun line(sum: Int, draw: (Int, Int) -> Unit) {
        var side = if (Math.floorMod(sideFrom + sum, 2) == 0) sideFrom else sideFrom + 1
        while (side <= sideTo) {
            draw((sum + side) / 2, (sum - side) / 2)
            side += 2
        }
    }

    private inline fun eachObject(draw: (MapObjectDto) -> Unit) {
        for (sum in max(sumFrom, 0)..sumTo) line(sum) { tx, ty -> objectAt(tx, ty)?.let(draw) }
    }

    /** Where every march is at [now]. Light and figures of one picture share it. */
    private fun follow(s: GameState, now: Long) {
        if (known === s && followed == now) return
        if (known !== s) {
            known = s
            // The own marches are in the game state and on the map, and the map often knows first what has become of them.
            marches = s.allMarches.map { m -> s.map.marches[m.id]?.takeIf { compareValuesBy(it, m, MarchDto::departAt, MarchDto::state) > 0 } ?: m }
            moving = marches.filter { it.state == MarchState.OUTBOUND || it.state == MarchState.RETURNING }
            val fighting = s.battles.flatMapTo(HashSet()) { it.event.marchIds }
            ranks.update(marches, fighting)
            paths.keep(marches.mapTo(HashSet()) { it.id }, marches.flatMapTo(HashSet()) { listOf(it.fromX to it.fromY, it.toX to it.toY) } + s.battles.map { it.event.x to it.event.y })
        }
        battlefields(s, now)
        followed = now
        // Whoever still fights in the picture has not set out for home yet, although the server already counts.
        val battles = s.runningBattles(now)
        ways = moving.filterNot { m -> m.state == MarchState.RETURNING && battles.any { it.isWhereItComesFrom(m) } }
            .associateWith { m -> paths.of(m, now, since(m, now), ranks.origin(listOf(m.id))) }
    }

    private var followed: Long? = null
    private var ways: Map<MarchDto, OnTheWay> = emptyMap()

    /** Everybody with a lamp (E-171): jeeps, the first of every other march, and whoever works on a field. */
    private fun lamps(): List<Lit> = ways.filterValues { w -> visible(floor(w.x).toInt(), floor(w.y).toInt()) }.map { (m, w) ->
        if (m.kind == MarchKind.SCOUT) Lamps.jeep(w.x, w.y, w.yaw) else Lamps.torch(w.x, w.y, w.yaw)
    } + marches.filter { it.state == MarchState.GATHERING && visible(it.toX, it.toY) }.map { m ->
        FieldWork.of(objectAt(m.toX, m.toY)?.resType).let { Lamps.gatherer(m.toX + it.x, m.toY + it.y) }
    }

    private var lit: List<Lit> = emptyList()

    /** Before the batch of the scene starts: paints the light. */
    fun prepare(batch: Batch, cam: OrthographicCamera, s: GameState, rules: Rules, now: Long, time: Float, night: Float) {
        load(s, rules)
        look(cam)
        val still = if (moves) time else 0f
        follow(s, now)
        lit = if (night > 0f) lamps() else emptyList()
        light.prepare(batch, cam, night, DAY, LightMap.NIGHT) {
            lit.forEach { light.lamps(batch, it.light) }
            for (sum in sumFrom..sumTo) line(sum) { tx, ty ->
                val o = objectAt(tx, ty)
                val x = Iso.screenX(tx + 0.5f, ty + 0.5f)
                val y = Iso.screenY(tx + 0.5f, ty + 0.5f)
                when (o?.kind) {
                    MapObjectKind.BASE -> light.spot(batch, Glow.WINDOW, x, y + 20f, 170f, 1.5f)
                    MapObjectKind.OUTPOST -> light.spot(batch, if (o.allianceId == null) Glow.RED else Glow.LAMP, x, y + 20f, 210f)
                    MapObjectKind.BOSS -> bossLight(batch, x, y, still)
                    MapObjectKind.NEST -> light.spot(batch, Glow.RED, x, y, 130f, 0.7f + 0.3f * sin(still * 2.2f + tx))
                    else -> scatter.each(tx, ty) { kind, dx, dy, _ ->
                        if (scatterDefs[kind] == null && isThere(kind, tx, ty, dx, dy)) light.spot(batch, Glow.FIRE, Iso.screenX(tx + dx, ty + dy), Iso.screenY(tx + dx, ty + dy), 190f, 0.82f + 0.10f * sin(still * 7f + tx * 5f) + 0.08f * sin(still * 11.3f + ty))
                    }
                }
            }
            s.runningBattles(now).forEach { b ->
                val x = Iso.screenX(b.event.x + 0.5f, b.event.y + 0.5f)
                val y = Iso.screenY(b.event.x + 0.5f, b.event.y + 0.5f)
                light.spot(batch, Glow.FIRE, x, y, 200f)
                // After the last hit it is gone from the map already, but the fight is still shown.
                if (b.event.targetKind == MapObjectKind.BOSS && objectAt(b.event.x, b.event.y) == null) bossLight(batch, x, y, time)
            }
        }
    }

    private fun bossLight(batch: Batch, x: Float, y: Float, time: Float) = light.spot(batch, Glow.FIRE, x, y + 60f, 260f, 0.9f + 0.1f * sin(time * 3f))

    /** [dead]: stains and the fallen stay for a while (setting "Blut und Tote"). */
    fun render(batch: Batch, cam: OrthographicCamera, s: GameState, rules: Rules, now: Long, time: Float, selected: Pair<Int, Int>?, lively: Boolean, dead: Boolean = true) {
        val p = s.player ?: return
        val me = p.playerId
        val myAlliance = p.alliance?.id
        load(s, rules)
        look(cam)
        threats.update(p, rules, p.bonuses(rules))
        labels.scale = (LABEL * cam.zoom).coerceIn(0.65f, 2.7f)
        labels.plates.clear()
        val battles = s.runningBattles(now)
        val alarm = p.incoming.map { it.marchId }.toSet()
        moves = lively
        // In the saver mode the landscape and whoever just stands there keep still.
        val still = if (lively) time else 0f
        close = lively && cam.zoom <= SMALL_LABELS_UNTIL
        follow(s, now)
        alerts.clear()
        moving.forEach { m ->
            if (m.state == MarchState.OUTBOUND && m.arriveAt - now < ALERT_MS) {
                alerts[m.toY * width + m.toX] = Yaw.of(Yaw.dir(Yaw.of((m.fromX - m.toX).toFloat(), (m.fromY - m.toY).toFloat()))) to smooth((ALERT_MS - (m.arriveAt - now)) / 1300f)
            }
        }

        ground(batch, cam)
        light.shine(batch, lit.mapNotNull { it.shine })
        if (close) glints(batch, time)
        eachObject { footprint(batch, it, me, myAlliance, rules, cam.zoom <= SMALL_LABELS_UNTIL) }
        if (dead && lively) this.battles.forEach { (f, b) -> f.stains(seconds(b, now)).forEach { stain(batch, it) } }
        borders.draw(batch, white, ::visible) { outpostRelation(it, myAlliance).color() }
        selected?.let { (x, y) -> selection(batch, x, y) }

        moving.forEach { m -> route(batch, m, relationOf(m.playerId, m.allianceId, me, myAlliance).color(), time, m.id in alarm) }

        figures.clear()
        ways.forEach { (m, w) -> march(m, w, time) }
        this.battles.forEach { (f, b) -> f.fighters(seconds(b, now), dead && lively).forEach(::fighter) }
        gatherers(still, now, dead && lively)
        s.map.outposts.forEach { guards(it, still, now) }
        figures.sortBy { it.depth }

        val far = cam.zoom > SMALL_UNTIL
        // The server has removed them already. They only go down when everybody around them has.
        val falling = battles.filter { it.event.targetKind == MapObjectKind.NEST && objectAt(it.event.x, it.event.y) == null }
        var i = 0
        for (sum in sumFrom..sumTo) {
            while (i < figures.size && figures[i].depth < sum + 1f) hold(figures[i++])
            line(sum) { tx, ty ->
                val near = sum in smallSums && tx - ty in smallSides
                scatter.each(tx, ty) { kind, dx, dy, scale ->
                    // There can be thousands of them. From far away nobody misses a bush.
                    if ((near || kinds[kind].footprint > 1) && (far.not() || kinds[kind].small.not()) && isThere(kind, tx, ty, dx, dy)) {
                        val x = Iso.screenX(tx + dx, ty + dy)
                        val y = Iso.screenY(tx + dx, ty + dy)
                        val def = scatterDefs[kind]
                        if (def != null) {
                            landscape(batch, scatterFrames[kind]!!, def, x, y, scale / def.scale)
                            // Some of the wrecks still smoulder.
                            if (close && kinds[kind].region in BURNT && chance(tx * 131 + ty, 7) < SMOULDERING) {
                                later.flush(batch)
                                smoke(batch, Smoke.THREAD, tx * 131 + ty, time, x, y + 12f, 0.9f)
                            }
                        } else {
                            later.flush(batch)
                            burningWreck(batch, x, y, tx, still)
                        }
                    }
                }
                if (onGround(tx, ty)) places[index(tx, ty)]?.let {
                    later.flush(batch)
                    place(batch, SpriteMap.place(it), tx, ty, still)
                }
                if (falling.isNotEmpty()) falling.firstOrNull { it.event.x == tx && it.event.y == ty }?.let { b ->
                    later.flush(batch)
                    batch.setColor(1f, 1f, 1f, 1f - smooth((seconds(b, now) - 3.3f) / 0.7f))
                    batch.drawAt(sprites, BuildingSprite.NEST.def, Iso.screenX(tx + 0.5f, ty + 0.5f), Iso.screenY(tx + 0.5f, ty + 0.5f), still, NEST_SIZE)
                    batch.color = Color.WHITE
                }
                objectAt(tx, ty)?.let { o ->
                    drawObject(batch, rules, o, still, time, now, myAlliance, fights = o.kind == MapObjectKind.BOSS && battles.any { it.event.x == tx && it.event.y == ty })
                }
            }
        }
        while (i < figures.size) hold(figures[i++])
        later.flush(batch)
        // After the last hit it is gone from the map already, but the fight is still shown.
        battles.filter { it.event.targetKind == MapObjectKind.BOSS && objectAt(it.event.x, it.event.y) == null }.forEach { boss(batch, it.event.x, it.event.y, time, fights = true) }

        if (close) {
            this.battles.forEach { (f, b) -> Battlefield.smoke(seconds(b, now)).let { if (it > 0f) smoke(batch, Smoke.THREAD, b.event.x * 131 + b.event.y, time, Iso.screenX(f.x, f.y), Iso.screenY(f.x, f.y) + 4f, 1.15f, it) } }
            crows(batch, ways.values, time)
        }
        if (lively) clouds(batch, time, light = false)
        light.apply(batch, cam)
        if (lively) clouds(batch, time, light = true)
        // Among a few zombies nothing blows up.
        battles.forEach { if (it.event.targetKind != MapObjectKind.ZOMBIE && it.event.targetKind != MapObjectKind.FIELD) explosions(batch, it, time) }
        eachObject { o -> if (o.kind == MapObjectKind.BASE && o.shielded) shield(batch, o, time) }
        val home = p.base
        if (p.incoming.any { it.onBase }) pulse(batch, home.x, home.y, time)
        battles.filter { it.event.targetKind == MapObjectKind.BASE }.forEach { pulse(batch, it.event.x, it.event.y, time) }
        labels(batch, cam, rules, me, myAlliance)
        p.boss?.let { bossLabel(batch, it, now) }
        battles.forEach { b ->
            val x = Iso.screenX(b.event.x + 0.5f, b.event.y + 0.5f)
            val y = Iso.screenY(b.event.x + 0.5f, b.event.y + 0.5f)
            labels.disc(batch, x, y + battleBadgeY(b.event.targetKind, labels.scale), SWORD_RED, SWORD_LINE, IconSprite.SWORD, 1f + 0.08f * sin(time * 9f))
        }
        ways.forEach { (m, w) -> if (m.playerId == me || m.id in alarm) countdown(batch, m, w, now, if (m.playerId == me) OWN else ENEMY) }
    }

    // ---------------------------------------------------------------- Ground

    private fun ground(batch: Batch, cam: OrthographicCamera) {
        // The small overview is always there, sharp tiles follow as soon as they are loaded.
        batch.draw(assets.overview, LEFT, TOP - SIZE * Iso.TILE_H, SIZE * Iso.TILE_W, SIZE * Iso.TILE_H)
        tiles(batch, cam, "ground", CHUNK)
        // Streets, yards and special places also exist in double size.
        if (cam.zoom < DETAIL_UNTIL) tiles(batch, cam, "fine", CHUNK / 2)
        if (cam.zoom < DETAIL_UNTIL) assets.drawDetail(batch, cam)
    }

    /** The sky on ponds, on the lake and on the streams in the dry rivers. */
    private fun glints(batch: Batch, time: Float) {
        waters.forEach { w ->
            if (visible(floor(w.x).toInt(), floor(w.y).toInt()).not()) return@forEach
            w.each(time) { x, y, strength ->
                batch.setColor(0.80f, 0.88f, 0.92f, 0.42f * strength)
                batch.draw(glow, Iso.screenX(x, y) - 8f, Iso.screenY(x, y) - 1.3f, 16f, 2.6f)
            }
        }
        batch.color = Color.WHITE
    }

    private fun tiles(batch: Batch, cam: OrthographicCamera, kind: String, size: Float) {
        val w = cam.viewportWidth * cam.zoom / 2
        val h = cam.viewportHeight * cam.zoom / 2
        for (row in floor((TOP - cam.position.y - h) / size).toInt()..floor((TOP - cam.position.y + h) / size).toInt()) {
            for (col in floor((cam.position.x - w - LEFT) / size).toInt()..floor((cam.position.x + w - LEFT) / size).toInt()) {
                val name = "$kind-$col-$row.jpg"
                if (name in groundTiles) pictures.get("world/$name")?.let { batch.draw(it, LEFT + col * size, TOP - (row + 1) * size, size, size) }
            }
        }
    }

    /** Slow shadows of clouds and, with [light], a thin haze over the city. */
    private fun clouds(batch: Batch, time: Float, light: Boolean) {
        if (light) {
            batch.setColor(0.52f, 0.50f, 0.47f, 0.06f)
            val cx = Iso.screenX(width / 2f, height / 2f)
            val cy = Iso.screenY(width / 2f, height / 2f)
            for (i in 0 until 16) {
                val a = i * 1.7f + time * 0.012f
                val r = 300f + i % 5 * 210f
                batch.draw(glow, cx + cos(a) * r * 1.6f - 380f, cy - sin(a) * r * 0.8f - 130f, 760f, 260f)
            }
        } else {
            batch.setColor(0.07f, 0.08f, 0.11f, 0.24f)
            val span = SIZE * Iso.TILE_W
            for (i in 0 until 26) {
                val x = (i * 1130f + time * 16f) % span - span / 2
                val y = -(i * 613f) % (SIZE * Iso.TILE_H)
                batch.draw(glow, x - 520f, y - 200f, 1040f, 400f)
            }
        }
        batch.color = Color.WHITE
    }

    // ---------------------------------------------------------------- Objects

    /**
     * Trampled ground under the objects, the ring around the own base and those of everything that can be hunted or gathered: a ring always
     * has the color of the plate in front of it (E-136). They lie flat, so they all come before anything that stands up: these shapes are in
     * another atlas than the sprites, and every change of the texture costs a draw call.
     */
    private fun footprint(batch: Batch, o: MapObjectDto, me: Long, myAlliance: Long?, rules: Rules, near: Boolean) {
        val x = Iso.screenX(o.x + 0.5f, o.y + 0.5f)
        val y = Iso.screenY(o.x + 0.5f, o.y + 0.5f)
        val size = when (o.kind) {
            MapObjectKind.BASE -> 1.1f
            MapObjectKind.BOSS -> 1.5f
            MapObjectKind.NEST -> 1f
            MapObjectKind.ZOMBIE -> 0.7f
            MapObjectKind.FIELD, MapObjectKind.OUTPOST -> 0f
        }
        if (size > 0) batch.drawCentered(trample, x, y, size / BaseRenderer.SHAPE_PX)
        if (o.kind == MapObjectKind.BASE && o.playerId == me) ring(batch, x, y, 1.2f, OWN)
        if (near.not()) return
        val color = colorOf(o, me, myAlliance, rules) ?: return
        val r = if (o.kind == MapObjectKind.NEST) NEST_RING else RING
        batch.setColor(color.r, color.g, color.b, if (o.kind == MapObjectKind.FIELD && o.occupiedByMarchId == null) 0.07f else 0.17f)
        batch.draw(disc, x - DISC_HALF * r, y - DISC_HALF * r / 2, DISC_HALF * 2 * r, DISC_HALF * r)
        ring(batch, x, y, r, color)
    }

    private fun ring(batch: Batch, x: Float, y: Float, size: Float, color: Color) {
        batch.color = color
        batch.drawCentered(ring, x, y, size / BaseRenderer.SHAPE_PX)
        batch.color = Color.WHITE
    }

    /** What a ring and its plate tell: how dangerous a group is, whose march works on a field. `null` for everything with a name of its own. */
    private fun colorOf(o: MapObjectDto, me: Long, myAlliance: Long?, rules: Rules): Color? = when (o.kind) {
        MapObjectKind.ZOMBIE -> threats.of(o.level, rules).color()
        MapObjectKind.NEST -> ENEMY
        MapObjectKind.FIELD -> objectOwner(o)?.let { relationOf(it.playerId, it.allianceId, me, myAlliance).color() } ?: FREE_FIELD
        else -> null
    }

    /** A white ring around whatever was tapped, as large as it is. An empty tile gets its own outline. */
    private fun selection(batch: Batch, tx: Int, ty: Int) {
        val o = objectAt(tx, ty)
        val size = when {
            o?.kind == MapObjectKind.OUTPOST || onGround(tx, ty) && places[index(tx, ty)] != null -> 2.6f
            o?.kind == MapObjectKind.BOSS -> 1.7f
            o?.kind == MapObjectKind.BASE -> 1.32f
            o?.kind == MapObjectKind.NEST -> NEST_RING * 1.2f
            o != null -> RING * 1.25f
            else -> return batch.drawSprite(sprites, TileSprite.SELECT.def, tx + 0.5f, ty + 0.5f)
        }
        ring(batch, Iso.screenX(tx + 0.5f, ty + 0.5f), Iso.screenY(tx + 0.5f, ty + 0.5f), size, Color.WHITE)
    }

    /** Outposts and special places have files of their own, they load when they come into view. */
    private fun picture(batch: Batch, def: SpriteDef, tx: Int, ty: Int) {
        pictures.get("${def.region}.png")?.let { batch.drawStrip(it, def, Iso.screenX(tx + 0.5f, ty + 0.5f), Iso.screenY(tx + 0.5f, ty + 0.5f)) }
    }

    private fun boss(batch: Batch, tx: Int, ty: Int, time: Float, fights: Boolean) {
        val def = (if (fights) BossSprite.ATTACK else BossSprite.IDLE).def
        pictures.get("${def.region}.png")?.let { batch.drawStrip(it, def, Iso.screenX(tx + 0.5f, ty + 0.5f), Iso.screenY(tx + 0.5f, ty + 0.5f), time) }
    }

    /** What is left of the boss and for how long, or where it will appear (E-124). */
    private fun bossLabel(batch: Batch, b: BossDto, now: Long) {
        val x = Iso.screenX(b.x + 0.5f, b.y + 0.5f)
        val y = Iso.screenY(b.x + 0.5f, b.y + 0.5f)
        if (visible(b.x, b.y).not()) return
        labels.tile = b.x to b.y
        if (b.isHere) labels.boss(batch, x, y + bossBarY(labels.scale), tr("map.boss", bossPercent(b.leftShare), Fmt.countdown(b.endsAt - now)), b.leftShare.toFloat())
        else labels.pill(batch, x, y + 24f, tr("map.bossPlanned", Fmt.time(b.startsAt)), Labels.GOLD, 18f)
        labels.tile = null
    }

    /** A special place and what moves there: the smoke of the plane, the one wind turbine that still turns. */
    private fun place(batch: Batch, p: PlaceSprite, tx: Int, ty: Int, time: Float) {
        picture(batch, p.def, tx, ty)
        val x = Iso.screenX(tx + 0.5f, ty + 0.5f)
        val y = Iso.screenY(tx + 0.5f, ty + 0.5f)
        p.marks.forEach { m ->
            when (m.kind) {
                MarkKind.SMOKE -> if (close) smoke(batch, Smoke.FIRE, tx, time, x + m.x, y + m.y, m.size)
                MarkKind.ROTOR -> pictures.rotor(batch, x + m.x, y + m.y, m.size, if (close) time else 0f)
                MarkKind.FLAG, MarkKind.FIRE, MarkKind.TARGET -> {}
            }
        }
    }

    /** A car that burns. In the saver mode without its smoke. */
    private fun burningWreck(batch: Batch, x: Float, y: Float, tx: Int, time: Float) {
        val def = CitySprite.LEFT_X_1.def
        batch.drawAt(sprites, def, x, y)
        batch.drawAt(sprites, FxSprite.FIRE.def, x - 3f, y + 5f, time + tx * 0.37f, 0.5f)
        batch.drawAt(sprites, FxSprite.FIRE.def, x + 7f, y - 1f, time * 1.1f + tx * 0.61f, 0.34f)
        if (close) smoke(batch, Smoke.FIRE, tx * 7, time, x, y + 24f, 0.95f)
    }

    /** A column of smoke, [strength] from 0 to 1. */
    private fun smoke(batch: Batch, kind: Smoke, seed: Int, time: Float, x: Float, y: Float, size: Float, strength: Float = 1f) {
        Puffs.each(kind, seed, time) { dx, dy, puff, alpha, turn, picture ->
            batch.setColor(kind.gray, kind.gray, kind.gray, alpha * strength)
            batch.drawPuff(puffs[picture], x + dx * size, y + dy * size, puff * size, turn)
        }
        batch.color = Color.WHITE
    }

    private fun stain(batch: Batch, s: Stain) {
        batch.setColor(1f, 1f, 1f, s.fade)
        batch.drawCentered(stains.keyFrames[s.kind], Iso.screenX(s.x, s.y), Iso.screenY(s.x, s.y), 0.5f * s.size)
        batch.color = Color.WHITE
    }

    /** Crows in front of the ruins. Where something of the game stands they have left. */
    private fun crows(batch: Batch, marches: Collection<OnTheWay>, time: Float) = flocks.forEach { f ->
        val tx = floor(f.x).toInt()
        val ty = floor(f.y).toInt()
        if (visible(tx, ty).not() || onGround(tx, ty) && (standing[index(tx, ty)] || beside[index(tx, ty)] || covered[index(tx, ty)])) return@forEach
        val birds = f.birds(time, marches.minOfOrNull { hypot(it.x - f.x, it.y - f.y) } ?: Float.MAX_VALUE)
        batch.setColor(0.05f, 0.05f, 0.06f, 0.26f)
        birds.forEach { b -> if (b.flap != null) batch.draw(disc, Iso.screenX(b.x, b.y) - 5f, Iso.screenY(b.x, b.y) - 2.5f, 10f, 5f) }
        batch.color = Color.WHITE
        birds.sortedBy { it.x + it.y }.forEach { b ->
            val a = sprites.anim(UnitSprite.CROW, if (b.flap == null) UnitAction.SIT else UnitAction.FLY, b.yaw).keyFrames
            batch.drawFigure(a[((b.flap ?: 0f) * a.size).toInt().coerceIn(a.indices)], UnitSprite.CROW, Iso.screenX(b.x, b.y), Iso.screenY(b.x, b.y) + b.height)
        }
    }

    /** [still]: the time for whatever keeps still in the saver mode. */
    private fun drawObject(batch: Batch, rules: Rules, o: MapObjectDto, still: Float, time: Float, now: Long, myAlliance: Long?, fights: Boolean) {
        val x = Iso.screenX(o.x + 0.5f, o.y + 0.5f)
        val y = Iso.screenY(o.x + 0.5f, o.y + 0.5f)
        // The small things of the landscape page only disturb the figures they touch.
        if (o.kind != MapObjectKind.ZOMBIE && o.kind != MapObjectKind.NEST && o.kind != MapObjectKind.FIELD) later.flush(batch)
        when (o.kind) {
            MapObjectKind.BASE -> {
                batch.drawAt(sprites, SpriteMap.base(o.skin, o.hq), x, y, size = BASE_SIZE)
                SpriteMap.fortress(o.skin)?.marks?.forEach { m ->
                    val mx = x + m.x * BASE_SIZE
                    val my = y + m.y * BASE_SIZE
                    when (m.kind) {
                        MarkKind.SMOKE -> if (close) smoke(batch, if (m.color shr 16 and 255 > 200) Smoke.STEAM else Smoke.CHIMNEY, o.id.toInt() + m.x.toInt(), time, mx, my, m.size * BASE_SIZE)
                        MarkKind.ROTOR -> pictures.rotor(batch, mx, my, m.size * BASE_SIZE, if (close) time else 0f)
                        MarkKind.FLAG, MarkKind.FIRE, MarkKind.TARGET -> {}
                    }
                }
                if (o.trophy) batch.drawAt(sprites, DecoSprite.TROPHY.def, x + 98f, y - 8f, size = 1.25f)
            }
            MapObjectKind.BOSS -> boss(batch, o.x, o.y, if (fights) time else still, fights)
            MapObjectKind.OUTPOST -> {
                // The same place in both states: a ruin while the zombies hold it, with a flag above it while an alliance does (E-134).
                val look = SpriteMap.outpost(rules.outpostSite(o.site) ?: return)
                picture(batch, if (o.allianceId == null) look.ruin else look.held, o.x, o.y)
                if (o.allianceId != null) {
                    batch.color = outpostRelation(o.allianceId, myAlliance).color()
                    batch.drawAt(sprites, DecoSprite.FLAG.def, x + look.flagX, y + look.flagY, still)
                    batch.color = Color.WHITE
                }
            }
            MapObjectKind.NEST -> BuildingSprite.NEST.def.let { landscape(batch, sprites.anim(it).getKeyFrame(still), it, x, y, NEST_SIZE / it.scale) }
            MapObjectKind.FIELD -> SpriteMap.field(o.resType ?: return).at(o.level).let { landscape(batch, sprites.anim(it).getKeyFrame(still), it, x, y, 1f / it.scale) }
            MapObjectKind.ZOMBIE -> {
                val fight = lastFight(o.x, o.y)
                val t = fight?.let { (_, b) -> seconds(b, now) } ?: Float.MAX_VALUE
                // Whoever fights is drawn there, and after a victory everybody goes back to his place.
                if (t < Battlefield.FIGHT) return
                val group = zombieGroup(o.level)
                val run = fight?.let { (f, _) -> Battlefield.lunge(group, f.yaw, t) to f.yaw }
                val watches = watches(o, fight, t)
                group.forEachIndexed { j, z ->
                    val dx = z.dx + (run?.let { (way, yaw) -> way * Yaw.x(yaw) } ?: 0f)
                    val dy = z.dy + (run?.let { (way, yaw) -> way * Yaw.y(yaw) } ?: 0f)
                    hold(waiting(z.unit, o.id.toInt() * 7 + j * 3, o.x + 0.5f + dx, o.y + 0.5f + dy, still, watches))
                }
            }
        }
    }

    private fun shield(batch: Batch, o: MapObjectDto, time: Float) {
        batch.setColor(1f, 1f, 1f, 0.82f + 0.18f * sin(time * 1.6f + o.x))
        batch.drawCentered(dome, Iso.screenX(o.x + 0.5f, o.y + 0.5f), Iso.screenY(o.x + 0.5f, o.y + 0.5f) - 6f, 1f / BaseRenderer.SHAPE_PX)
        batch.color = Color.WHITE
    }

    /** Red ring that spreads from a base under attack. */
    private fun pulse(batch: Batch, tx: Int, ty: Int, time: Float) {
        for (i in 0..1) {
            val f = (time * 0.8f + i * 0.5f) % 1f
            batch.setColor(ENEMY.r, ENEMY.g, ENEMY.b, 1f - f)
            batch.drawCentered(ring, Iso.screenX(tx + 0.5f, ty + 0.5f), Iso.screenY(tx + 0.5f, ty + 0.5f), (0.8f + f * 1.3f) / BaseRenderer.SHAPE_PX)
        }
        batch.color = Color.WHITE
    }

    // ---------------------------------------------------------------- Marches and battles

    private fun draw(batch: Batch, f: Figure) {
        if (f.fade < 1f) batch.setColor(1f, 1f, 1f, f.fade)
        batch.drawFigure(f.frame, f.unit, Iso.screenX(f.x, f.y), Iso.screenY(f.x, f.y), turn = f.turn, stretch = f.stretch)
        if (f.fade < 1f) batch.color = Color.WHITE
    }

    private fun add(f: Figure) {
        if (f.fade > 0f && visible(floor(f.x).toInt(), floor(f.y).toInt())) figures += f
    }

    /** Whoever is about to attack [o], or has just fought there ([t] seconds ago): the direction, and how far everybody has turned to it (0 to 1). */
    private fun watches(o: MapObjectDto, fight: Pair<Battlefield, BattleFlash>?, t: Float): Pair<Float, Float>? =
        alerts[o.y * width + o.x] ?: fight?.takeIf { t < Battlefield.FIGHT + 1.3f }?.let { (f, _) -> f.yaw to 1f - smooth((t - Battlefield.FIGHT) / 1.3f) }

    private fun lastFight(tx: Int, ty: Int) = battles.lastOrNull { (_, b) -> b.event.x == tx && b.event.y == ty }

    /** Somebody who stands around. He looks one way for a while and then turns to another one, if there is nothing to be watched ([watches]). */
    private fun waiting(unit: UnitSprite, seed: Int, x: Float, y: Float, time: Float, watches: Pair<Float, Float>?, fade: Float = 1f): Figure {
        val own = Loiter.yaw(seed, time)
        val yaw = watches?.let { (to, share) -> Yaw.turn(own, to, share) } ?: own
        val t = time + chance(seed) * 9f
        val frame = when {
            close.not() -> sprites.simple(unit, UnitAction.IDLE, yaw).getKeyFrame(t)
            Yaw.isHeading(yaw, 4) -> sprites.anim(unit, UnitAction.IDLE, yaw).getKeyFrame(t)
            else -> sprites.anim(unit, UnitAction.TURN, yaw).keyFrames[0]
        }
        return Figure(unit, frame, x, y, fade, turn = if (close) Loiter.sway(seed, time) else 0f, stretch = if (close) Loiter.breath(seed, time) else 1f)
    }

    /** Seconds since the running or last battle at the start of a way home, `null` if there was none. */
    private fun since(m: MarchDto, now: Long): Float? =
        if (m.state == MarchState.RETURNING) battles.lastOrNull { (_, b) -> b.isWhereItComesFrom(m) }?.let { (_, b) -> seconds(b, now) } else null

    /** Whether [m] walks home from this battle, on whatever side it was. Others may have fought on the same tile before and after it. */
    private fun BattleFlash.isWhereItComesFrom(m: MarchDto) = m.id in event.marchIds || m.fromX == event.x && m.fromY == event.y && abs(m.departAt - from) < SAME_MOMENT_MS

    private fun march(m: MarchDto, w: OnTheWay, time: Float) {
        if (m.kind == MarchKind.SCOUT) {
            // Only close up it drives in every direction.
            val frame = sprites.anim(UnitSprite.JEEP, UnitAction.DRIVE, w.yaw).getKeyFrame(time)
            return add(Figure(UnitSprite.JEEP, frame, w.x, w.y, seen(w.x, w.y)))
        }
        val unit = if (m.kind == MarchKind.GATHER) UnitSprite.WORKER else UnitSprite.SOLDIER
        val places = if (m.kind == MarchKind.GATHER) 0..1 else ranks.of(m)
        // A march is slower than any walk. Short, calm steps look better than feet in slow motion.
        val seconds = (m.arriveAt - m.departAt).coerceAtLeast(1) / 1000f
        val speed = hypot((m.toX - m.fromX).toFloat(), (m.toY - m.fromY).toFloat()) / seconds
        val pace = max(1f, CADENCE * unit.stride / speed.coerceAtLeast(0.01f))
        places.forEach { i ->
            val l = FORMATION[i]
            val x = w.x + Yaw.x(w.home) * l.back + Yaw.x(w.home + 90f) * l.aside
            val y = w.y + Yaw.y(w.home) * l.back + Yaw.y(w.home + 90f) * l.aside
            val step = (w.walked / unit.stride * pace + i * 0.23f) % 1f
            val a = if (close) sprites.anim(unit, UnitAction.WALK, w.yaw) else sprites.simple(unit, UnitAction.WALK, w.yaw)
            add(Figure(unit, a.keyFrames[(step * a.keyFrames.size).toInt().coerceIn(a.keyFrames.indices)], x, y, seen(x, y)))
        }
    }

    /** The zombies in front of an outpost they hold, on both sides of its front corner. */
    private fun guards(o: MapObjectDto, still: Float, now: Long) {
        if (o.allianceId != null) return
        val fight = lastFight(o.x, o.y)
        val t = fight?.let { (_, b) -> seconds(b, now) } ?: Float.MAX_VALUE
        if (t < Battlefield.FIGHT) return
        // Those of a horde that has just taken it appear first.
        val fade = if (fight != null && fight.second.event.attackerWon) smooth((t - Battlefield.FIGHT) / Battlefield.GONE) else 1f
        OUTPOST_GUARDS.forEachIndexed { i, z -> add(waiting(z.unit, o.id.toInt() * 5 + i, o.x + 0.5f + z.dx, o.y + 0.5f + z.dy, still, watches(o, fight, t), fade)) }
    }

    /** Workers on occupied fields. After a fight they begin when nobody lies there any more. */
    private fun gatherers(still: Float, now: Long, dead: Boolean) = marches.forEach { m ->
        if (m.state == MarchState.GATHERING) {
            val work = FieldWork.of(objectAt(m.toX, m.toY)?.resType)
            val a = if (close) sprites.anim(UnitSprite.WORKER, work.action, work.yaw) else sprites.simple(UnitSprite.WORKER, work.action, work.yaw)
            val fade = lastFight(m.toX, m.toY)?.let { (_, b) -> smooth((seconds(b, now) - if (dead) Battlefield.LIE_UNTIL else Battlefield.FIGHT) / Battlefield.GONE) } ?: 1f
            // He stands in the field, so he comes right after its picture.
            add(Figure(UnitSprite.WORKER, a.getKeyFrame(still + m.id % 100), m.toX + work.x, m.toY + work.y, fade, depth = m.toX + m.toY + IN_FIELD))
        }
    }

    // ---------------------------------------------------------------- Battles

    /** The time of the server is an estimate and may step back a little, a battle does not. */
    private fun seconds(b: BattleFlash, now: Long) = ((now - b.from) / 1000f).coerceAtLeast(0f)

    /** Brings [battles] up to date. In the first second it may still turn out who comes home. */
    private fun battlefields(s: GameState, now: Long) {
        val lasting = s.battles.lasting(now)
        fields.keys.retainAll(lasting.toSet())
        lasting.forEach { b -> if (b !in fields || seconds(b, now) < 1f) fields[b] = battlefield(b) }
        fields.forEach { (b, f) -> f.running = seconds(b, now) < Battlefield.FIGHT }
        battles = fields.map { (b, f) -> f to b }
    }

    /** Both sides of a battle that was just decided. Zombies are already gone from the map, so they are drawn from here on. */
    private fun battlefield(b: BattleFlash): Battlefield {
        val e = b.event
        val attackers = marches.filter { it.id in e.marchIds }
        val home = attackers.filter { it.state == MarchState.RETURNING }
        val from = ranks.origin(e.marchIds) ?: attackers.firstOrNull()?.let { if (it.state == MarchState.RETURNING) it.toX to it.toY else it.fromX to it.fromY }
        val seed = e.x * 131 + e.y
        val yaw = paths.side(e.x, e.y, from?.let { (x, y) -> Yaw.of((x - e.x).toFloat(), (y - e.y).toFloat()) } ?: (chance(seed, 3) * 360f))
        val far = paths.distance(e.x, e.y)
        // Whoever has taken an outpost holds it already. A horde only attacks those that somebody holds.
        val held = e.targetKind == MapObjectKind.OUTPOST && (e.attackerId == null || objectAt(e.x, e.y)?.let { o -> if (e.attackerWon) holders[o.id] else o.allianceId } != null)
        val group = when (e.targetKind) {
            MapObjectKind.ZOMBIE -> zombieGroup(e.targetLevel)
            // A nest has ten levels, so its strongest one shows the strongest zombies. They come out of it.
            MapObjectKind.NEST -> zombieGroup(e.targetLevel * 3).map { GroupMember(it.unit, it.dx + Yaw.x(yaw) * OUT_OF_NEST, it.dy + Yaw.y(yaw) * OUT_OF_NEST) }
            MapObjectKind.OUTPOST -> if (held) OUTPOST_GUARDS.map { GroupMember(UnitSprite.SOLDIER, it.dx, it.dy) } else OUTPOST_GUARDS
            MapObjectKind.FIELD -> listOf(GroupMember(UnitSprite.SOLDIER, 0.3f, 0.3f), GroupMember(UnitSprite.SOLDIER, -0.05f, 0.42f))
            else -> emptyList()
        }
        val (count, fallen) = ranks.battle(e.marchIds, home, e.attackerWon)
        return Battlefield(
            e.x + 0.5f, e.y + 0.5f, e.x + 0.5f + Yaw.x(yaw) * far, e.y + 0.5f + Yaw.y(yaw) * far, yaw, if (e.attackerId == null) UnitSprite.ZOMBIE else UnitSprite.SOLDIER, count, group,
            attackersFall = fallen, defendersFall = e.attackerWon, seed = seed,
            attackersGo = home.isEmpty(), defendersGo = held || e.targetKind == MapObjectKind.NEST || e.targetKind == MapObjectKind.FIELD,
        )
    }

    private fun fighter(f: Fighter) {
        val a = sprites.anim(f.unit, f.action, f.yaw)
        add(Figure(f.unit, a.getKeyFrame(f.time), f.x, f.y, f.fade))
    }

    private fun explosions(batch: Batch, b: BattleFlash, time: Float) {
        val t = time / 0.65f
        val round = t.toInt()
        val x = b.event.x + 0.5f + (round % 3 - 1) * 0.35f
        val y = b.event.y + 0.5f + (round * 2 % 3 - 1) * 0.3f
        batch.drawSprite(sprites, FxSprite.EXPLOSION.def, x, y, (t - round) * 0.65f, 0.8f)
    }

    /** Way of a march with arrows that run in walking direction. */
    private fun route(batch: Batch, m: MarchDto, color: Color, time: Float, alarm: Boolean) {
        val x0 = Iso.screenX(m.fromX + 0.5f, m.fromY + 0.5f)
        val y0 = Iso.screenY(m.fromX + 0.5f, m.fromY + 0.5f)
        val dx = Iso.screenX(m.toX + 0.5f, m.toY + 0.5f) - x0
        val dy = Iso.screenY(m.toX + 0.5f, m.toY + 0.5f) - y0
        val length = sqrt(dx * dx + dy * dy)
        if (length < 1f) return
        val angle = atan2(dy, dx) * MathUtils.radiansToDegrees
        val z = labels.scale * if (alarm) 1.25f + 0.25f * sin(time * 5f) else 1f
        val w = 5f * z
        batch.setColor(0.04f, 0.05f, 0.06f, 0.35f)
        batch.draw(white, x0, y0 - w * 0.9f, 0f, w * 0.9f, length, w * 1.8f, 1f, 1f, angle)
        batch.setColor(color.r, color.g, color.b, 0.38f)
        batch.draw(white, x0, y0 - w / 2, 0f, w / 2, length, w, 1f, 1f, angle)
        batch.color = color
        val step = 42f * z
        val k = z * 0.62f
        val cw = chevron.regionWidth * k
        val ch = chevron.regionHeight * k
        var d = time * 36f % step
        while (d < length) {
            val x = x0 + dx * d / length
            val y = y0 + dy * d / length
            if (visible(floor(Iso.worldX(x, y)).toInt(), floor(Iso.worldY(x, y)).toInt())) batch.draw(chevron, x - cw / 2, y - ch / 2, cw / 2, ch / 2, cw, ch, 1f, 1f, angle)
            d += step
        }
        batch.color = Color.WHITE
    }

    private fun countdown(batch: Batch, m: MarchDto, w: OnTheWay, now: Long, color: Color) {
        val left = m.arriveAt - now
        if (left > 0) labels.pill(batch, Iso.screenX(w.x, w.y), Iso.screenY(w.x, w.y) + 42f + 22f * labels.scale, Fmt.countdown(left), color, 18f)
    }

    // ---------------------------------------------------------------- Labels

    private fun labels(batch: Batch, cam: OrthographicCamera, rules: Rules, me: Long, myAlliance: Long?) {
        val z = labels.scale
        val near = cam.zoom <= SMALL_LABELS_UNTIL
        // Plates never overlap, so all shapes first and then all texts: that saves many texture changes.
        if (near) {
            eachObject { o ->
                val color = colorOf(o, me, myAlliance, rules) ?: return@eachObject
                labels.tile = o.x to o.y
                val x = Iso.screenX(o.x + 0.5f, o.y + 0.5f)
                val y = Iso.screenY(o.x + 0.5f, o.y + 0.5f) - plateBelow(o.kind)
                labels.flat(batch, x, y, when (o.kind) { MapObjectKind.NEST -> 78f; MapObjectKind.FIELD -> 50f; else -> 38f }, color)
                if (o.kind == MapObjectKind.FIELD) o.resType?.let { labels.icon(batch, SpriteMap.resource(it), x - 12f * z, y, 19f) }
            }
            eachObject { o ->
                if (o.kind == MapObjectKind.ZOMBIE || o.kind == MapObjectKind.NEST || o.kind == MapObjectKind.FIELD) {
                    val x = Iso.screenX(o.x + 0.5f, o.y + 0.5f)
                    val y = Iso.screenY(o.x + 0.5f, o.y + 0.5f) - plateBelow(o.kind)
                    labels.flatText(batch, if (o.kind == MapObjectKind.FIELD) x + 10f * z else x, y, if (o.kind == MapObjectKind.NEST) tr("map.nestLabel", o.level) else o.level.toString())
                }
            }
            WorldPlace.entries.forEach { p -> if (visible(p.x, p.y)) {
                labels.tile = p.x to p.y
                labels.pill(batch, Iso.screenX(p.x + 0.5f, p.y + 0.5f), Iso.screenY(p.x + 0.5f, p.y + 0.5f) - 92f - 6f * z, p.title, Labels.FAINT, 14f)
            } }
        }
        eachObject { o ->
            labels.tile = o.x to o.y
            val x = Iso.screenX(o.x + 0.5f, o.y + 0.5f)
            val y = Iso.screenY(o.x + 0.5f, o.y + 0.5f)
            when (o.kind) {
                MapObjectKind.OUTPOST -> {
                    val site = rules.outpostSite(o.site) ?: return@eachObject
                    val color = outpostRelation(o.allianceId, myAlliance).color()
                    labels.name(batch, x, y - 100f - 6f * z, (o.allianceTag?.let { "[$it] " } ?: "") + site.name, if (o.allianceId == null) rules.outpostThreat(site, o.hordes) else null, color)
                }
                MapObjectKind.BASE -> {
                    val color = relationOf(o.playerId, o.allianceId, me, myAlliance).color()
                    val name = (o.allianceTag?.let { "[$it] " } ?: "") + (o.playerName ?: "?")
                    labels.name(batch, x, y - 40f - 8f * z, name, o.hq, color)
                    if (o.offline) labels.pill(batch, x + 60f, y + 58f, "Zz", NEUTRAL, 16f)
                }
                else -> {}
            }
        }
        labels.tile = null
    }

    /** Distance of the plate below the middle of the tile. It touches the front of the ring and grows with the text. */
    private fun plateBelow(kind: MapObjectKind) = (if (kind == MapObjectKind.NEST) 27f else 19f) + 5f * labels.scale

    /** March that works on a field. */
    private fun objectOwner(o: MapObjectDto): MarchDto? = o.occupiedByMarchId?.let { map?.marches?.get(it) }

    /** The app goes to the background: nothing on the graphics card may be left that libGDX would have to rebuild, see [LightMap]. */
    fun pause() = light.dispose()

    override fun dispose() = light.dispose()

    private companion object {
        /** The painted landscape has [BORDER] more tiles on every side than the map. */
        const val BORDER = 8
        const val SIZE = 116

        /** Top left corner of the landscape in units, and units per ground tile: 928 pixels at half resolution. */
        const val LEFT = -SIZE * Iso.TILE_W / 2
        const val TOP = 2 * BORDER * Iso.TILE_H / 2
        const val CHUNK = 1856f
        const val DETAIL_UNTIL = 1.7f
        const val SMALL_LABELS_UNTIL = 1.75f
        const val LABEL = 1.25f

        val DAY = Color(0.94f, 0.925f, 0.886f, 1f)

        /** Whoever stands in a field is drawn after it, whatever is in front of the field after him. */
        const val IN_FIELD = 1.01f

        val FREE_FIELD = Color(0.75f, 0.77f, 0.79f, 1f)
        val SWORD_RED = Color(0.76f, 0.25f, 0.17f, 1f)
        val SWORD_LINE = Color(1f, 0.89f, 0.69f, 1f)

        /** Everything `scatter.bin` can name, by the region in the atlas. */
        val LANDSCAPE: Map<String, SpriteDef> = (DecoSprite.entries.map { it.def } + CitySprite.entries.map { it.def }).associateBy { it.region }

        /** How far the largest pictures reach from the middle of their tile, in units. A house is drawn with the tile behind its own middle. */
        private val LARGE = LANDSCAPE.values + OutpostSprite.entries.flatMap { listOf(it.ruin, it.held) } + PlaceSprite.entries.map { it.def }
        val REACH_UP = LARGE.maxOf { (it.height - it.anchorY) / it.scale }
        val REACH_DOWN = LARGE.maxOf { it.anchorY / it.scale } + Iso.TILE_H / 2
        val REACH_SIDE = LARGE.maxOf { max(it.anchorX, it.width - it.anchorX) / it.scale } + Iso.TILE_W / 2

        /** Bushes, rocks and cars are left out when the camera is farther away. */
        const val SMALL_UNTIL = 2f

        /** Trees and cars closer than this to the middle of a group, a nest or a field make room, in tiles. */
        const val ROOM = 0.68f
        const val ROOM_IN_FRONT = 1f

        /** Car parks lie at most this many tiles from the middle of their outpost. */
        const val YARD_REACH = 6

        /** Size of the rings around groups, fields and nests, 1 = the ring in the atlas. */
        const val RING = 0.56f
        const val NEST_RING = 0.8f

        /** Half the width of the disc in units when it fills a ring of size 1. */
        const val DISC_HALF = 84f

        /** Zombies turn to whoever is this close, in milliseconds until he is there. */
        const val ALERT_MS = 3_500L

        /** So close to a battle whoever sets out from there has fought in it: the server says both in the same moment. */
        const val SAME_MOMENT_MS = 3_000L

        /** Rounds of the legs per second at least, for marches that are slower than any walk. */
        const val CADENCE = 0.62f

        /** Distance from the middle of a base at which its picture hides whoever walks there, in tiles. */
        const val HIDDEN_BY_BASE = 0.68f

        /** In front of an outpost, on both sides of its front corner. */
        val OUTPOST_GUARDS = listOf(GroupMember(UnitSprite.ZOMBIE, 1.65f, 0.85f), GroupMember(UnitSprite.BRUTE, 0.7f, 1.7f))
        const val OUT_OF_NEST = 0.42f

        /** Cars that have burned, and how many of them still smoulder. How many heaps of rubble have crows. */
        val BURNT = setOf("city/left-x-1", "city/left-x-4", "city/left-x-7", "city/left-y-1", "city/left-y-4", "city/left-y-7")
        const val SMOULDERING = 0.35f
        const val FLOCKS = 0.6f
    }
}
