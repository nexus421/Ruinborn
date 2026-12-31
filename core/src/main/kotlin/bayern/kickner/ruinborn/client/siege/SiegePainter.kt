package bayern.kickner.ruinborn.client.siege

import bayern.kickner.ruinborn.client.render.chance
import bayern.kickner.ruinborn.client.ui.DisplaySettings
import bayern.kickner.ruinborn.shared.siege.FIELD_H
import bayern.kickner.ruinborn.shared.siege.FIELD_W
import bayern.kickner.ruinborn.shared.siege.Shell
import bayern.kickner.ruinborn.shared.siege.SiegeBoss
import bayern.kickner.ruinborn.shared.siege.SiegeMap
import bayern.kickner.ruinborn.shared.siege.SiegePlot
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.SiegeTile
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.SiegeZombie
import bayern.kickner.ruinborn.shared.siege.Zombie
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureAtlas.AtlasRegion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** The plot the player is looking at. Without a tower on it, [kind] shows what this tower could do there. */
class FieldSelection(val plot: SiegePlot, val kind: SiegeTower)

/**
 * Draws a run on its field. Everything of one page is drawn in one go: ground, stains, then everything that lies or walks on the road, fire, towers
 * and at last what is in the air. Angles count from the right clockwise, like in the rules, because the rows of the field go down.
 */
class SiegePainter(private val pictures: SiegePictures, private val effects: SiegeEffects, private val settings: DisplaySettings) {
    lateinit var view: FieldView
    private val labels get() = pictures.labels

    /** The only thing it remembers: where everybody looks. Figures and guns turn the short way round instead of jumping. */
    private val zombieAngles = HashMap<Int, Float>()
    private val headAngles = HashMap<Int, Float>()

    /** [between] = 0 to 1 from the last step to the next, [delta] = seconds since the last picture, 0 in a pause. */
    fun draw(batch: Batch, run: SiegeRun, between: Float, delta: Float, selection: FieldSelection? = null) {
        val t = view.tile
        labels.scale = t / 84f
        pictures.ground?.let { batch.draw(it, view.left, view.bottom, view.width, view.height) }
        stains(batch)

        // ---- On the ground
        val far = run.plots.filter { it.tower == null }
        batch.setColor(1f, 1f, 1f, 0.92f)
        far.forEach { put(batch, pictures.plot, it.x.toFloat(), it.y.toFloat()) }
        wires(batch, run, selection)
        if (settings.dead) effects.fallen.forEach { f ->
            val look = pictures.look(f.look)
            batch.setColor(1f, 1f, 1f, (1f - (effects.now - f.born) / SiegeEffects.FALLEN_SEC).coerceIn(0f, 1f))
            put(batch, look.fallen, f.x, f.y, f.angle)
        }
        batch.color = Color.WHITE
        run.towers.forEach { if (it.kind == SiegeTower.WIRE) put(batch, pictures.base(it.kind), it.x.toFloat(), it.y.toFloat()) }

        // ---- Zombies, from back to front
        val zombies = run.zombies.sortedBy { it.y }
        if (zombieAngles.size > 4 * zombies.size + 50) zombieAngles.keys.retainAll(zombies.map { it.id }.toSet())
        zombies.forEach { z ->
            val look = pictures.look(z)
            val x = at(z.lastX, z.x, between)
            val y = at(z.lastY, z.y, between)
            val angle = turned(zombieAngles, z.id, atan2(z.dy.toFloat(), z.dx.toFloat()), delta * 8f)
            val walked = z.way.toFloat() / look.stride * look.walk.size + z.id
            val frame = look.walk[Math.floorMod(walked.toInt(), look.walk.size)]
            batch.setColor(SHADE.r, SHADE.g, SHADE.b, 0.42f)
            put(batch, frame, x + 0.055f, y + 0.07f, angle)
            batch.color = Color.WHITE
            put(batch, frame, x, y, angle)
        }
        zombies.forEach { z -> if (z.kind != SiegeZombie.BOSS && z.hp < z.maxHp * 0.985) life(batch, z, between) }
        particles(batch) { it == Puff.BLOOD }
        fire(batch, run, zombies, between)

        // ---- Towers
        val towers = run.towers.filter { it.kind != SiegeTower.WIRE }
        towers.forEach { put(batch, pictures.base(it.kind), it.x.toFloat(), it.y.toFloat()) }
        towers.forEach { tower ->
            val head = pictures.head(tower.kind) ?: return@forEach
            val angle = if (tower.kind == SiegeTower.RADIO) effects.now * 0.7f + tower.plot else turned(headAngles, tower.plot, atan2(tower.aimY.toFloat(), tower.aimX.toFloat()), delta * 14f)
            val back = -0.05f * effects.kick(tower.plot)
            val x = tower.x + cos(angle) * back
            val y = tower.y + sin(angle) * back
            batch.setColor(SHADE.r, SHADE.g, SHADE.b, 0.4f)
            put(batch, head, x + 0.05f, y + 0.065f, angle)
            batch.color = Color.WHITE
            put(batch, head, x, y, angle)
        }

        // ---- In the air
        run.towers.forEach { tower ->
            if (tower.kind == SiegeTower.RADIO) ((effects.now * 0.5f + tower.plot * 0.37f) % 1f).let { q -> ring(batch, tower.x.toFloat(), tower.y.toFloat(), 0.3f + q * 0.9f, 0.025f, RADIO, (1 - q) * 0.35f) }
        }
        run.towers.forEach { badge(batch, it.x, it.y, it.level) }
        run.shells.forEach { shell(batch, it, run.step + between) }
        beams(batch)
        particles(batch) { it != Puff.BLOOD }
        if (run.fog && settings.saver.not() && (run.zombies.isNotEmpty() || run.spawning)) fog(batch)
        selection?.let { selected(batch, run, it) }
        numbers(batch)
        batch.color = Color.WHITE
    }

