package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What an alarm costs and what it brings (concept section 8, E-162). */
class AlarmRulesTest {
    private val rules = Rules(BalanceCodec.default)
    private fun wounded(healthy: Long, atHome: Long = healthy, march: Long = 9_999, beds: Long = 9_999) = rules.alarmWounded(healthy, atHome, march, beds)

    @Test
    fun aFifthButNeverTooMany() {
        assertEquals(200, wounded(1_000))
        assertEquals(150, wounded(1_000, atHome = 150))
        assertEquals(120, wounded(1_000, march = 120))
        assertEquals(40, wounded(1_000, beds = 40))
        assertEquals(0, wounded(1_000, beds = 0))
        assertEquals(0, wounded(1_000, beds = -3), "nach einem Abriss können es weniger Betten als Verwundete sein")
        assertEquals(0, wounded(1_000, atHome = 0))
        assertEquals(0, wounded(4), "abgerundet")
        assertEquals(0, wounded(0))
        for (n in 0L..3_000L step 5) assertEquals(n / 5, wounded(n), "$n")
    }

    /** Extras of round levels come once in the life of an account. */
    @Test
    fun theGiftIsThatOfTheHqWithoutExtras() {
        val milestones = rules.balance.hqGifts.milestones.keys
        assertTrue(50 in milestones && 100 in milestones)
        (1..100).filter { it !in milestones }.forEach { assertEquals(rules.hqGift(it).toSet(), rules.alarmGift(it).toSet(), "$it") }
        milestones.forEach { level ->
            val gift = rules.alarmGift(level)
            assertEquals(rules.hqGift(level).filter { it.chest != null }, gift.filter { it.chest != null })
            assertTrue(gift.none { it.cosmetic != null })
            assertEquals(rules.balance.hqGifts.byLevel.first { level <= it.maxHq }.items.map { it.item.name to it.count }, gift.mapNotNull { r -> r.item?.let { it.name to r.count } }, "$level")
        }
    }
}
