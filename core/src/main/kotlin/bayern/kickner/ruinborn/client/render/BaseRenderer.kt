package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.Assets
import bayern.kickner.ruinborn.client.render.gfx.BaseSprite
import bayern.kickner.ruinborn.client.render.gfx.DecoSprite
import bayern.kickner.ruinborn.client.render.gfx.Dir
import bayern.kickner.ruinborn.client.render.gfx.FortressSprite
import bayern.kickner.ruinborn.client.render.gfx.FxSprite
import bayern.kickner.ruinborn.client.render.gfx.GateSprite
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.render.gfx.Look
import bayern.kickner.ruinborn.client.render.gfx.Mark
import bayern.kickner.ruinborn.client.render.gfx.MarkKind
import bayern.kickner.ruinborn.client.render.gfx.SpriteDef
import bayern.kickner.ruinborn.client.render.gfx.UnitAction
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import bayern.kickner.ruinborn.client.render.gfx.drawAt
import bayern.kickner.ruinborn.client.render.gfx.drawCentered
import bayern.kickner.ruinborn.client.render.gfx.drawFigure
import bayern.kickner.ruinborn.client.render.gfx.drawPuff
import bayern.kickner.ruinborn.client.render.gfx.drawStrip
import bayern.kickner.ruinborn.client.render.gfx.fillGround
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.LevelBadges
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.UnitType
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.g2d.TextureAtlas.AtlasRegion
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.utils.Disposable
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.serialization.json.Json

