package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.HqGiftDialog
import bayern.kickner.ruinborn.client.dialog.QueueDialog
import bayern.kickner.ruinborn.client.testMarch
import bayern.kickner.ruinborn.client.ui.QueueKind
import bayern.kickner.ruinborn.shared.dto.IncomingDto
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Where the emergency recall can be found and what it says (E-98). */
class EmergencyRecallTest {
    private val now = System.currentTimeMillis()
    private val soon = now + 3_600_000
    private val attack = IncomingDto(91, "Kim", MarchKind.ATTACK, soon)

    private fun march(id: Long, kind: MarchKind, state: MarchState = MarchState.OUTBOUND, arriveAt: Long = soon) =
        testMarch(id, kind, state, now, arriveAt, listOf(TroopCount(UnitType.INFANTRY, 1, 620)))

    private fun start(marches: List<MarchDto>, readyAt: Long? = 0, incoming: List<IncomingDto> = listOf(attack), change: (PlayerState) -> PlayerState = { it }) {
        val world = normalWorld.with { change(it.copy(marches = marches, incoming = incoming, emergencyRecallAt = readyAt)) }
        TestApp.start(world.state, world::answer)
    }

    private fun screen() = TestApp.stage.root.texts().map { it.shown() }.toList()
    private fun dialog() = TestApp.dialog!!.texts().map { it.shown() }.toList()
    private fun list() = TestApp.open { QueueDialog(it, QueueKind.MARCHES) }.texts().map { it.shown() }.toList()
    private fun sent() = TestApp.sent.map { it.toString() }

    private val two = listOf(march(1, MarchKind.ATTACK), march(2, MarchKind.GATHER))

    // ---------------------------------------------------------------- Banner

    @Test
    fun theBannerOfAnAttackBringsEverybodyHome() {
        start(two)
        TestApp.tap(BANNER)
        assertEquals(emptyList(), sent(), "erst nach der Rückfrage")
        TestApp.tap("Rückruf")
        assertEquals(listOf("POST /api/marches/emergency-recall"), sent())
        assertNull(TestApp.dialog)
    }

    @Test
    fun itIsOnTheMapToo() {
        start(two)
        TestApp.showMap()
        assertTrue(BANNER in screen())
    }

    @Test
    fun theBannerOnlyOffersWhatWouldWorkNow() {
        start(two, readyAt = null)
        assertFalse(BANNER in screen(), "noch nicht freigeschaltet")
        start(two, readyAt = soon)
        assertFalse(BANNER in screen(), "noch nicht bereit")
        start(listOf(march(1, MarchKind.GARRISON, MarchState.STATIONED)))
        assertFalse(BANNER in screen(), "niemand kommt heim")
        start(two, incoming = emptyList())
        assertFalse(BANNER in screen(), "kein Angriff")
    }

    /** A scout does no harm, and at an outpost the troops at home are of no use. */
    @Test
    fun onlyAttacksOnThePlayerCount() {
        start(two, incoming = listOf(attack.copy(kind = MarchKind.SCOUT), attack.copy(marchId = 92, target = "Regierungsviertel")))
        assertFalse(BANNER in screen())
    }

    @Test
    fun severalAttacksHaveOneButton() {
        start(two, incoming = listOf(attack.copy(kind = MarchKind.SCOUT), attack.copy(marchId = 92), attack.copy(marchId = 93)))
        assertEquals(1, screen().count { it == BANNER })
    }

    /** Nothing tells the app that the time is over, it has to notice by itself. */
    @Test
    fun theButtonAppearsWhenTheRecallIsReadyAgain() {
        start(two, readyAt = System.currentTimeMillis() + 300)
        assertFalse(BANNER in screen())
        Thread.sleep(400)
        // The screen looks at the clock with every frame.
        TestApp.game.shownScreen.render(0f)
        assertTrue(BANNER in screen())
    }

    // ---------------------------------------------------------------- List of marches

    @Test
    fun theListOffersIt() {
        start(two)
        val texts = list()
        assertTrue("Notfall-Rückruf" in texts && "2 Märsche sind in 3 Sekunden zu Hause." in texts, texts.toString())
        TestApp.tap("Rückruf")
        TestApp.tap("Rückruf")
        assertEquals(listOf("POST /api/marches/emergency-recall"), sent())
    }

    @Test
    fun theListSaysWhenItIsReadyAgain() {
        start(two, readyAt = now + 3 * 3_600_000 + 25 * 60_000)
        val texts = list()
        assertTrue("Wieder bereit in" in texts && texts.any { it.startsWith("3:2") }, texts.toString())
        assertFalse("Rückruf" in texts)
    }

    @Test
    fun theOpenListOffersItAsSoonAsItIsReady() {
        start(two, readyAt = System.currentTimeMillis() + 300)
        assertFalse("Rückruf" in list())
        Thread.sleep(400)
        TestApp.settle()
        assertTrue("Rückruf" in dialog(), dialog().toString())
    }

    @Test
    fun withoutAnybodyToCallItIsJustReady() {
        start(listOf(march(1, MarchKind.REINFORCE, MarchState.STATIONED)))
        val texts = list()
        assertTrue("Notfall-Rückruf" in texts && "Bereit" in texts, texts.toString())
        assertFalse("Rückruf" in texts)
    }

    @Test
    fun belowItsLevelItIsNotThere() {
        start(two, readyAt = null)
        assertFalse("Notfall-Rückruf" in list())
        start(two)
        assertFalse("Notfall-Rückruf" in TestApp.open { QueueDialog(it, QueueKind.SCOUTS) }.texts().map { it.shown() })
    }

    // ---------------------------------------------------------------- Question

    @Test
    fun theQuestionNamesWhoComesAndWhoStays() {
        start(two + march(3, MarchKind.GARRISON, MarchState.STATIONED) + march(4, MarchKind.SCOUT) + march(5, MarchKind.GATHER, MarchState.RETURNING, now + 1_000))
        TestApp.tap(BANNER)
        val text = dialog().joinToString("\n")
        assertTrue("2 Märsche mit 1.240 Einheiten kommen sofort heim." in text, text)
        assertTrue("Nicht dabei: Aufklärung, Besatzung." in text, text)
        assertTrue("in 4 h wieder bereit" in text, text)
        TestApp.tap("Abbrechen")
        assertEquals(emptyList(), sent())
    }

    @Test
    fun aSingleMarch() {
        start(two.take(1))
        assertTrue("1 Marsch ist in 3 Sekunden zu Hause." in list())
        TestApp.tap("Rückruf")
        val text = dialog().joinToString("\n")
        assertTrue("1 Marsch mit 620 Einheiten kommt sofort heim." in text, text)
        assertFalse("Nicht dabei" in text, text)
    }

    // ---------------------------------------------------------------- Announcement

    @Test
    fun theGiftWindowOfLevelTenAnnouncesIt() {
        start(emptyList())
        fun news(level: Int) = TestApp.open { HqGiftDialog(it, listOf(level), preview = true) }.texts().map { it.shown() }.toList()
        assertTrue("Neu: Notfall-Rückruf" in news(10))
        assertFalse("Neu: Notfall-Rückruf" in news(9))
    }

    private companion object {
        const val BANNER = "Alle zurückbeordern"
    }
}
