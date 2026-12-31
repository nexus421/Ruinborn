package bayern.kickner.ruinborn.client.siege

import bayern.kickner.ruinborn.client.ui.DisplaySettings
import bayern.kickner.ruinborn.shared.siege.SiegeListener
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.Tower
import bayern.kickner.ruinborn.shared.siege.Zombie
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** What an effect looks like. */
enum class Puff { SMOKE, FLASH, WAVE, SPARK, PING, BLOOD, AURA }

/**
 * Something short that flies or fades. It only knows when and where it was born, everything else follows from the time since then (E-139). Places are in
 * tiles, times in seconds. [grow] = its size at the end against the one at the beginning.
 */
class Particle(val kind: Puff, val x: Float, val y: Float, val born: Float, val life: Float, val vx: Float = 0f, val vy: Float = 0f, val size: Float = 1f, val seed: Int = 0, val tint: Int = 0) {
    fun age(now: Float) = (now - born) / life
    fun x(now: Float) = x + vx * (now - born)
    fun y(now: Float) = y + vy * (now - born)
}

/** A line of fire or a discharge through [points] (x, y, x, y …). */
class Beam(val kind: Kind, val points: FloatArray, val born: Float, val life: Float, val seed: Int) {
    enum class Kind { MG, SNIPER, CRITICAL, ZAP }
}

/** Somebody who fell. */
class Fallen(val look: Zombie, val x: Float, val y: Float, val angle: Float, val born: Float, val burning: Boolean)

/** Blood or soot that stays on the ground and gets weaker. */
class Spot(val x: Float, val y: Float, val size: Float, val born: Float, val soot: Boolean, val seed: Int)

/** A number that rises, or an arrow without a [text]. */
class Rising(val text: String?, val x: Float, val y: Float, val born: Float)

/**
 * Everything one sees of a run besides its rules: muzzle flashes, blood, smoke, explosions. The run tells it what happens. In the saver mode there is
 * no smoke and nothing shakes, and without "Blut und Tote" neither blood nor fallen.
 */
class SiegeEffects(private val settings: DisplaySettings, private val random: Random = Random.Default) : SiegeListener {
    var now = 0f
        private set
    val particles = ArrayList<Particle>()
    val beams = ArrayList<Beam>()
    val fallen = ArrayList<Fallen>()
    val spots = ArrayDeque<Spot>()
    val rising = ArrayList<Rising>()

    /** When a tower fired last, by its plot. */
    private val firedAt = HashMap<Int, Float>()
    private var shookAt = -1f
    private var shock = 0f

    /** Only while the run is not paused. */
    fun update(delta: Float) {
        now += delta
        particles.removeAll { it.age(now) >= 1f }
        beams.removeAll { now - it.born >= it.life }
        fallen.removeAll { now - it.born >= FALLEN_SEC }
        rising.removeAll { now - it.born >= RISING_SEC }
        while (spots.isNotEmpty() && (spots.size > MOST_SPOTS || strength(spots.first()) < 0.05f)) spots.removeFirst()
    }

    fun clear() {
        listOf(particles, beams, fallen, spots, rising).forEach { it.clear() }
        firedAt.clear()
        shock = 0f
    }

    fun strength(s: Spot): Float = 0.91f.pow((now - s.born) / 2.5f)

    /** The tower jumps back a little with every shot, 0 to 1. */
    fun kick(plot: Int): Float = if (now - (firedAt[plot] ?: -1f) < KICK_SEC) 1f else 0f

    /** How far the picture is off right now, in units of the stage. */
    fun shakeX(): Float = shake(0)
    fun shakeY(): Float = shake(1)

    private fun shake(axis: Int): Float {
        val left = shock - (now - shookAt) * SHAKE_FADE
        return if (left <= 0f || settings.saver) 0f else left * sin((now + axis * 7.3f) * (61f + axis * 13f)) * 0.5f
    }

    private fun shakeBy(amount: Float) {
        shock = maxOf(shock - (now - shookAt) * SHAKE_FADE, amount)
        shookAt = now
    }

    private fun spread(n: Float) = (random.nextFloat() - 0.5f) * n

    private fun add(kind: Puff, x: Float, y: Float, life: Float, vx: Float = 0f, vy: Float = 0f, size: Float = 1f, tint: Int = 0) {
        if (kind == Puff.SMOKE && settings.saver || kind == Puff.BLOOD && settings.dead.not() || particles.size >= MOST_PARTICLES) return
        particles += Particle(kind, x, y, now, life, vx, vy, size, random.nextInt(1 shl 16), tint)
    }

    // ---------------------------------------------------------------- What happens in the run