    /** A new run, or one that goes on somewhere else. */
    fun forget() {
        zombieAngles.clear()
        headAngles.clear()
    }

    private fun at(last: Double, now: Double, between: Float) = (last + (now - last) * between).toFloat()

    private fun turned(angles: HashMap<Int, Float>, id: Int, goal: Float, share: Float): Float {
        val old = angles[id] ?: goal
        val way = atan2(sin(goal - old), cos(goal - old))
        return (old + way * min(1f, share)).also { angles[id] = it }
    }

    // ---------------------------------------------------------------- Pictures

    /** A picture of the page `siege` with its middle on a place of the field, turned by [angle]. */
    private fun put(batch: Batch, r: AtlasRegion, tx: Float, ty: Float, angle: Float = 0f, size: Float = 1f) = place(batch, r, tx, ty, angle, view.tile / SiegeLandscape.PIXELS * size)

    /** A soft picture of the page `ui`, [wide] tiles wide. */
    private fun soft(batch: Batch, r: AtlasRegion, tx: Float, ty: Float, angle: Float, wide: Float) = place(batch, r, tx, ty, angle, view.tile * wide / r.originalWidth)

    private fun place(batch: Batch, r: AtlasRegion, tx: Float, ty: Float, angle: Float, k: Float) {
        // The atlas has cut off empty edges, but it turns around the middle of the whole picture.
        val toLeft = (r.originalWidth / 2f - r.offsetX) * k
        val below = (r.originalHeight / 2f - r.offsetY) * k
        val x = view.x(tx) - toLeft
        val y = view.y(ty) - below
        if (angle == 0f) batch.draw(r, x, y, r.regionWidth * k, r.regionHeight * k)
        else batch.draw(r, x, y, toLeft, below, r.regionWidth * k, r.regionHeight * k, 1f, 1f, -angle * DEGREES)
    }

    /** A straight line between two places of the field, [width] in tiles. The color of the batch counts. */
    private fun line(batch: Batch, x0: Float, y0: Float, x1: Float, y1: Float, width: Float) {
        val dx = (x1 - x0) * view.tile
        val dy = (y1 - y0) * view.tile
        val length = hypot(dx, dy)
        val h = width * view.tile
        batch.draw(pictures.white, view.x(x0), view.y(y0) - h / 2, 0f, h / 2, length, h, 1f, 1f, -atan2(dy, dx) * DEGREES)
    }

    private fun dot(batch: Batch, tx: Float, ty: Float, radius: Float) = place(batch, pictures.disc, tx, ty, 0f, view.tile * radius / DISC_R)

