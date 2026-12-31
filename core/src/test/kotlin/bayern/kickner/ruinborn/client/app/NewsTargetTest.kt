package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.dialog.AllianceDialog
import bayern.kickner.ruinborn.client.dialog.GameDialog
import bayern.kickner.ruinborn.client.dialog.MoreDialog
import bayern.kickner.ruinborn.client.dialog.TasksDialog
import bayern.kickner.ruinborn.shared.dto.AchievementDto
import bayern.kickner.ruinborn.shared.dto.DailyDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.DailyTask
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Whoever taps a hint sees at once what it is about: one dialog, with the right tab. */
class NewsTargetTest {
    private fun start(change: (PlayerState) -> PlayerState) {
        val world = normalWorld.with { change(it.copy(daily = daily(false), achievements = achievements(false), openGifts = 0, openAllianceHelps = 0)) }
        TestApp.start(world.state, world::answer)
    }

    private fun daily(ready: Boolean) = DailyTask.entries.map { DailyDto(it, if (ready && it == DailyTask.COMRADE) 5 else 0, 5, claimed = false) }

    /** The first zombie is defeated, everything after it is still open. */
    private fun achievements(ready: Boolean) = AchievementId.entries.map {
        val done = it <= AchievementId.FIRST_ZOMBIE
        AchievementDto(it, if (done) 1 else 0, 1, completed = done, claimed = done && (ready.not() || it != AchievementId.FIRST_ZOMBIE))
    }

    private inline fun <reified D : GameDialog> opened(vararg expected: String) {
        assertEquals(1, TestApp.game.openDialogs.size, "Es geht genau ein Fenster auf")
        val texts = assertIs<D>(TestApp.dialog).texts().map { it.shown() }
        expected.forEach { e -> assertTrue(texts.any { pattern(e).containsMatchIn(it) }, "„$e“ fehlt: $texts") }
    }

    @Test
    fun theButtonForARewardOpensItsTab() {
        start { it.copy(daily = daily(true)) }
        tapGift()
        opened<TasksDialog>("Abholen", "Kamerad")
        start { it.copy(achievements = achievements(true)) }
        tapGift()
        opened<TasksDialog>("Abholen", "Zombie")
    }

    /** The number on the gift, one reward waits. */
    private fun tapGift() = TestApp.tap("1")

    /** The line with the next goal, but what waits comes first. */
    @Test
    fun theBarAroundTheButtonDoesTheSame() {
        start { it.copy(daily = daily(true)) }
        TestApp.tap("Ressourcen von einem Feld holen")
        opened<TasksDialog>("Abholen", "Kamerad")
    }

    @Test
    fun withoutARewardTheBarShowsTheGoals() {
        start { it }
        TestApp.tap("Ressourcen von einem Feld holen")
        opened<TasksDialog>("Sammel")
    }

    @Test
    fun theTasksUnderMoreOpenWhereARewardWaits() {
        start { it.copy(achievements = achievements(true)) }
        TestApp.open { MoreDialog(it) }
        TestApp.tap("1 abholbereit")
        assertTrue(assertIs<TasksDialog>(TestApp.dialog).texts().any { it.shown() == "Abholen" }, "Der Tab mit der Belohnung ist offen")
    }

    /** A dialog may be open before the first game state has arrived. */
    @Test
    fun theTabIsChosenOnceTheStateIsKnown() {
        start { it.copy(achievements = achievements(true), openGifts = 1) }
        val state = TestApp.game.client.state
        fun openedEarly(create: (RuinbornGame) -> GameDialog) {
            TestApp.game.client.store.update { it.copy(player = null) }
            val d = TestApp.open(create)
            TestApp.game.client.store.update { state }
            TestApp.settle()
            assertTrue(d.texts().any { it.shown() == "Abholen" }, "${d::class.simpleName}: ${d.texts().map { it.shown() }}")
            d.close()
        }
        openedEarly { TasksDialog(it) }
        openedEarly { AllianceDialog(it) }
    }

    @Test
    fun theNumberAtTheAllianceOpensGiftsOrHelp() {
        start { it.copy(openGifts = 1) }
        TestApp.tap("Allianz")
        opened<AllianceDialog>("Abholen")
        start { it.copy(openAllianceHelps = 1) }
        TestApp.tap("Allianz")
        opened<AllianceDialog>("Allen helfen")
        start { it }
        TestApp.tap("Allianz")
        opened<AllianceDialog>("Übersicht")
    }
}
