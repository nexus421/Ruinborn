package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.TileInfoDialog
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.shared.combat.guardForecast
import bayern.kickner.ruinborn.shared.model.FightRating
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** An outpost held by zombies can be attacked with a single march, like a zombie group (E-93). */
class OutpostAttackDialogTest {
    private fun open(at: Pair<Int, Int>, world: World = normalWorld): List<String> {
        TestApp.start(world.state, world::answer)
        TestApp.open { TileInfoDialog(it, at.first, at.second) }
        return texts()
    }

    private fun texts() = TestApp.dialog!!.texts().map { it.shown() }

    @Test
    fun attackAndRallyAreBothOffered() {
        val texts = open(HORDE_OUTPOST)
        assertTrue("Angreifen" in texts && "Sammelangriff starten" in texts, texts.toString())
    }

    /** A nest stays a matter for rallies, and so do the outposts of others. */
    @Test
    fun noSingleAttackElsewhere() {
        assertFalse("Angreifen" in open(NEST))
        assertFalse("Angreifen" in open(OWN_OUTPOST))
        val foreign = normalWorld.state.let { s ->
            val o = s.map.objects.values.single { it.kind == MapObjectKind.OUTPOST && it.x == HORDE_OUTPOST.first }
            s.copy(map = s.map.copy(objects = s.map.objects + (o.id to o.copy(allianceId = 6, allianceTag = "XXX"))))
        }
        TestApp.start(foreign) { normalWorld.answer(it)?.replace(""""site":6,"x":74,"y":50""", """"site":6,"x":74,"y":50,"allianceId":6,"allianceTag":"XXX"""") }
        TestApp.open { TileInfoDialog(it, HORDE_OUTPOST.first, HORDE_OUTPOST.second) }
        assertTrue(texts().any { "[XXX]" in it }, texts().toString())
        assertFalse("Angreifen" in texts())
    }

    /** Guards have fixed values like every zombie, so the app says beforehand how it will go. */
    @Test
    fun theDialogRatesTheFightAndDoesNotAskAboutTheShield() {
        open(HORDE_OUTPOST)
        TestApp.tap("Angreifen")
        val site = RULES.outpostSite(6)!!
        val guards = RULES.nest(RULES.outpostThreat(site, 0))
        assertTrue(Fmt.num(guards.power) in texts(), "Kampfkraft der Bewacher fehlt: ${texts()}")
        TestApp.tap("Maximum")
        assertTrue(FightRating.HOPELESS.label() in texts(), texts().toString())
        TestApp.tap("Angreifen")
        assertNull(TestApp.dialog, "keine Rückfrage")
        assertEquals(listOf("/api/marches"), TestApp.sent.map { it.path })
    }

    @Test
    fun withoutAnAllianceTheDialogSaysThatOneCanBeFoundedAlone() {
        val texts = open(HORDE_OUTPOST, normalWorld.with { it.copy(alliance = null) })
        assertTrue(texts.any { "nur für dich gründen" in it }, texts.toString())
        assertFalse("Angreifen" in texts)
        assertTrue(open(NEST, normalWorld.with { it.copy(alliance = null) }).any { "nur für dich gründen" in it })
    }

    @Test
    fun theForecastUsesTheGuards() {
        val army = listOf(TroopCount(UnitType.INFANTRY, 5, 2_500))
        val none = Bonuses.NONE
        assertEquals(FightRating.SUPERIOR, RULES.guardForecast(army.map { it.copy(count = 50_000) }, none, 1)!!.rating)
        assertEquals(FightRating.HOPELESS, RULES.guardForecast(army, none, 8)!!.rating)
        assertNull(RULES.guardForecast(emptyList(), none, 1))
    }
}
