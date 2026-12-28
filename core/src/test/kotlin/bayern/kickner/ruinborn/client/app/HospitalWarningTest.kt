package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.MarchDialog
import bayern.kickner.ruinborn.client.dialog.MarchMode
import bayern.kickner.ruinborn.client.dialog.bonuses
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.shared.combat.zombieForecast
import bayern.kickner.ruinborn.shared.dto.HeroDto
import bayern.kickner.ruinborn.shared.dto.TroopDto
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Before the march leaves, everybody can see whether the hospital has room for the worst case (E-121). */
class HospitalWarningTest {
    /** [troops] infantry T5 at home, [wounded] of 4,000 places taken. */
    private fun world(wounded: Int, troops: Int = 5_000) = normalWorld.with { p ->
        p.copy(
            troops = listOf(TroopDto(UnitType.INFANTRY, 5, troops, wounded)), marches = emptyList(),
            heroes = listOf(HeroDto(HeroId.RHEA, 1, 0, 100, null, unlocked = true, unlockHq = 1)),
            limits = p.limits.copy(hospitalCapacity = 4_000),
        )
    }

    private fun open(w: World, at: Pair<Int, Int>, mode: MarchMode = MarchMode.Normal(MarchKind.ATTACK), level: Int? = null): List<String> {
        val map = w.state.map.let { m -> m.copy(objects = m.objects.mapValues { (_, o) -> if (o.x to o.y == at && level != null) o.copy(level = level) else o }) }
        TestApp.start(w.state.copy(map = map), w::answer)
        TestApp.open { MarchDialog(it, mode, at.first, at.second) }
        return texts()
    }

    private fun texts() = TestApp.dialog!!.texts().map { it.shown() }
    private fun units() = texts().first { "Einheiten" in it && " von " in it }.substringBefore(" von").filter { it.isDigit() }.toLong()

    @Test
    fun enoughRoomIsSaidCalmly() {
        open(world(wounded = 800), ZOMBIES, level = 1)
        TestApp.tap("Maximum")
        assertTrue("Genug Platz im Lazarett" in texts(), "${texts()}")
        assertTrue("3.200 Plätze frei, niemand stirbt." in texts(), "${texts()}")
    }

    @Test
    fun tooLittleRoomNamesTheUnitsThatCouldDie() {
        val w = world(wounded = 800)
        open(w, ZOMBIES, level = 30)
        TestApp.tap("Maximum")
        val army = listOf(TroopCount(UnitType.INFANTRY, 5, units().toInt()))
        val bonuses = w.player.bonuses(RULES) + Bonuses.hero(RULES.balance, HeroId.RHEA, 1)
        val worst = RULES.zombieForecast(army, bonuses, 30)!!.lossMax
        assertTrue(worst > 3_200, "$worst")
        assertTrue("Im Lazarett sind nur 3.200 Plätze frei" in texts(), "${texts()}")
        assertTrue("Bis zu ${Fmt.num(worst - 3_200)} Einheiten könnten sterben." in texts(), "${texts()}")
        TestApp.tap("Angreifen")
        assertEquals(listOf("/api/marches"), TestApp.sent.map { it.path }, "die Warnung hält niemanden auf")
    }

    @Test
    fun aFullHospitalHasNoPlaceAtAll() {
        open(world(wounded = 4_100), ZOMBIES, level = 30)
        TestApp.tap("Maximum")
        assertTrue("Im Lazarett ist kein Platz frei" in texts(), "${texts()}")
    }

    @Test
    fun oneIsSpelledOut() {
        open(world(wounded = 3_999, troops = 2), ENEMY_BASE)
        TestApp.tap("Maximum")
        assertTrue("Im Lazarett ist nur 1 Platz frei" in texts(), "${texts()}")
        assertTrue("Eine Einheit könnte sterben." in texts(), "${texts()}")
    }

    /** Nobody knows how a fight against a player ends, and whoever joins a rally only sees the own troops. */
    @Test
    fun withoutAForecastTheWholeMarchCounts() {
        listOf(ENEMY_BASE to MarchMode.Normal(MarchKind.ATTACK), ENEMY_BASE to MarchMode.RallyCreate, NEST to MarchMode.RallyJoin(32, 44, 41)).forEach { (at, mode) ->
            open(world(wounded = 800), at, mode)
            TestApp.tap("Maximum")
            assertTrue("Bis zu ${Fmt.num(units() - 3_200)} Einheiten könnten sterben." in texts(), "$mode: ${texts()}")
        }
    }

    @Test
    fun onlyWhereThereIsAFight() {
        fun hospital() = texts().any { "Lazarett" in it }
        open(world(0), FIELD, MarchMode.Normal(MarchKind.GATHER))
        assertFalse(hospital(), "freies Feld")
        open(world(0), ALLY_BASE, MarchMode.Normal(MarchKind.REINFORCE))
        assertFalse(hospital(), "Verstärkung")
        open(world(0).contested(), FIELD, MarchMode.Normal(MarchKind.GATHER))
        assertTrue(hospital(), "um dieses Feld wird gekämpft: ${texts()}")
    }
}
