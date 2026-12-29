package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.Assets
import bayern.kickner.ruinborn.client.render.gfx.BaseSprite
import bayern.kickner.ruinborn.client.render.gfx.DecoSprite
import bayern.kickner.ruinborn.client.render.gfx.FortressSprite
import bayern.kickner.ruinborn.client.render.gfx.FxSprite
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.render.gfx.SpriteDef
import bayern.kickner.ruinborn.client.render.gfx.UnitAction
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import bayern.kickner.ruinborn.client.render.gfx.drawAt
import bayern.kickner.ruinborn.client.render.gfx.drawCentered
import bayern.kickner.ruinborn.client.render.gfx.drawStrip
import bayern.kickner.ruinborn.client.render.gfx.drawUnit
import bayern.kickner.ruinborn.client.render.gfx.fillGround
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.LevelBadges
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.Plot
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.utils.Disposable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** How the base is shown at the moment. */
class BaseLook(
    val time: Float,
    val now: Long,
    /** 0 = day, 1 = night. */
    val night: Float,
    /** The design of the base, `null` for the standard one. */
    val skin: Cosmetic? = null,
    val badges: LevelBadges = LevelBadges.NUMBER,
    /** Fog and people, off in the saver mode. */
    val lively: Boolean = true,
    val selected: Plot? = null,
    /** Someone is fighting at the gate right now. */
    val battle: Boolean = false,
    /** An attack on this base is on its way. */
    val alarm: Boolean = false,
)

/**
 * Draws the base (concept section 12, E-72): a painted ground per stage, wall and decoration from `assets/base/stage-<n>.json`, the
 * buildings in their current look, people, light and level badges. The base changes its look with the HQ level, from a camp to a bastion. A
 * fortress replaces wall, towers, gate and headquarters and looks the same at every level (E-137).
 */
class BaseRenderer(private val assets: Assets) : Disposable {
    private val sprites = assets.sprites
    private val pictures = assets.pictures
    private val layout = assets.layout
    private val labels = Labels(assets)
    private val glow = sprites.shape("glow").keyFrames[0]
    private val white = sprites.white
    private val disc = sprites.shape("disc").keyFrames[0]
    private val flame = sprites.shape("flame", FLAMES)
    private val light = LightMap(glow, white)
    private val atlas = TextureAtlas(Gdx.files.internal("base/base.atlas"))
    private var stage: Stage? = null

    /** Anything that is drawn sorted from back to front. It stays within [reach] units around (sx, sy). */
    private abstract class Item(var depth: Float, var sx: Float, var sy: Float, val reach: Float) {
        abstract fun draw(batch: Batch, look: BaseLook)
    }

    private fun draw(item: Item, batch: Batch, cam: OrthographicCamera, look: BaseLook) {
        val w = cam.viewportWidth * cam.zoom / 2 + item.reach
        val h = cam.viewportHeight * cam.zoom / 2 + item.reach
        if (abs(item.sx - cam.position.x) < w && abs(item.sy - cam.position.y) < h) item.draw(batch, look)
    }

    private fun SpriteDef.reach(size: Float = 1f) = maxOf(width, height) * size / scale

    /** One of the eight looks of the base with everything that never changes. */
    private inner class Stage(val number: Int) {
        val data: BaseStage = json.decodeFromString(BaseStage.serializer(), Gdx.files.internal("base/stage-$number.json").readString("UTF-8"))
        val fixed: List<Item> = data.sprites.map(::item).sortedBy { it.depth }
        val withoutWall: List<Item> = data.sprites.filterNot { it.wall }.map(::item).sortedBy { it.depth }
        val people: List<Person> = data.people.map { Person(it) }
        val fires: List<Item> = data.fires.map { Fire(it) }
    }

    /** Walls, towers and gate of the design that is worn. Loaded when somebody first puts it on, only one at a time. */
    private inner class Fortress(val look: FortressSprite) {
        val atlas = TextureAtlas(Gdx.files.internal("building/${look.key}.atlas"))
        private val plan = json.decodeFromString(FortressPlan.serializer(), Gdx.files.internal("base/fortress.json").readString("UTF-8")).sprites
        val pieces: List<Item> = plan.map { s ->
            val region = checkNotNull(atlas.findRegion(s.region, s.index)) { "${look.key}: ${s.region} ${s.index} fehlt" }
            val x = Iso.screenX(s.x, s.y)
            val y = Iso.screenY(s.x, s.y)
            object : Item(s.depth, x, y, maxOf(region.originalWidth, region.originalHeight) / look.hq.scale) {
                override fun draw(batch: Batch, look: BaseLook) = batch.drawCentered(region, x, y, 1f / this@Fortress.look.hq.scale)
            }
        }
        val towers = plan.filter { it.region == "tower" }
        private var mixedWith: Stage? = null
        private var mixed: List<Item> = emptyList()

        /** Everything that stands still, from back to front. */
        fun with(stage: Stage): List<Item> {
            if (mixedWith !== stage) {
                mixedWith = stage
                mixed = (stage.withoutWall + pieces).sortedBy { it.depth }
            }
            return mixed
        }
    }

