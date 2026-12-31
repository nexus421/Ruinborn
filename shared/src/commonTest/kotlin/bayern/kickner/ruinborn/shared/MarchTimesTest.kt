package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Marches are twice as fast as they were, the way back takes half as long as the way there (E-163), and scouts follow the vehicles (E-164). */
class MarchTimesTest {
    private val b = BalanceCodec.default
    private val rules = Rules(b)

    private fun loaded(own: String) = BalanceCodec.load(own).let { (balance, problems) -> balance ?: error("$problems") }

    @Test
    fun secondsPerTile() {
        assertEquals(listOf(6.0, 5.0, 3.0), listOf(UnitType.INFANTRY, UnitType.SHOOTER, UnitType.VEHICLE).map { b.units.getValue(it).secPerTile })
        assertEquals(1.5, b.scouting.secPerTile)
    }

    @Test
    fun theWayBackTakesHalfAsLong() {
        assertEquals(60_000, rules.marchTimeMs(10.0, 6.0))
        assertEquals(30_000, rules.homeTimeMs(10.0, 6.0))
        assertEquals(15_000, rules.homeTimeMs(10.0, 6.0, marchSpeedBonus = 1.0))
        assertEquals(1_000, rules.homeTimeMs(0.0, 6.0), "nobody is home before he has set out")
        assertEquals(2_000, Rules(b, 20.0).homeTimeMs(10.0, 6.0), "the game speed counts as on the way there")
    }

    /** Whatever the file of a server says. */
    @Test
    fun scoutsAreAlwaysTwiceAsFastAsVehicles() {
        assertEquals(2.0, loaded("""{"units":{"VEHICLE":{"secPerTile":4}}}""").scouting.secPerTile)
        assertEquals(1.5, loaded("""{"scouting":{"secPerTile":9}}""").scouting.secPerTile)
        assertEquals(1.5, loaded("").scouting.secPerTile)
        assertEquals(b, loaded(""))
    }

    @Test
    fun theShareOfTheWayBackIsChecked() {
        fun problems(v: String) = BalanceCodec.load("""{"marches":{"returnTime":$v}}""").second
        listOf("0", "-0.5", "1.5").forEach { v -> assertTrue(problems(v).any { "marches.returnTime" in it }, v) }
        listOf("0.1", "0.5", "1").forEach { v -> assertEquals(emptyList(), problems(v), v) }
    }
}
