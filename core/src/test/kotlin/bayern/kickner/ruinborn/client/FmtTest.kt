package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.ui.Fmt
import kotlin.test.Test
import kotlin.test.assertEquals

class FmtTest {
    @Test
    fun wholeNumbersHaveNoDecimals() {
        assertEquals("24", Fmt.num(24.0))
        assertEquals("1,5", Fmt.num(1.5))
    }

    private fun String.plain() = replace('\u00A0', ' ')

    @Test
    fun shortNumbers() {
        assertEquals("9.999", Fmt.short(9_999))
        assertEquals("12,3 Tsd.", Fmt.short(12_345).plain())
        assertEquals("123 Tsd.", Fmt.short(123_456).plain())
        assertEquals("1,23 Mio.", Fmt.short(1_234_567).plain())
        assertEquals("-1.234", Fmt.num(-1_234))
    }

    @Test
    fun durations() {
        assertEquals("1 d 1 h", Fmt.duration(90_000_000).plain())
        assertEquals("1 h 43 min", Fmt.duration(103 * 60_000L).plain())
        assertEquals("5 min 3 s", Fmt.duration(303_000).plain())
        assertEquals("5 min", Fmt.duration(300_000).plain())
        assertEquals("1 s", Fmt.duration(1).plain())
    }

    @Test
    fun roughRemainingTime() {
        val hour = 3_600_000L
        assertEquals("5 Tage 12 h", Fmt.rough(132 * hour).plain())
        assertEquals("1 Tag 2 h", Fmt.rough(26 * hour).plain())
        assertEquals("3 h 20 min", Fmt.rough(200 * 60_000L).plain())
        assertEquals("04:10", Fmt.rough(250_000))
        assertEquals("00:00", Fmt.rough(-5))
    }

    @Test
    fun ageOfAnEvent() {
        assertEquals("gerade eben", Fmt.age(-1_000), "die Uhr des Servers geht etwas vor")
        assertEquals("vor 12 min", Fmt.age(12 * 60_000L).plain())
        assertEquals("vor 3 h", Fmt.age(180 * 60_000L).plain())
        assertEquals("vor 1 Tag", Fmt.age(1_500 * 60_000L).plain())
        assertEquals("vor 2 Tagen", Fmt.age(2_900 * 60_000L).plain())
    }

    /** Number and unit stay on one line, so there is no plain space in any of them. */
    @Test
    fun noLineBreakBetweenNumberAndUnit() {
        listOf(Fmt.short(50_000), Fmt.short(500_000), Fmt.short(5_000_000), Fmt.percent(0.05), Fmt.percent(0.015), Fmt.duration(90_000_000), Fmt.rough(200_000_000)).forEach { s ->
            assertEquals(-1, s.indexOf(' '), s)
        }
        assertEquals("1,5 %", Fmt.percent(0.015).plain())
    }
}
