package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.TimerActionDialog
import bayern.kickner.ruinborn.client.dialog.TrainDialog
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.timerTitle
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.TroopDto
import bayern.kickner.ruinborn.shared.dto.UpgradeRequest
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.UnitType
import com.badlogic.gdx.scenes.scene2d.ui.Button
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Old troops become better ones in the building that trains them (E-129). */
class UpgradeDialogTest {
    /** Three tiers are unlocked. At home: 1,240 T1, no T2 and 2,150 T3. */
    private val level = RULES.tierUnlockLevel(3)
    private val world = normalWorld.with { p ->
        p.copy(
            buildings = p.buildings.map { if (it.type == BuildingType.BARRACKS) it.copy(level = level) else it },
            troops = listOf(TroopDto(UnitType.INFANTRY, 1, 1_240, 0), TroopDto(UnitType.INFANTRY, 3, 2_150, 0), TroopDto(UnitType.VEHICLE, 2, 77, 0)),
        )
    }

    private fun open(w: World = world, tab: String = "Aufwerten") {
        TestApp.start(w.state, w::answer)
        TestApp.open { TrainDialog(it, BuildingType.BARRACKS) }
        TestApp.tap(tab)
    }

    private fun texts() = TestApp.dialog!!.texts().map { it.shown() }
    private fun button(text: String) = TestApp.dialog!!.all().filterIsInstance<Button>().last { b -> b.texts().any { it.shown().startsWith(text) } }

    @Test
    fun theDifferenceIsAllThatIsPaid() {
        open()
        assertTrue("1.240 da" in texts(), "${texts()}")
        TestApp.tap("1.240 da")
        val size = RULES.orderSize(BuildingType.BARRACKS, level)
        val n = minOf(size, 1_240)
        TestApp.tap("Maximum")
        assertTrue("${Fmt.num(n)} von ${Fmt.num(n)}" in texts(), "höchstens ein Auftrag und nur, wer zu Hause ist: ${texts()}")
        val cost = RULES.trainCost(UnitType.INFANTRY, 3, n).food - RULES.trainCost(UnitType.INFANTRY, 1, n).food
        assertTrue(Fmt.num(cost) in texts(), "$cost fehlt: ${texts()}")
        assertTrue(texts().any { "nur den Unterschied zwischen T1 und T3" in it }, "${texts()}")
        TestApp.tap(texts().single { "auf T3 aufwerten" in it })
        if (TestApp.sent.isEmpty()) TestApp.tap("Ja")
        val sent = TestApp.sent.single()
        assertEquals("/api/upgrade", sent.path)
        assertEquals(UpgradeRequest(BuildingType.BARRACKS, 1, 3, n), ApiJson.decodeFromString(UpgradeRequest.serializer(), sent.body))
    }

    /** From the lowest tier that is there to the best one that is open: what almost everybody wants. */
    @Test
    fun startsWithTheOldestTroopsAndTheBestTier() {
        open()
        assertTrue(texts().any { it.contains("auf T3 aufwerten") }, "${texts()}")
        TestApp.tap("T2", near = "Auf")
        assertTrue(texts().any { "nur den Unterschied zwischen T1 und T2" in it }, "${texts()}")
    }

    @Test
    fun onlyTiersWithTroopsAtHomeCanBeChosen() {
        open()
        assertTrue("0 da" in texts(), "T2 steht da, aber leer: ${texts()}")
        TestApp.tap("0 da")
        assertTrue(texts().any { "Unterschied zwischen T1 und" in it }, "${texts()}")
        // The best tier has nothing above it.
        assertFalse("2.150 da" in texts())
    }

    @Test
    fun withoutOldTroopsThereIsNothingToDo() {
        open(world.with { p -> p.copy(troops = p.troops.filter { it.tier == 3 }) })
        assertTrue(texts().any { "keine Einheiten einer niedrigeren Stufe" in it }, "${texts()}")
        assertFalse(texts().any { "aufwerten" in it })
        // A building that only knows one tier has no such tab.
        TestApp.start(normalWorld.with { p -> p.copy(buildings = p.buildings.map { it.copy(level = 1) }) }.state) { null }
        TestApp.open { TrainDialog(it, BuildingType.BARRACKS) }
        assertFalse("Aufwerten" in texts())
    }

    @Test
    fun oneOrderAtATime() {
        val busy = world.with { p -> p.copy(timers = p.timers.map { if (it.kind == TimerKind.TRAIN) it.copy(target = "BARRACKS", unitType = UnitType.INFANTRY, tier = 3, fromTier = 1, count = 400) else it }) }
        open(busy)
        assertTrue("400 Infanterie T1 auf T3" in texts(), "der laufende Auftrag: ${texts()}")
        assertTrue(texts().any { it.startsWith("Hier läuft schon ein Auftrag") })
        val upgrade = TestApp.dialog!!.all().filterIsInstance<Button>().single { b -> b.texts().any { "auf T3 aufwerten" in it.shown() } }
        assertTrue(upgrade.isDisabled)
        assertEquals("400 Infanterie T1 auf T3", timerTitle(busy.player.timers.single { it.kind == TimerKind.TRAIN }))
        TestApp.open { TimerActionDialog(it, TRAIN_TIMER) }
        TestApp.tap("Abbrechen")
        assertTrue(texts().any { "bleiben T1" in it }, "wer abbricht, verliert keine Einheiten: ${texts()}")
    }

    /** Whoever says yes to an order gets this one, also if the troops have left in the meantime. Then the server refuses it. */
    @Test
    fun aConfirmedOrderIsTheOneThatWasAsked() {
        val high = RULES.tierUnlockLevel(5)
        val rich = world.with { p ->
            p.copy(
                buildings = p.buildings.map { if (it.type == BuildingType.BARRACKS) it.copy(level = high) else it },
                troops = listOf(TroopDto(UnitType.INFANTRY, 1, 800, 0), TroopDto(UnitType.INFANTRY, 2, 900, 0)),
            )
        }
        open(rich)
        TestApp.tap("Maximum")
        val n = minOf(800, RULES.orderSize(BuildingType.BARRACKS, high))
        TestApp.tap(texts().single { "auf T5 aufwerten" in it })
        assertTrue(TestApp.sent.isEmpty(), "ein langer Auftrag fragt nach")
        TestApp.game.client.store.update { s -> s.copy(player = s.player!!.copy(troops = s.player!!.troops.filter { it.tier == 2 })) }
        TestApp.settle()
        TestApp.tap("Ja")
        assertEquals(UpgradeRequest(BuildingType.BARRACKS, 1, 5, n), ApiJson.decodeFromString(UpgradeRequest.serializer(), TestApp.sent.single().body))
    }

    /** Training works as before, whatever was chosen on the other side. */
    @Test
    fun trainingStaysAsItWas() {
        open(tab = "Ausbilden")
        TestApp.tap("T1")
        TestApp.tap("Maximum")
        TestApp.tap("# ausbilden")
        if (TestApp.sent.isEmpty()) TestApp.tap("Ja")
        assertTrue(TestApp.sent.single().toString().startsWith("""POST /api/train {"building":"BARRACKS","tier":1,"count":"""), "${TestApp.sent}")
        assertFalse(button("Maximum").isDisabled)
    }
}
