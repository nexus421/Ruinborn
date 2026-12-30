package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.world.Tile
import bayern.kickner.ruinborn.shared.world.WorldPlan
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.hypot

/** Place of the first figure of a march, where it looks, and the way it has walked. [home] = direction in which the others stand behind it. */
class OnTheWay(val x: Float, val y: Float, val yaw: Float, val home: Float, val walked: Float)

/** Something of the game that stands on the map: its middle and how far away from it a march passes, in tiles. */
class Thing(val x: Float, val y: Float, val room: Float)

/**
 * Where the figures of a march walk on the map. The server only knows the middle of two tiles. Nobody should walk through a group of zombies or out of
 * the roof of a base, so the way begins beside the base, makes a bow around whatever stands in between ([things]) and ends in front of the target, at
 * the place where the fight takes place and the way home begins.
 *
 * [inTheWay] tells how bad a point (x, y) is because of what stands there, other than the target on the tile (tx, ty): 0 = free, 1 = a tree or a car,
 * more = others would stand in each other.
 */
class Paths(private val inTheWay: (x: Float, y: Float, tx: Int, ty: Int) -> Float, private val things: () -> Collection<Thing> = { emptyList() }) {
    private val sides = HashMap<Int, Float>()
    private val bows = HashMap<Pair<Long, Boolean>, Bow>()

    /** Forgets everything but the ways of [marches] and the places in front of [targets]: what is in use never changes, so nobody jumps. */
    fun keep(marches: Set<Long>, targets: Set<Pair<Int, Int>>) {
        val tiles = targets.mapTo(HashSet()) { (x, y) -> tile(x, y) }
        sides.keys.retainAll { it / Yaw.HEADINGS in tiles }
        bows.keys.retainAll { it.first in marches }
    }

    private fun tile(tx: Int, ty: Int) = ty * 512 + tx

    /** Place in front of the tile (tx, ty) for somebody who comes from the direction [yaw]: the closest side with the most room. Returns that direction. */
    fun side(tx: Int, ty: Int, yaw: Float): Float {
        val outpost = WorldPlan.at(tx, ty) == Tile.OUTPOST
        // The zombies that guard an outpost stand in front of it, and behind a tall one nobody would see the fight.
        val wanted = if (outpost) Yaw.norm(FRONT + Yaw.between(FRONT, yaw).coerceIn(-32f, 32f)) else yaw
        return sides.getOrPut(tile(tx, ty) * Yaw.HEADINGS + Yaw.heading(wanted)) {
            Yaw.norm(wanted + TRIES.filter { outpost.not() || abs(it) < 60f }.minBy { crowded(tx, ty, wanted + it) + abs(it) / 45f })
        }
    }

    /** How much stands in the way on this side: where the attackers fight, where they fall, and behind the defenders, who fall away from them. */
    private fun crowded(tx: Int, ty: Int, side: Float): Float {
        fun at(far: Float, aside: Float, weight: Float): Float {
            val x = tx + 0.5f + Yaw.x(side) * far + Yaw.x(side + 90f) * aside
            val y = ty + 0.5f + Yaw.y(side) * far + Yaw.y(side + 90f) * aside
            val ground = when (WorldPlan.at(floor(x).toInt(), floor(y).toInt())) {
                Tile.OPEN, Tile.ROAD -> 0f
                // Behind something tall.
                Tile.HIDDEN_ROAD -> 1.5f
                Tile.HOUSE, Tile.PLACE, Tile.OUTPOST -> 3f
            }
            return weight * (ground + inTheWay(x, y, tx, ty))
        }
        val far = distance(tx, ty)
        val attackers = at(far, 0f, 5f) + at(far + 0.1f, 0.36f, 1f) + at(far + 0.1f, -0.36f, 1f) + at(far + 0.55f, 0f, 1f) + at(far + 0.55f, 0.5f, 0.5f) + at(far + 0.55f, -0.5f, 0.5f)
        return attackers + if (far > 1f) 0f else at(-0.3f, 0.55f, 1f) + at(-0.3f, -0.55f, 1f) + at(-0.75f, 0f, 1f) + at(-0.8f, 0.4f, 1f) + at(-0.8f, -0.4f, 1f)
    }

    /** Distance of the first figure from the middle of a target. */
    fun distance(tx: Int, ty: Int) = if (WorldPlan.at(tx, ty) == Tile.OUTPOST) 2.4f else 1f