    /** [dash] = every second piece is missing. */
    private fun ring(batch: Batch, tx: Float, ty: Float, radius: Float, width: Float, color: Color, alpha: Float, dash: Boolean = false) {
        if (alpha <= 0f) return
        batch.setColor(color.r, color.g, color.b, alpha)
        val n = (radius * 26).toInt().coerceIn(20, 110) / 2 * 2
        for (i in 0 until n) {
            if (dash && i % 2 == 1) continue
            val a = i * 2 * PI.toFloat() / n
            // A tiny bit longer, otherwise there are gaps between the pieces.
            val b = a + 2 * PI.toFloat() / n * 1.06f
            line(batch, tx + cos(a) * radius, ty + sin(a) * radius, tx + cos(b) * radius, ty + sin(b) * radius, width)
        }
        batch.color = Color.WHITE
    }

    // ---------------------------------------------------------------- Ground

    private fun stains(batch: Batch) {
        effects.spots.forEach { s ->
            val a = effects.strength(s)
            if (s.soot) {
                batch.setColor(0.06f, 0.05f, 0.04f, 0.26f * a)
                soft(batch, pictures.glow, s.x, s.y, 0f, s.size * 2.4f)
            } else {
                batch.setColor(0.5f, 0.42f, 0.42f, 0.8f * a)
                soft(batch, pictures.stains[s.seed % pictures.stains.size], s.x, s.y, chance(s.seed) * 6.28f, s.size * 2.2f)
            }
        }
        batch.color = Color.WHITE
    }

    /** Where the road goes on from each of its tiles. */
    private var ways: Map<SiegeTile, Set<SiegeTile>> = emptyMap()
    private var waysOf: SiegeMap? = null

    private fun waysOf(map: SiegeMap): Map<SiegeTile, Set<SiegeTile>> {
        if (waysOf !== map) {
            waysOf = map
            val out = HashMap<SiegeTile, MutableSet<SiegeTile>>()
            map.lanes.forEach { lane -> lane.tiles.zipWithNext { a, b -> out.getOrPut(a) { mutableSetOf() } += SiegeTile(b.x - a.x, b.y - a.y); out.getOrPut(b) { mutableSetOf() } += SiegeTile(a.x - b.x, a.y - b.y) } }
            ways = out
        }
        return ways
    }

    /** Wire lies across the road on every tile where it works, once even if two coils reach it. */
    private fun wires(batch: Batch, run: SiegeRun, selection: FieldSelection?) {
        val ways = waysOf(run.map)
        val laid = run.towers.filter { it.kind == SiegeTower.WIRE }.flatMapTo(LinkedHashSet()) { it.power.wire }.filterTo(LinkedHashSet()) { it.y in 0 until FIELD_H }
        if (selection != null && selection.plot.tower == null && selection.kind == SiegeTower.WIRE) {
            batch.setColor(1f, 1f, 1f, 0.6f)
            run.preview(SiegeTower.WIRE, selection.plot).wire.forEach { if (it !in laid && it.y in 0 until FIELD_H) wire(batch, it, ways.getValue(it)) }
        }
        batch.color = Color.WHITE
        laid.forEach { wire(batch, it, ways.getValue(it)) }
    }

    private fun wire(batch: Batch, tile: SiegeTile, ways: Set<SiegeTile>) {
        val n = tile.x * 7 + tile.y * 13
        val turn = if (n % 2 != 0) PI.toFloat() else 0f
        val dx = ways.sumOf { it.x }.toFloat()
        val dy = ways.sumOf { it.y }.toFloat()
        val (x, y) = tile.x.toFloat() to tile.y.toFloat()
        val bend = pictures.wireBend[Math.floorMod(n, pictures.wireBend.size)]
        when {
            // Where lanes meet, across the corner.
            ways.size > 2 -> put(batch, bend, x, y, PI.toFloat() / 4 + turn)
            // In a bend from the inner corner outwards.
            dx != 0f && dy != 0f -> put(batch, bend, x + 0.066f * dx, y + 0.066f * dy, atan2(dy, dx))
            else -> put(batch, pictures.wireRoad[Math.floorMod(n, pictures.wireRoad.size)], x, y, (if (ways.first().x != 0) PI.toFloat() / 2 else 0f) + turn)
        }
    }

    // ---------------------------------------------------------------- Fire and life

    private fun life(batch: Batch, z: Zombie, between: Float) {
        val w = 0.4f * view.tile
        val h = maxOf(3f, 0.07f * view.tile)
        val x = view.x(at(z.lastX, z.x, between)) - w / 2
        val y = view.y(at(z.lastY, z.y, between) - 0.3f * pictures.look(z).size) - h
        batch.setColor(0f, 0f, 0f, 0.7f)
        batch.draw(pictures.white, x - 1f, y - 1f, w + 2f, h + 2f)
        batch.color = if (z.kind == SiegeZombie.ARMORED) ARMOR else LIFE
        batch.draw(pictures.white, x, y, w * (z.hp / z.maxHp).toFloat().coerceIn(0f, 1f), h)
        batch.color = Color.WHITE
    }

