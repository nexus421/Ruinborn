package bayern.kickner.ruinborn.shared.siege

/**
 * Random numbers of a run (Mulberry32). An own generator because the one of Kotlin may change with a version, and then app and server would
 * no longer play the same run.
 */
class SiegeRandom(seed: Int) {
    private var state = seed

    /** From 0 up to, but not including, 1. */
    fun next(): Double {
        state += 0x6D2B79F5
        var t = (state xor (state ushr 15)) * (1 or state)
        t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
        return (t xor (t ushr 14)).toUInt().toDouble() / 4294967296.0
    }

    fun below(n: Int): Int = (next() * n).toInt()

    fun <T> shuffled(list: List<T>): List<T> {
        val out = list.toMutableList()
        for (i in out.size - 1 downTo 1) {
            val j = below(i + 1)
            val x = out[i]
            out[i] = out[j]
            out[j] = x
        }
        return out
    }
}
