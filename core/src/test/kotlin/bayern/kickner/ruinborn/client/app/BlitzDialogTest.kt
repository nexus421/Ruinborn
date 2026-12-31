package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.ConfirmDialog
import bayern.kickner.ruinborn.client.dialog.MarchDialog
import bayern.kickner.ruinborn.client.dialog.MarchMode
import bayern.kickner.ruinborn.client.ui.Unlock
import bayern.kickner.ruinborn.client.ui.unlocksAt
import bayern.kickner.ruinborn.shared.model.MarchKind
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The lightning attack in the march dialog (E-165). */
class BlitzDialogTest {
    private fun texts() = TestApp.dialog!!.texts().map { it.shown() }
    private fun button() = TestApp.dialog!!.texts().firstOrNull { it.shown().startsWith("Blitzangriff") }

    private fun open(kind: MarchKind, at: Pair<Int, Int>, readyAt: Long? = 0, w: World = normalWorld, shield: Long = 0, mode: MarchMode = MarchMode.Normal(kind)) {
        val world = w.with { it.copy(blitzAt = readyAt, shieldUntil = shield, protectionUntil = 0, offlineUntil = 0) }
        TestApp.start(world.state, world::answer)
        TestApp.open { MarchDialog(it, mode, at.first, at.second) }
    }

    @Test
    fun onlyWhereItIsAllowed() {
        fun shown(kind: MarchKind, at: Pair<Int, Int>, w: World = normalWorld) = open(kind, at, w = w).let { button() != null }
        assertTrue(shown(MarchKind.ATTACK, ENEMY_BASE))
        assertTrue(shown(MarchKind.ATTACK, BOSS, normalWorld.withBoss()))
        assertTrue(shown(MarchKind.GATHER, FIELD, normalWorld.contested()))
        assertFalse(shown(MarchKind.ATTACK, ZOMBIES))
        assertFalse(shown(MarchKind.ATTACK, HORDE_OUTPOST))
        assertFalse(shown(MarchKind.GATHER, FIELD))
        assertFalse(shown(MarchKind.REINFORCE, ALLY_BASE))
        assertFalse(shown(MarchKind.SCOUT, ENEMY_BASE))
        open(MarchKind.RALLY, ENEMY_BASE, mode = MarchMode.RallyCreate)
        assertEquals(null, button())
    }

    /** Too early in the game, or an older server. */
    @Test
    fun nothingWithoutIt() {
        open(MarchKind.ATTACK, ENEMY_BASE, readyAt = null)
        assertEquals(null, button())
    }

    @Test
    fun itAsksAndIsSentOnce() {
        open(MarchKind.ATTACK, ENEMY_BASE)
        TestApp.tap("Blitzangriff (# s)")
        assertTrue(TestApp.dialog is MarchDialog, "without troops nothing happens")
        TestApp.tap("Maximum")
        TestApp.tap("Blitzangriff (# s)")
        assertTrue(TestApp.dialog is ConfirmDialog)
        assertContains(texts(), "In 3 Sekunden am Ziel. Danach ist der Blitzangriff erst in 72 h wieder bereit.")
        TestApp.tap("Abbrechen")
        assertEquals(emptyList(), TestApp.sent)
        TestApp.tap("Blitzangriff (# s)")
        TestApp.tap("Angreifen")
        val sent = TestApp.sent.single()
        assertEquals("/api/marches", sent.path)
        assertTrue("\"blitz\":true" in sent.body && "\"kind\":\"ATTACK\"" in sent.body, sent.body)
    }

    @Test
    fun theQuestionNamesTheEndOfTheOwnProtection() {
        open(MarchKind.ATTACK, ENEMY_BASE, shield = System.currentTimeMillis() + 3_600_000)
        TestApp.tap("Maximum")
        TestApp.tap("Blitzangriff (# s)")
        assertTrue(texts().any { it.endsWith("Dein Schutz endet damit sofort.") }, "${texts()}")
    }

    @Test
    fun untilItIsReadyItOnlyCounts() {
        open(MarchKind.ATTACK, ENEMY_BASE, readyAt = System.currentTimeMillis() + 3_600_000)
        TestApp.tap("Maximum")
        assertTrue(button()!!.shown().startsWith("Blitzangriff wieder in"), "${texts()}")
        assertTrue((button()!!.parent as TextButton).isDisabled)
        TestApp.tap(button()!!.shown())
        assertTrue(TestApp.dialog is MarchDialog)
        assertEquals(emptyList(), TestApp.sent)
    }

    /** An ordinary attack never says anything about it, old servers would not know the word. */
    @Test
    fun theOrdinaryAttackStaysAsItIs() {
        open(MarchKind.ATTACK, ENEMY_BASE)
        TestApp.tap("Maximum")
        TestApp.tap("Angreifen")
        assertFalse("blitz" in TestApp.sent.single().body, TestApp.sent.single().body)
    }

    @Test
    fun itIsAnnouncedAtHq15() {
        assertTrue(Unlock.Blitz in RULES.unlocksAt(15))
        assertTrue((2..100).filter { Unlock.Blitz in RULES.unlocksAt(it) } == listOf(15))
    }
}