    private var fortress: Fortress? = null

    private fun fortress(skin: Cosmetic?): Fortress? {
        val wanted = SpriteMap.fortress(skin)
        if (fortress?.look != wanted) {
            fortress?.atlas?.dispose()
            fortress = wanted?.let { Fortress(it) }
        }
        return fortress
    }

    private fun item(s: StageSprite): Item {
        val x = Iso.screenX(s.x, s.y)
        val y = Iso.screenY(s.x, s.y) + s.z
        val (prefix, name) = if (':' in s.region) s.region.split(":", limit = 2) else listOf("", s.region)
        return when (prefix) {
            "deco" -> DecoSprite.valueOf(name.uppercase()).def.let { def ->
                object : Item(s.depth, x, y, def.reach(s.scale)) {
                    override fun draw(batch: Batch, look: BaseLook) = batch.drawAt(sprites, def, x, y, size = s.scale)
                }
            }
            "house" -> BaseSprite.valueOf(name.uppercase()).looks[s.index - 1].def.let { def ->
                object : Item(s.depth, x, y, def.reach()) {
                    override fun draw(batch: Batch, look: BaseLook) = strip(batch, def, x, y, look.time)
                }
            }
            else -> {
                val region = checkNotNull(atlas.findRegion(name, s.index)) { "base.atlas: $name ${s.index} fehlt" }
                object : Item(s.depth, x, y, maxOf(region.originalWidth, region.originalHeight) * s.scale / SHAPE_PX) {
                    override fun draw(batch: Batch, look: BaseLook) = batch.drawCentered(region, x, y, s.scale / SHAPE_PX)
                }
            }
        }
    }

    private fun strip(batch: Batch, def: SpriteDef, x: Float, y: Float, time: Float) {
        pictures.get("${def.region}.png")?.let { batch.drawStrip(it, def, x, y, time) }
    }

    private inner class Person(private val p: StagePerson) : Item(p.depth, Iso.screenX(p.path[0], p.path[1]), Iso.screenY(p.path[0], p.path[1]) + p.z, PERSON_REACH) {
        val unit = UnitSprite.entries.first { it.key == p.unit }
        val onWall = p.wall
        val walker = Walker(p)
        val stands = p.path.size == 2
        private val outside = unit == UnitSprite.ZOMBIE

        fun update(time: Float) {
            if (stands) return
            walker.update(time)
            depth = Iso.depth(walker.x, walker.y)
            sx = Iso.screenX(walker.x, walker.y)
            sy = Iso.screenY(walker.x, walker.y) + p.z
        }

        override fun draw(batch: Batch, look: BaseLook) {
            if (walker.visible.not()) return
            val action = when {
                walker.moving.not() -> UnitAction.IDLE
                unit == UnitSprite.JEEP -> UnitAction.DRIVE
                else -> UnitAction.WALK
            }
            if (outside) batch.setColor(0.52f, 0.55f, 0.55f, 1f)
            batch.drawUnit(sprites, unit, action, walker.dir, walker.x, walker.y, look.time + p.offset, z = p.z)
            if (outside) batch.color = Color.WHITE
        }
    }

    private inner class Fire(private val f: StageFire) : Item(f.x + f.y + 0.02f, Iso.screenX(f.x, f.y), Iso.screenY(f.x, f.y) + f.z, 80f * f.scale) {
        override fun draw(batch: Batch, look: BaseLook) =
            batch.drawCentered(flame.getKeyFrame(look.time + f.x), Iso.screenX(f.x, f.y), Iso.screenY(f.x, f.y) + f.z, f.scale / SHAPE_PX)
    }

