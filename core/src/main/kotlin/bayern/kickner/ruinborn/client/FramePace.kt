package bayern.kickner.ruinborn.client

import kotlin.math.abs

/**
 * Keeps the app at 60 pictures per second and at 30 in the saver mode, whatever the display can do (concept section 12). All times in nanoseconds.
 *
 * The display still sets the beat: the wait ends a little before the next picture is due, so it appears with the beat that fits best.
 */
class FramePace {
    /** When the running frame should have started. */
    private var due = 0L

    /** A frame starts at [now]. On the beat, or after a break, the next ones are counted from here. In between the next one comes a little earlier. */
    fun begin(now: Long, saver: Boolean) {
        val late = now - due
        if (abs(late) < ON_BEAT_NS || abs(late) > length(saver)) due = now
    }

    /** The frame is drawn at [now]: how long to wait before it is handed to the display. */
    fun waitNs(now: Long, saver: Boolean): Long {
        due += length(saver)
        return (due - EARLY_NS - now).coerceAtLeast(0)
    }

    private fun length(saver: Boolean) = SECOND_NS / if (saver) SAVER_RATE else RATE

    companion object {
        const val RATE = 60
        const val SAVER_RATE = 30
        private const val SECOND_NS = 1_000_000_000L
        private const val EARLY_NS = 2_000_000L
        private const val ON_BEAT_NS = 1_000_000L
    }
}
