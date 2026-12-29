package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.effectText
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.shared.model.BuildingType
import kotlin.test.Test
import kotlin.test.assertEquals

/** The hospital says what an upgrade is good for: room and speed (E-125). */
class HospitalEffectTest {
    @Test
    fun everyLevelHealsFaster() {
        TestApp.start(normalWorld.state, normalWorld::answer)
        val room = RULES.hospitalCapacity(1)
        assertEquals("Platz für $room Verwundete", effectText(RULES, BuildingType.HOSPITAL, 1, emptyMap()))
        assertEquals("+${Fmt.percent(0.9)} Heiltempo", effectText(RULES, BuildingType.HOSPITAL, 10, emptyMap()).substringAfter(", "))
    }
}