    /** Building of a plot, including the scaffold. */
    private inner class Building(val s: Spot) : Item(Iso.depth(s.place.cx, s.place.cy), Iso.screenX(s.place.cx, s.place.cy), Iso.screenY(s.place.cx, s.place.cy), BUILDING_REACH) {
        private val x = Iso.screenX(s.place.cx, s.place.cy)
        private val y = Iso.screenY(s.place.cx, s.place.cy)
        private val def: SpriteDef = if (s.level > 0) SpriteMap.building(s.type!!).at(s.level) else BaseSprite.CONSTRUCTION.def
        private val scaffold = if (s.place.size > 2) BaseSprite.SCAFFOLD_LARGE.def else BaseSprite.SCAFFOLD.def

        override fun draw(batch: Batch, look: BaseLook) {
            val worn = SpriteMap.fortress(look.skin)?.takeIf { s.type == BuildingType.HQ && s.level > 0 }
            strip(batch, worn?.hq ?: def, x, y, look.time)
            if (worn != null) {
                batch.color = FLAG
                batch.drawAt(sprites, DecoSprite.FLAG.def, x + worn.flagX, y + worn.flagY, look.time, FLAG_SIZE)
                batch.color = Color.WHITE
            }
            if (s.level > 0 && s.timer != null) strip(batch, scaffold, x, y, look.time)
        }
    }

    private var content: BaseContent? = null
    private var buildings: List<Building> = emptyList()
    private val moving = ArrayList<Item>()

    /** Changes the shown base. Cheap if it is the same one. */
    fun show(c: BaseContent) {
        if (c === content) return
        content = c
        buildings = c.spots.filter { it.type != null && it.type != BuildingType.WALL && (it.level > 0 || it.timer != null) }.map { Building(it) }
        val number = STAGES.count { c.hq >= it }.coerceAtLeast(1)
        if (stage?.number != number) stage = Stage(number)
    }

    /** Before the batch of the scene starts: paints the light. */
    fun prepare(batch: Batch, cam: OrthographicCamera, look: BaseLook) {
        val st = stage ?: return
        val worn = fortress(look.skin)
        light.prepare(batch, cam, look.night, DAY, NIGHT) {
            if (worn != null) {
                if (worn.look.lamp > 0) worn.towers.forEach { t -> light.spot(batch, Glow.LAMP, Iso.screenX(t.x, t.y), Iso.screenY(t.x, t.y) + worn.look.lamp * LIGHT_ON_GROUND, TOWER_LIGHT) }
                // Behind the windows of the gate somebody is always awake.
                listOf(layout.gate.from, layout.gate.to).forEach { x -> light.spot(batch, Glow.WINDOW, Iso.screenX(x, layout.gate.y), Iso.screenY(x, layout.gate.y) + GATE_LIGHT_UP, GATE_LIGHT) }
            }
            st.data.lights.forEach { l ->
                if (worn != null && l.wall) return@forEach
                val kind = when (l.kind) {
                    "fire" -> Glow.FIRE
                    "window" -> Glow.WINDOW
                    else -> Glow.LAMP
                }
                val flicker = if (kind == Glow.FIRE) 0.86f + 0.14f * sin(look.time * 7f + l.x * 5f) * sin(look.time * 4.3f + l.y) else 1f
                light.spot(batch, kind, Iso.screenX(l.x, l.y), Iso.screenY(l.x, l.y) + l.z * LIGHT_ON_GROUND, l.radius, flicker)
            }
            buildings.forEach { b ->
                if (b.s.level == 0) return@forEach
                val hq = b.s.type == BuildingType.HQ
                val x = if (hq) b.s.place.cx else b.s.place.cx + 0.9f
                val y = if (hq) b.s.place.cy else b.s.place.cy + 0.6f
                val kind = if (b.s.type == BuildingType.STEEL_MILL) Glow.FIRE else Glow.WINDOW
                light.spot(batch, kind, Iso.screenX(x, y), Iso.screenY(x, y) + if (hq) 40f else 10f, if (hq) 250f else 160f)
            }
        }
    }