    /** Whoever burns, and the flames of the towers. All of it below the towers, so that nothing beats over a neighbor. */
    private fun fire(batch: Batch, run: SiegeRun, zombies: List<Zombie>, between: Float) {
        val burning = zombies.filter { it.burnUntil > run.step }
        val flames = run.towers.filter { it.kind == SiegeTower.FLAME && it.shots > 0 }
        val ashes = if (settings.dead) effects.fallen.filter { it.burning && effects.now - it.born < 1f } else emptyList()
        if (burning.isEmpty() && flames.isEmpty() && ashes.isEmpty()) return
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
        burning.forEach { z -> repeat(3) { i -> lick(batch, at(z.lastX, z.x, between), at(z.lastY, z.y, between), z.id * 5 + i, i / 3f, 0.55f * pictures.look(z).size) } }
        ashes.forEach { f -> repeat(2) { i -> lick(batch, f.x, f.y, f.look.id * 5 + i, i / 2f, 0.6f) } }
        flames.forEach { t ->
            val a = atan2(t.aimY.toFloat(), t.aimX.toFloat())
            repeat(FLAMES) { i ->
                // Each lick flies out again and again, always a bit different.
                val round = effects.now * 2.1f + i / FLAMES.toFloat()
                val n = round.toInt()
                val q = round - n
                val c = chance(i + t.plot * 31, n)
                val b = a + (c - 0.5f) * 0.7f
                val way = q * (t.power.range.toFloat() - 0.3f)
                batch.setColor(1f, 1f, 1f, (1 - q) * 0.95f)
                soft(batch, pictures.fire[(c * 97).toInt() % pictures.fire.size], t.x + cos(a) * 0.45f + cos(b) * way, t.y + sin(a) * 0.45f + sin(b) * way, c * 40f + q, FIRE_WIDE * 0.9f * (1 + 0.6f * q))
            }
        }
        batch.color = Color.WHITE
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
    }

    /** One lick of a flame that rises from (x, y), over and over again. */
    private fun lick(batch: Batch, x: Float, y: Float, seed: Int, shift: Float, size: Float) {
        val round = effects.now * 3f + shift
        val n = round.toInt()
        val q = round - n
        val c = chance(seed, n)
        batch.setColor(1f, 1f, 1f, 1 - q)
        soft(batch, pictures.fire[(c * 97).toInt() % pictures.fire.size], x + (c - 0.5f) * 0.2f, y + (chance(seed, n + 50) - 0.5f) * 0.2f - 0.26f * q, c * 6.28f + q, FIRE_WIDE * size)
    }

    // ---------------------------------------------------------------- In the air

    private fun badge(batch: Batch, x: Int, y: Int, level: Int) = labels.hex(batch, view.x(x + if (x == FIELD_W - 1) -0.33f else 0.33f), view.y(y + 0.33f), level, GOLD)

    private fun shell(batch: Batch, s: Shell, step: Float) {
        val k = ((step - s.from) / maxOf(1, s.at - s.from)).coerceIn(0f, 1f)
        val x = (s.fromX + (s.x - s.fromX) * k).toFloat()
        val y = (s.fromY + (s.y - s.fromY) * k).toFloat()
        val rocket = s.source == SiegeTower.ROCKET
        val high = if (rocket) 0.25f else 1.3f
        val lift = 4 * k * (1 - k) * high
        if (rocket.not()) ring(batch, s.x.toFloat(), s.y.toFloat(), s.radius.toFloat() * (0.5f + 0.5f * k), 0.03f, AIM, 0.55f)
        batch.setColor(0f, 0f, 0f, 0.4f)
        dot(batch, x, y, 0.06f)
        if (rocket) {
            val a = atan2((s.y - s.fromY).toFloat() - 4 * (1 - 2 * k) * high, (s.x - s.fromX).toFloat())
            fun part(from: Float, to: Float, width: Float, c: Color) {
                batch.color = c
                line(batch, x + cos(a) * from, y - lift + sin(a) * from, x + cos(a) * to, y - lift + sin(a) * to, width)
            }
            // The trail follows from the way, too.
            if (settings.saver.not()) for (i in 1..5) {
                val q = (k - i * 0.05f).takeIf { it > 0 } ?: break
                batch.setColor(1f, 1f, 1f, 0.8f - i * 0.14f)
                soft(batch, pictures.smoke[i % pictures.smoke.size], (s.fromX + (s.x - s.fromX) * q).toFloat(), (s.fromY + (s.y - s.fromY) * q).toFloat() - 4 * q * (1 - q) * high, i.toFloat(), SMOKE_WIDE * (0.26f + i * 0.06f))
            }
            part(-0.17f, -0.1f, 0.13f, FIN)
            part(-0.13f, 0.08f, 0.075f, HULL)
            part(0.08f, 0.15f, 0.05f, TIP)
        } else {
            batch.color = IRON
            dot(batch, x, y - lift, 0.07f)
            batch.setColor(1f, 1f, 1f, 0.35f)
            dot(batch, x - 0.02f, y - lift - 0.025f, 0.02f)
        }
        batch.color = Color.WHITE
    }