    /**
     * Where the march is. After a fight it stays for a moment and catches up while it walks away: [since] = seconds since the fight began, `null`
     * without one. Whoever has come from somewhere else than he returns to ([origin], a rally) first walks around the target to his own side.
     */
    fun of(m: MarchDto, now: Long, since: Float? = null, origin: Pair<Int, Int>? = null): OnTheWay {
        val back = m.state == MarchState.RETURNING
        // [b] is the base, [t] the target.
        val (bx, by) = if (back) m.toX to m.toY else m.fromX to m.fromY
        val (tx, ty) = if (back) m.fromX to m.fromY else m.toX to m.toY
        val home = Yaw.of((bx - tx).toFloat(), (by - ty).toFloat())
        val own = side(tx, ty, home)
        val far = distance(tx, ty)
        val fought = origin?.takeIf { back && since != null }?.let { (x, y) -> side(tx, ty, Yaw.of((x - tx).toFloat(), (y - ty).toFloat())) } ?: own
        val arc = abs(Yaw.between(fought, own)) / Bow.DEGREES * far
        val round = if (since == null || arc < 0.01f) 1f else smooth((since - Battlefield.FIGHT) / (arc / AROUND).coerceAtLeast(0.8f))
        val side = Yaw.turn(fought, own, round)
        val ex = tx + 0.5f + Yaw.x(own) * far
        val ey = ty + 0.5f + Yaw.y(own) * far
        val sx = bx + 0.5f - Yaw.x(home) * BESIDE_BASE
        val sy = by + 0.5f - Yaw.y(home) * BESIDE_BASE
        val total = (m.arriveAt - m.departAt).coerceAtLeast(1)
        val start = if (back && since != null) smooth((since - Battlefield.FIGHT) / CATCH_UP) else 1f
        val f = ((now - m.departAt).toFloat() / total).coerceIn(0f, 1f) * start
        val part = if (back) 1f - f else f
        val length = hypot(ex - sx, ey - sy)
        val straight = Yaw.of(ex - sx, ey - sy)
        val bow = bows.getOrPut(m.id to back) { Bow.around(things().filterNot { t -> floor(t.x).toInt() to floor(t.y).toInt() in listOf(bx to by, tx to ty) }, sx, sy, straight, length) }
        val aside = bow.at(part * length)
        val out = Yaw.norm(straight + bow.turn(part * length))
        val behind = Yaw.norm(out + 180f)
        // In front of the target they stand in a line that faces it.
        val line = Yaw.turn(behind, side, smooth(1f - (1f - part) * length / 1.4f))
        val look = if (back) behind else out
        val turned = if (back && since != null) smooth((since - Battlefield.FIGHT) / 1.3f) else 1f
        // On the way around he looks along the circle.
        val along = if (Yaw.between(fought, own) > 0f) side + 90f else side - 90f
        val circling = smooth(round * 4f) * smooth((1f - round) * 4f) * smooth(arc)
        return OnTheWay(
            sx + (ex - sx) * part + Yaw.x(straight + 90f) * aside + (Yaw.x(side) - Yaw.x(own)) * far,
            sy + (ey - sy) * part + Yaw.y(straight + 90f) * aside + (Yaw.y(side) - Yaw.y(own)) * far,
            Yaw.turn(Yaw.turn(side + 180f, look, turned), along, circling), line, f * length + arc * round,
        )
    }

    /** How far a way of [length] tiles leaves the straight line, to the right of it: a soft bump beside everything that stands there. */
    private class Bow(private val places: FloatArray, private val bumps: FloatArray, private val length: Float) {
        fun at(s: Float): Float {
            var sum = 0f
            for (i in places.indices) sum += bumps[i] * smooth(1f - abs(s - places[i]) / LONG)
            return sum.coerceIn(-MOST, MOST) * smooth(s / 1.5f) * smooth((length - s) / 1.5f)
        }

        /** Degrees by which the way there is turned. */
        fun turn(s: Float): Float = if (places.isEmpty()) 0f else atan((at(s + 0.05f) - at(s - 0.05f)) / 0.1f) * DEGREES

        companion object {
            private const val LONG = 2.2f
            private const val MOST = 2.2f
            const val DEGREES = 57.29578f

            fun around(things: List<Thing>, sx: Float, sy: Float, yaw: Float, length: Float): Bow {
                val found = things.mapNotNull { t ->
                    val along = (t.x - sx) * Yaw.x(yaw) + (t.y - sy) * Yaw.y(yaw)
                    val aside = (t.x - sx) * Yaw.x(yaw + 90f) + (t.y - sy) * Yaw.y(yaw + 90f)
                    // On the side that is closer.
                    if (along < 0f || along > length || abs(aside) >= t.room) null else along to if (aside > 0f) aside - t.room else aside + t.room
                }
                return Bow(FloatArray(found.size) { found[it].first }, FloatArray(found.size) { found[it].second }, length)
            }
        }
    }

    companion object {
        /** Distance from the middle of a base at which its people appear. */
        const val BESIDE_BASE = 0.72f

        /** So long whoever has fought walks a little faster, in seconds. */
        private const val CATCH_UP = 5f

        /** Tiles per second around the target. */
        private const val AROUND = 0.9f
        private const val FRONT = 45f
        private val TRIES = listOf(0f, 22.5f, -22.5f, 45f, -45f, 67.5f, -67.5f, 90f, -90f, 120f, -120f, 150f, -150f, 180f)
    }
}