    fun render(batch: Batch, cam: OrthographicCamera, look: BaseLook) {
        val st = stage ?: return
        val c = content ?: return
        val worn = fortress(look.skin)
        ground(batch, cam, st)
        look.selected?.let { sel -> c.spots.firstOrNull { it.plot == sel }?.let { mark(batch, it.place, SELECTED) } }
        c.spots.forEach { s -> if (s.level == 0 && s.timer == null && s.lockedUntilHq == 0) mark(batch, s.place, EMPTY) }

        moving.clear()
        moving += buildings
        moving += st.fires
        st.people.forEach { p ->
            if (look.lively.not() && p.stands.not() || worn != null && p.onWall) return@forEach
            p.update(look.time)
            moving += p
        }
        moving.sortBy { it.depth }
        var i = 0
        (worn?.with(st) ?: st.fixed).forEach { f ->
            while (i < moving.size && moving[i].depth < f.depth) draw(moving[i++], batch, cam, look)
            draw(f, batch, cam, look)
        }
        while (i < moving.size) draw(moving[i++], batch, cam, look)
        if (look.battle) battle(batch, look.time)

        light.apply(batch, cam)
        if (look.lively) fog(batch, look)
        light.halos(batch) {
            st.data.lamps.forEach { l -> if (worn == null || l.wall.not()) light.halo(batch, Iso.screenX(l.x, l.y) + l.dx, Iso.screenY(l.x, l.y) + l.z, 18f) }
            worn?.takeIf { it.look.lamp > 0 }?.towers?.forEach { t -> light.halo(batch, Iso.screenX(t.x, t.y), Iso.screenY(t.x, t.y) + worn.look.lamp, 24f) }
            st.data.fires.forEach { f -> light.halo(batch, Iso.screenX(f.x, f.y), Iso.screenY(f.x, f.y) + f.z, 34f) }
        }
        warn(batch, c, look)
        if (look.battle || look.alarm) alarm(batch, cam, look)
        badges(batch, cam, c, look)
    }

    private fun ground(batch: Batch, cam: OrthographicCamera, st: Stage) {
        for (row in 0 until GROUND_ROWS) for (col in 0 until GROUND_COLS) {
            val t = pictures.get("base/ground-${st.number}-$col-$row.jpg") ?: continue
            batch.draw(t, GROUND_LEFT + col * GROUND_W, GROUND_TOP - (row + 1) * GROUND_H, GROUND_W, GROUND_H)
        }
        if (cam.zoom < DETAIL_UNTIL) assets.drawDetail(batch, cam)
    }

    private fun mark(batch: Batch, p: PlotLayout, color: Color) {
        val b = Color.toFloatBits(color.r, color.g, color.b, color.a)
        val line = Color.toFloatBits(color.r, color.g, color.b, (color.a * 3f).coerceAtMost(1f))
        val x1 = p.x + p.size
        val y1 = p.y + p.size
        val e = 0.06f
        batch.fillGround(white, p.x, p.y, x1, y1, b)
        batch.fillGround(white, p.x, p.y, x1, p.y + e, line)
        batch.fillGround(white, p.x, y1 - e, x1, y1, line)
        batch.fillGround(white, p.x, p.y, p.x + e, y1, line)
        batch.fillGround(white, x1 - e, p.y, x1, y1, line)
    }

    /** Smoke and fire around the gate while an attack is decided there. */
    private fun battle(batch: Batch, time: Float) {
        val gate = layout.gate
        for (i in 0 until 5) {
            val t = time * 1.1f + i * 0.37f
            val round = t.toInt()
            val x = gate.from - 1.5f + (round * 7 + i * 3) % 6
            batch.drawAt(sprites, FxSprite.EXPLOSION.def, Iso.screenX(x, gate.y + 0.6f), Iso.screenY(x, gate.y + 0.6f) + 20f, (t - round) * 0.9f, 1.1f)
        }
    }

    /** Two lamps on the roof of the hospital when it gets tight, with their shine on the ground. */
    private fun warn(batch: Batch, c: BaseContent, look: BaseLook) {
        val state = c.hospital?.state?.takeIf { it != HospitalState.CALM } ?: return
        val s = c.spots.firstOrNull { it.type == BuildingType.HOSPITAL && it.level > 0 } ?: return
        val x = Iso.screenX(s.place.cx, s.place.cy)
        val y = Iso.screenY(s.place.cx, s.place.cy)
        val looks = BaseSprite.HOSPITAL.looks
        HOSPITAL_LAMPS[looks.indexOfLast { s.level >= it.level }.coerceAtLeast(0)].forEachIndexed { i, l ->
            val power = WarningLight.power(state, look.time, i, look.lively)
            val lx = x + l.x
            val ly = y + l.y
            fun shine(cx: Float, cy: Float, rx: Float, ry: Float) = batch.draw(glow, cx - rx, cy - ry, rx * 2, ry * 2)
            batch.color = Labels.DARK
            batch.draw(white, lx - 5f, ly - 2f, 10f, 4f)
            batch.setColor(state.color.r, state.color.g, state.color.b, 0.5f + 0.5f * power)
            batch.drawCentered(disc, lx, ly + 4f, LAMP_SIZE)
            batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
            batch.setColor(state.color.r, state.color.g, state.color.b, power * state.shine * (0.42f + 0.18f * look.night))
            shine(x + l.x * 1.15f, y - 30f, 125f, 62f)
            batch.setColor(state.color.r, state.color.g, state.color.b, power * state.shine)
            shine(lx, ly + 4f, 46f, 46f)
            batch.setColor(1f, 1f, 0.92f, power)
            shine(lx, ly + 4f, 11f, 11f)
            batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        }
        batch.color = Color.WHITE
    }