/** How the base is shown at the moment. */
class BaseLook(
    val time: Float,
    val now: Long,
    /** 0 = day, 1 = night. */
    val night: Float,
    /** The design of the base, `null` for the standard one. */
    val skin: Cosmetic? = null,
    val badges: LevelBadges = LevelBadges.NUMBER,
    /** Fog, smoke and people, off in the saver mode. */
    val lively: Boolean = true,
    /** Stains and the dead stay for a while (setting "Blut und Tote"). */
    val dead: Boolean = true,
    /** Own marches: whoever sets out or comes home goes through the gate. */
    val marches: List<MarchDto> = emptyList(),
    val selected: Plot? = null,
    /** Someone is fighting at the gate right now. */
    val battle: Boolean = false,
    /** An attack on this base is on its way. */
    val alarm: Boolean = false,
    /** The crowd before the gate during a weekly alarm. */
    val horde: List<Waiter> = emptyList(),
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
    private val stains = sprites.shape("stain", Battlefield.STAINS)
    private val puffs = sprites.anim(FxSprite.PUFF.def).keyFrames
    private val light = LightMap(glow, white)
    private val convoy = Convoy(layout.marches, layout.gate.y)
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

    /** One of the eight looks of the base with everything that never changes. Its walls are on a page of their own. */
    private inner class Stage(val number: Int) : Disposable {
        val data: BaseStage = json.decodeFromString(BaseStage.serializer(), Gdx.files.internal("base/stage-$number.json").readString("UTF-8"))
        private val atlas = page("walls-$number.png")
        val fixed: List<Item> = data.sprites.map { item(it, atlas) }.sortedBy { it.depth }
        val withoutWall: List<Item> = data.sprites.filterNot { it.wall }.map { item(it, atlas) }.sortedBy { it.depth }
        private val strays = data.people.filter { it.unit == UnitSprite.ZOMBIE.key }
        val people: List<Person> = (data.people - strays.toSet()).map { Person(it) }
        val fires: List<Item> = data.fires.map { Fire(it) }
        val outside = Surroundings(data.guards.map { g -> Post(g.x, g.y, g.z, Yaw.of(Dir.entries.first { it.key == g.dir }), g.depth, g.seen) }, strays)
        val door: List<Item> = GateSprite.entries.firstOrNull { it.key == data.gate }?.let { leaves(GateDoor(region(atlas, "leaf-${it.key}", 0), it, layout.gate, SHAPE_PX)) } ?: emptyList()

        /** Guards of a fortress see the same zombies from other places. */
        fun seenFrom(posts: List<Post>) = Surroundings(posts, strays)

        override fun dispose() = atlas.dispose()
    }

    /** Only one page of `base.atlas`: the list knows the walls of all stages, but nobody needs more than one at a time. */
    private fun page(name: String): TextureAtlas = TextureAtlas(
        TextureAtlas.TextureAtlasData(Gdx.files.internal("base/base.atlas"), Gdx.files.internal("base"), false).apply {
            pages.filter { it.textureFile.name() != name }.forEach { pages.removeValue(it, true) }
            regions.filter { it.page !== pages.first() }.forEach { regions.removeValue(it, true) }
        },
    )

    private fun region(atlas: TextureAtlas, name: String, index: Int) = checkNotNull(atlas.findRegion(name, index)) { "$name $index fehlt" }

    /** Guards and the zombies that stray around outside. */
    private inner class Surroundings(posts: List<Post>, strays: List<StagePerson>) {
        val watch = Watch(posts, strays)
        val guards = posts.mapIndexed { i, p -> GuardOnPost(i, p, watch) }
        private val zombies = strays.map { StrayZombie() }

        /** The zombies that are there at the moment. */
        fun zombies(time: Float): List<StrayZombie> = watch.strays(time).mapIndexed { i, z -> zombies[i].apply { show(z) } }
    }

    /** Walls, towers and gate of the design that is worn. Loaded when somebody first puts it on, only one at a time. */
    private inner class Fortress(val look: FortressSprite) {
        val atlas = TextureAtlas(Gdx.files.internal("building/${look.key}.atlas"))
        private val plan = json.decodeFromString(FortressPlan.serializer(), Gdx.files.internal("base/fortress.json").readString("UTF-8")).sprites
        private fun piece(region: AtlasRegion, x: Float, y: Float, depth: Float) = Iso.screenX(x, y).let { sx ->
            val sy = Iso.screenY(x, y)
            object : Item(depth, sx, sy, maxOf(region.originalWidth, region.originalHeight) / look.hq.scale) {
                override fun draw(batch: Batch, look: BaseLook) = batch.drawCentered(region, sx, sy, 1f / this@Fortress.look.hq.scale)
            }
        }
        private val gate = plan.single { it.region == "gate" }
        val pieces: List<Item> = plan.map { s -> piece(region(atlas, s.region, s.index), s.x, s.y, s.depth) } +
            // What stands in front of the guards on the gate.
            listOfNotNull(atlas.findRegion("crenels", 0)?.let { piece(it, gate.x, gate.y, gate.depth + 0.02f) })
        val towers = plan.filter { it.region == "tower" }

        /** On the towers, and on both pillars of the gate. The tower at the back is too far away to see anybody on it. */
        private val posts = towers.map { t ->
            val right = t.x > layout.wall.map { it[0] }.average()
            val front = t.y > layout.wall.map { it[1] }.average()
            val out = Yaw.of(if (right) (if (front) Dir.SE else Dir.NE) else if (front) Dir.SW else Dir.NW)
            Post(t.x + look.tower.x, t.y + look.tower.y, look.tower.z, out, t.depth + 0.005f, look.tower.seen && t.x + t.y > 1f)
        } + listOfNotNull(look.pillar).flatMap { p -> listOf(-1f, 1f).map { side -> Post(gate.x + side * PILLAR + p.x, gate.y + p.y, p.z, Yaw.of(Dir.SW), gate.depth + 0.01f) } }
        private var mixedWith: Stage? = null
        private var mixed: List<Item> = emptyList()
        var outside: Surroundings? = null
            private set
        val door = leaves(GateDoor(region(atlas, "leaf", 0), look.gate, layout.gate, look.hq.scale))

        /** Everything that stands still, from back to front. */
        fun with(stage: Stage): List<Item> {
            if (mixedWith !== stage) {
                mixedWith = stage
                mixed = (stage.withoutWall + pieces).sortedBy { it.depth }
                outside = stage.seenFrom(posts)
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

    private fun item(s: StageSprite, atlas: TextureAtlas): Item {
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
                val region = region(atlas, name, s.index)
                object : Item(s.depth, x, y, maxOf(region.originalWidth, region.originalHeight) * s.scale / SHAPE_PX) {
                    override fun draw(batch: Batch, look: BaseLook) = batch.drawCentered(region, x, y, s.scale / SHAPE_PX)
                }
            }
        }
    }

    private fun strip(batch: Batch, def: SpriteDef, x: Float, y: Float, time: Float) {
        pictures.get("${def.region}.png")?.let { batch.drawStrip(it, def, x, y, time) }
    }

    private fun figure(batch: Batch, unit: UnitSprite, frame: AtlasRegion, x: Float, y: Float, z: Float = 0f, fade: Float = 1f, turn: Float = 0f, gray: Float = 1f) {
        if (fade < 1f || gray < 1f) batch.setColor(gray, gray, gray, fade)
        batch.drawFigure(frame, unit, Iso.screenX(x, y), Iso.screenY(x, y) + z, turn = turn)
        if (fade < 1f || gray < 1f) batch.color = Color.WHITE
    }

    /** Picture of somebody who walks, [step] = moment of his legs. */
    private fun walking(unit: UnitSprite, yaw: Float, step: Float): AtlasRegion = sprites.anim(unit, UnitAction.WALK, yaw).keyFrames.let { it[(step * it.size).toInt().coerceIn(it.indices)] }

    /** Somebody inside the wall, and the jeep. */
    private inner class Person(private val p: StagePerson) : Item(p.depth, Iso.screenX(p.path[0], p.path[1]), Iso.screenY(p.path[0], p.path[1]) + p.z, PERSON_REACH) {
        val unit = UnitSprite.entries.first { it.key == p.unit }
        val walker = Walker(p)
        val stands = p.path.size == 2
        private val seed = (p.path[0] * 31 + p.path[1] * 17).toInt()

        /** Only the shooters at the range have something to do while others are trained. */
        val practice: Practice? = if (unit == UnitSprite.SHOOTER && stands) Practice(p.path[0], p.path[1], walker.yaw) else null

        /** What he does at the range now, null = nothing. */
        fun shot(time: Float): PracticeShot? = practice?.takeIf { aim(it) != null }?.shot(time)

        /** Whether this way leads through the gate. */
        val passes = p.path.filterIndexed { i, _ -> i % 2 == 1 }.let { ys -> ys.min() < layout.gate.y && ys.max() > layout.gate.y }

        /** He has something to do before the gate. */
        val goesOut = p.path.filterIndexed { i, _ -> i % 2 == 1 }.max() > layout.gate.y - 0.5f
        val passer: Passer? get() = if (passes && walker.visible && abs(walker.x - gateX) < 1.6f) Passer(layout.gate.y - walker.y, p.speed, if (unit == UnitSprite.JEEP) JEEP_HALF else 0.1f) else null

        fun update(time: Float) {
            if (stands) return
            walker.update(time)
            depth = Iso.depth(walker.x, walker.y)
            sx = Iso.screenX(walker.x, walker.y)
            sy = Iso.screenY(walker.x, walker.y) + p.z
        }

        override fun draw(batch: Batch, look: BaseLook) {
            if (walker.visible.not()) return
            val t = look.time + p.offset + seed
            when {
                unit == UnitSprite.JEEP && walker.moving -> {
                    if (look.lively) dust(batch, look.time)
                    figure(batch, unit, sprites.anim(unit, UnitAction.DRIVE, walker.yaw).getKeyFrame(look.time), walker.x, walker.y, p.z)
                }
                walker.moving -> figure(batch, unit, walking(unit, walker.yaw, walker.step(unit.stride)), walker.x, walker.y, p.z)
                practice != null && aim(practice) != null -> practice(batch, practice, practice.shot(look.time), sprites.anim(unit, UnitAction.ATTACK, walker.yaw).let { a -> if (look.lively && practice.shot(look.time).fires) a.getKeyFrame(practice.moment(look.time)) else a.keyFrames[0] }, look.lively)
                unit == UnitSprite.JEEP -> figure(batch, unit, sprites.anim(unit, UnitAction.IDLE, walker.yaw).keyFrames[0], walker.x, walker.y, p.z)
                else -> figure(batch, unit, sprites.anim(unit, UnitAction.IDLE, walker.yaw).getKeyFrame(t), walker.x, walker.y, p.z, turn = if (look.lively) Loiter.sway(seed, look.time) else 0f)
            }
        }

        /** Dust rises where he has hit. */
        private fun practice(batch: Batch, practice: Practice, shot: PracticeShot, frame: AtlasRegion, lively: Boolean) {
            val (tx, ty) = aim(practice) ?: return
            if (lively && shot.dust > 0f) {
                batch.setColor(0.80f, 0.74f, 0.64f, 0.55f * shot.dust)
                batch.drawPuff(puffs[seed.mod(puffs.size)], tx + 1f, ty + 5f * (1f - shot.dust), 7f + 13f * (1f - shot.dust), seed * 40f)
                batch.color = Color.WHITE
            }
            figure(batch, unit, frame, walker.x, walker.y, p.z)
        }

        private fun dust(batch: Batch, time: Float) {
            val back = walker.yaw + 180f
            smoke(batch, Smoke.DUST, seed, time, Iso.screenX(walker.x + Yaw.x(back) * JEEP_HALF, walker.y + Yaw.y(back) * JEEP_HALF), Iso.screenY(walker.x + Yaw.x(back) * JEEP_HALF, walker.y + Yaw.y(back) * JEEP_HALF), 1f, 0.92f, 0.82f)
        }
    }

    /** The target of a shooter on the screen while shooters are trained, null = he has nothing to shoot at. */
    private fun aim(p: Practice): Pair<Float, Float>? {
        val range = range?.takeIf { UnitType.SHOOTER in training } ?: return null
        return p.target(range.own?.marks ?: return null, range.s.place)?.let { p.targetX(it, range.s.place) to p.targetY(it, range.s.place) }
    }

    /** A guard on a tower. Behind a window nobody sees him. */
    private inner class GuardOnPost(private val i: Int, val post: Post, private val watch: Watch) : Item(post.depth, Iso.screenX(post.x, post.y), Iso.screenY(post.x, post.y) + post.z, PERSON_REACH) {
        fun now(time: Float) = watch.guard(i, time)
        fun watched(time: Float) = watch.light(i, time)

        /** Only the towers have a searchlight, the guards on the gate have none. */
        val searches = abs(post.x - gateX) > 2f || post.y < layout.gate.y - 2f

        override fun draw(batch: Batch, look: BaseLook) {
            if (post.seen.not()) return
            val g = if (look.lively) now(look.time) else Guard(post.out, aiming = false, firing = false)
            val frame = when {
                g.firing -> sprites.anim(UnitSprite.SOLDIER, UnitAction.ATTACK, g.yaw).getKeyFrame(look.time)
                g.aiming -> sprites.anim(UnitSprite.SOLDIER, UnitAction.ATTACK, g.yaw).keyFrames[0]
                else -> sprites.anim(UnitSprite.SOLDIER, UnitAction.IDLE, g.yaw).getKeyFrame(look.time + i * 1.3f)
            }
            figure(batch, UnitSprite.SOLDIER, frame, post.x, post.y, post.z)
        }

        /** Place of his muzzle on the screen. */
        fun muzzleX(g: Guard) = sx + (Yaw.x(g.yaw) - Yaw.y(g.yaw)) * 16f
        fun muzzleY(g: Guard) = sy + (if (post.seen) 22f else 0f) - (Yaw.x(g.yaw) + Yaw.y(g.yaw)) * 8f
    }

    /** One of the zombies outside. It is as dark there as the ground. */
    private inner class StrayZombie : Item(0f, 0f, 0f, PERSON_REACH) {
        private var now: Stray? = null

        fun show(z: Stray) {
            now = z
            depth = Iso.depth(z.x, z.y)
            sx = Iso.screenX(z.x, z.y)
            sy = Iso.screenY(z.x, z.y)
        }

        fun stain(batch: Batch) {
            val z = now?.takeIf { it.action == UnitAction.DIE } ?: return
            val size = 0.5f * (0.4f + 0.6f * smooth((z.time - 0.4f) / 2.5f))
            batch.setColor(OUTSIDE, OUTSIDE, OUTSIDE, smooth((z.time - 0.4f) / 0.3f) * z.fade)
            batch.drawCentered(stains.keyFrames[(z.x * 7 + z.y * 13).toInt().mod(Battlefield.STAINS)], Iso.screenX(z.x - Yaw.x(z.yaw) * 0.2f, z.y - Yaw.y(z.yaw) * 0.2f), Iso.screenY(z.x - Yaw.x(z.yaw) * 0.2f, z.y - Yaw.y(z.yaw) * 0.2f), size)
            batch.color = Color.WHITE
        }

        override fun draw(batch: Batch, look: BaseLook) {
            val z = now ?: return
            val frame = when (z.action) {
                UnitAction.WALK -> walking(UnitSprite.ZOMBIE, z.yaw, z.step)
                UnitAction.DIE -> sprites.anim(UnitSprite.ZOMBIE, UnitAction.DIE, z.yaw).getKeyFrame(z.time)
                else -> sprites.anim(UnitSprite.ZOMBIE, UnitAction.IDLE, z.yaw).getKeyFrame(z.time)
            }
            val fade = if (z.action == UnitAction.DIE && look.dead.not()) z.fade * (1f - smooth((z.time - 0.6f) / 0.4f)) else z.fade
            if (fade > 0f) figure(batch, UnitSprite.ZOMBIE, frame, z.x, z.y, fade = fade, gray = OUTSIDE)
        }
    }

    /** One of the crowd before the gate. */
    private inner class WaitingZombie(val z: Waiter) : Item(Iso.depth(z.x, z.y), Iso.screenX(z.x, z.y), Iso.screenY(z.x, z.y), PERSON_REACH) {
        override fun draw(batch: Batch, look: BaseLook) {
            val frame = when {
                z.hammers -> sprites.anim(z.unit, UnitAction.ATTACK, z.yaw).getKeyFrame((if (look.lively) look.time else 0f) + z.moment * 9f, true)
                // They came to a halt in the middle of a step.
                z.unit == UnitSprite.ZOMBIE && z.moment < 0.6f -> walking(z.unit, z.yaw, z.moment / 0.6f)
                else -> sprites.anim(z.unit, UnitAction.TURN, z.yaw).keyFrames[0]
            }
            figure(batch, z.unit, frame, z.x, z.y, gray = HORDE_LIGHT)
        }
    }

    private var crowd: List<WaitingZombie> = emptyList()

    /** Where the sign over the horde is on the screen. */
    fun signOfTheHorde(): Pair<Float, Float> = Iso.screenX(gateX - 0.6f, layout.gate.y + 2f) to Iso.screenY(gateX - 0.6f, layout.gate.y + 2f) + SIGN_UP

    private fun danger(batch: Batch, look: BaseLook) {
        val (x, y) = signOfTheHorde()
        val s = if (look.lively) 1f + 0.05f * sin(look.time * 3f) else 1f
        fun disc(radius: Float, down: Float = 0f) = batch.draw(disc, x - radius * s, y - (radius + down) * s, radius * 2 * s, radius * 2 * s)
        batch.setColor(0f, 0f, 0f, 0.55f)
        disc(SIGN + 1f, 3f)
        batch.color = Color.WHITE
        disc(SIGN)
        batch.color = DANGER
        disc(SIGN - 4f)
        batch.color = Color.WHITE
        labels.text(batch, x, y, "!", 50f)
    }

    /** Whether the finger is on the horde, or on the sign over it. */
    fun hordeAt(sx: Float, sy: Float): Boolean {
        if (crowd.isEmpty()) return false
        val (x, y) = signOfTheHorde()
        return hypot(sx - x, sy - y) < SIGN + 10f || crowd.any { abs(sx - it.sx) < 24f && sy - it.sy in -12f..48f }
    }

    /** Somebody of an own march on the way through the gate. */
    private inner class MarcherItem(private val m: Marcher) : Item(Iso.depth(m.x, m.y), Iso.screenX(m.x, m.y), Iso.screenY(m.x, m.y), PERSON_REACH) {
        val passer = Passer(layout.gate.y - m.y, m.speed, if (m.unit == UnitSprite.JEEP) JEEP_HALF else 0.1f)

        override fun draw(batch: Batch, look: BaseLook) {
            val frame = if (m.unit == UnitSprite.JEEP) sprites.anim(m.unit, UnitAction.DRIVE, m.yaw).getKeyFrame(look.time) else walking(m.unit, m.yaw, m.walked / m.unit.stride % 1f)
            // Outside it gets dark.
            figure(batch, m.unit, frame, m.x, m.y, fade = m.fade, gray = 1f - (1f - OUTSIDE) * smooth((m.y - layout.gate.y - 0.5f) / 3f))
        }
    }

    /**
     * Both leaves of a gate. The left one lies behind everybody who comes through, the right one in front of them, and both behind the beam and the right
     * pillar.
     */
    private fun leaves(door: GateDoor): List<Item> = listOf(true to 0.6f, false to 1f).map { (isLeft, d) -> isLeft to layout.gate.from + layout.gate.y + d }.map { (isLeft, d) ->
        object : Item(d, Iso.screenX(gateX, layout.gate.y), Iso.screenY(gateX, layout.gate.y), 160f) {
            override fun draw(batch: Batch, look: BaseLook) = door.draw(batch, white, isLeft, gateOpen)
        }
    }

    /** Somebody who builds: hammers at the foot of a scaffold. */
    private inner class Builder(private val place: Place) : Item(Iso.depth(place.x, place.y), Iso.screenX(place.x, place.y), Iso.screenY(place.x, place.y), PERSON_REACH) {
        override fun draw(batch: Batch, look: BaseLook) {
            val t = look.time + place.x * 3.7f
            // After some strokes he rests for a moment.
            val a = sprites.anim(UnitSprite.WORKER, if (t % 6.4f < 4.6f) UnitAction.WORK else UnitAction.IDLE, place.yaw)
            figure(batch, UnitSprite.WORKER, a.getKeyFrame(t % 6.4f), place.x, place.y)
        }
    }

    private inner class Fire(private val f: StageFire) : Item(f.x + f.y + 0.02f, Iso.screenX(f.x, f.y), Iso.screenY(f.x, f.y) + f.z, 80f * f.scale) {
        override fun draw(batch: Batch, look: BaseLook) {
            if (look.lively) smoke(batch, Smoke.THREAD, (f.x * 10).toInt(), look.time, sx, sy + 14f * f.scale, 0.8f * f.scale)
            batch.drawAt(sprites, FxSprite.FIRE.def, sx, sy, look.time + f.x, f.scale * FIRE_SIZE)
        }
    }

    /** A column of smoke over the point ([x], [y]) of the screen. [red], [green], [blue] tint it, [size] makes all of it larger. */
    private fun smoke(batch: Batch, kind: Smoke, seed: Int, time: Float, x: Float, y: Float, size: Float, green: Float = 1f, blue: Float = 1f, gray: Float = kind.gray) {
        Puffs.each(kind, seed, time) { dx, dy, puff, alpha, turn, picture ->
            batch.setColor(gray, gray * green, gray * blue, alpha)
            batch.drawPuff(puffs[picture], x + dx * size, y + dy * size, puff * size, turn)
        }
        batch.color = Color.WHITE
    }

    /** Whatever moves on a building: the cloth of its flags and the smoke of its chimneys. */
    private fun marks(batch: Batch, marks: List<Mark>, x: Float, y: Float, look: BaseLook) = marks.forEachIndexed { i, m ->
        val r = (m.color shr 16 and 255) / 255f
        val g = (m.color shr 8 and 255) / 255f
        val b = (m.color and 255) / 255f
        when (m.kind) {
            MarkKind.FLAG -> {
                batch.setColor(r, g, b, 1f)
                batch.drawAt(sprites, FxSprite.CLOTH.def, x + m.x, y + m.y, if (look.lively) look.time + i * 0.33f + (x * 0.01f).mod(1f) else 0f, m.size)
                batch.color = Color.WHITE
            }
            MarkKind.SMOKE -> if (look.lively) smoke(batch, if (r > 0.8f) Smoke.STEAM else Smoke.CHIMNEY, (x + m.x).toInt(), look.time, x + m.x, y + m.y, m.size)
            MarkKind.FIRE -> {
                if (look.lively) smoke(batch, Smoke.THREAD, (x + m.x).toInt(), look.time, x + m.x, y + m.y + 8f, 0.45f)
                batch.drawAt(sprites, FxSprite.FIRE.def, x + m.x, y + m.y, look.time + i, m.size * FIRE_SIZE)
            }
            MarkKind.ROTOR -> pictures.rotor(batch, x + m.x, y + m.y, m.size, if (look.lively) look.time else 0f)
            MarkKind.TARGET -> Unit
        }
    }

    /** Building of a plot, including the scaffold. */
    private inner class Building(val s: Spot) : Item(Iso.depth(s.place.cx, s.place.cy), Iso.screenX(s.place.cx, s.place.cy), Iso.screenY(s.place.cx, s.place.cy), BUILDING_REACH) {
        private val x = Iso.screenX(s.place.cx, s.place.cy)
        private val y = Iso.screenY(s.place.cx, s.place.cy)
        val own: Look? = if (s.level > 0) SpriteMap.building(s.type!!).look(s.level) else null
        private val def: SpriteDef = own?.def ?: BaseSprite.CONSTRUCTION.def
        private val scaffold = if (s.place.size > 2) BaseSprite.SCAFFOLD_LARGE.def else BaseSprite.SCAFFOLD.def

        /** Welding on the scaffold, and in the factory while vehicles are built. */
        val sparks: Boolean get() = s.timer != null || s.type == BuildingType.FACTORY && UnitType.VEHICLE in training

        override fun draw(batch: Batch, look: BaseLook) {
            val worn = SpriteMap.fortress(look.skin)?.takeIf { s.type == BuildingType.HQ && s.level > 0 }
            strip(batch, worn?.hq ?: def, x, y, look.time)
            if (worn != null) {
                batch.color = FLAG
                batch.drawAt(sprites, DecoSprite.FLAG.def, x + worn.flagX, y + worn.flagY, if (look.lively) look.time else 0f, FLAG_SIZE)
                batch.color = Color.WHITE
            }
            marks(batch, worn?.hqMarks ?: own?.marks ?: emptyList(), x, y, look)
            if (s.level > 0 && s.timer != null) strip(batch, scaffold, x, y, look.time)
        }
    }

    private val gateX = (layout.gate.from + layout.gate.to) / 2

    /** How far the gate is open in the picture that is being drawn. */
    private var gateOpen = 0f
    private var training: Set<UnitType> = emptySet()
    private var builders: List<Builder> = emptyList()
    private var content: BaseContent? = null
    private var buildings: List<Building> = emptyList()

    /** The shooting range if one can use it: not before it stands, and not while there is a scaffold in front of it. */
    private var range: Building? = null
    private val moving = ArrayList<Item>()

    /** Changes the shown base. Cheap if it is the same one. */
    fun show(c: BaseContent) {
        if (c === content) return
        content = c
        training = c.training
        buildings = c.spots.filter { it.type != null && it.type != BuildingType.WALL && (it.level > 0 || it.timer != null) }.map { Building(it) }
        range = buildings.firstOrNull { it.s.type == BuildingType.RANGE && it.s.level > 0 && it.s.timer == null }
        val number = STAGES.count { c.hq >= it }.coerceAtLeast(1)
        if (stage?.number != number) {
            stage?.dispose()
            stage = Stage(number)
        }
        val free = FreeGround(stage!!.data, layout.plots)
        builders = c.spots.filter { it.timer != null && it.type != BuildingType.WALL }.flatMap { free.around(it.place, 2) }.map { Builder(it) }
    }

    /** Before the batch of the scene starts: paints the light. */
    fun prepare(batch: Batch, cam: OrthographicCamera, look: BaseLook) {
        val st = stage ?: return
        val worn = fortress(look.skin)
        lit = jeeps(st, look)
        light.prepare(batch, cam, look.night, DAY, LightMap.NIGHT) {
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
                if (worn == null || hq.not()) b.own?.marks?.forEach { m ->
                    if (m.kind == MarkKind.FIRE) light.spot(batch, Glow.FIRE, Iso.screenX(b.s.place.cx, b.s.place.cy) + m.x, Iso.screenY(b.s.place.cx, b.s.place.cy) + m.y, 120f, 0.88f + 0.12f * sin(look.time * 7.7f + m.x))
                }
            }
            if (look.lively) batch.moving(look, st, worn)
        }
    }

    /** The jeeps that are on their way in this moment: those of the base, and scouts who leave or come home. */
    private fun jeeps(st: Stage, look: BaseLook): List<Lit> {
        if (look.lively.not() || look.night <= 0f) return emptyList()
        val own = st.people.filter { it.unit == UnitSprite.JEEP && it.stands.not() && (crowd.isEmpty() || it.goesOut.not()) }.onEach { it.update(look.time) }
            .filter { it.walker.visible && it.walker.moving }.map { Lamps.jeep(it.walker.x, it.walker.y, it.walker.yaw) }
        val out = if (look.horde.isEmpty()) convoy.marchers(look.marches, look.now).filter { it.unit == UnitSprite.JEEP && it.fade > 0.5f }.map { Lamps.jeep(it.x, it.y, it.yaw) } else emptyList()
        return own + out
    }

    private var lit: List<Lit> = emptyList()

    /** Lights that move: the searchlights of the guards and the headlights of the jeeps. */
    private fun Batch.moving(look: BaseLook, st: Stage, worn: Fortress?) {
        surroundings(st, worn).guards.forEachIndexed { i, g ->
            val (x, y) = g.watched(look.time)
            if (g.searches) light.spot(this, Glow.LAMP, Iso.screenX(x, y), Iso.screenY(x, y), SPOT + 4f * sin(look.time + i))
        }
        lit.forEach { light.lamps(this, it.light) }
    }

    private fun surroundings(st: Stage, worn: Fortress?): Surroundings = worn?.apply { with(st) }?.outside ?: st.outside

    fun render(batch: Batch, cam: OrthographicCamera, look: BaseLook) {
        val st = stage ?: return
        val c = content ?: return
        val worn = fortress(look.skin)
        ground(batch, cam, st)
        light.shine(batch, lit.mapNotNull { it.shine })
        look.selected?.let { sel -> c.spots.firstOrNull { it.plot == sel }?.let { mark(batch, it.place, SELECTED) } }
        c.spots.forEach { s -> if (s.level == 0 && s.timer == null && s.lockedUntilHq == 0) mark(batch, s.place, EMPTY) }

        val fixed = worn?.with(st) ?: st.fixed
        val out = surroundings(st, worn)
        moving.clear()
        moving += buildings
        moving += st.fires
        moving += out.guards
        moving += worn?.door ?: st.door
        if (crowd.map { it.z } != look.horde) crowd = look.horde.map { WaitingZombie(it) }
        moving += crowd
        st.people.forEach { p ->
            // Nobody opens the gate now, whoever is out there would stand in the middle of them.
            if (crowd.isNotEmpty() && p.goesOut) return@forEach
            if (look.lively.not() && p.stands.not() || p.practice != null && range == null) return@forEach
            p.update(look.time)
            moving += p
        }
        gateOpen = 0f
        if (look.lively) {
            moving += builders
            val zombies = out.zombies(look.time).filter { z -> crowd.none { hypot(it.sx - z.sx, it.sy - z.sy) < 40f } }
            if (look.dead) zombies.forEach { it.stain(batch) }
            moving += zombies
            val marchers = if (crowd.isEmpty()) convoy.marchers(look.marches, look.now).map { MarcherItem(it) } else emptyList()
            moving += marchers
            if (crowd.isEmpty()) gateOpen = Gate.open(st.people.mapNotNull { it.passer } + marchers.map { it.passer })
        }
        moving.sortBy { it.depth }
        var i = 0
        fixed.forEach { f ->
            while (i < moving.size && moving[i].depth < f.depth) draw(moving[i++], batch, cam, look)
            draw(f, batch, cam, look)
        }
        while (i < moving.size) draw(moving[i++], batch, cam, look)
        if (look.battle) battle(batch, look.time)

        light.apply(batch, cam)
        if (look.lively) {
            beams(batch, look, out)
            fog(batch, look)
            shots(batch, look, out)
        }
        light.halos(batch) {
            st.data.lamps.forEach { l -> if (worn == null || l.wall.not()) light.halo(batch, Iso.screenX(l.x, l.y) + l.dx, Iso.screenY(l.x, l.y) + l.z, 18f) }
            worn?.takeIf { it.look.lamp > 0 }?.towers?.forEach { t -> light.halo(batch, Iso.screenX(t.x, t.y), Iso.screenY(t.x, t.y) + worn.look.lamp, 24f) }
            st.data.fires.forEach { f -> light.halo(batch, Iso.screenX(f.x, f.y), Iso.screenY(f.x, f.y) + f.z, 34f) }
        }
        warn(batch, c, look)
        if (look.battle || look.alarm) alarm(batch, cam, look)
        if (crowd.isNotEmpty()) danger(batch, look)
        badges(batch, cam, c, look)
    }

    /** The light between a searchlight and the ground. */
    private fun beams(batch: Batch, look: BaseLook, out: Surroundings) {
        if (look.night <= 0f) return
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
        val u = (white.u + white.u2) / 2
        val v = (white.v + white.v2) / 2
        out.guards.filter { it.searches }.forEach { g ->
            val (x, y) = g.watched(look.time)
            val tx = Iso.screenX(x, y)
            val ty = Iso.screenY(x, y)
            val sx = g.sx
            val sy = g.sy + 14f
            val far = hypot(tx - sx, ty - sy).coerceAtLeast(1f)
            // Across the beam, seen on the screen: narrow at the lamp, as wide as the spot at its end.
            val nx = -(ty - sy) / far
            val ny = (tx - sx) / far
            val near = Color.toFloatBits(1f, 0.93f, 0.72f, 0.20f * look.night)
            val end = Color.toFloatBits(1f, 0.93f, 0.72f, 0f)
            val w = SPOT * 0.55f
            listOf(sx + nx * 2f to sy + ny * 2f, sx - nx * 2f to sy - ny * 2f, tx - nx * w to ty - ny * w, tx + nx * w to ty + ny * w).forEachIndexed { i, (px, py) ->
                beam[i * 5] = px
                beam[i * 5 + 1] = py
                beam[i * 5 + 2] = if (i < 2) near else end
                beam[i * 5 + 3] = u
                beam[i * 5 + 4] = v
            }
            batch.draw(white.texture, beam, 0, beam.size)
            // The ground out there is painted dark, light alone would not make it bright.
            batch.setColor(1f, 0.92f, 0.70f, 0.30f * look.night)
            batch.draw(glow, tx - SPOT, ty - SPOT * 0.62f, SPOT * 2, SPOT * 1.24f)
            batch.color = Color.WHITE
        }
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
    }

    private val beam = FloatArray(20)

    /** Flash and streak of every shot of the guards and at the range, and the sparks of a welder. */
    private fun shots(batch: Batch, look: BaseLook, out: Surroundings) {
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
        out.guards.forEach { p ->
            val g = p.now(look.time)
            if (g.firing.not()) return@forEach
            val part = look.time / SHOT % 1f
            val mx = p.muzzleX(g)
            val my = p.muzzleY(g)
            if (part < 0.45f) {
                batch.setColor(1f, 0.78f, 0.42f, 0.85f)
                light.halo(batch, mx, my, if (p.post.seen) 13f else 17f)
            }
            val tx = Iso.screenX(g.x, g.y)
            val ty = Iso.screenY(g.x, g.y) + 15f
            streak(batch, mx, my, tx, ty, part * 1.7f)
        }
        stage?.people?.forEach { p ->
            val practice = p.practice ?: return@forEach
            val shot = p.shot(look.time) ?: return@forEach
            if (shot.way.isNaN()) return@forEach
            val (tx, ty) = aim(practice) ?: return@forEach
            batch.setColor(1f, 0.78f, 0.42f, 0.7f)
            light.halo(batch, practice.muzzleX, practice.muzzleY, 11f)
            streak(batch, practice.muzzleX, practice.muzzleY, tx, ty, shot.way)
        }
        buildings.filter { it.sparks }.forEach { b ->
            val seed = b.s.plot.ordinal
            val turn = floor(look.time / 1.9f + chance(seed)).toInt()
            if (chance(seed, turn) < 0.45f || chance(turn, (look.time * 22f).toInt()) < 0.4f) return@forEach
            val x = b.sx + (chance(seed + 1, turn) - 0.5f) * 90f
            val y = b.sy + 22f + chance(seed + 2, turn) * 40f
            batch.setColor(0.62f, 0.80f, 1f, 0.55f)
            light.halo(batch, x, y, 26f)
            batch.setColor(1f, 1f, 1f, 0.95f)
            light.halo(batch, x, y, 7f)
        }
        batch.color = Color.WHITE
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
    }

    /** A shot on its way from (mx, my) to (tx, ty), [way] = 0 to 1. */
    private fun streak(batch: Batch, mx: Float, my: Float, tx: Float, ty: Float, way: Float) {
        if (way >= 0.86f) return
        val length = hypot(tx - mx, ty - my)
        batch.setColor(1f, 0.86f, 0.55f, 0.75f)
        batch.draw(white, mx + (tx - mx) * way, my + (ty - my) * way - 0.6f, 0f, 0.6f, length * 0.14f, 1.2f, 1f, 1f, atan2(ty - my, tx - mx) * MathUtils.radiansToDegrees)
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
        stage?.dispose()
        fortress?.atlas?.dispose()
    }

    companion object {
        /** A little darker than inside, but the crowd has to be seen well. */
        private const val HORDE_LIGHT = 0.92f

        /** Radius of the sign over the horde, and its height above the ground. */
        private const val SIGN = 36f
        private const val SIGN_UP = 150f
        private val DANGER = Color(0.78f, 0.16f, 0.12f, 1f)
        private val json = Json { ignoreUnknownKeys = true }

        /** HQ levels at which the base changes its look (concept section 12), the same as `Stage` in the tools. */
        val STAGES = listOf(1, 5, 10, 20, 35, 50, 75, 100)

        /** Pixels per unit in `base.atlas` and `ui.atlas`. */
        const val SHAPE_PX = 2f

        /** The picture of a fire is as high as a man, most of them in the base are smaller. */
        const val FIRE_SIZE = 0.42f

        /** Middle of the pillars of a fortress beside the middle of the gate, in tiles. */
        private const val PILLAR = 1.5f
        private const val JEEP_HALF = 0.3f

        /** Brightness of whoever is outside of the wall. */
        private const val OUTSIDE = 0.74f

        /** Radius of a searchlight on the ground in units, and seconds from one shot to the next. */
        private const val SPOT = 82f
        private const val SHOT = 0.21f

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
        private val SELECTED = Color(0.95f, 0.72f, 0.30f, 0.30f)
        private val EMPTY = Color(0.95f, 0.85f, 0.60f, 0.10f)
        private val MUTED = Color(0.80f, 0.80f, 0.78f, 1f)
    }
}