    private fun beams(batch: Batch) {
        effects.beams.forEach { b ->
            val left = 1 - (effects.now - b.born) / b.life
            val p = b.points
            when (b.kind) {
                Beam.Kind.ZAP -> listOf(ZAP to 0.11f, ZAP_CORE to 0.045f).forEach { (c, width) ->
                    batch.setColor(c.r, c.g, c.b, c.a * left)
                    for (i in 0 until p.size / 2 - 1) {
                        var x = p[i * 2]
                        var y = p[i * 2 + 1]
                        // Jagged, and different in every picture.
                        for (j in 1..4) {
                            val off = if (j == 4) 0f else 0.22f
                            val n = b.seed + i * 10 + j + (effects.now * 60).toInt() * 100
                            val nx = p[i * 2] + (p[i * 2 + 2] - p[i * 2]) * j / 4 + (chance(n) - 0.5f) * off
                            val ny = p[i * 2 + 1] + (p[i * 2 + 3] - p[i * 2 + 1]) * j / 4 + (chance(n, 1) - 0.5f) * off
                            line(batch, x, y, nx, ny, width)
                            x = nx
                            y = ny
                        }
                    }
                }
                else -> {
                    val c = if (b.kind == Beam.Kind.MG) TRACER else if (b.kind == Beam.Kind.CRITICAL) CRITICAL else SHOT
                    batch.setColor(c.r, c.g, c.b, if (b.kind == Beam.Kind.MG) 0.85f else left)
                    line(batch, p[0], p[1], p[2], p[3], if (b.kind == Beam.Kind.MG) 0.03f else 0.045f)
                }
            }
        }
        batch.color = Color.WHITE
    }

    private inline fun particles(batch: Batch, which: (Puff) -> Boolean) {
        val now = effects.now
        for (p in effects.particles) {
            if (which(p.kind).not()) continue
            val q = p.age(now)
            if (q >= 1f) continue
            val a = 1 - q
            val x = p.x(now)
            val y = p.y(now)
            when (p.kind) {
                Puff.SMOKE -> {
                    batch.setColor(1f, 1f, 1f, a)
                    soft(batch, pictures.smoke[p.seed % pictures.smoke.size], x, y, chance(p.seed) * 6.28f + q, SMOKE_WIDE * p.size * (0.7f + q * 0.8f))
                }
                Puff.FLASH -> {
                    batch.setColor(1f, 1f, 1f, a)
                    soft(batch, pictures.flash, x, y, 0f, FLASH_WIDE * p.size)
                }
                Puff.WAVE -> {
                    batch.setColor(1f, 1f, 1f, a)
                    soft(batch, pictures.wave, x, y, 0f, 2 * p.size * (0.45f + 0.65f * q))
                }
                Puff.SPARK -> {
                    batch.setColor(1f, 0.69f, 0.31f, a)
                    line(batch, x, y, x - p.vx * 0.028f, y - p.vy * 0.028f, 0.02f)
                }
                Puff.PING -> {
                    batch.setColor(0.84f, 0.87f, 0.89f, a)
                    line(batch, x, y, x - p.vx * 0.02f, y - p.vy * 0.02f, 0.018f)
                }
                Puff.BLOOD -> {
                    batch.setColor(0.35f, 0.075f, 0.055f, a * 0.9f)
                    line(batch, x, y, x - p.vx * 0.035f, y - p.vy * 0.035f, p.size * 0.75f)
                }
                Puff.AURA -> ring(batch, x, y, p.size * (0.35f + 0.65f * q), 0.06f * a + 0.012f, if (p.tint == SiegeBoss.HEALER.ordinal) HEAL else CALL, a * 0.8f)
            }
        }
        batch.color = Color.WHITE
    }

