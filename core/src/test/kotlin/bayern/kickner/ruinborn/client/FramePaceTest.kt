package bayern.kickner.ruinborn.client

import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** At most 60 pictures per second and 30 in the saver mode, whatever the display can do. */
class FramePaceTest {
    private val pace = FramePace()

    /** Starts of all frames within [seconds] on a display with [hz]. Drawing takes [work] ms, the picture appears with the next beat of the display. */
    private fun starts(hz: Double, saver: Boolean = false, work: Double = 4.0, seconds: Double = 10.0, from: Long = 0): List<Long> = buildList {
        val beat = 1e9 / hz
        var t = from
        while (t < from + seconds * 1e9) {
            add(t)
            pace.begin(t, saver)
            t += (work * 1e6).toLong()
            t += pace.waitNs(t, saver)
            t = (ceil(t / beat) * beat).toLong()
        }
    }

    @Test
    fun sixtyPicturesOnEveryDisplay() = listOf(60.0, 59.94, 60.1, 90.0, 120.0, 144.0).forEach { hz ->
        val n = starts(hz).size / 10.0
        assertTrue(n in 58.9..60.2, "$hz Hz: $n Bilder pro Sekunde")
    }

    @Test
    fun thirtyInTheSaverMode() = listOf(60.0, 90.0, 120.0, 144.0).forEach { hz ->
        val n = starts(hz, saver = true).size / 10.0
        assertTrue(n in 29.0..30.2, "$hz Hz: $n Bilder pro Sekunde")
    }

    /** On displays with 60 or 120 beats every picture stays equally long, nothing stutters. */
    @Test
    fun theBeatIsEven() = listOf(60.0, 60.1, 120.0).forEach { hz ->
        val gaps = starts(hz).zipWithNext { a, b -> b - a }
        assertTrue(gaps.max() - gaps.min() < 200_000, "$hz Hz: ${gaps.min()} bis ${gaps.max()} ns")
    }

    @Test
    fun aSlowPhoneIsNeverSlowedDownFurther() {
        val n = starts(60.0, work = 20.0).size / 10.0
        assertTrue(n in 29.9..30.2, "$n")
        pace.begin(0, false)
        assertEquals(0, pace.waitNs(25_000_000, false))
    }

    /** The app comes back after an hour: no hurry to make up for the time. */
    @Test
    fun nothingIsCaughtUpAfterABreak() {
        starts(120.0, seconds = 1.0)
        val n = starts(120.0, seconds = 1.0, from = 3_600_000_000_000).size
        assertTrue(n in 59..61, "$n")
        assertTrue(starts(120.0, saver = true, seconds = 1.0, from = 7_200_000_000_000).size in 29..31, "auch beim Umschalten")
    }
}
