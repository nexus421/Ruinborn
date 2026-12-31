package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.MarchDialog
import bayern.kickner.ruinborn.client.dialog.MarchMode
import bayern.kickner.ruinborn.shared.dto.TroopDto
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.UnitType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** „Empfehlung“ for a field sends only as many as are needed (E-166). */
class GatherRecommendationTest {
    private fun texts() = TestApp.dialog!!.texts().map { it.shown() }

    private fun open(amount: Long, w: World = normalWorld) {
        val world = w.with { p -> p.copy(troops = listOf(TroopDto(UnitType.INFANTRY, 1, 5_000, 0), TroopDto(UnitType.INFANTRY, 5, 5_000, 0)), marches = emptyList(), heroes = p.heroes.map { it.copy(marchId = null) }) }
        val objects = world.state.map.objects.mapValues { (_, o) -> if (o.x to o.y == FIELD) o.copy(amount = amount) else o }
        val state = world.state.copy(map = world.state.map.copy(objects = objects))
        TestApp.start(state, world::answer)
        TestApp.open { MarchDialog(it, MarchMode.Normal(MarchKind.GATHER), FIELD.first, FIELD.second) }
    }

    @Test
    fun onlyTheWeakestAndOnlyAsManyAsNeeded() {
        open(12_000)
        TestApp.tap("Empfehlung")
        TestApp.tap("Sammeln")
        val body = TestApp.sent.single().body
        val sent = Regex("\"tier\":(\\d),\"count\":(\\d+)").findAll(body).map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }.toList()
        assertEquals(listOf(1), sent.map { it.first }, body)
        assertTrue(sent.single().second in 500..1_000, body)
        assertEquals(emptyList(), TestApp.toasts)
    }

    @Test
    fun tooMuchForAll() {
        open(900_000_000)
        TestApp.tap("Empfehlung")
        assertEquals(listOf("Alle zusammen tragen nicht so viel, wie hier liegt."), TestApp.toasts.toList())
    }

    /** There the march has to fight, so carrying is not what counts. */
    @Test
    fun notWhereSomebodyElseGathers() {
        open(12_000, normalWorld.contested())
        assertFalse("Empfehlung" in texts(), "${texts()}")
    }
}
