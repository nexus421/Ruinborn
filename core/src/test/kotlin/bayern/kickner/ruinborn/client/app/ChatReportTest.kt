package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.ChatMessageMenu
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.dto.ChatMessageDto
import bayern.kickner.ruinborn.shared.model.Role
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Whoever reports a message relies on an admin seeing it. */
class ChatReportTest {
    private val message = ChatMessageDto(501, "world", ENEMY, "Kim", text = "Schimpfwort", createdAt = 1)

    private fun report(server: (Sent) -> String?) {
        TestApp.start(normalWorld.state, server)
        TestApp.open { ChatMessageMenu(it, message, Role.PLAYER) }
        TestApp.tap(tr("chat.report"))
    }

    @Test
    fun saysItWasReportedOnlyIfItWas() {
        report { null }
        assertFalse(tr("chat.reported") in TestApp.toasts, "${TestApp.toasts}")
        assertTrue(TestApp.toasts.isNotEmpty(), "der Grund ist zu sehen")
        assertIs<ChatMessageMenu>(TestApp.dialog, "das Fenster bleibt für einen zweiten Versuch offen")
        report { "{}" }
        assertTrue(tr("chat.reported") in TestApp.toasts, "${TestApp.toasts}")
        assertNull(TestApp.dialog)
    }
}
