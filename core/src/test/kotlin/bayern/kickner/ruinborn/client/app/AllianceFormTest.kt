package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.AllianceDialog
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.AllianceDetailDto
import bayern.kickner.ruinborn.shared.dto.ChatMessageDto
import bayern.kickner.ruinborn.shared.model.JoinMode
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** The alliance dialog follows every change of the game. What the player is typing must not get lost over that. */
class AllianceFormTest {
    private val alone = normalWorld.with { it.copy(alliance = null) }
    private val name get() = tr("alliance.name")
    private val tag get() = tr("alliance.tag")
    private val description get() = tr("alliance.description")

    private fun field(hint: String) = TestApp.dialog!!.all().filterIsInstance<TextField>().single { it.messageText == hint }

    /** Someone writes in the chat, nothing the player has to do with. */
    private fun somethingHappens() {
        TestApp.game.client.store.update { s ->
            s.copy(chat = s.chat + ("world" to s.chat["world"].orEmpty() + ChatMessageDto(999, "world", ENEMY, "Kim", text = "Hallo", createdAt = 1)))
        }
        TestApp.settle()
    }

    /** The alliance changed, so the dialog asks for everything again. */
    private fun allianceChanged() {
        TestApp.game.client.store.update { it.copy(allianceVersion = it.allianceVersion + 1) }
        TestApp.settle()
    }

    @Test
    fun aNewAllianceKeepsWhatIsTyped() {
        TestApp.start(alone.state, alone::answer)
        TestApp.open { AllianceDialog(it) }
        TestApp.type(tr("alliance.search"), "Falk")
        TestApp.type(name, "Die Ersten")
        TestApp.type(tag, "ERS")
        TestApp.type(description, "Wir sind nett")
        TestApp.tap(JoinMode.REQUEST.label())
        somethingHappens()
        allianceChanged()
        assertEquals("Falk", field(tr("alliance.search")).text)
        TestApp.tapLast(tr("alliance.createButton"))
        assertEquals(listOf("""POST /api/alliances {"name":"Die Ersten","tag":"ERS","joinMode":"REQUEST","description":"Wir sind nett"}"""), TestApp.sent.map { it.toString() })
    }

    /** Without the focus the next letter goes nowhere, although the keyboard is still open. */
    @Test
    fun typingGoesOn() {
        TestApp.start(alone.state, alone::answer)
        TestApp.open { AllianceDialog(it) }
        TestApp.type(name, "Die Er")
        TestApp.stage.keyboardFocus = field(name)
        field(name).cursorPosition = 4
        somethingHappens()
        assertSame(field(name), TestApp.stage.keyboardFocus)
        assertEquals(4, field(name).cursorPosition)
        TestApp.stage.keyTyped('x')
        assertEquals("Die xEr", field(name).text)
    }

    @Test
    fun theSettingsKeepWhatIsTyped() {
        TestApp.start(normalWorld.state, normalWorld::answer)
        TestApp.open { AllianceDialog(it, "overview") }
        TestApp.type(description, "Neuer Text")
        TestApp.tap(JoinMode.OPEN.label())
        somethingHappens()
        allianceChanged()
        TestApp.tap(tr("common.save"))
        assertEquals(listOf("""POST /api/alliance/settings {"joinMode":"OPEN","description":"Neuer Text"}"""), TestApp.sent.map { it.toString() })
    }

    /** Untouched fields still follow the alliance, e.g. when an officer changes them at the same time. */
    @Test
    fun untouchedSettingsShowTheNewestState() {
        val path = "/api/alliances/5"
        var detail = ApiJson.decodeFromString(AllianceDetailDto.serializer(), normalWorld.answer(Sent("GET", path, ""))!!)
        TestApp.start(normalWorld.state) { if (it.path == path) ApiJson.encodeToString(AllianceDetailDto.serializer(), detail) else normalWorld.answer(it) }
        TestApp.open { AllianceDialog(it, "overview") }
        detail = detail.copy(description = "Vom Offizier", summary = detail.summary.copy(joinMode = JoinMode.OPEN))
        allianceChanged()
        assertEquals("Vom Offizier", field(description).text)
        TestApp.tap(tr("common.save"))
        assertEquals(listOf("""POST /api/alliance/settings {"joinMode":"OPEN","description":"Vom Offizier"}"""), TestApp.sent.map { it.toString() })
        // After the own text was saved it is the newest state, and the next change shows again.
        TestApp.type(description, "Von mir")
        detail = detail.copy(description = "Von mir")
        allianceChanged()
        detail = detail.copy(description = "Wieder vom Offizier", summary = detail.summary.copy(joinMode = JoinMode.REQUEST))
        allianceChanged()
        assertEquals("Wieder vom Offizier", field(description).text)
    }
}
