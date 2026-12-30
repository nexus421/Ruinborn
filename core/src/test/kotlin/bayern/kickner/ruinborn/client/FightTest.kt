package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.Battlefield
import bayern.kickner.ruinborn.client.render.Yaw
import bayern.kickner.ruinborn.client.render.figuresOf
import bayern.kickner.ruinborn.client.render.gfx.UnitAction
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import bayern.kickner.ruinborn.client.render.zombieGroup
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A battle on the map as a scene: who fights, who falls, what stays behind and for how long. */
class FightTest {
    private fun field(yaw: Float, level: Int = 30, soldiers: Int = 4, won: Boolean = true, seed: Int = 5) = Battlefield(
        10.5f, 10.5f, 10.5f + Yaw.x(yaw), 10.5f + Yaw.y(yaw), yaw, UnitSprite.SOLDIER, soldiers, zombieGroup(level), if (won) 0 else soldiers, won, seed,
    )

    private val all = (0 until 16).flatMap { h -> listOf(1, 8, 17, 30).flatMap { l -> listOf(true, false).map { won -> field(h * 22.5f, l, won = won, seed = h * 31 + l) } } }

    @Test
    fun theLosersFallTheWinnersDoNot() {
        val won = field(0f).fighters(3.95f, dead = true)
        assertEquals(4 to 3, won.count { it.action == UnitAction.ATTACK } to won.count { it.action == UnitAction.DIE })
        assertTrue(won.filter { it.action == UnitAction.DIE }.none { it.unit == UnitSprite.SOLDIER })
        val lost = field(0f, won = false).fighters(3.95f, dead = true)
        assertEquals(setOf(UnitSprite.SOLDIER), lost.filter { it.action == UnitAction.DIE }.map { it.unit }.toSet())
        assertEquals(3, lost.count { it.action == UnitAction.ATTACK })
        // At the beginning everybody stands.
        assertTrue(all.all { f -> f.fighters(0.5f, dead = true).all { it.action == UnitAction.ATTACK } })
    }

    @Test
    fun theFallenLieForAWhileAndDisappear() = all.forEach { f ->
        val lying = f.fighters(8f, dead = true)
        assertTrue(lying.isNotEmpty() && lying.all { it.action == UnitAction.DIE && it.fade == 1f && it.time > 1f })
        assertTrue(f.fighters(11.5f, dead = true).all { it.fade in 0f..0.5f })
        assertEquals(0, f.fighters(Battlefield.LIE_UNTIL + 0.1f, dead = true).size)
        assertEquals(lying.size, f.stains(8f).size)
        assertTrue(f.stains(13f).isNotEmpty() && f.stains(Battlefield.STAIN_UNTIL + 0.1f).isEmpty())
        // The stain spreads below whoever lies there.
        f.stains(8f).zip(lying).forEach { (s, z) -> assertTrue(hypot(s.x - z.x, s.y - z.y) < 0.25f) }
    }

    /** Setting "Blut und Tote" off: they fall and are gone. */
    @Test
    fun withoutTheDeadNothingLiesAround() = all.forEach { f -> assertEquals(0, f.fighters(Battlefield.FIGHT + 1.2f, dead = false).size) }

    @Test
    fun nobodyJumps() = all.forEach { f ->
        val dt = 1 / 60f
        var before = f.fighters(0f, dead = true)
        for (i in 1..(12 * 60)) {
            val now = f.fighters(i * dt, dead = true)
            if (now.size == before.size) now.zip(before).forEach { (a, b) ->
                assertEquals(b.unit, a.unit)
                assertTrue(hypot(a.x - b.x, a.y - b.y) < 0.02f, "${a.unit} springt bei ${i * dt}")
            }
            before = now
        }
    }

    @Test
    fun nobodyStandsOrLiesOnSomebodyElse() = all.forEach { f ->
        listOf(0.5f, 2.5f, 3.9f, 6f).forEach { t ->
            val l = f.fighters(t, dead = true)
            l.forEachIndexed { i, a -> l.drop(i + 1).forEach { b -> assertTrue(hypot(a.x - b.x, a.y - b.y) > 0.24f, "bei $t: ${a.unit} und ${b.unit} im Abstand ${hypot(a.x - b.x, a.y - b.y)}") } }
        }
    }

    @Test
    fun smokeRisesAndIsGoneAfterAMinute() {
        assertEquals(0f, Battlefield.smoke(0f))
        assertEquals(1f, Battlefield.smoke(20f), 0.01f)
        assertEquals(0f, Battlefield.smoke(Battlefield.SMOKE_UNTIL))
    }

    @Test
    fun moreTroopsAreMoreFigures() = assertEquals(listOf(1, 1, 2, 3, 4, 4), listOf(1, 20, 21, 201, 2_001, 900_000).map(::figuresOf))
}
