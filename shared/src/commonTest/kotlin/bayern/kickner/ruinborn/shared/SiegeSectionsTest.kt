package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeMove
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.replay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The seed of a run comes in sections, so that nobody can compute beforehand what is going to happen. */
class SiegeSectionsTest {
    private val b = BalanceCodec.default.siege

    private fun run(vararg seeds: Int, first: Int = 7, start: Int = 0) = SiegeRun(b, SiegeConfig(first, 100, start = start, seeds = seeds.toList()))

    /** Builds whatever there is scrap for and plays on until [waves] are held, or until the next section is missing. */
    private fun SiegeRun.hold(waves: Int): SiegeRun {
        while (held < waves && end == null) {
            if (offer != null) {
                if (act(SiegeMove.Pick(0)).not()) return this
                continue
            }
            if (wave == 0) act(SiegeMove.Call)
            step()
            if (step % 30 != 0) continue
            val free = plots.firstOrNull { it.tower == null }
            if (free != null) act(SiegeMove.Build(free.index, if (free.index % 2 == 0) SiegeTower.MG else SiegeTower.SNIPER))
            else act(SiegeMove.Upgrade(step / 30 % plots.size, 3))
        }
        assertTrue(held >= waves, "Welle $wave, gehalten $held, Ende $end")
        return this
    }

    @Test
    fun withoutTheNextSeedTheFindHasToWait() {
        val r = run()
        r.hold(5)
        val offer = r.offer!!
        assertTrue(r.waitsForSeed)
        val before = r.digest() to r.moves.size
        repeat(3) { assertFalse(r.act(SiegeMove.Pick(it))) }
        r.step()
        assertEquals(before, r.digest() to r.moves.size, "nichts bewegt sich, bis die Verbindung wieder da ist")
        assertEquals(offer, r.offer)

        r.learn(listOf(11))
        assertFalse(r.waitsForSeed)
        assertTrue(r.act(SiegeMove.Pick(1)))
        assertEquals(offer[1], r.finds.single())
        assertEquals(run(11).hold(5).also { it.act(SiegeMove.Pick(1)) }.hold(10).digest(), r.hold(10).digest(), "das Warten ändert nichts am Lauf")
    }

    /** The phone learns the seeds one after the other, the server knows them all when it plays the run again. */
    @Test
    fun itDoesNotMatterWhenTheSeedsArrive() {
        val seeds = listOf(11, 12, 13)
        val phone = run(11)
        phone.hold(3).learn(seeds.take(2))
        phone.hold(12).learn(seeds)
        phone.hold(18)
        val server = replay(b, SiegeConfig(7, 100, seeds = seeds), phone.moves, phone.step)
        assertTrue(server.clean)
        assertEquals(phone.digest(), server.run.digest())
        assertEquals(server.run.config, phone.config)
    }

    /** Up to the find everything is the same, afterwards nobody could have known. */
    @Test
    fun whatComesNextDependsOnTheNextSeed() {
        val (one, two, again) = listOf(run(11), run(12), run(11)).map { it.hold(5) }
        assertEquals(one.digest(), two.digest())
        assertEquals(one.offer, two.offer)
        listOf(one, two, again).forEach { it.hold(9) }
        assertEquals(one.digest(), again.digest())
        assertNotEquals(one.digest(), two.digest())
        val (a, b) = listOf(11, 12).map { s -> run(s, s + 1, s + 2, s + 3).let { r -> (6..25).map { w -> r.waveInfo(w).units } } }
        assertNotEquals(a, b)
    }

    @Test
    fun nobodySeesFartherThanTheKnownSections() {
        val r = run(11)
        assertEquals((1..10).toList(), (1..60).filter { r.knows(it) })
        assertFails { r.waveInfo(11) }
        r.learn(listOf(11, 12))
        assertTrue(r.knows(15) && r.knows(16).not())
        assertEquals(listOf(11, 12), r.config.seeds)
        r.learn(listOf(11))
        assertEquals(listOf(11, 12), r.config.seeds, "eine ältere Antwort nimmt nichts weg")
        val whole = SiegeRun(b, SiegeConfig(7, 100))
        assertTrue(whole.knows(500), "mit einem einzigen Startwert ist alles bekannt")
        whole.learn(listOf(11))
        assertEquals(null, whole.config.seeds)
    }

    /** The three special waves of a block of ten lie in two sections and still have to be different ones, once all kinds are there. */
    @Test
    fun aBlockNeverBringsTheSameSpecialWaveTwice() {
        val from = b.waves.specials.values.maxOf { it.fromWave }
        val block = (from + 9) / 10 * 10
        for (first in 1..40) {
            val r = run(*IntArray(block / 5 + 2) { first * 100 + it }, first = first)
            assertEquals(3, listOf(3, 5, 7).map { r.waveInfo(block + it).special }.toSet().size, "Startwert $first")
        }
    }

    /** The finds for the skipped waves are picked before the first wave and need no new section. */
    @Test
    fun aLaterStartCountsItsSectionsFromThere() {
        val r = run(start = 10)
        repeat(2) { assertTrue(r.act(SiegeMove.Pick(0))) }
        assertEquals((11..15).toList(), (11..40).filter { r.knows(it) })
        assertEquals(listOf(0), r.sectionSteps)
        r.hold(15)
        assertTrue(r.waitsForSeed)
    }

    @Test
    fun theReplayKnowsWhenEachSectionBegan() {
        val r = run(11, 12, 13).hold(16)
        assertEquals(4, r.sectionSteps.size)
        assertEquals(0, r.sectionSteps.first())
        val again = replay(b, r.config, r.moves, r.step)
        assertTrue(again.clean)
        assertEquals(r.digest() to r.sectionSteps, again.run.digest() to again.run.sectionSteps)
        // Somebody who claims to have gone on without the seed.
        val early = replay(b, r.config.copy(seeds = listOf(11)), r.moves, r.step)
        assertFalse(early.clean)
        assertEquals(10, early.run.held)
    }
}