    private fun fog(batch: Batch) {
        val drift = effects.now * 0.12f
        batch.setColor(1f, 1f, 1f, 0.8f)
        for (i in 0 until 9) soft(batch, pictures.fog, (i * 2.7f + drift * (1 + i % 3 * 0.4f)) % 13f - 2f, i * 3.1f % 12f, 0f, FOG_WIDE * 1.25f)
        batch.color = Color.WHITE
    }

    private fun selected(batch: Batch, run: SiegeRun, s: FieldSelection) {
        val tower = s.plot.tower
        val power = tower?.power ?: run.preview(s.kind, s.plot)
        val (x, y) = s.plot.x.toFloat() to s.plot.y.toFloat()
        batch.setColor(1f, 0.925f, 0.745f, 0.13f)
        dot(batch, x, y, power.range.toFloat())
        ring(batch, x, y, power.range.toFloat(), 0.045f, RANGE, 0.95f, dash = true)
        if (power.minRange > 0) ring(batch, x, y, power.minRange.toFloat(), 0.045f, LIFE, 0.9f)
        if (tower != null) return
        batch.setColor(1f, 1f, 1f, 0.72f)
        put(batch, pictures.base(s.kind), x, y)
        pictures.head(s.kind)?.let { put(batch, it, x, y, -0.7f) }
        batch.color = Color.WHITE
    }

    private fun numbers(batch: Batch) = effects.rising.forEach { r ->
        val q = (effects.now - r.born) / SiegeEffects.RISING_SEC
        val x = view.x(r.x)
        val y = view.y(r.y - q)
        if (r.text != null) {
            shade.set(0f, 0f, 0f, 0.8f * (1 - q))
            labels.text(batch, x + 2f, y - 2f, r.text, 60f, shade)
            shade.set(1f, 0.48f, 0.37f, 1 - q)
            labels.text(batch, x, y, r.text, 60f, shade)
        } else {
            batch.setColor(1f, 1f, 1f, 1 - q)
            labels.upArrow(batch, x, y)
            batch.color = Color.WHITE
        }
    }

    private val shade = Color()

    /** Where the player touched the field: the plot there, `null` = none. */
    fun plotAt(run: SiegeRun, x: Float, y: Float): SiegePlot? {
        val tx = view.tileX(x)
        val ty = view.tileY(y)
        return run.plots.minByOrNull { hypot(it.x - tx, it.y - ty) }?.takeIf { hypot(it.x - tx, it.y - ty) < 0.75f }
    }

    /** Whether the finger is on the wall. */
    fun isWall(y: Float): Boolean = view.tileY(y) > FIELD_H - 1 && abs(view.tileY(y)) < 99

    private companion object {
        const val DEGREES = 180f / PI.toFloat()

        /** Radius of the shape `disc` in pixels. */
        const val DISC_R = 48f
        const val FLAMES = 16

        /** Width in tiles of the soft pictures at size 1. */
        const val FIRE_WIDE = 0.6f
        const val SMOKE_WIDE = 0.9f
        const val FLASH_WIDE = 0.8f
        const val FOG_WIDE = 4f
        val SHADE = Color(0.1f, 0.1f, 0.08f, 1f)
        val GOLD = Color.valueOf("e8b24cff")
        val LIFE = Color.valueOf("e8644aff")
        val ARMOR = Color.valueOf("9cc3d6ff")
        val RADIO = Color.valueOf("ffd9a0ff")
        val AIM = Color.valueOf("ffd278ff")
        val RANGE = Color.valueOf("ffe2a0ff")
        val HEAL = Color.valueOf("a5dd6aff")
        val CALL = Color.valueOf("ff8a5eff")
        val FIN = Color.valueOf("3a3d3aff")
        val HULL = Color.valueOf("8d9682ff")
        val TIP = Color.valueOf("a33a2bff")
        val IRON = Color.valueOf("14171aff")
        val ZAP = Color.valueOf("78beff73")
        val ZAP_CORE = Color.valueOf("eaf7ffff")
        val TRACER = Color.valueOf("ffe9a8ff")
        val CRITICAL = Color.valueOf("ff9a5eff")
        val SHOT = Color.valueOf("fff4d2ff")
    }
}
