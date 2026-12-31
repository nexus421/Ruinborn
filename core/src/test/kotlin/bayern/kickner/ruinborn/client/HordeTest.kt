package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.Horde
import bayern.kickner.ruinborn.client.render.Waiter
import bayern.kickner.ruinborn.client.render.Yaw
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.siege.SiegeTheme
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The crowd before the gate during an alarm (concept section 12): dense and without any order, but nobody stands in somebody else. */
class HordeTest {
    private val gateX = 11.5f
    private val gateY = 20f
    private val plans = BalanceCodec.default.siege.alarm.list
    private fun horde(seed: Int, theme: SiegeTheme = SiegeTheme.FOG) = Horde.of(seed, theme, gateX, gateY)
    private val all: List<List<Waiter>> = plans.map { horde(it.seed, it.theme) }
    private fun each(check: (Waiter) -> Unit) = all.forEach { h -> h.forEach(check) }

    @Test
    fun aRealCrowd() = all.forEach { h -> assertTrue(h.size in 34..42, "${h.size}") }

    @Test
    fun theSameAlarmLooksTheSame() {
        fun List<Waiter>.places() = map { Triple(it.x, it.y, it.unit) }
        assertEquals(horde(4711).places(), horde(4711).places())
        assertEquals(plans.size, all.map { it.places() }.toSet().size, "jeder Alarm hat seine eigene Anordnung")
        assertNotEquals(horde(1).first().x, horde(2).first().x)
    }

    @Test
    fun nobodyStandsInTheWall() = each { assertTrue(it.y >= gateY + 0.5f, "${it.y}") }

    /** On the display: shoulder to shoulder, but of everybody one sees something. */
    @Test
    fun nobodyHidesSomebodyElse() = all.forEach { h ->
        h.forEachIndexed { i, a ->
            h.drop(i + 1).forEach { b ->
                val dx = abs(Iso.screenX(a.x, a.y) - Iso.screenX(b.x, b.y))
                val dy = abs(Iso.screenY(a.x, a.y) - Iso.screenY(b.x, b.y))
                assertTrue(hypot(dx / 17f, dy / 11f) >= 0.99f, "$dx / $dy")
            }
        }
    }

    @Test
    fun everybodyLooksRoughlyAtTheGate() {
        each { assertTrue(abs(Yaw.between(it.yaw, Yaw.of(gateX - it.x, gateY - it.y))) <= 30f) }
        // Roughly: a troop would all look the same way.
        all.forEach { h -> assertTrue(h.map { Yaw.between(it.yaw, Yaw.of(gateX - it.x, gateY - it.y)) }.let { d -> d.max() - d.min() } > 25f) }
    }

    @Test
    fun theFirstOnesHammerAgainstTheGate() = all.forEach { h ->
        val front = h.filter { it.y < gateY + 1.2f }
        assertTrue(front.count { it.hammers } >= front.size / 3 && front.size >= 5, "${front.count { it.hammers }} von ${front.size}")
        assertTrue(h.filter { it.hammers }.all { it.y < gateY + 1.2f }, "hinten gibt es nichts zu hämmern")
    }

    /** Most of them press against the gate, and some come late. */
    @Test
    fun theCrowdThinsOut() = all.forEach { h ->
        val near = h.count { it.y < gateY + 2.1f }
        val far = h.count { it.y > gateY + 3.3f }
        assertTrue(near > h.size / 2, "$near von ${h.size} am Tor")
        assertTrue(far in 1..8, "$far Nachzügler")
        assertTrue(h.all { abs(it.x - gateX) < 3.2f && it.y < gateY + 6f })
    }

    /** No rows and no columns: whoever stands in a grid shares lines with many others. */
    @Test
    fun noGrid() = all.forEach { h ->
        fun rows(of: (Waiter) -> Float) = h.maxOf { a -> h.count { abs(of(it) - of(a)) < 0.02f } }
        assertTrue(rows { it.x } <= 5 && rows { it.y } <= 7, "${rows { it.x }} und ${rows { it.y }} in einer Linie")
        val gaps = h.map { a -> h.filter { it !== a }.minOf { hypot(it.x - a.x, it.y - a.y) } }
        assertTrue(gaps.max() > gaps.min() * 1.8f, "überall gleich weit auseinander")
    }

    /** What waits before the gate is what comes in the minigame. */
    @Test
    fun theKindOfTheAlarmShows() {
        fun share(t: SiegeTheme, u: UnitSprite) = plans.filter { it.theme == t }.map { horde(it.seed, t) }.let { list -> list.sumOf { h -> h.count { it.unit == u } } / list.sumOf { it.size }.toFloat() }
        assertTrue(share(SiegeTheme.PACK, UnitSprite.BITER) > 0.45f)
        assertTrue(share(SiegeTheme.TANK, UnitSprite.ARMORED) > 0.35f)
        assertTrue(share(SiegeTheme.TWINS, UnitSprite.BASHER) > share(SiegeTheme.FOG, UnitSprite.BASHER))
        assertTrue(SiegeTheme.entries.all { share(it, UnitSprite.ZOMBIE) > 0.2f })
    }
}
