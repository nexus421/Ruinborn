package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.Dir
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/** A way through [points] (x and y in turns, in tiles) with round corners. */
class Way(points: List<Float>, radius: Float = CORNER) {
    // Points along the way. Between two of them it is straight, and the heading changes evenly.
    private val xs = ArrayList<Float>()
    private val ys = ArrayList<Float>()
    private val yaws = ArrayList<Float>()
    private val reached = ArrayList<Float>()

    val length: Float get() = reached.last()

    var x = 0f
        private set
    var y = 0f
        private set
    var yaw = 0f
        private set

    init {
        val p = points.chunked(2).fold(mutableListOf<List<Float>>()) { all, q -> all.apply { if (isEmpty() || hypot(q[0] - last()[0], q[1] - last()[1]) > 1e-4f) add(q) } }
        fun side(i: Int) = hypot(p[i + 1][0] - p[i][0], p[i + 1][1] - p[i][1])
        fun yaw(i: Int) = Yaw.of(p[i + 1][0] - p[i][0], p[i + 1][1] - p[i][1])
        if (p.size < 2) add(points[0], points[1], 0f)
        else {
            add(p[0][0], p[0][1], yaw(0))
            for (i in 1 until p.size - 1) corner(p[i][0], p[i][1], yaw(i - 1), yaw(i), min(side(i - 1), side(i)) * 0.49f, radius)
            add(p.last()[0], p.last()[1], yaws.last())
        }
        at(0f)
    }

    /** A piece of a circle that touches both sides at most [room] before and behind the corner. */
    private fun corner(cx: Float, cy: Float, from: Float, to: Float, room: Float, radius: Float) {
        val bend = Yaw.between(from, to)
        if (abs(bend) < 0.5f) return
        val half = tan(abs(bend).coerceAtMost(170f) / 2 * PI.toFloat() / 180f)
        val cut = min(radius * half, room)
        val r = cut / half
        val steps = ceil(abs(bend) / 7f).toInt()
        // The middle of the circle lies at a right angle to the start, on the inner side.
        val inner = if (bend > 0) 90f else -90f
        val sx = cx - Yaw.x(from) * cut
        val sy = cy - Yaw.y(from) * cut
        val mx = sx + Yaw.x(from + inner) * r
        val my = sy + Yaw.y(from + inner) * r
        for (k in 0..steps) {
            val yaw = from + bend * k / steps
            add(mx - Yaw.x(yaw + inner) * r, my - Yaw.y(yaw + inner) * r, yaws.last() + if (k == 0) Yaw.between(yaws.last(), from) else bend / steps)
        }
    }

    private fun add(px: Float, py: Float, heading: Float) {
        reached += if (xs.isEmpty()) 0f else reached.last() + hypot(px - xs.last(), py - ys.last())
        xs += px
        ys += py
        yaws += heading
    }

    /** Goes to the point [s] tiles behind the start. */
    fun at(s: Float) {
        var lo = 0
        var hi = xs.size - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) / 2
            if (reached[mid] <= s) lo = mid else hi = mid
        }
        val part = reached[hi] - reached[lo]
        val f = if (part > 0f) ((s - reached[lo]) / part).coerceIn(0f, 1f) else 0f
        x = xs[lo] + (xs[hi] - xs[lo]) * f
        y = ys[lo] + (ys[hi] - ys[lo]) * f
        yaw = Yaw.norm(yaws[lo] + (yaws[hi] - yaws[lo]) * f)
    }

    private companion object {
        /** Nobody turns on the spot at a corner. In tiles. */
        const val CORNER = 0.4f
    }
}

/**
 * Position of a person at a moment. Walks to the end of the path, waits, turns around and walks back. A jeep only drives in one direction.
 * Everything only depends on the time: after an hour in the background it goes on at the right place.
 */
class Walker(private val person: StagePerson) {
    private val way = Way(person.path)
    private val stands = person.path.size < 4 || person.speed <= 0f

    /** Everyone keeps to one side of the way, so people do not walk through each other. At the end they walk a half circle to the other side. */
    private val turnTime = if (stands) 0f else (PI.toFloat() * abs(person.side) / person.speed).coerceIn(TURN, PAUSE * 0.9f)

    /** Way of the feet while turning around: whoever turns on the spot takes two small steps. */
    private val turnWay = maxOf(PI.toFloat() * abs(person.side), SMALL_STEPS)

    var x = person.path[0]
        private set
    var y = person.path[1]
        private set
    var yaw = Dir.entries.firstOrNull { it.key == person.dir }?.let(Yaw::of) ?: 90f
        private set
    val dir: Dir get() = Yaw.dir(yaw)
    var moving = false
        private set
    var visible = true
        private set

    /** What is walked at the moment, the way or the half circle at its end: its length in tiles and how much of it is done. */
    private var part = 1f
    private var done = 0f

    fun update(time: Float) {
        if (stands) return
        val walk = way.length / person.speed
        if (person.oneWay) {
            val t = (time + person.offset) % (walk * ONE_WAY_BREAK)
            visible = t <= walk
            moving = true
            part = way.length
            done = (t / walk).coerceAtMost(1f)
            go(done * way.length, back = false)
            return
        }
        val round = walk + PAUSE
        val t = (time + person.offset) % (round * 2)
        val back = t >= round
        val since = t % round
        if (since < walk) {
            moving = true
            part = way.length
            done = since / walk
            go((if (back) 1f - done else done) * way.length, back)
        } else {
            part = turnWay
            done = ((since - round + turnTime) / turnTime).coerceIn(0f, 1f)
            moving = done > 0f
            go(if (back) 0f else way.length, back)
            if (moving) turnAround(done)
        }
    }

    private fun go(s: Float, back: Boolean) {
        way.at(s)
        yaw = if (back) Yaw.norm(way.yaw + 180f) else way.yaw
        x = way.x + Yaw.x(yaw + 90f) * person.side
        y = way.y + Yaw.y(yaw + 90f) * person.side
    }

    /** The part [turn] of the half circle at the end of the way. */
    private fun turnAround(turn: Float) {
        val a = PI.toFloat() * turn
        val ahead = yaw
        x = way.x + (Yaw.x(ahead + 90f) * cos(a) * person.side + Yaw.x(ahead) * sin(a) * abs(person.side))
        y = way.y + (Yaw.y(ahead + 90f) * cos(a) * person.side + Yaw.y(ahead) * sin(a) * abs(person.side))
        // Whoever turns on the spot starts and ends smoothly.
        val share = if (abs(person.side) < NARROW) smooth(turn) else turn
        yaw = Yaw.norm(ahead + (if (person.side > 0f) -180f else 180f) * share)
    }

    /**
     * Moment in the picture of walking, 0 to 1, for legs that get ahead about [stride] tiles with one round. Every way starts and ends with the
     * legs next to each other, so nobody jumps from a step into standing.
     */
    fun step(stride: Float): Float {
        val rounds = (part / stride).roundToInt().coerceAtLeast(1)
        return (LEGS_TOGETHER + done * rounds) % 1f
    }

    companion object {
        private const val PAUSE = 4f

        /** The next jeep comes after half the time the way takes. */
        private const val ONE_WAY_BREAK = 1.5f

        /** Shortest time for turning around in seconds. */
        private const val TURN = 1.1f
        private const val NARROW = 0.1f
        private const val SMALL_STEPS = 0.2f

        /** At this moment of `gait.walk` the legs pass each other. */
        const val LEGS_TOGETHER = 0.25f
    }
}
