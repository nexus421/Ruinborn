package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.Assets
import bayern.kickner.ruinborn.client.dialog.bonuses
import bayern.kickner.ruinborn.client.render.gfx.BossSprite
import bayern.kickner.ruinborn.client.render.gfx.BuildingSprite
import bayern.kickner.ruinborn.client.render.gfx.CitySprite
import bayern.kickner.ruinborn.client.render.gfx.DecoSprite
import bayern.kickner.ruinborn.client.render.gfx.Dir
import bayern.kickner.ruinborn.client.render.gfx.FxSprite
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.render.gfx.OutpostSprite
import bayern.kickner.ruinborn.client.render.gfx.PlaceSprite
import bayern.kickner.ruinborn.client.render.gfx.SpriteDef
import bayern.kickner.ruinborn.client.render.gfx.TileSprite
import bayern.kickner.ruinborn.client.render.gfx.UnitAction
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import bayern.kickner.ruinborn.client.render.gfx.drawAnchored
import bayern.kickner.ruinborn.client.render.gfx.drawAt
import bayern.kickner.ruinborn.client.render.gfx.drawCentered
import bayern.kickner.ruinborn.client.render.gfx.drawSprite
import bayern.kickner.ruinborn.client.render.gfx.drawStrip
import bayern.kickner.ruinborn.client.render.gfx.drawUnit
import bayern.kickner.ruinborn.client.state.BattleFlash
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.state.MapData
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
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.utils.Disposable
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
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
    private val flame = sprites.shape("flame", BaseRenderer.FLAMES)
    private val light = LightMap(glow, white)
    private val disc = sprites.shape("disc").keyFrames[0]
    private val scatter = Scatter(Gdx.files.internal("world/scatter.bin").readBytes(), SIZE, BORDER)
    private val kinds = ScatterKind.read(Gdx.files.internal("world/scatter.txt").readString("UTF-8")).toTypedArray()

    /** Pictures of the kinds in the scatter, `null` is a fire. */
    private val scatterDefs = kinds.map { k -> k.region.takeIf { it.isNotEmpty() }?.let(LANDSCAPE::getValue) }
    private val scatterFrames = scatterDefs.map { it?.let(sprites::frame) }
    private val groundTiles = listOf("tiles", "fine").flatMap { Gdx.files.internal("world/$it.txt").readString("UTF-8").lines() }.filter { it.isNotBlank() }.toSet()
    private val threats = ThreatLevels()

    // ---- Prepared once per change of the map
    private var map: MapData? = null
    private var width = 0
    private var height = 0
    private var objects: Array<MapObjectDto?> = emptyArray()
    private var covered = BooleanArray(SIZE * SIZE)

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

    /** Someone who moves or fights, drawn between the fixed things of the map. */
    private class Figure(val unit: UnitSprite, val action: UnitAction, val dir: Dir, val x: Float, val y: Float, val time: Float) {
        val depth get() = x + y
    }

    private val figures = ArrayList<Figure>()

    private fun load(s: GameState, rules: Rules) {
        if (map === s.map) return
        map = s.map
        width = s.map.width
        height = s.map.height
        objects = arrayOfNulls(width * height)
        covered = BooleanArray(SIZE * SIZE)
        standing = BooleanArray(SIZE * SIZE)
        lively = BooleanArray(SIZE * SIZE)
        s.map.objects.values.forEach { o ->
            if (o.x !in 0 until width || o.y !in 0 until height) return@forEach
            objects[o.y * width + o.x] = o
            // The yard of an outpost is a whole one, also where a server has put it into the middle of the city.
            standing.mark(o.x, o.y, if (o.kind == MapObjectKind.OUTPOST) 1 else 0)
            covered.mark(o.x, o.y, if (o.kind == MapObjectKind.BASE || o.kind == MapObjectKind.OUTPOST || o.kind == MapObjectKind.BOSS) 1 else 0)
            if (o.kind == MapObjectKind.OUTPOST && o.allianceId != null) lively.mark(o.x, o.y, YARD_REACH)
        }
        if (outposts != s.map.outposts) {
            outposts = s.map.outposts
            borders = TerritoryBorders(s.map.territory(rules))
        }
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
    private fun isThere(kind: Int, tx: Int, ty: Int): Boolean {
        val k = kinds[kind]
        if (k.shown != Shown.ALWAYS && lively[index(tx, ty)] != (k.shown == Shown.HELD)) return false
        if (k.footprint == 1) return covered[index(tx, ty)].not()
        val x0 = tx + 1 - k.footprint / 2
        val y0 = ty - k.footprint / 2
        for (x in x0 until x0 + k.footprint) for (y in y0 until y0 + k.footprint) if (onGround(x, y) && standing[index(x, y)]) return false
        return true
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

    /** Before the batch of the scene starts: paints the light. */
    fun prepare(batch: Batch, cam: OrthographicCamera, s: GameState, rules: Rules, now: Long, time: Float, night: Float) {
        load(s, rules)
        look(cam)
        light.prepare(batch, cam, night, DAY, NIGHT) {
            for (sum in sumFrom..sumTo) line(sum) { tx, ty ->
                val o = objectAt(tx, ty)
                val x = Iso.screenX(tx + 0.5f, ty + 0.5f)
                val y = Iso.screenY(tx + 0.5f, ty + 0.5f)
                when (o?.kind) {
                    MapObjectKind.BASE -> light.spot(batch, Glow.WINDOW, x, y + 20f, 170f, 1.5f)
                    MapObjectKind.OUTPOST -> light.spot(batch, if (o.allianceId == null) Glow.RED else Glow.LAMP, x, y + 20f, 210f)
                    MapObjectKind.BOSS -> bossLight(batch, x, y, time)
                    MapObjectKind.NEST -> light.spot(batch, Glow.RED, x, y, 130f, 0.7f + 0.3f * sin(time * 2.2f + tx))
                    else -> scatter.each(tx, ty) { kind, _, _, _ ->
                        if (scatterDefs[kind] == null && isThere(kind, tx, ty)) light.spot(batch, Glow.FIRE, x, y, 190f, 0.85f + 0.15f * sin(time * 7f + tx * 5f))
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

    fun render(batch: Batch, cam: OrthographicCamera, s: GameState, rules: Rules, now: Long, time: Float, selected: Pair<Int, Int>?, lively: Boolean) {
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

        ground(batch, cam)
        eachObject { footprint(batch, it, me, myAlliance, rules, cam.zoom <= SMALL_LABELS_UNTIL) }
        borders.draw(batch, white, ::visible) { outpostRelation(it, myAlliance).color() }
        selected?.let { (x, y) -> selection(batch, x, y) }

        val marches = s.allMarches.filter { it.state == MarchState.OUTBOUND || it.state == MarchState.RETURNING }
        marches.forEach { m -> route(batch, m, relationOf(m.playerId, m.allianceId, me, myAlliance).color(), time, m.id in alarm) }

        // Whoever still fights in the picture has not set out for home yet, although the server already counts.
        val walking = marches.filterNot { m -> m.state == MarchState.RETURNING && battles.any { it.event.x == m.fromX && it.event.y == m.fromY } }
        figures.clear()
        walking.forEach { march(it, now, time) }
        battles.forEach { fight(it, time) }
        gatherers(s, time)
        s.map.outposts.forEach { guards(it, time) }
        figures.sortBy { it.depth }

        val far = cam.zoom > SMALL_UNTIL
        var i = 0
        for (sum in sumFrom..sumTo) {
            while (i < figures.size && figures[i].depth < sum + 1f) figure(batch, figures[i++])
            line(sum) { tx, ty ->
                val near = sum in smallSums && tx - ty in smallSides
                scatter.each(tx, ty) { kind, dx, dy, scale ->
                    // There can be thousands of them. From far away nobody misses a bush.
                    if ((near || kinds[kind].footprint > 1) && (far.not() || kinds[kind].small.not()) && isThere(kind, tx, ty)) {
                        val x = Iso.screenX(tx + dx, ty + dy)
                        val y = Iso.screenY(tx + dx, ty + dy)
                        val def = scatterDefs[kind]
                        if (def != null) batch.drawAnchored(scatterFrames[kind]!!, x, y, def.anchorX, def.anchorY, scale / def.scale)
                        else batch.drawCentered(flame.getKeyFrame(time + tx), x, y, scale / BaseRenderer.SHAPE_PX)
                    }
                }
                if (onGround(tx, ty)) places[index(tx, ty)]?.let { picture(batch, SpriteMap.place(it).def, tx, ty) }
                objectAt(tx, ty)?.let { o ->
                    drawObject(batch, rules, o, time, myAlliance, fights = o.kind == MapObjectKind.BOSS && battles.any { it.event.x == tx && it.event.y == ty })
                }
            }
        }
        while (i < figures.size) figure(batch, figures[i++])
        // After the last hit it is gone from the map already, but the fight is still shown.
        battles.filter { it.event.targetKind == MapObjectKind.BOSS && objectAt(it.event.x, it.event.y) == null }.forEach { boss(batch, it.event.x, it.event.y, time, fights = true) }

        if (lively) clouds(batch, time, light = false)
        light.apply(batch, cam)
        if (lively) clouds(batch, time, light = true)
        battles.forEach { explosions(batch, it, time) }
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
        walking.forEach { m -> if (m.playerId == me || m.id in alarm) countdown(batch, m, now, if (m.playerId == me) OWN else ENEMY) }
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

    private fun drawObject(batch: Batch, rules: Rules, o: MapObjectDto, time: Float, myAlliance: Long?, fights: Boolean) {
        val x = Iso.screenX(o.x + 0.5f, o.y + 0.5f)
        val y = Iso.screenY(o.x + 0.5f, o.y + 0.5f)
        when (o.kind) {
            MapObjectKind.BASE -> {
                batch.drawAt(sprites, SpriteMap.base(o.skin, o.hq), x, y, size = BASE_SIZE)
                if (o.trophy) batch.drawAt(sprites, DecoSprite.TROPHY.def, x + 98f, y - 8f, size = 1.25f)
            }
            MapObjectKind.BOSS -> boss(batch, o.x, o.y, time, fights)
            MapObjectKind.OUTPOST -> {
                // The same place in both states: a ruin while the zombies hold it, with a flag above it while an alliance does (E-134).
                val look = SpriteMap.outpost(rules.outpostSite(o.site) ?: return)
                picture(batch, if (o.allianceId == null) look.ruin else look.held, o.x, o.y)
                if (o.allianceId != null) {
                    batch.color = outpostRelation(o.allianceId, myAlliance).color()
                    batch.drawAt(sprites, DecoSprite.FLAG.def, x + look.flagX, y + look.flagY, time)
                    batch.color = Color.WHITE
                }
            }
            MapObjectKind.NEST -> {
                batch.drawAt(sprites, BuildingSprite.NEST.def, x, y, time, NEST_SIZE)
            }
            MapObjectKind.FIELD -> batch.drawAt(sprites, SpriteMap.field(o.resType ?: return).at(o.level), x, y, time)
            MapObjectKind.ZOMBIE -> {
                zombieGroup(o.level).forEachIndexed { j, z ->
                    val turn = Math.floorMod(o.id + j + (time * 0.13f + j * 0.37f).toInt(), 4L).toInt()
                    batch.drawUnit(sprites, z.unit, UnitAction.IDLE, Dir.entries[turn], o.x + 0.5f + z.dx, o.y + 0.5f + z.dy, time + o.id * 0.7f + j * 0.3f)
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

    private fun figure(batch: Batch, f: Figure) = batch.drawUnit(sprites, f.unit, f.action, f.dir, f.x, f.y, f.time)

    private fun add(unit: UnitSprite, action: UnitAction, dir: Dir, x: Float, y: Float, time: Float) {
        if (visible(floor(x).toInt(), floor(y).toInt())) figures += Figure(unit, action, dir, x, y, time)
    }

    private fun march(m: MarchDto, now: Long, time: Float) {
        val (x, y) = positionOf(m, now)
        val dir = Dir.fromDelta((m.toX - m.fromX).toFloat(), (m.toY - m.fromY).toFloat())
        if (m.kind == MarchKind.SCOUT) return add(UnitSprite.JEEP, UnitAction.DRIVE, dir, x, y, time)
        val unit = if (m.kind == MarchKind.GATHER) UnitSprite.WORKER else UnitSprite.SOLDIER
        val n = if (m.kind == MarchKind.GATHER) 2 else 1 + listOf(20, 200, 2000).count { m.troopCount > it }
        TROOP.take(n).forEachIndexed { i, (dx, dy) -> add(unit, UnitAction.WALK, dir, x + dx, y + dy, time + m.id + i * 0.13f) }
    }

    /** The zombies in front of an outpost they hold, on both sides of its front corner. */
    private fun guards(o: MapObjectDto, time: Float) {
        if (o.allianceId != null) return
        add(UnitSprite.ZOMBIE, UnitAction.IDLE, Dir.SW, o.x + 2.15f, o.y + 1.35f, time + o.id)
        add(UnitSprite.BRUTE, UnitAction.IDLE, Dir.SE, o.x + 1.2f, o.y + 2.2f, time + o.id * 0.7f)
    }

    /** Workers on occupied fields. */
    private fun gatherers(s: GameState, time: Float) = s.map.marches.values.forEach { m ->
        if (m.state == MarchState.GATHERING) add(UnitSprite.WORKER, UnitAction.WORK, Dir.SW, m.toX + 0.8f, m.toY + 0.8f, time + m.id)
    }

    /** Both sides of a battle that was just decided. Zombies are already gone from the map, so they are drawn here. */
    private fun fight(b: BattleFlash, time: Float) {
        val x = b.event.x + 0.5f
        val y = b.event.y + 0.5f
        val group = when (b.event.targetKind) {
            MapObjectKind.ZOMBIE -> zombieGroup(b.event.targetLevel)
            // A nest has ten levels, so its strongest one shows the strongest zombies.
            MapObjectKind.NEST -> zombieGroup(b.event.targetLevel * 3)
            else -> emptyList()
        }
        ATTACKERS.forEachIndexed { i, (dx, dy) ->
            add(if (b.event.attackerId == null) UnitSprite.ZOMBIE else UnitSprite.SOLDIER, UnitAction.ATTACK, Dir.NW, x + dx, y + dy, time + i * 0.21f)
        }
        group.forEachIndexed { i, z -> add(z.unit, UnitAction.ATTACK, Dir.SE, x + z.dx - 0.25f, y + z.dy - 0.1f, time + i * 0.27f) }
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

    private fun countdown(batch: Batch, m: MarchDto, now: Long, color: Color) {
        val (x, y) = positionOf(m, now)
        val left = m.arriveAt - now
        if (left > 0) labels.pill(batch, Iso.screenX(x, y), Iso.screenY(x, y) + 42f + 22f * labels.scale, Fmt.countdown(left), color, 18f)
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
        val NIGHT = Color(0.33f, 0.37f, 0.525f, 1f)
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

        /** Car parks lie at most this many tiles from the middle of their outpost. */
        const val YARD_REACH = 6

        /** Size of the rings around groups, fields and nests, 1 = the ring in the atlas. */
        const val RING = 0.56f
        const val NEST_RING = 0.8f

        /** Half the width of the disc in units when it fills a ring of size 1. */
        const val DISC_HALF = 84f

        val TROOP = listOf(0f to 0f, -0.24f to 0.2f, 0.22f to -0.18f, -0.05f to 0.36f)
        val ATTACKERS = listOf(0.55f to 0.1f, 0.3f to 0.45f, 0.62f to 0.5f)
    }
}
