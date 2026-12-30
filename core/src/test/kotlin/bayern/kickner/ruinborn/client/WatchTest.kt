package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.Bird
import bayern.kickner.ruinborn.client.render.Flock
import bayern.kickner.ruinborn.client.render.Gate
import bayern.kickner.ruinborn.client.render.Passer
import bayern.kickner.ruinborn.client.render.Post
import bayern.kickner.ruinborn.client.render.Puffs
import bayern.kickner.ruinborn.client.render.Smoke
import bayern.kickner.ruinborn.client.render.StagePerson
import bayern.kickner.ruinborn.client.render.Watch
import bayern.kickner.ruinborn.client.render.Yaw
import bayern.kickner.ruinborn.client.render.gfx.UnitAction
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Gate, guards, smoke and birds at every moment: nothing jumps, nobody is hit by a leaf, whoever is shot at is really there. */
class WatchTest {
    private val frame = 1 / 60f

    // ---------------------------------------------------------------- Gate

    @Test
    fun theGateIsClosedUntilSomebodyComes() {
        assertEquals(0f, Gate.open(emptyList()))
        assertEquals(0f, Gate.open(listOf(Passer(6f, 0.95f, 0.3f), Passer(-4f, 0.3f, 0.1f))))
        listOf(0.3f, 0f, -0.3f).forEach { assertEquals(1f, Gate.open(listOf(Passer(it, 0.95f, 0.3f))), "die Durchfahrt ist frei bei $it") }
        // One goes in, one goes out: it stays open for both.
        assertEquals(1f, Gate.open(listOf(Passer(9f, 0.95f, 0.3f), Passer(0.1f, 0.3f, 0.1f))))
    }

    @Test
    fun theLeavesHitNobody() = listOf(0.95f to 0.3f, 0.31f to 0.1f, 0.2f to 0.1f).forEach { (speed, half) ->
        listOf(1f, -1f).forEach { direction ->
            var last = 0f
            for (i in 0..(20 / speed * 60).toInt()) {
                // From the yard to the outside or the other way round. y = 0 is the gate, the yard lies at y < 0.
                val y = (-10 + speed * i * frame) * direction
                val inside = y < 0
                val open = Gate.open(listOf(Passer(if (inside) -y else -y, speed, half)))
                assertTrue(abs(open - last) < 0.03f, "das Tor springt")
                last = open
                val a = open * PI.toFloat() / 2
                for (side in listOf(-1f, 1f)) for (k in 0..10) {
                    // A leaf is one tile long and turns into the yard.
                    val lx = side * (1.02f - k / 10f * cos(a))
                    val ly = -k / 10f * sin(a)
                    for (body in listOf(-half, 0f, half)) assertTrue(hypot(lx - 0.2f, ly - (y + body)) > 0.16f || abs(ly - y) > half + 0.05f, "der Flügel trifft jemanden bei $y")
                }
            }
        }
    }

    // ---------------------------------------------------------------- Guards

    private val posts = listOf(Post(0f, 0f, 90f, 180f), Post(13f, 0f, 90f, 0f), Post(19f, 20f, 90f, 90f), Post(7f, 20f, 90f, 90f), Post(3f, 17f, 90f, 90f), Post(0f, 13f, 90f, 180f), Post(19f, 5f, 90f, 0f))
    private val zombies = (0 until 15).map { i ->
        val a = i * 24f
        val x = 10 + 13 * Yaw.x(a)
        val y = 10 + 13 * Yaw.y(a)
        StagePerson("zombie", listOf(x, y, x + 1.6f * Yaw.x(a + 80), y + 1.6f * Yaw.y(a + 80)), speed = 0.14f)
    }
    private val watch = Watch(posts, zombies)

