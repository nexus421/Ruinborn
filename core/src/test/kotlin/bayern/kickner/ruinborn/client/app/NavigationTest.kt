package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.ChatDialog
import bayern.kickner.ruinborn.client.dialog.HeroesDialog
import bayern.kickner.ruinborn.client.dialog.ReportsDialog
import bayern.kickner.ruinborn.client.ui.DisplaySettings
import bayern.kickner.ruinborn.client.ui.MessageTab
import bayern.kickner.ruinborn.shared.dto.PlayerState
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The bar at the bottom, and chat and reports behind one of its buttons (E-159). */
class NavigationTest {
    private fun start(change: (PlayerState) -> PlayerState = { it }) {
        val w = normalWorld.with(change)
        TestApp.start(w.state, w::answer)
    }

    private fun shown() = TestApp.stage.root.texts().map { it.shown() }.toList()
    private fun inTheDialog() = TestApp.dialog!!.texts().map { it.shown() }.toList()

    @BeforeTest
    fun likeOnANewPhone() {
        TestApp.game.settings.messages = MessageTab.CHAT
    }

    @Test
    fun theOldButtonsAreGone() {
        start()
        listOf("Karte" to {}, "Basis" to { TestApp.showMap() }).forEach { (first, go) ->
            go()
            assertTrue(shown().containsAll(listOf(first, "Allianz", "Nachrichten", "Mehr")), "${shown()}")
            assertEquals(emptyList(), listOf("Helden", "Chat", "Berichte").filter { it in shown() })
        }
    }

    @Test
    fun oneTapSwitchesBetweenChatAndReports() {
        start()
        TestApp.tap("Nachrichten")
        assertIs<ChatDialog>(TestApp.dialog)
        TestApp.tap("Berichte (999)")
        assertIs<ReportsDialog>(TestApp.dialog)
        assertEquals(1, TestApp.game.openDialogs.size, "das eine ersetzt das andere")
        assertTrue("Aufklärung: Kim" in inTheDialog(), "${inTheDialog()}")
        TestApp.tap("Chat")
        assertIs<ChatDialog>(TestApp.dialog)
        assertTrue("Hallo zusammen" in inTheDialog(), "${inTheDialog()}")
    }

    /** Also after the app was closed: it stands in the settings of the device. */
    @Test
    fun whatWasOpenLastOpensFirst() {
        start()
        TestApp.tap("Nachrichten")
        TestApp.tap("Berichte (999)")
        TestApp.dialog!!.close()
        TestApp.tap("Nachrichten")
        assertIs<ReportsDialog>(TestApp.dialog)
        TestApp.dialog!!.close()
        TestApp.showMap()
        TestApp.tap("Nachrichten")
        assertIs<ReportsDialog>(TestApp.dialog, "auf der Karte genauso")
        val saved = HashMap<String, String?>()
        val store = object : bayern.kickner.ruinborn.client.KeyValueStore {
            override fun get(key: String) = saved[key]
            override fun put(key: String, value: String?) { saved[key] = value }
        }
        assertEquals(MessageTab.CHAT, DisplaySettings(store).messages)
        DisplaySettings(store).messages = MessageTab.REPORTS
        assertEquals(MessageTab.REPORTS, DisplaySettings(store).messages)
    }

    /** Whoever sees the chat first still learns that there are new reports. */
    @Test
    fun theNumberOfNewReportsIsOnTheButtonAndOnTheSwitch() {
        start { it.copy(unreadReports = 3, openGifts = 0, openAllianceHelps = 0, openChatReports = 0) }
        assertEquals("3", TestApp.stage.root.texts().first { it.shown() == "Nachrichten" }.let { l -> generateSequence(l.parent) { it.parent }.first { g -> g.texts().count() > 1 }.texts().map { it.shown() }.first { it != "Nachrichten" } })
        TestApp.tap("Nachrichten")
        assertTrue("Berichte (3)" in inTheDialog())
        TestApp.dialog!!.close()
        start { it.copy(unreadReports = 0) }
        TestApp.tap("Nachrichten")
        assertTrue("Berichte" in inTheDialog(), "ohne neue steht keine Zahl da: ${inTheDialog()}")
    }

    @Test
    fun theHeroesAreUnderMore() {
        start()
        TestApp.tap("Mehr")
        assertTrue("5 von 7 frei" in inTheDialog(), "${inTheDialog()}")
        TestApp.tap("Helden")
        assertIs<HeroesDialog>(TestApp.dialog)
        TestApp.dialog!!.close()
        assertNull(TestApp.dialog)
    }
}
