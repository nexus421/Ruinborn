package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.UnitAction
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Place of a guard on a tower or above the gate, [z] units above the ground, [out] = where he looks when nothing happens. Behind a window he is not
 * [seen], only his shots.
 */
class Post(val x: Float, val y: Float, val z: Float, val out: Float, val depth: Float = x + y, val seen: Boolean = true)

/** A stray zombie at a moment. [fade] 1 = there, 0 = gone. [time] = since its action began. */
class Stray(val x: Float, val y: Float, val yaw: Float, val action: UnitAction, val time: Float, val step: Float, val fade: Float)

/** A guard at a moment. ([x], [y]) = where he aims on the ground. */
class Guard(val yaw: Float, val aiming: Boolean, val firing: Boolean, val x: Float = 0f, val y: Float = 0f)

/**
 * Zombies stray around the base. Now and then one of them comes close to a guard: he turns to it, fires, it falls, lies there for a while and is
 * gone. Later another one comes out of the fog. Everything only depends on the time.
 */
class Watch(private val posts: List<Post>, zombies: List<StagePerson>) {
    /** [guard] = who shoots at it, -1 = nobody. The zombies of a guard take turns, [turn] = its part of the round. */
    private class Zombie(p: StagePerson, private val seed: Int, val guard: Int, private val turn: Float) {
        val walker = Walker(p.copy(offset = 0f))

        /** From coming out of the fog until the next one comes. */
        private val round = ROUND + 50f * chance(guard + 1, 1)

        private fun number(time: Float) = floor(time / round + turn).toInt()
        fun since(time: Float): Float = (time / round + turn - number(time)) * round

        /** Moment in the round at which it is hit, every time a little different. */
        private fun hit(time: Float): Float = round - LIE - AWAY - 5f * chance(seed, number(time))

        /** Seconds until the shot, negative after it. */
        fun untilHit(time: Float): Float = hit(time) - since(time)

        /** Moves the [walker] to where it is at [time]. Whoever was hit stays there. */
        fun goThere(time: Float) = walker.update(since(time).coerceAtMost(hit(time)))

        fun at(time: Float): Stray? {
            if (guard < 0) {
                walker.update(time + seed * 7f)
                return stray(time, 1f)
            }
            goThere(time)
            val dead = -untilHit(time)
            if (dead < 0f) return stray(time, smooth(since(time) / COME))
            val fade = 1f - smooth((dead - LIE + FADE) / FADE)
            return if (fade > 0f) Stray(walker.x, walker.y, walker.yaw, UnitAction.DIE, dead, 0f, fade) else null
        }

        private fun stray(time: Float, fade: Float) =
            Stray(walker.x, walker.y, walker.yaw, if (walker.moving) UnitAction.WALK else UnitAction.IDLE, time, walker.step(UnitSprite.ZOMBIE.stride), fade)
    }

    private val strays: List<Zombie> = zombies.mapIndexed { i, p ->
        fun far(g: Int) = hypot(posts[g].x - p.path[0], posts[g].y - p.path[1])
        Triple(i, p, posts.indices.minByOrNull(::far)?.takeIf { far(it) < RANGE } ?: -1)
    }.let { all ->
        val turns = all.filter { it.third >= 0 }.groupBy { it.third }
        all.map { (i, p, nearest) ->
            val place = turns[nearest]?.indexOfFirst { it.first == i } ?: -1
            // With too many of them the guard would never rest.
            if (place in 0 until MOST) Zombie(p, i * 13 + 5, nearest, place / turns.getValue(nearest).size.coerceAtMost(MOST).toFloat() + chance(nearest, 9)) else Zombie(p, i * 13 + 5, -1, 0f)
        }
    }

    fun strays(time: Float): List<Stray> = strays.mapNotNull { it.at(time) }

    /** The zombie the guard [i] is busy with around [time], and the seconds until he hits it: from [before] seconds before until [after] seconds after that. */
    private fun target(i: Int, time: Float, before: Float, after: Float): Pair<Zombie, Float>? =
        strays.filter { it.guard == i }.map { it to it.untilHit(time) }.filter { it.second in -after..before }.minByOrNull { abs(it.second) }

    /** Where the guard [i] aims on the ground at [time], as (x, y) in tiles. At night the searchlight goes there. */
    fun light(i: Int, time: Float): Pair<Float, Float> {
        val p = posts[i]
        // Without a target the light wanders over the ground in front of the tower.
        val yaw = p.out + 46f * sin(time * 0.21f + i * 1.7f)
        val far = 3.1f + 0.7f * sin(time * 0.33f + i * 2.9f)
        val x = p.x + Yaw.x(yaw) * far
        val y = p.y + Yaw.y(yaw) * far
        val (z, left) = target(i, time, FOLLOW, LEAVE) ?: return x to y
        val s = z.at(time) ?: return x to y
        val share = smooth((FOLLOW - left) / 4f) * smooth((left + LEAVE) / 4f)
        return x + (s.x - x) * share to y + (s.y - y) * share
    }

    fun guard(i: Int, time: Float): Guard {
        val p = posts[i]
        val rest = Guard(p.out, aiming = false, firing = false)
        val (z, left) = target(i, time, AIM, LOWER) ?: return rest
        z.goThere(time)
        val to = Yaw.of(z.walker.x - p.x, z.walker.y - p.y)
        // He turns before he fires, stays for a moment and turns back.
        val share = smooth((AIM - left) / (AIM - 0.7f)) * smooth((left + LOWER) / 0.9f)
        return Guard(Yaw.turn(p.out, to, share), aiming = share > 0.05f, firing = left in -0.05f..FIRE, x = z.walker.x, y = z.walker.y)
    }

    companion object {
        /** So far a guard shoots, in tiles. */
        const val RANGE = 6.5f

        /** Shortest time until the next zombie comes to the same place, and how many of them a guard looks after. */
        private const val ROUND = 90f
        private const val MOST = 4
        private const val COME = 2.5f
        const val LIE = 11f
        private const val FADE = 2.5f
        private const val AWAY = 9f

        /** Seconds before the hit: the light follows it, he takes aim, he fires. And after it: he lowers his weapon, the light goes on. */
        private const val FOLLOW = 9f
        private const val LEAVE = 6f
        private const val AIM = 2.2f
        private const val FIRE = 0.75f
        private const val LOWER = 2.4f
    }
}
