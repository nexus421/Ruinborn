package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.HeroesDialog
import bayern.kickner.ruinborn.shared.dto.HeroDto
import bayern.kickner.ruinborn.shared.dto.ItemCount
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import kotlin.test.Test
import kotlin.test.assertEquals

/** Handbooks go to a hero one by one or all together, and none is wasted (E-85). */
class HeroBooksTest {
    private val large = RULES.balance.items.heroBooks.getValue(ItemId.HERO_XP_L)
    private val last = RULES.balance.heroes.maxLevel - 1

    private fun open(hero: HeroDto, vararg books: ItemCount) {
        val world = normalWorld.with { it.copy(heroes = listOf(hero), items = books.toList()) }
        TestApp.start(world.state, world::answer)
        TestApp.open { HeroesDialog(it) }
    }

    /** A hero with exactly [missing] experience to go until the last level. */
    private fun almostDone(missing: Long) = RULES.heroXpForNext(last).let { HeroDto(HeroId.RHEA, last, it - missing, it) }

    private fun buttons() = TestApp.dialog!!.texts().map { it.shown() }.filter { it.endsWith(" geben") }
    private fun sent() = TestApp.sent.map { it.toString() }

    @Test
    fun everyKindHasItsOwnButtons() {
        open(HeroDto(HeroId.RHEA, 10, 0, 100), ItemCount(ItemId.HERO_XP_S, 7), ItemCount(ItemId.HERO_XP_L, 9))
        TestApp.tap("1 geben", near = "Heldenhandbuch klein (7)")
        TestApp.tap("Alle geben", near = "Heldenhandbuch klein (7)")
        TestApp.tap("1 geben", near = "Heldenhandbuch groß (9)")
        TestApp.tap("Alle geben", near = "Heldenhandbuch groß (9)")
        assertEquals(
            listOf("HERO_XP_S" to 1, "HERO_XP_S" to 7, "HERO_XP_L" to 1, "HERO_XP_L" to 9).map { (item, n) -> """POST /api/items/use {"item":"$item","count":$n,"heroId":"RHEA"}""" },
            sent(),
        )
    }

    /** The server would take every book, even those that no longer help. */
    @Test
    fun allTakesOnlyWhatIsMissingUntilTheLastLevel() {
        listOf(3 * large - 1 to 3, 3 * large to 3, 3 * large + 1 to 4).forEach { (missing, needed) ->
            open(almostDone(missing), ItemCount(ItemId.HERO_XP_L, 9))
            TestApp.tap("Alle geben")
            assertEquals(listOf("""POST /api/items/use {"item":"HERO_XP_L","count":$needed,"heroId":"RHEA"}"""), sent(), "es fehlen $missing")
        }
    }

    /** With one book, or if one is enough, "all" would be the same button twice. */
    @Test
    fun offersAllOnlyIfItIsMoreThanOne() {
        open(HeroDto(HeroId.RHEA, 10, 0, 100), ItemCount(ItemId.HERO_XP_L, 1))
        assertEquals(listOf("1 geben"), buttons())
        open(almostDone(large), ItemCount(ItemId.HERO_XP_L, 9))
        assertEquals(listOf("1 geben"), buttons())
    }

    @Test
    fun aHeroWhoCannotLearnGetsNoButtons() {
        open(HeroDto(HeroId.RHEA, last + 1, 0, 0), ItemCount(ItemId.HERO_XP_L, 9))
        assertEquals(emptyList(), buttons())
        open(HeroDto(HeroId.ZEUS, 1, 0, 100, unlocked = false, unlockHq = 100), ItemCount(ItemId.HERO_XP_L, 9))
        assertEquals(emptyList(), buttons())
    }
}
