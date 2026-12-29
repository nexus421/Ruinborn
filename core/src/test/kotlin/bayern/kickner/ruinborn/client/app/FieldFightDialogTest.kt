package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.TileInfoDialog
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.model.MarchKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Somebody gathers on the field already: the dialog says that the own march will fight for it, or why it would not (E-120). */
class FieldFightDialogTest {
    private fun open(w: World): List<String> {
        TestApp.start(w.state, w::answer)
        TestApp.open { TileInfoDialog(it, FIELD.first, FIELD.second) }
        return texts()
    }

    private fun texts() = TestApp.dialog!!.texts().map { it.shown() }

    @Test
    fun theDialogSaysThatTheMarchWillFight() {
        val texts = open(normalWorld.contested())
        assertTrue("Hier sammelt Kim." in texts, "$texts")
        assertTrue(texts.any { "greift an" in it && "sammelt nach einem Sieg weiter" in it }, "$texts")
        assertFalse("Sammelmarsch angreifen" in texts || "Sammeln" in texts, "ein Knopf für beides: $texts")
        TestApp.tap("Angreifen und sammeln")
        assertTrue(texts().any { "Kim" in it }, "auch beim Losschicken: ${texts()}")
        TestApp.tap("Maximum")
        TestApp.tap("Sammeln")
        assertEquals(MarchKind.GATHER, ApiJson.decodeFromString(MarchRequest.serializer(), TestApp.sent.single().body).kind)
    }

    @Test
    fun noGatheringWhereNobodyWouldFight() {
        assertFalse("Sammeln" in open(normalWorld.contested(ALLY, 5)), "Mitglied der eigenen Allianz")
        assertFalse("Sammeln" in open(normalWorld.contested(hq = 1)), "zu großer Abstand")
        val shield = normalWorld.with { it.copy(shieldUntil = Long.MAX_VALUE) }
        val texts = open(shield.contested())
        assertFalse("Sammeln" in texts, "$texts")
        assertTrue(texts.any { "Solange du geschützt bist" in it }, "$texts")
        assertTrue("Sammelmarsch angreifen" in texts, "angreifen darf man trotzdem")
    }

    @Test
    fun withoutTheMachinesOnlyTheAttackIsLeft() {
        val w = normalWorld.contested()
        val big = w.state.map.objects.mapValues { (_, o) -> if (o.x to o.y == FIELD) o.copy(level = 5) else o }
        val texts = open(World(w.state.copy(map = w.state.map.copy(objects = big)), emptyMap()))
        assertFalse("Sammeln" in texts, "$texts")
        assertTrue(texts.any { "fehlen dir die Maschinen" in it }, "$texts")
        assertTrue("Sammelmarsch angreifen" in texts)
    }
}
