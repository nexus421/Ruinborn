package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.ConfirmDialog
import bayern.kickner.ruinborn.client.dialog.MarchDialog
import bayern.kickner.ruinborn.client.dialog.MarchMode
import bayern.kickner.ruinborn.shared.model.MarchKind
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Whoever attacks knows whom. The app only asks if the own protection ends with it (E-168). */
class PvpQuestionTest {
    private val hour = System.currentTimeMillis() + 3_600_000

    private fun send(mode: MarchMode, at: Pair<Int, Int> = ENEMY_BASE, shield: Long = 0, newbie: Long = 0) {
        val w = normalWorld.with { it.copy(shieldUntil = shield, protectionUntil = newbie, offlineUntil = 0) }
        TestApp.start(w.state, w::answer)
        TestApp.open { MarchDialog(it, mode, at.first, at.second) }
        when (mode) {
            MarchMode.Normal(MarchKind.SCOUT) -> TestApp.tap("Aufklären")
            MarchMode.RallyCreate -> { TestApp.tap("Maximum"); TestApp.tap("Starten") }
            else -> { TestApp.tap("Maximum"); TestApp.tap("Angreifen") }
        }
    }

    private val actions = listOf(MarchMode.Normal(MarchKind.ATTACK), MarchMode.Normal(MarchKind.SCOUT), MarchMode.RallyCreate)

    @Test
    fun withoutProtectionNobodyIsAsked() = actions.forEach {
        send(it)
        assertEquals(1, TestApp.sent.size, "$it")
    }

    @Test
    fun theEndOfTheOwnProtectionIsAsked() = actions.forEach { action ->
        listOf(hour to 0L, 0L to hour).forEach { (shield, newbie) ->
            send(action, shield = shield, newbie = newbie)
            assertTrue(TestApp.dialog is ConfirmDialog, "$action")
            assertContains(TestApp.dialog!!.texts().map { it.shown() }, "Dein Schutz endet damit sofort. Trotzdem fortfahren?")
            TestApp.tap("Nein")
            assertEquals(emptyList(), TestApp.sent)
        }
    }

    /** Zombies end no protection. */
    @Test
    fun zombiesNeverAsk() {
        send(MarchMode.Normal(MarchKind.ATTACK), ZOMBIES, shield = hour)
        assertEquals(1, TestApp.sent.size)
    }
}
