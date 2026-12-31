package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.FakeServer
import bayern.kickner.ruinborn.client.SIEGE
import bayern.kickner.ruinborn.client.screen.SiegeScreen
import bayern.kickner.ruinborn.client.ui.DisplayEdges
import bayern.kickner.ruinborn.client.ui.tr
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Label
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The buttons of the minigame say in full what a tap does and what it brings, also on a display with round corners. */
class SiegeCallButtonTest {
    private val edges = TestApp.game.displayEdges

    @BeforeTest
    fun start() {
        TestApp.game.displayEdges = DisplayEdges(cutoutTop = 90, cornerTop = 60, cornerBottom = 60)
        normalWorld.withSiege().startSiegeWorld()
    }

    @AfterTest
    fun reset() {
        TestApp.game.displayEdges = edges
        TestApp.settle()
    }

    private fun Label.drawn() = glyphLayout.runs.joinToString("") { r -> r.glyphs.joinToString("") { it.toString() } }

    private fun field(): SiegeScreen = SiegeField.of(10, 0, listOf(11), server = FakeServer()).also { it.frames(3) }.screen
    private inline fun <reified T> SiegeScreen.part(name: String): T = SiegeScreen::class.java.getDeclaredField(name).apply { isAccessible = true }.get(this) as T

    @Test
    fun nothingIsCutOff() {
        val title = field().part<Label>("callTitle")
        assertEquals("Welle 1 starten", title.drawn())
        // Whoever calls the next wave at once gets the most.
        val most = (SIEGE.waveGapSec * SIEGE.callPerSec).toInt()
        for (text in listOf(tr("siege.next.call", most), tr("siege.next.clear"), tr("siege.next.last"), tr("siege.next.unknown"))) {
            title.setText(text)
            title.validate()
            assertEquals(text, title.drawn())
        }
    }

    /** The small buttons never get wider than planned, so every text they ever show has to leave some room at both sides. */
    @Test
    fun theSmallButtonsHaveRoomForTheirTexts() {
        val screen = field()
        val texts = mapOf("grenade" to listOf(tr("siege.grenade"), tr("siege.grenade.aim")), "pause" to listOf(tr("siege.pause"), tr("siege.pause.go")), "speed" to listOf(tr("siege.speed", 3)))
        for ((name, titles) in texts) {
            val button = screen.part<Button>(name)
            for (title in titles) {
                screen.part<Label>("${name}Title").setText(title)
                button.texts().forEach { assertTrue(it.prefWidth <= button.width - 8f, "$title, ${it.text}: ${it.prefWidth} in ${button.width}") }
            }
        }
    }
}