    @Test
    fun aGuardAimsAtTheZombieThatFalls() {
        var shots = 0
        val falling = mutableSetOf<String>()
        for (i in 0 until 600 * 20) {
            val t = i / 20f
            val hit = watch.strays(t).filter { it.action == UnitAction.DIE && it.time < 0.05f }
            hit.forEach { z ->
                // The same zombie falls again in a later round.
                if (falling.add("${z.x}/${z.y} ${((t - z.time) / 10).toInt()}")) shots++
                val aim = posts.indices.filter { watch.guard(it, t).let { g -> g.aiming && g.firing } }
                assertTrue(aim.any { p -> abs(Yaw.between(watch.guard(p, t).yaw, Yaw.of(z.x - posts[p].x, z.y - posts[p].y))) < 4f }, "niemand schießt auf den Zombie bei ${z.x}/${z.y}")
            }
        }
        assertTrue(shots in 25..90, "$shots Treffer in zehn Minuten")
    }

    @Test
    fun guardsAndZombiesMoveWithoutAJump() {
        val yaws = posts.map { it.out }.toFloatArray()
        val lights = posts.indices.map { watch.light(it, 0f) }.toMutableList()
        var before = watch.strays(0f)
        for (i in 1..(240 * 60)) {
            val t = i * frame
            posts.indices.forEach { p ->
                val g = watch.guard(p, t)
                assertTrue(abs(Yaw.between(yaws[p], g.yaw)) < 330 * frame, "Wache $p dreht sich bei $t von ${yaws[p]} auf ${g.yaw}")
                yaws[p] = g.yaw
                val l = watch.light(p, t)
                assertTrue(hypot(l.first - lights[p].first, l.second - lights[p].second) < 0.12f, "der Lichtkegel $p springt bei $t")
                lights[p] = l
            }
            val now = watch.strays(t)
            if (now.size == before.size) now.zip(before).forEach { (a, b) -> if (a.fade > 0.02f && b.fade > 0.02f) assertTrue(hypot(a.x - b.x, a.y - b.y) < 0.02f, "ein Zombie springt bei $t") }
            before = now
        }
    }

    @Test
    fun nobodyIsShotOutOfRange() {
        val far = Watch(listOf(Post(100f, 100f, 90f, 0f)), zombies)
        for (t in 0..1_200) {
            assertEquals(zombies.size, far.strays(t.toFloat()).size)
            assertTrue(far.strays(t.toFloat()).none { it.action == UnitAction.DIE } && far.guard(0, t.toFloat()).aiming.not())
        }
        assertEquals(zombies.size, Watch(emptyList(), zombies).strays(5f).size, "ein Lager ohne Türme")
    }

    // ---------------------------------------------------------------- Smoke and birds

    @Test
    fun puffsAppearAndDisappearSoftly() = Smoke.entries.forEach { smoke ->
        for (i in 0..600) {
            var n = 0
            Puffs.each(smoke, 7, 1_000f + i * 0.05f) { x, y, size, alpha, _, kind ->
                n++
                assertTrue(alpha in 0f..smoke.alpha && size in smoke.from..smoke.to && kind in 0 until Puffs.KINDS)
                assertTrue(y in -1f..smoke.rise * 1.05f && x > -smoke.to && x < smoke.drift + smoke.to, "$smoke: $x/$y")
                // At both ends of its life nobody sees it.
                if (size < smoke.from + 0.2f) assertTrue(alpha < smoke.alpha * 0.2f)
            }
            assertTrue(n in 1..smoke.count)
        }
    }

    @Test
    fun crowsFlyUpInFrontOfAMarch() {
        val flock = Flock(20f, 20f, 3)
        val sitting = (0..400).map { flock.birds(it / 4f, 50f) }
        assertTrue(sitting.any { l -> l.all { it.flap == null && it.height == 0f } } && sitting.any { l -> l.all { it.height > 40f } }, "mal sitzen sie, mal fliegen sie")
        assertTrue((0..400).all { t -> flock.birds(t / 4f, 0.3f).all { it.height > 40f } }, "vor einem Marsch fliegen alle auf")
        var before: List<Bird> = flock.birds(0f, 9f)
        for (i in 1..6_000) {
            val now = flock.birds(i * frame, 9f - i * frame * 0.1f)
            now.zip(before).forEach { (a, b) -> assertTrue(hypot(a.x - b.x, a.y - b.y) < 0.06f && abs(a.height - b.height) < 1.6f, "eine Krähe springt bei ${i * frame}") }
            before = now
        }
    }
}