    /** Red shine at the edges of the screen. */
    private fun alarm(batch: Batch, cam: OrthographicCamera, look: BaseLook) {
        val a = (if (look.battle) 0.5f else 0.26f) * (0.65f + 0.35f * sin(look.time * 4.5f))
        val w = cam.viewportWidth * cam.zoom
        val h = cam.viewportHeight * cam.zoom
        val r = w * 0.42f
        batch.setColor(0.95f, 0.2f, 0.12f, a)
        for (side in listOf(-1f, 1f)) batch.draw(glow, cam.position.x + side * w / 2 - r, cam.position.y - h * 0.7f, r * 2, h * 1.4f)
        batch.color = Color.WHITE
    }

    /** Slow fog banks, only outside the wall. */
    private fun fog(batch: Batch, look: BaseLook) {
        batch.setColor(0.47f, 0.50f, 0.54f, 0.2f - 0.07f * look.night)
        for (i in 0 until 14) {
            val a = i * 2.4f + look.time * 0.006f
            val r = 640f + i % 4 * 90f
            val x = cos(a) * r * 1.65f
            val y = -620f - sin(a) * r
            val wx = Iso.worldX(x, y)
            val wy = Iso.worldY(x, y)
            if (inside(wx, wy) || layout.wallDistance(wx, wy) < 2.4f) continue
            batch.draw(glow, x - 330f, y - 120f, 660f, 240f)
        }
        batch.color = Color.WHITE
    }

    /** Point inside the wall? */
    fun inside(wx: Float, wy: Float): Boolean {
        var odd = false
        layout.wall.forEachIndexed { i, (ax, ay) ->
            val (bx, by) = layout.wall[(i + 1) % layout.wall.size]
            if ((ay > wy) != (by > wy) && wx < (bx - ax) * (wy - ay) / (by - ay) + ax) odd = odd.not()
        }
        return odd
    }

    private fun badges(batch: Batch, cam: OrthographicCamera, c: BaseContent, look: BaseLook) {
        labels.scale = (1.26f * cam.zoom).coerceIn(0.8f, 2.4f)
        val z = labels.scale
        c.spots.forEach { s ->
            val wall = s.type == BuildingType.WALL
            val px = if (wall) layout.gate.to + 0.3f else s.place.x + s.place.size
            val py = if (wall) layout.gate.y + 0.5f else s.place.y + s.place.size
            val x = Iso.screenX(px, py)
            val y = Iso.screenY(px, py) + 12f
            when {
                s.lockedUntilHq > 0 -> {
                    val cy = Iso.screenY(s.place.cx, s.place.cy)
                    labels.disc(batch, x, cy + 14f * z, Labels.DARK, Labels.FAINT, IconSprite.LOCK, 0.8f)
                    labels.text(batch, x, cy - 18f * z, "HQ ${s.lockedUntilHq}", 16f, MUTED)
                }
                s.level == 0 && s.timer == null -> {
                    val cy = Iso.screenY(s.place.cx, s.place.cy)
                    labels.disc(batch, x, cy, Labels.DARK, Labels.GOLD, null, 0.8f)
                    labels.text(batch, x, cy + 1f, "+", 30f, Labels.GOLD)
                }
                look.badges != LevelBadges.OFF && s.level > 0 -> {
                    val line = if (s.timer != null) Labels.BLUE else Labels.GOLD
                    if (look.badges == LevelBadges.NAME) {
                        val name = s.type!!.label()
                        labels.name(batch, x, y, name, s.level, line)
                        if (s.upgradable) labels.upArrow(batch, x + (labels.width(name, 17f) + 52f * z) / 2, y + 13f * z)
                    } else {
                        labels.hex(batch, x, y, s.level, line)
                        if (s.upgradable) labels.upArrow(batch, x + 17f * z, y + 14f * z)
                    }
                }
                s.upgradable -> labels.upArrow(batch, x, y)
            }
            // Under the level, and under the countdown while the hospital is being upgraded.
            c.hospital?.takeIf { s.type == BuildingType.HOSPITAL && s.level > 0 }?.let { h ->
                val power = maxOf(WarningLight.power(h.state, look.time, 0, look.lively), WarningLight.power(h.state, look.time, 1, look.lively))
                labels.wounded(batch, x, y - (if (s.timer != null) 62f else 33f) * z, h, power)
            }
            val t = s.timer ?: return@forEach
            val left = t.endsAt - look.now
            val total = (t.endsAt - t.startedAt).coerceAtLeast(1)
            labels.progress(batch, x, y - 33f * z, if (left > 0) Fmt.countdown(left) else tr("hud.done"), 1f - left.toFloat() / total, Labels.BLUE)
        }
    }

