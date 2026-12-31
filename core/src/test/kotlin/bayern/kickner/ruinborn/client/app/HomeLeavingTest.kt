package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.HomeMessage
import bayern.kickner.ruinborn.client.HomeMessages
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the phone has planned survives a short look into the app and a start without a connection (E-172). */
class HomeLeavingTest {
    private class Phone : HomeMessages {
        override val allowed = true
        var planned: List<HomeMessage> = emptyList()
        override fun ask(done: (Boolean) -> Unit) = done(true)
        override fun set(messages: List<HomeMessage>) { planned = messages }
        override fun clear() { planned = emptyList() }
    }

    private val now = System.currentTimeMillis()
    private val world = normalWorld.with { it.copy(marches = listOf(MarchDto(1, ME, MarchKind.ATTACK, MarchState.RETURNING, 41, 41, 40, 41, now - 1_000, now + 300_000, 10))) }
    private val phone = Phone()

    private fun start() {
        TestApp.start(world.state, world::answer)
        TestApp.game.homeMessages = phone
        TestApp.game.settings.homeMessages = true
    }

    @AfterTest
    fun tearDown() {
        TestApp.game.homeMessages = null
        TestApp.game.settings.homeMessages = false
    }

    /** The app was gone and is left again before the server has answered. */
    @Test
    fun leftBeforeTheStateIsThere() {
        start()
        TestApp.game.pause()
        assertEquals(1, phone.planned.size)
        TestApp.game.client.store.update { GameState(loggedIn = true) }
        TestApp.game.resume()
        assertEquals(1, phone.planned.size, "nobody knows anything better yet")
        TestApp.game.pause()
        assertEquals(1, phone.planned.size)
        TestApp.game.resume()
        TestApp.settle()
    }

    /** As soon as the state is there, nothing is planned any more while the app is open. */
    @Test
    fun theFirstStateEndsThePlan() {
        start()
        TestApp.game.pause()
        TestApp.game.client.store.update { GameState(loggedIn = true) }
        TestApp.game.resume()
        TestApp.game.client.store.update { world.state }
        assertEquals(0, phone.planned.size)
        TestApp.settle()
    }

    /** Whoever is logged out hears nothing about the marches of that account. */
    @Test
    fun loggedOut() {
        start()
        TestApp.game.pause()
        TestApp.game.client.store.update { GameState() }
        TestApp.game.resume()
        assertEquals(0, phone.planned.size)
        TestApp.settle()
    }
}
