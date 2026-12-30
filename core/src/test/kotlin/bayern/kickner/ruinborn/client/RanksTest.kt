package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.FORMATION
import bayern.kickner.ruinborn.client.render.Paths
import bayern.kickner.ruinborn.client.render.Ranks
import bayern.kickner.ruinborn.client.render.Thing
import bayern.kickner.ruinborn.client.render.Yaw
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.world.Tile
import bayern.kickner.ruinborn.shared.world.WorldPlan
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Who of a march walks, fights, falls and comes home, and on which side of the target. */
class RanksTest {
    private fun march(id: Long, troops: Int, state: MarchState = MarchState.OUTBOUND) = MarchDto(id, id, MarchKind.ATTACK, state, 1, 1, 9, 9, 0, 1000, troops)

    @Test
    fun survivorsOfADefeatStandWhereNobodyLies() {
        val ranks = Ranks()
        ranks.update(listOf(march(1, 5_000)))
        assertEquals(0..3, ranks.of(march(1, 5_000)))
        // Before the way home is known everybody falls.
        assertEquals(4 to 4, ranks.battle(listOf(1), emptyList(), won = false))
        val home = march(1, 15, MarchState.RETURNING)
        ranks.update(listOf(home), setOf(1))
        assertEquals(4 to 3, ranks.battle(listOf(1), listOf(home), won = false))
        assertEquals(3..3, ranks.of(home))
        // The same again in the next picture.
        ranks.update(listOf(home), setOf(1))
        assertEquals(4 to 3, ranks.battle(listOf(1), listOf(home), won = false))
        assertEquals(3..3, ranks.of(home))
    }

    @Test
    fun oneFigureThatComesBackHasNotFallen() {
        val ranks = Ranks()
        ranks.update(listOf(march(1, 10)))
        val home = march(1, 3, MarchState.RETURNING)
        ranks.update(listOf(home), setOf(1))
        assertEquals(1 to 0, ranks.battle(listOf(1), listOf(home), won = false))
        assertEquals(0..0, ranks.of(home))
    }

    @Test
    fun whoeverHasWonWalksHomeTogether() {
        val ranks = Ranks()
        ranks.update(listOf(march(1, 300)))
        val home = march(1, 190, MarchState.RETURNING)
        ranks.update(listOf(home), setOf(1))
        assertEquals(3 to 0, ranks.battle(listOf(1), listOf(home), won = true))
        assertEquals(0..2, ranks.of(home))
        // Nothing is kept of marches that have arrived.
        ranks.update(emptyList())
        assertEquals(0..1, ranks.of(march(1, 190)))
    }

    /** The marches of a rally walk on the same spot at the same time. */
    @Test
    fun aRallyIsOneGroup() {
        val ranks = Ranks()
        val all = (1L..5L).map { march(it, 100) }
        ranks.update(all)
        assertEquals(listOf(0..4, IntRange.EMPTY), listOf(ranks.of(all[0]), ranks.of(all[3])))
        val home = all.map { it.copy(state = MarchState.RETURNING, toX = it.id.toInt()) }
        ranks.update(home, all.map { it.id }.toSet())
        assertEquals(5 to 0, ranks.battle(all.map { it.id }, home, won = true))
        assertEquals((0..4).toList(), home.flatMap { ranks.of(it) })
        // Twenty of them never ask for a place that does not exist.
        val many = (1L..20L).map { march(it, 3_000) }
        ranks.update(many)
        ranks.battle(many.map { it.id }, many.map { it.copy(state = MarchState.RETURNING) }, won = true)
        assertTrue(many.flatMap { ranks.of(it) }.all { it in FORMATION.indices })
    }

    @Test
    fun nobodyInTheFormationStandsOnSomebodyElse() = FORMATION.forEachIndexed { i, a ->
        FORMATION.drop(i + 1).forEach { b -> assertTrue(hypot(a.back - b.back, a.aside - b.aside) > 0.3f) }
    }

