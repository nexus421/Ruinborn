package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.Loiter
import bayern.kickner.ruinborn.client.render.StagePerson
import bayern.kickner.ruinborn.client.render.Walker
import bayern.kickner.ruinborn.client.render.Way
import bayern.kickner.ruinborn.client.render.Yaw
import bayern.kickner.ruinborn.client.render.gfx.Dir
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** People and zombies move without a jump, whatever moment one looks at. */
class MotionTest {
    private val frame = 1 / 60f

    @Test
    fun anglesTakeTheShortWayRound() {
        assertEquals(20f, Yaw.between(350f, 10f), 1e-3f)
        assertEquals(-20f, Yaw.between(10f, 350f), 1e-3f)
        assertEquals(0f, Yaw.turn(350f, 10f, 0.5f), 1e-3f)
        assertEquals(listOf(0f, 90f, 180f, 270f), listOf(1f to 0f, 0f to 1f, -1f to 0f, 0f to -1f).map { (x, y) -> Yaw.of(x, y) })
        assertEquals(Dir.entries.toList(), Dir.entries.map { Yaw.dir(Yaw.of(it)) })
        assertEquals(listOf(0, 2, 4, 0, 15), listOf(5f, 45f, 95f, 355f, 340f).map { Yaw.heading(it) })
        assertEquals(listOf(0, 4, 0), listOf(44f, 46f, 316f).map { Yaw.heading(it, 4) })
    }

    @Test
    fun cornersAreRound() {
        val way = Way(listOf(0f, 0f, 3f, 0f, 3f, 3f))
        assertTrue(way.length < 6f && way.length > 5.6f, "${way.length}")
        var last = 0f
        for (i in 0..600) {
            way.at(way.length * i / 600)
            assertTrue(abs(Yaw.between(last, way.yaw)) < 2.5f, "Sprung von $last auf ${way.yaw}")
            assertTrue(way.x in -0.001f..3.001f && way.y in -0.001f..3.001f, "die Ecke wird innen genommen")
            last = way.yaw
        }
        assertEquals(90f, way.yaw, 1e-3f)
        assertEquals(3f to 3f, way.x to way.y)
    }

    /** Points that lie close together, as the painter makes them for a bent road, and two equal ones. */
    @Test
    fun denseAndDoubledPointsAreFine() {
        val points = (0..40).flatMap { i -> listOf(5 + 4 * Yaw.x(i * 4f), 5 + 4 * Yaw.y(i * 4f)) } + listOf(5 + 4 * Yaw.x(160f), 5 + 4 * Yaw.y(160f))
        val way = Way(points)
        for (i in 0..500) {
            way.at(way.length * i / 500)
            assertEquals(4f, hypot(way.x - 5, way.y - 5), 0.02f)
        }
    }

    private val people = listOf(
        StagePerson("settler", listOf(0f, 0f, 3f, 0f, 3f, 2f, 6f, 2f), speed = 0.31f, side = 0.2f),
        StagePerson("worker", listOf(0f, 0f, 0f, 4f, 2f, 4f), speed = 0.35f, side = -0.4f, offset = 13f),
        StagePerson("soldier", listOf(5f, 5f, 1f, 1f), speed = 0.2f),
        StagePerson("zombie", listOf(1f, 1f, 2.6f, 1.2f), speed = 0.14f, side = 0f, offset = 40f),
    )

    @Test
    fun nobodyJumpsOrSpins() = people.forEach { p ->
        val w = Walker(p)
        w.update(0f)
        var (x, y, yaw) = Triple(w.x, w.y, w.yaw)
        for (i in 1..(130 * 60)) {
            w.update(i * frame)
            // On the outer side of a corner the way is a little longer.
            assertTrue(hypot(w.x - x, w.y - y) < p.speed * frame * 2.1f + 1e-3f, "${p.unit} springt bei ${i * frame}: $x/$y nach ${w.x}/${w.y}")
            assertTrue(abs(Yaw.between(yaw, w.yaw)) < 300 * frame, "${p.unit} dreht sich zu schnell bei ${i * frame}: $yaw auf ${w.yaw}")
            x = w.x
            y = w.y
            yaw = w.yaw
        }
    }

    /** The legs move as far as the body, and nobody stops in the middle of a step. */
    @Test
    fun theStepFitsTheWay() = people.forEach { p ->
        val stride = 0.285f
        val w = Walker(p)
        w.update(0f)
        var steps = 0f
        var way = 0f
        var (x, y, step) = Triple(w.x, w.y, w.step(stride))
        for (i in 1..(120 * 60)) {
            val before = w.moving
            w.update(i * frame)
            val s = w.step(stride)
            if (before && w.moving) {
                val d = ((s - step) % 1f + 1f) % 1f
                assertTrue(d < 0.2f, "${p.unit}: der Schritt springt um $d")
                steps += d
                way += hypot(w.x - x, w.y - y)
            }
            if (before != w.moving) assertTrue(minOf(abs(step - 0.25f), abs(step - 0.75f)) < 0.05f, "${p.unit} bleibt mitten im Schritt stehen: $step")
            x = w.x
            y = w.y
            step = s
        }
        assertTrue(way / steps in stride * 0.75f..stride * 1.25f, "${p.unit}: ${way / steps} Kacheln je Runde statt $stride")
    }

    /** The app comes back after an hour, or skips a few pictures: only the time counts. */
    @Test
    fun onlyTheTimeCounts() = people.forEach { p ->
        val used = Walker(p)
        listOf(3f, 3_600.4f, 17f, 88.8f, 0f, 7_201f).forEach { t ->
            used.update(t)
            val fresh = Walker(p).apply { update(t) }
            assertEquals(listOf(fresh.x, fresh.y, fresh.yaw, fresh.step(0.2f)), listOf(used.x, used.y, used.yaw, used.step(0.2f)), "bei $t")
        }
    }

    @Test
    fun whoeverStandsAroundTurnsSmoothlyAndRestsInAMainHeading() = (1..40).forEach { seed ->
        var last = Loiter.yaw(seed, 0f)
        var rest = 0
        val seen = mutableSetOf<Int>()
        for (i in 1..(120 * 60)) {
            val yaw = Loiter.yaw(seed, i * frame)
            assertTrue(abs(Yaw.between(last, yaw)) < 200 * frame, "$seed springt von $last auf $yaw")
            if (Yaw.isHeading(yaw, 4)) { rest++; seen += Yaw.heading(yaw, 4) }
            last = yaw
        }
        assertTrue(rest > 60 * 60, "$seed steht nur ${rest / 60} von 120 s")
        assertTrue(seen.size >= 3, "$seed schaut nur nach $seen")
    }

    /** Before 0.5.0 every group of the map turned at the same moment. */
    @Test
    fun groupsDoNotTurnTogether() {
        val turning = (0 until 60 * 60).map { i -> (1..60).count { seed -> Yaw.isHeading(Loiter.yaw(seed, i * frame), 4).not() } }
        assertTrue(turning.max() < 25, "bis zu ${turning.max()} von 60 drehen sich gleichzeitig")
        assertTrue(turning.count { it > 0 } > turning.size * 0.9, "irgendwo bewegt sich immer jemand")
    }
}
