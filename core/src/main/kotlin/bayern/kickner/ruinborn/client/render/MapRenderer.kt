package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.Assets
import bayern.kickner.ruinborn.client.dialog.bonuses
import bayern.kickner.ruinborn.client.render.gfx.BossSprite
import bayern.kickner.ruinborn.client.render.gfx.BuildingSprite
import bayern.kickner.ruinborn.client.render.gfx.DecoSprite
import bayern.kickner.ruinborn.client.render.gfx.Dir
import bayern.kickner.ruinborn.client.render.gfx.FxSprite
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.render.gfx.Iso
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
    private val scatterFrames = KINDS.map { it?.let(sprites::frame) }
    private val scatter = Scatter(Gdx.files.internal("world/scatter.bin").readBytes(), SIZE, BORDER)
    private val groundTiles = Gdx.files.internal("world/tiles.txt").readString("UTF-8").lines().filter { it.isNotBlank() }.toSet()
    private val threats = ThreatLevels()

    // ---- Prepared once per change of the map
    private var map: MapData? = null
    private var width = 0
    private var height = 0
    private var objects: Array<MapObjectDto?> = emptyArray()
    private var covered = BooleanArray(SIZE * SIZE)
    private var borders = TerritoryBorders(emptyMap())
    private var outposts: List<MapObjectDto> = emptyList()

    // ---- Visible area of the current frame as sums (depth) and differences (sideways) of tile coordinates
    private var sumFrom = 0
    private var sumTo = 0
    private var sideFrom = 0
    private var sideTo = 0

    private fun tileAt(sx: Float, sy: Float): Pair<Int, Int> = floor(Iso.worldX(sx, sy)).toInt() to floor(Iso.worldY(sx, sy)).toInt()

    /** The tile a tap means: labels are on top of everything, then come the figures and last the ground. */
    fun tapped(sx: Float, sy: Float, s: GameState): Pair<Int, Int> = labels.plates.lastOrNull { it.covers(sx, sy) }?.tile
        ?: s.rules?.let { s.map.objects.values.figureAt(sx, sy, it) }?.let { it.x to it.y }
        ?: tileAt(sx, sy)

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
        s.map.objects.values.forEach { o ->
            if (o.x !in 0 until width || o.y !in 0 until height) return@forEach
            objects[o.y * width + o.x] = o
            val r = if (o.kind == MapObjectKind.BASE || o.kind == MapObjectKind.OUTPOST || o.kind == MapObjectKind.BOSS) 1 else 0
            for (dx in -r..r) for (dy in -r..r) cover(o.x + dx, o.y + dy)
        }
        if (outposts != s.map.outposts) {
            outposts = s.map.outposts
            borders = TerritoryBorders(s.map.territory(rules))
        }
    }

    /** No tree or ruin where something of the game stands. */
    private fun cover(tx: Int, ty: Int) {
        if (tx + BORDER in 0 until SIZE && ty + BORDER in 0 until SIZE) covered[(ty + BORDER) * SIZE + tx + BORDER] = true
    }

    private fun objectAt(tx: Int, ty: Int): MapObjectDto? = if (tx in 0 until width && ty in 0 until height) objects[ty * width + tx] else null

    private fun look(cam: OrthographicCamera) {
        val w = cam.viewportWidth * cam.zoom / 2
        val h = cam.viewportHeight * cam.zoom / 2
        // Things rise up from their tile, so tiles below the screen can still be visible.
        sumFrom = ceil(-(cam.position.y + h + 70f) / (Iso.TILE_H / 2) - 1).toInt()
        sumTo = floor(-(cam.position.y - h - 190f) / (Iso.TILE_H / 2) - 1).toInt()
        sideFrom = floor((cam.position.x - w - 120f) / (Iso.TILE_W / 2)).toInt()
        sideTo = ceil((cam.position.x + w + 120f) / (Iso.TILE_W / 2)).toInt()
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
                    else -> if (covers(tx, ty).not()) scatter.each(tx, ty) { kind, _, _, _ ->
                        if (KINDS[kind] == null) light.spot(batch, Glow.FIRE, x, y, 190f, 0.85f + 0.15f * sin(time * 7f + tx * 5f))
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

    private fun covers(tx: Int, ty: Int): Boolean {
        val x = tx + BORDER
        val y = ty + BORDER
        return x !in 0 until SIZE || y !in 0 until SIZE || covered[y * SIZE + x]
    }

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
        eachObject { footprint(batch, it, me) }
        borders.draw(batch, white, ::visible) { outpostRelation(it, myAlliance).color() }
        selected?.let { (x, y) -> batch.drawSprite(sprites, TileSprite.SELECT.def, x + 0.5f, y + 0.5f) }

        val marches = s.allMarches.filter { it.state == MarchState.OUTBOUND || it.state == MarchState.RETURNING }
        marches.forEach { m -> route(batch, m, relationOf(m.playerId, m.allianceId, me, myAlliance).color(), time, m.id in alarm) }

        // Whoever still fights in the picture has not set out for home yet, although the server already counts.
        val walking = marches.filterNot { m -> m.state == MarchState.RETURNING && battles.any { it.event.x == m.fromX && it.event.y == m.fromY } }
        figures.clear()
        walking.forEach { march(it, now, time) }
        battles.forEach { fight(it, time) }
        gatherers(s, time)
        figures.sortBy { it.depth }

        val far = cam.zoom > SMALL_UNTIL
        var i = 0
        for (sum in sumFrom..sumTo) {
            while (i < figures.size && figures[i].depth < sum + 1f) figure(batch, figures[i++])
            line(sum) { tx, ty ->
                val o = objectAt(tx, ty)
                if (o != null) drawObject(batch, rules, o, time, fights = o.kind == MapObjectKind.BOSS && battles.any { it.event.x == tx && it.event.y == ty })
                else if (covers(tx, ty).not()) scatter.each(tx, ty) { kind, dx, dy, scale ->
                    val def = KINDS[kind]
                    // There can be thousands of them. From far away nobody misses a bush.
                    if (def != null) { if (far.not() || kind !in SMALL) scatterFrames[kind]!!.let { batch.drawAnchored(it, Iso.screenX(tx + dx, ty + dy), Iso.screenY(tx + dx, ty + dy), def.anchorX, def.anchorY, scale / def.scale) } }
                    else batch.drawCentered(flame.getKeyFrame(time + tx), Iso.screenX(tx + dx, ty + dy), Iso.screenY(tx + dx, ty + dy), scale / BaseRenderer.SHAPE_PX)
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
        val left = -SIZE * Iso.TILE_W / 2
        val top = 2 * BORDER * Iso.TILE_H / 2
        val w = cam.viewportWidth * cam.zoom / 2
        val h = cam.viewportHeight * cam.zoom / 2
        val cols = floor((cam.position.x - w - left) / CHUNK).toInt()..floor((cam.position.x + w - left) / CHUNK).toInt()
        val rows = floor((top - cam.position.y - h) / CHUNK).toInt()..floor((top - cam.position.y + h) / CHUNK).toInt()
        // The small overview is always there, sharp tiles follow as soon as they are loaded.
        batch.draw(assets.overview, left, top - SIZE * Iso.TILE_H, SIZE * Iso.TILE_W, SIZE * Iso.TILE_H)
        for (row in rows) for (col in cols) {
            val name = "ground-$col-$row.jpg"
            if (name !in groundTiles) continue
            val t = pictures.get("world/$name") ?: continue
            batch.draw(t, left + col * CHUNK, top - (row + 1) * CHUNK, CHUNK, CHUNK)
        }
        if (cam.zoom < DETAIL_UNTIL) assets.drawDetail(batch, cam)
    }

    /** Slow shadows of clouds and, with [light], mist over the ruins in the middle. */
    private fun clouds(batch: Batch, time: Float, light: Boolean) {
        if (light) {
            batch.setColor(0.52f, 0.46f, 0.45f, 0.15f)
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
     * Trampled ground under the objects and the ring around the own base. They lie flat, so they all come before anything that stands
     * up: these shapes are in another atlas than the sprites, and every change of the texture costs a draw call.
     */
    private fun footprint(batch: Batch, o: MapObjectDto, me: Long) {
        val x = Iso.screenX(o.x + 0.5f, o.y + 0.5f)
        val y = Iso.screenY(o.x + 0.5f, o.y + 0.5f)
        val size = when (o.kind) {
            MapObjectKind.BASE -> 1.1f
            MapObjectKind.OUTPOST, MapObjectKind.BOSS -> 1.5f
            MapObjectKind.NEST -> 1f
            MapObjectKind.ZOMBIE -> 0.7f
            MapObjectKind.FIELD -> return
        }
        batch.drawCentered(trample, x, y, size / BaseRenderer.SHAPE_PX)
        if (o.kind == MapObjectKind.BASE && o.playerId == me) {
            batch.color = OWN
            batch.drawCentered(ring, x, y, 1.2f / BaseRenderer.SHAPE_PX)
            batch.color = Color.WHITE
        }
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

    private fun drawObject(batch: Batch, rules: Rules, o: MapObjectDto, time: Float, fights: Boolean = false) {
        val x = Iso.screenX(o.x + 0.5f, o.y + 0.5f)
        val y = Iso.screenY(o.x + 0.5f, o.y + 0.5f)
        when (o.kind) {
            MapObjectKind.BASE -> {
                batch.color = SpriteMap.skinTint(o.skin)
                batch.drawAt(sprites, BuildingSprite.MAPBASE.at(o.hq), x, y, size = BASE_SIZE)
                batch.color = Color.WHITE
                if (o.trophy) batch.drawAt(sprites, DecoSprite.TROPHY.def, x + 98f, y - 8f, size = 1.25f)
            }
            MapObjectKind.BOSS -> boss(batch, o.x, o.y, time, fights)
            MapObjectKind.OUTPOST -> {
                batch.drawAt(sprites, SpriteMap.outpost(rules.outpostSite(o.site) ?: return).def, x, y, time, OUTPOST_SIZE)
                if (o.allianceId == null) {
                    batch.drawUnit(sprites, UnitSprite.ZOMBIE, UnitAction.IDLE, Dir.SW, o.x + 1.15f, o.y + 0.75f, time + o.id)
                    batch.drawUnit(sprites, UnitSprite.BRUTE, UnitAction.IDLE, Dir.SE, o.x + 0.8f, o.y + 1.15f, time + o.id * 0.7f)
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
        // Small labels never overlap, so all shapes first and then all texts: that saves many texture changes.
        if (near) {
            eachObject { o ->
                labels.tile = o.x to o.y
                val x = Iso.screenX(o.x + 0.5f, o.y + 0.5f)
                val y = Iso.screenY(o.x + 0.5f, o.y + 0.5f) - 27f * max(1f, z * 0.8f)
                when (o.kind) {
                    MapObjectKind.ZOMBIE -> labels.hexShape(batch, x, y, threats.of(o.level, rules).color(), Labels.DARK_RED)
                    MapObjectKind.FIELD -> {
                        val mine = objectOwner(o)?.let { relationOf(it.playerId, it.allianceId, me, myAlliance).color() }
                        labels.plate(batch, x, y, 58f * z, 27f * z, mine ?: Labels.FAINT)
                        o.resType?.let { labels.icon(batch, SpriteMap.resource(it), x - 12f * z, y, 25f) }
                    }
                    else -> {}
                }
            }
            eachObject { o ->
                labels.tile = o.x to o.y
                val x = Iso.screenX(o.x + 0.5f, o.y + 0.5f)
                val y = Iso.screenY(o.x + 0.5f, o.y + 0.5f) - 27f * max(1f, z * 0.8f)
                when (o.kind) {
                    MapObjectKind.ZOMBIE -> labels.level(batch, x, y, o.level)
                    MapObjectKind.FIELD -> labels.text(batch, x + 13f * z, y, o.level.toString(), 18f, FIELD)
                    else -> {}
                }
            }
        }
        eachObject { o ->
            labels.tile = o.x to o.y
            val x = Iso.screenX(o.x + 0.5f, o.y + 0.5f)
            val y = Iso.screenY(o.x + 0.5f, o.y + 0.5f)
            when (o.kind) {
                MapObjectKind.NEST -> if (near) labels.pill(batch, x, y - 38f, tr("map.nestLabel", o.level), ENEMY, 17f)
                MapObjectKind.OUTPOST -> {
                    val site = rules.outpostSite(o.site) ?: return@eachObject
                    val color = outpostRelation(o.allianceId, myAlliance).color()
                    labels.name(batch, x, y - 56f - 6f * z, (o.allianceTag?.let { "[$it] " } ?: "") + site.name, if (o.allianceId == null) rules.outpostThreat(site, o.hordes) else null, color)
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

    /** March that works on a field. */
    private fun objectOwner(o: MapObjectDto): MarchDto? = o.occupiedByMarchId?.let { map?.marches?.get(it) }

    /** The app goes to the background: nothing on the graphics card may be left that libGDX would have to rebuild, see [LightMap]. */
    fun pause() = light.dispose()

    override fun dispose() = light.dispose()

    private companion object {
        /** The painted landscape has [BORDER] more tiles on every side than the map. */
        const val BORDER = 8
        const val SIZE = 116

        /** Units per ground tile: 928 pixels at half resolution. */
        const val CHUNK = 1856f
        const val DETAIL_UNTIL = 1.7f
        const val SMALL_LABELS_UNTIL = 1.75f
        const val LABEL = 1.25f

        val DAY = Color(0.94f, 0.925f, 0.886f, 1f)
        val NIGHT = Color(0.33f, 0.37f, 0.525f, 1f)
        val FIELD = Color(1f, 0.89f, 0.68f, 1f)
        val SWORD_RED = Color(0.76f, 0.25f, 0.17f, 1f)
        val SWORD_LINE = Color(1f, 0.89f, 0.69f, 1f)

        /** Kinds in `scatter.bin`, the order is given by `Scatter` in the tools. `null` is a fire. */
        val KINDS = listOf(
            DecoSprite.PINE.def, DecoSprite.TREE.def, DecoSprite.BUSH.def, DecoSprite.ROCK.def, DecoSprite.DEAD_TREE.def, DecoSprite.WRECK.def,
            BuildingSprite.RUIN_0.def, BuildingSprite.RUIN_1.def, BuildingSprite.RUIN_2.def, BuildingSprite.RUIN_3.def, null,
        )

        /** Bushes and rocks of [KINDS], left out when the camera is farther away than [SMALL_UNTIL]. */
        val SMALL = 2..3
        const val SMALL_UNTIL = 2f

        val TROOP = listOf(0f to 0f, -0.24f to 0.2f, 0.22f to -0.18f, -0.05f to 0.36f)
        val ATTACKERS = listOf(0.55f to 0.1f, 0.3f to 0.45f, 0.62f to 0.5f)
    }
}