    /** Wherever zombies can stand, the attackers find a side that is not a house, a place or a yard. */
    @Test
    fun attackersStandOnOpenGround() {
        val paths = Paths({ _, _, _, _ -> 0f })
        var bad = 0
        var all = 0
        for (x in 3 until WorldPlan.size - 3) for (y in 3 until WorldPlan.size - 3) if (WorldPlan.at(x, y).monsters) for (h in 0 until 8) {
            val side = paths.side(x, y, h * 45f)
            val far = paths.distance(x, y)
            all++
            if (WorldPlan.at(floor(x + 0.5f + Yaw.x(side) * far).toInt(), floor(y + 0.5f + Yaw.y(side) * far).toInt()) in listOf(Tile.HOUSE, Tile.PLACE, Tile.OUTPOST)) bad++
        }
        assertTrue(all > 10_000 && bad == 0, "$bad von $all")
    }

    /** A tree on the direct way: they go round it. Without one they stay on it. */
    @Test
    fun attackersAvoidTrees() {
        val (x, y) = (5 until 95).flatMap { a -> (5 until 95).map { b -> a to b } }.first { (a, b) -> (-2..2).all { i -> (-2..2).all { j -> WorldPlan.at(a + i, b + j) == Tile.OPEN } } }
        assertEquals(0f, Paths({ _, _, _, _ -> 0f }).side(x, y, 0f))
        val side = Paths({ a, b, _, _ -> if (hypot(a - (x + 1.5f), b - (y + 0.5f)) < 0.3f) 1f else 0f }).side(x, y, 0f)
        assertTrue(side != 0f && hypot(x + 0.5f + Yaw.x(side) - (x + 1.5f), Yaw.y(side)) >= 0.3f)
    }

    /** Nobody walks through zombies or a base that stand beside the direct way, and nobody jumps or walks sideways while he goes round them. */
    @Test
    fun marchesWalkAroundWhateverStandsThere() {
        val things = listOf(Thing(20.5f, 10.9f, 1.2f), Thing(23.5f, 9.6f, 1.2f), Thing(30.5f, 10.5f, 1.4f), Thing(36.5f, 9.5f, 1.2f), Thing(36.5f, 11.6f, 1.2f))
        listOf(MarchState.OUTBOUND, MarchState.RETURNING).forEach { state ->
            val paths = Paths({ _, _, _, _ -> 0f }) { things }
            val m = MarchDto(1, 1, MarchKind.ATTACK, state, 10, 10, 45, 10, 0, 100_000, 100)
            var before = paths.of(m, 0)
            for (t in 100L..100_000L step 100) {
                val w = paths.of(m, t)
                things.forEach { assertTrue(hypot(w.x - it.x, w.y - it.y) > 0.8f, "$state bei ${w.x}/${w.y}") }
                val step = hypot(w.x - before.x, w.y - before.y)
                assertTrue(step < 0.08f, "$state springt um $step bei $t")
                if (step > 0.01f && t in 3_000..97_000) assertTrue(abs(Yaw.between(Yaw.of(w.x - before.x, w.y - before.y), w.yaw)) < 12f, "$state läuft seitwärts bei $t")
                before = w
            }
        }
    }

    /** Once somebody is on his way, nothing that appears later changes it. */
    @Test
    fun aWayInUseStaysTheSame() {
        var things = emptyList<Thing>()
        val paths = Paths({ _, _, _, _ -> 0f }) { things }
        val m = MarchDto(1, 1, MarchKind.ATTACK, MarchState.OUTBOUND, 10, 10, 40, 10, 0, 100_000, 100)
        val before = paths.of(m, 50_000)
        things = listOf(Thing(before.x, before.y, 1.2f))
        paths.keep(setOf(1L), setOf(40 to 10, 10 to 10))
        assertEquals(before.y, paths.of(m, 50_000).y)
        paths.keep(emptySet(), emptySet())
        assertTrue(abs(before.y - paths.of(m, 50_000).y) > 0.8f)
    }
}
