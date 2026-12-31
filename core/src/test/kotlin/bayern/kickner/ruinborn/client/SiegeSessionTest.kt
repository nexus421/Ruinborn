package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.siege.SavedRun
import bayern.kickner.ruinborn.client.siege.SiegeSession
import bayern.kickner.ruinborn.client.siege.SiegeStore
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeMove
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A run on the phone: it can be left at any moment and goes on exactly there. */
class SiegeSessionTest {
    private val memory = Memory()
    private val store = SiegeStore(memory, "https://example.org|1")
    private fun saved() = store.run(SiegeMode.ENDLESS)
    private fun resumed(): SiegeSession = assertNotNull(SiegeSession.resume(SIEGE, assertNotNull(saved()), store))

    @Test
    fun itGoesOnExactlyWhereItWasLeft() {
        val s = siegeSession(store).playUntil { run.step > 90 * 30 }
        s.leave()
        val again = resumed()
        assertEquals(s.run.digest(), again.run.digest())
        assertEquals(s.run.step to s.run.moves, again.run.step to again.run.moves)
        assertEquals(s.hold(9).run.digest(), again.hold(9).run.digest(), "auch danach läuft es gleich weiter")
    }

    @Test
    fun killedInTheChoiceOfAFind() {
        val s = siegeSession(store).hold(5)
        val offer = assertNotNull(s.run.offer)
        val again = resumed()
        assertEquals(offer, again.run.offer)
        assertTrue(again.act(SiegeMove.Pick(2)))
        assertEquals(offer[2], again.run.finds.single())
    }

    @Test
    fun everyMoveIsSaved() {
        val s = siegeSession(store)
        assertTrue(s.act(SiegeMove.Build(0, SiegeTower.MG)))
        assertEquals("0b0,0", saved()?.moves)
        assertFalse(s.act(SiegeMove.Build(0, SiegeTower.MG)), "da steht schon einer")
        assertEquals("0b0,0", saved()?.moves)
        assertTrue(s.act(SiegeMove.Sell(0)))
        assertEquals("0b0,0 0s0", saved()?.moves)
    }

    @Test
    fun everyHeldWaveIsSaved() {
        val s = siegeSession(store).hold(3)
        assertEquals(s.run.step, saved()?.until)
        assertEquals(3, resumed().run.held)
    }

    /** The seeds of the sections that arrived meanwhile are part of it, otherwise nobody could go on. */
    @Test
    fun theSeedsAreSaved() {
        val s = siegeSession(store).hold(5)
        s.run.learn(listOf(11, 12))
        s.leave()
        assertEquals(listOf(11, 12), resumed().run.config.seeds)
    }

    @Test
    fun aFullMemoryDoesNotStopTheGame() {
        val s = siegeSession(store)
        memory.broken = true
        assertTrue(s.act(SiegeMove.Build(0, SiegeTower.MG)))
        s.playUntil { run.wave >= 2 }
        s.leave()
        assertEquals(1 to true, s.run.towers.size.coerceAtMost(1) to (s.run.step > 0))
    }

    @Test
    fun aLongFrameDoesNotRunAway() {
        val s = siegeSession(store)
        s.act(SiegeMove.Call)
        s.update(5f)
        assertEquals(7, s.run.step, "höchstens eine Viertelsekunde")
        s.speed = 3
        val before = s.run.step
        s.update(5f)
        assertTrue(s.run.step - before in 22..23, "${s.run.step - before}")
        s.speed = 9
        assertEquals(SIEGE.maxSpeed, s.speed, "schneller glaubt es der Server nicht")
    }

    @Test
    fun beforeTheFirstWaveTheClockStands() {
        val s = siegeSession(store)
        repeat(100) { s.update(0.1f) }
        assertEquals(0, s.run.step)
        assertTrue(s.act(SiegeMove.Build(0, SiegeTower.MG)))
        s.act(SiegeMove.Call)
        s.update(0.1f)
        assertEquals(3, s.run.step)
    }

    @Test
    fun inThePauseOneCanBuild() {
        val s = siegeSession(store).playUntil { run.wave >= 1 && run.step > 200 }
        s.paused = true
        val step = s.run.step
        s.update(0.2f)
        assertEquals(step, s.run.step)
        assertTrue(s.act(SiegeMove.Sell(s.run.towers.first().plot)))
        assertEquals(1f, s.between, "nichts gleitet mehr")
    }

    /** What the start page says: the wave the player sees when he comes back, not only the ones that are held. */
    @Test
    fun theWaveIsSaved() {
        assertEquals(1, siegeSession(store).also { it.save() }.let { saved()!!.wave })
        val s = siegeSession(store, config = SiegeConfig(7, 100, seeds = listOf(11, 12)))
        s.hold(5).leave()
        assertEquals(5, saved()?.wave, "der Fund wartet noch")
        s.playUntil { run.wave == 6 }.leave()
        assertEquals(6, saved()?.wave)
        assertEquals(96, siegeSession(store, config = SiegeConfig(7, 100, start = 95)).also { it.save() }.let { saved()!!.wave })
    }

    /** Two accounts on one device, or the same name on two servers. */
    @Test
    fun accountsNeverMix() {
        siegeSession(store).act(SiegeMove.Build(0, SiegeTower.MG))
        val other = SiegeStore(memory, "https://example.org|2")
        assertNull(other.run(SiegeMode.ENDLESS))
        siegeSession(other, id = 9).act(SiegeMove.Build(1, SiegeTower.WIRE))
        assertEquals(1L to 9L, saved()?.id to other.run(SiegeMode.ENDLESS)?.id)
    }

    /** A saved run nobody can play again: broken, or with other numbers. It must not crash the app. */
    @Test
    fun aRunThatDoesNotWorkIsDropped() {
        val s = siegeSession(store).hold(2)
        s.leave()
        val good = assertNotNull(saved())
        assertNull(SiegeSession.resume(SIEGE, good.copy(moves = good.moves + " 0s99"), store))
        assertNull(SiegeSession.resume(SIEGE, good.copy(moves = "Unsinn"), store))
        assertNull(SiegeSession.resume(SIEGE.copy(scrap = 0), good, store))
        memory.values.keys.toList().forEach { memory.values[it] = "{kaputt" }
        assertNull(saved())
        assertEquals(emptyList(), store.pending)
    }

    @Test
    fun anAlarmHasAPlaceOfItsOwn() {
        siegeSession(store).act(SiegeMove.Build(0, SiegeTower.MG))
        siegeSession(store, 2, SiegeConfig(4711, 20, SiegeMode.ALARM)).leave()
        assertEquals(1L to 2L, saved()?.id to store.run(SiegeMode.ALARM)?.id)
        store.save(SiegeMode.ALARM, null)
        assertNotNull<SavedRun>(saved())
    }
}
