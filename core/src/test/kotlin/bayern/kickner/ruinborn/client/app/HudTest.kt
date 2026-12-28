package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.ui.Fmt
import kotlin.test.Test
import kotlin.test.assertEquals

/** The bar at the top of the base and the map (concept section 12). */
class HudTest {
    /** The value also contains buildings, research and heroes, "Kampfkraft" is only about troops (E-100). */
    @Test
    fun thePlayerPowerIsNotCalledCombatPower() {
        val world = normalWorld.with { it.copy(power = 123_456) }
        TestApp.start(world.state, world::answer)
        assertEquals("Macht", nameOf(Fmt.num(123_456)), "Basis")
        TestApp.showMap()
        assertEquals("Macht", nameOf(Fmt.num(123_456)), "Karte")
    }

    /** The text below [value]. */
    private fun nameOf(value: String) = TestApp.stage.root.texts().single { it.shown() == value }.parent.texts().map { it.shown() }.last()
}