    /**
     * Plot at a point of the ground, [sx] and [sy] are the same point on the screen. First what stands on this ground, then buildings
     * that rise up to this point, at last the wall. `null`: only grass.
     */
    fun plotAt(sx: Float, sy: Float): Plot? {
        val c = content ?: return null
        val wx = Iso.worldX(sx, sy)
        val wy = Iso.worldY(sx, sy)
        c.spots.firstOrNull { it.type != BuildingType.WALL && it.place.contains(wx, wy) }?.let { return it.plot }
        c.spots.filter { it.type != BuildingType.WALL && it.level > 0 }.sortedByDescending { Iso.depth(it.place.cx, it.place.cy) }.firstOrNull { s ->
            val def = fortress?.look?.hq?.takeIf { s.type == BuildingType.HQ } ?: SpriteMap.building(s.type!!).at(s.level)
            val up = sy - Iso.screenY(s.place.cx, s.place.cy)
            up > 0 && up < (def.height - def.anchorY) / def.scale * 0.85f && abs(sx - Iso.screenX(s.place.cx, s.place.cy)) < def.width / def.scale * 0.3f
        }?.let { return it.plot }
        val gate = layout.gate
        val nearGate = hypot(wx - (gate.from + gate.to) / 2, wy - gate.y) < 1.8f
        return if (nearGate || layout.wallDistance(wx, wy) < WALL_TAP) Plot.MAUER else null
    }

    /** The app goes to the background, see [LightMap]. */
    fun pause() = light.dispose()

    override fun dispose() {
        light.dispose()
        atlas.dispose()
        fortress?.atlas?.dispose()
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** HQ levels at which the base changes its look (concept section 12), the same as `Stage` in the tools. */
        val STAGES = listOf(1, 5, 10, 20, 35, 50, 75, 100)

        /** Pixels per unit in `base.atlas` and `ui.atlas`. */
        const val SHAPE_PX = 2f
        const val FLAMES = 8

        /** Ground pictures: 3 × 2 tiles of 1040 × 1070 units, see `BaseGround` in the tools. */
        const val GROUND_COLS = 3
        const val GROUND_ROWS = 2
        const val GROUND_W = 1040f
        const val GROUND_H = 1070f
        const val GROUND_LEFT = -1560f
        const val GROUND_TOP = 420f
        const val DETAIL_UNTIL = 1.3f

        /** Lamps hang high, their light falls to the ground below them. */
        const val LIGHT_ON_GROUND = 0.35f
        const val WALL_TAP = 0.75f

        /** The biggest building with scaffold and the jeep reach this far from their middle. */
        const val BUILDING_REACH = 420f
        const val PERSON_REACH = 90f

        /** Shine of the lamp on a tower of a fortress and of the windows at its gate, and the flag above the headquarters. */
        const val TOWER_LIGHT = 230f
        const val GATE_LIGHT = 190f
        const val GATE_LIGHT_UP = 24f
        const val FLAG_SIZE = 1.45f
        private val FLAG = Color(0.17f, 0.42f, 0.71f, 1f)

        /** The shape `disc` as a small lamp. */
        const val LAMP_SIZE = 0.09f

        private val DAY = Color(0.925f, 0.91f, 0.87f, 1f)
        private val NIGHT = Color(0.29f, 0.33f, 0.48f, 1f)
        private val SELECTED = Color(0.95f, 0.72f, 0.30f, 0.30f)
        private val EMPTY = Color(0.95f, 0.85f, 0.60f, 0.10f)
        private val MUTED = Color(0.80f, 0.80f, 0.78f, 1f)
    }
}
