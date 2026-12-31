package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.HomeMessage
import bayern.kickner.ruinborn.client.HomeMessages
import bayern.kickner.ruinborn.client.dialog.SettingsDialog
import bayern.kickner.ruinborn.client.homeMessages
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The switch for messages when troops come home, and when the phone gets to know about them (E-172). */
class HomeSwitchTest {
    private class Phone(override var allowed: Boolean, private val answer: Boolean = true) : HomeMessages {
        var planned: List<HomeMessage>? = null
        var asked = 0
        override fun ask(done: (Boolean) -> Unit) {
            asked++
            allowed = answer
            done(answer)
        }
        override fun set(messages: List<HomeMessage>) { planned = messages }
        override fun clear() { planned = null }
    }

    private val now = System.currentTimeMillis()
    private fun back(id: Long, inMs: Long, kind: MarchKind = MarchKind.ATTACK) = MarchDto(id, ME, kind, MarchState.RETURNING, 41, 41, 40, 41, now - 1_000, now + inMs, 10)
    private fun texts() = TestApp.dialog!!.texts().map { it.shown() }

    private fun start(phone: Phone?, vararg marches: MarchDto) {
        val w = normalWorld.with { it.copy(marches = marches.toList()) }
        TestApp.start(w.state, w::answer)
        TestApp.game.homeMessages = phone
    }

    @BeforeTest
    fun setUp() = tearDown()

    @AfterTest
    fun tearDown() {
        TestApp.game.homeMessages = null
        TestApp.game.settings.homeMessages = false
    }

    @Test
    fun onlyWhereThePhoneCanDoIt() {
        start(null)
        TestApp.open { SettingsDialog(it) }
        assertFalse("Benachrichtigung bei Heimkehr" in texts())
        start(Phone(allowed = false))
        TestApp.open { SettingsDialog(it) }
        assertContains(texts(), "Benachrichtigung bei Heimkehr")
        assertFalse(TestApp.game.settings.homeMessages, "off until somebody wants it")
    }

    @Test
    fun switchingOnAsksAndARefusalLeavesItOff() {
        for (answer in listOf(true, false)) {
            tearDown()
            val phone = Phone(allowed = false, answer = answer)
            start(phone)
            TestApp.open { SettingsDialog(it) }
            TestApp.tap("An", near = "Benachrichtigung bei Heimkehr")
            assertEquals(1, phone.asked)
            assertEquals(answer, TestApp.game.settings.homeMessages)
            assertEquals(if (answer) emptyList() else listOf("Dein Handy erlaubt das nicht. Es braucht Benachrichtigungen und genaue Wecker."), TestApp.toasts.toList())
        }
    }

    @Test
    fun thePhoneKnowsOnlyWhileTheAppIsClosed() {
        val phone = Phone(allowed = true)
        start(phone, back(1, 300_000))
        TestApp.game.pause()
        assertEquals(null, phone.planned, "switched off")
        TestApp.game.resume()
        TestApp.game.settings.homeMessages = true
        TestApp.game.pause()
        assertTrue(phone.planned!!.single().inMs in 290_000..301_000, "${phone.planned}")
        TestApp.game.resume()
        assertEquals(null, phone.planned)
        TestApp.settle()
    }

    /** Taken away in the settings of the system. */
    @Test
    fun withoutThePermissionNothingIsPlannedAndTheSwitchIsOff() {
        val phone = Phone(allowed = true)
        start(phone, back(1, 300_000))
        TestApp.game.settings.homeMessages = true
        phone.allowed = false
        TestApp.game.pause()
        assertEquals(null, phone.planned)
        TestApp.game.resume()
        TestApp.settle()
    }

    /** The clock of the phone may be wrong, only the time that is left counts. */
    @Test
    fun theTimeThatIsLeftCounts() {
        val s = normalWorld.with { it.copy(marches = listOf(back(1, 300_000))) }.state
        assertEquals(300_000, homeMessages(s, now).single().inMs)
        assertEquals(100_000, homeMessages(s, now + 200_000).single().inMs)
        assertEquals(emptyList(), homeMessages(s, now + 400_000))
        assertEquals(emptyList(), homeMessages(s.copy(player = null), now), "logged out")
    }

    @Test
    fun whatItSays() {
        fun say(vararg m: MarchDto) = homeMessages(normalWorld.with { it.copy(marches = m.toList()) }.state, now).map { it.text }
        assertEquals(listOf("Dein Marsch ist zu Hause."), say(back(1, 100_000)))
        assertEquals(listOf("Dein Späher ist zu Hause."), say(back(1, 100_000, MarchKind.SCOUT)))
        assertEquals(listOf("2 Märsche sind zu Hause."), say(back(1, 100_000), back(2, 140_000)))
        assertEquals(listOf("2 Märsche und dein Späher sind zu Hause."), say(back(1, 100_000), back(2, 140_000), back(3, 101_000, MarchKind.SCOUT)))
        assertEquals(listOf("Dein Marsch und dein Späher sind zu Hause."), say(back(1, 100_000), back(3, 101_000, MarchKind.SCOUT)))
        assertEquals(listOf("Dein Marsch ist zu Hause.", "Dein Marsch ist zu Hause."), say(back(1, 100_000), back(2, 190_000)))
    }
}
