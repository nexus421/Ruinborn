package bayern.kickner.ruinborn.client.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** German number and time formats for the UI. Number and unit are joined by a no-break space, so a line never ends between them. */
object Fmt {
    private val zone: ZoneId = ZoneId.of("Europe/Berlin")
    private val dateTime = DateTimeFormatter.ofPattern("dd.MM. HH:mm")
    private val date = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val time = DateTimeFormatter.ofPattern("HH:mm")

    /** Up to 9.999 exact, then with one decimal: 12.345 → "12,3k", 10.695.000 → "10,7M" (E-80), from a billion on "1,2 Mrd" (E-169). */
    fun num(n: Long): String {
        val v = kotlin.math.abs(n)
        val s = when {
            v < 10_000 -> grouped(v)
            // From here on rounding would give 1.000k.
            v < 999_950 -> tenths(v, 1_000) + "k"
            v < 999_950_000 -> tenths(v, 1_000_000) + "M"
            else -> tenths(v, 1_000_000_000) + "\u00A0Mrd"
        }
        return if (n < 0) "-$s" else s
    }

    private fun grouped(n: Long): String = n.toString().reversed().chunked(3).joinToString(".").reversed()

    /** [n] in units of [unit], rounded to one decimal that is left out if it is 0. */
    private fun tenths(n: Long, unit: Long): String {
        val t = (n + unit / 20) / (unit / 10)
        return grouped(t / 10) + if (t % 10 == 0L) "" else ",${t % 10}"
    }

    fun num(n: Int): String = num(n.toLong())

    /** The comma is set by hand: the Java in the desktop packages has no German formats, they would add 26 MB. */
    private fun decimal(v: Double, digits: Int): String = String.format(java.util.Locale.ROOT, "%.${digits}f", v).replace('.', ',')

    /** 24.0 → "24", 1.5 → "1,5" */
    fun num(v: Double): String = if (v == kotlin.math.floor(v) || v >= 10_000) num(v.toLong()) else decimal(v, 1)

    /** Readable duration: "1 h 43 min", "5 min 3 s", "12 s". */
    fun duration(ms: Long): String {
        val s = (ms + 999) / 1000
        val d = s / 86_400
        val h = (s % 86_400) / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return when {
            d > 0 -> "$d\u00A0d\u00A0$h\u00A0h"
            h > 0 -> "$h\u00A0h\u00A0$m\u00A0min"
            m > 0 -> if (sec > 0) "$m\u00A0min\u00A0$sec\u00A0s" else "$m\u00A0min"
            else -> "$sec\u00A0s"
        }
    }

    /** Countdown "01:02:03" or "02:13". */
    fun countdown(ms: Long): String {
        val s = ((ms.coerceAtLeast(0)) + 999) / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        // With the language of the device it could be digits the font does not have.
        fun two(v: Long) = v.toString().padStart(2, '0')
        return if (h > 0) "$h:${two(m)}:${two(sec)}" else "${two(m)}:${two(sec)}"
    }

    /** Remaining time without seconds while there is plenty of it: "5 Tage 12 h", "3 h 20 min", "04:10". */
    fun rough(ms: Long): String {
        val min = ms.coerceAtLeast(0) / 60_000
        return when {
            min >= 2880 -> "${min / 1440}\u00A0Tage\u00A0${min % 1440 / 60}\u00A0h"
            min >= 1440 -> "1\u00A0Tag\u00A0${min % 1440 / 60}\u00A0h"
            min >= 60 -> "${min / 60}\u00A0h\u00A0${min % 60}\u00A0min"
            else -> countdown(ms)
        }
    }

    /** How long ago something was: "gerade eben", "vor 12 min", "vor 3 h", "vor 2 Tagen". */
    fun age(ms: Long): String {
        val min = ms / 60_000
        return when {
            min < 1 -> "gerade eben"
            min < 60 -> "vor $min\u00A0min"
            min < 1440 -> "vor ${min / 60}\u00A0h"
            min < 2880 -> "vor 1\u00A0Tag"
            else -> "vor ${min / 1440}\u00A0Tagen"
        }
    }

    fun date(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).format(date)
    fun dateTime(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).format(dateTime)
    fun time(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).format(time)

    /** Percent with decimal comma: 0.05 → "5 %", 0.015 → "1,5 %". */
    fun percent(v: Double): String {
        val p = v * 100
        return if (kotlin.math.abs(p - kotlin.math.round(p)) < 1e-9) "${kotlin.math.round(p).toLong()}\u00A0%"
        else decimal(p, 1) + "\u00A0%"
    }
}