    override fun onShot(tower: Tower, target: Zombie, strong: Boolean, weak: Boolean) {
        firedAt[tower.plot] = now
        val (x, y) = tower.x.toFloat() to tower.y.toFloat()
        val (tx, ty) = target.x.toFloat() to target.y.toFloat()
        val a = atan2(ty - y, tx - x)
        val hit = if (weak) Puff.PING else Puff.BLOOD
        if (tower.kind == SiegeTower.MG) {
            beams += Beam(Beam.Kind.MG, floatArrayOf(x + cos(a) * 0.5f, y + sin(a) * 0.5f, tx + spread(0.12f), ty + spread(0.12f)), now, 0.05f, 0)
            add(Puff.FLASH, x + cos(a) * 0.52f, y + sin(a) * 0.52f, 0.05f, size = 0.5f)
            val v = if (weak) -2f else 1.2f
            if (random.nextFloat() < 0.4f) add(hit, tx, ty, 0.3f, v * cos(a) + spread(if (weak) 3f else 1f), v * sin(a) + spread(if (weak) 3f else 1f), 0.05f)
        } else {
            beams += Beam(if (strong) Beam.Kind.CRITICAL else Beam.Kind.SNIPER, floatArrayOf(x + cos(a) * 0.55f, y + sin(a) * 0.55f, tx, ty), now, 0.16f, 0)
            add(Puff.FLASH, x + cos(a) * 0.6f, y + sin(a) * 0.6f, 0.09f, size = 0.8f)
            repeat(5) { add(hit, tx, ty, 0.4f, cos(a) * 2 + spread(1.6f), sin(a) * 2 + spread(1.6f), 0.06f) }
        }
    }

    override fun onDischarge(tower: Tower, hit: List<Zombie>) {
        firedAt[tower.plot] = now
        val points = FloatArray(2 + hit.size * 2)
        points[0] = tower.x.toFloat()
        points[1] = tower.y.toFloat()
        hit.forEachIndexed { i, z -> points[2 + i * 2] = z.x.toFloat(); points[3 + i * 2] = z.y.toFloat() }
        beams += Beam(Beam.Kind.ZAP, points, now, 0.17f, random.nextInt(1 shl 16))
    }

    override fun onBlast(x: Double, y: Double, radius: Double, source: SiegeTower?) {
        val (bx, by, r) = Triple(x.toFloat(), y.toFloat(), radius.toFloat())
        add(Puff.WAVE, bx, by, 0.32f, size = r)
        add(Puff.FLASH, bx, by, 0.13f, size = r * 2.4f * if (source == SiegeTower.FLAME) 0.7f else 1f)
        repeat(6) { add(Puff.SMOKE, bx + spread(r * 0.8f), by + spread(r * 0.8f), 0.7f + random.nextFloat() * 0.5f, spread(0.5f), -0.5f, r * 0.9f) }
        repeat(8) { add(Puff.SPARK, bx, by, 0.35f, spread(7f), spread(7f)) }
        // Where it hits again and again the ground does not get darker and darker.
        if (spots.none { it.soot && now - it.born < SOOT_SEC && hypot(it.x - bx, it.y - by) < r * 0.6f }) spots += Spot(bx, by, r * 0.8f, now, soot = true, seed = 0)
    }

    override fun onDeath(zombie: Zombie, burning: Boolean) {
        if (settings.dead.not()) return
        val (x, y) = zombie.x.toFloat() to zombie.y.toFloat()
        val big = zombie.boss != null
        fallen += Fallen(zombie, x, y, atan2(zombie.dy.toFloat(), zombie.dx.toFloat()) + spread(0.5f), now, burning)
        spots += Spot(x, y, if (big) 0.42f else 0.2f, now, soot = false, seed = random.nextInt(1 shl 16))
        repeat(4) { add(Puff.BLOOD, x, y, 0.35f, spread(3f), spread(3f), 0.06f) }
        if (big) {
            shakeBy(10f)
            repeat(20) { add(Puff.BLOOD, x, y, 0.7f, spread(5f), spread(5f), 0.12f) }
        }
    }

    override fun onLeak(zombie: Zombie, lives: Int) {
        shakeBy(5f + lives)
        rising += Rising("–$lives", zombie.x.toFloat(), 12.1f, now)
        repeat(6) { add(Puff.SMOKE, zombie.x.toFloat(), 12.5f, 0.7f, spread(1f), -0.6f, 0.8f) }
    }

    override fun onBossSkill(zombie: Zombie) = add(Puff.AURA, zombie.x.toFloat(), zombie.y.toFloat(), 0.7f, size = 2f, tint = zombie.boss!!.ordinal)

    // ---------------------------------------------------------------- What the player does

    /** Dust around a tower that was built or upgraded. */
    fun onWork(tower: Tower, upgraded: Boolean) {
        repeat(7) { add(Puff.SMOKE, tower.x + spread(0.6f), tower.y + spread(0.6f), 0.45f, spread(1f), spread(1f), 0.55f) }
        if (upgraded) rising += Rising(null, tower.x.toFloat(), tower.y - 0.4f, now)
    }

    companion object {
        const val FALLEN_SEC = 1.6f
        const val RISING_SEC = 1.1f
        private const val KICK_SEC = 0.13f
        private const val SHAKE_FADE = 22f
        private const val SOOT_SEC = 9f
        private const val MOST_PARTICLES = 320
        private const val MOST_SPOTS = 120
    }
}
