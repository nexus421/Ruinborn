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

    /** 12345 → "12.345" */
    fun num(n: Long): String {
        val s = kotlin.math.abs(n).toString().reversed().chunked(3).joinToString(".").reversed()
        return if (n < 0) "-$s" else s
    }

    fun num(n: Int): String = num(n.toLong())

    /** The comma is set by hand: the Java in the desktop packages has no German formats, they would add 26 MB. */
    private fun decimal(v: Double, digits: Int): String = String.format(java.util.Locale.ROOT, "%.${digits}f", v).replace('.', ',')

    /** 24.0 → "24", 1.5 → "1,5" */
    fun num(v: Double): String = if (v == kotlin.math.floor(v)) num(v.toLong()) else decimal(v, 1)

    /** Short form for tight bars: 12.345 → "12,3 Tsd.", 1.234.567 → "1,23 Mio." */
    fun short(n: Long): String = when {
        n >= 10_000_000 -> decimal(n / 1_000_000.0, 1) + "\u00A0Mio."
        n >= 1_000_000 -> decimal(n / 1_000_000.0, 2) + "\u00A0Mio."
        n >= 100_000 -> "${n / 1000}\u00A0Tsd."
        n >= 10_000 -> decimal(n / 1000.0, 1) + "\u00A0Tsd."
        else -> num(n)
    }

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
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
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
