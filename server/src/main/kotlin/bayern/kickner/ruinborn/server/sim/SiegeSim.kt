package bayern.kickner.ruinborn.server.sim

import bayern.kickner.ruinborn.shared.balance.AlarmPlan
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.SiegeBalance
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeLadder
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.SiegeTheme
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.SiegeWaves
import bayern.kickner.ruinborn.shared.siege.TICKS
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.stream.IntStream

/**
 * Finds the strength of every alarm for every HQ level. A bit of luck decides a lot in ten waves, so each alarm is played through beforehand: the
 * hardest strength at which a decent player wins nine of ten attempts and a slow one six, and then ten percent easier. In the end everybody wins every
 * second attempt, even if the wall is one level behind.
 *
 * Levels in between are never estimated. One more plot or tower level changes too much: with 19 fixed points some alarms in between were almost
 * impossible to win.
 */
class SiegeRehearsal(private val b: SiegeBalance, private val maxHq: Int = 100) {
    private val ladder = SiegeLadder(b, maxHq)

    private class Player(val skill: Double, val pause: Int, val wins: Int)

    fun plan(seed: Int, theme: SiegeTheme): AlarmPlan {
        val levels = maxHq - b.alarm.fromHq + 1
        val blocks = (0 until levels step BLOCK).toList().parallelStream().map { from -> block(seed, theme, from, minOf(levels, from + BLOCK)) }.toList()
        return AlarmPlan(seed, theme, blocks.flatten().joinToString(" "))
    }

    /** Strength for the HQ levels [from] until [to], counted from the first one with alarms. Neighbors are similar, so each search begins where the last one ended. */
    fun block(seed: Int, theme: SiegeTheme, from: Int, to: Int): List<Int> {
        var at = START
        return (from until to).map { i ->
            val hq = b.alarm.fromHq + i
            if (canBeWon(seed, theme, hq, at)) while (at > 0 && canBeWon(seed, theme, hq, at - 1)) at--
            else do {
                at++
                check(at < STRENGTHS.size) { "Alarm $seed ist auf HQ $hq selbst mit ${STRENGTHS.last()} % nicht zu schaffen, nimm einen anderen Startwert" }
            } while (canBeWon(seed, theme, hq, at).not())
            confirm(seed, theme, hq, easier(STRENGTHS[at]))
        }
    }

    private fun easier(strength: Int) = (strength * 9 + 5) / 10

    /**
     * The search takes the hardest strength that was won often enough, now and then a lucky one. So every result is played again, with other
     * attempts, a wall that lags behind and three kinds of players. As long as one of them wins less than [FAIR] of twenty, the horde gets easier.
     */
    fun confirm(seed: Int, theme: SiegeTheme, hq: Int, strength: Int): Int {
        var s = strength
        while (isFair(SiegeConfig(seed, hq, SiegeMode.ALARM, theme = theme, strength = s, wall = hq - 1)).not()) s = easier(s)
        return s
    }

    private fun isFair(config: SiegeConfig): Boolean {
        val waves = SiegeWaves(b)
        return WITNESSES.all { p ->
            fun won(from: Int, to: Int) = (from until to).count { n -> playSiege(b, config, p.skill, p.pause, SECOND_ROUND + n, waves, ladder).end == SiegeEnd.WON }
            val first = won(0, 6)
            // Clear cases are settled after six attempts.
            first >= p.wins || first + won(6, 20) >= FAIR
        }
    }

    private fun canBeWon(seed: Int, theme: SiegeTheme, hq: Int, at: Int): Boolean {
        val config = SiegeConfig(seed, hq, SiegeMode.ALARM, theme = theme, strength = STRENGTHS[at])
        // Shared by the attempts, it only remembers how the life grows.
        val waves = SiegeWaves(b)
        return PLAYERS.all { p ->
            var won = 0
            var tried = 0
            while (tried < ATTEMPTS && won < p.wins && won + ATTEMPTS - tried >= p.wins) if (playSiege(b, config, p.skill, p.pause, tried++, waves, ladder).end == SiegeEnd.WON) won++
            won >= p.wins
        }
    }

    companion object {
        /** From hard to easy, in percent. */
        private val STRENGTHS = listOf(175, 160, 145, 130, 118, 108, 100, 92, 85, 78, 71, 65, 59, 53, 48, 43, 39, 35, 31, 28, 25)
        private const val START = 7
        private const val ATTEMPTS = 10

        /** So many levels are searched one after the other. Each block begins anew, so a test can check single ones. */
        const val BLOCK = 12
        private val PLAYERS = listOf(Player(0.65, 110, 9), Player(0.5, 220, 6))

        private val WITNESSES = listOf(Player(1.0, 110, 5), Player(0.65, 110, 5), Player(0.5, 220, 5))
        private const val SECOND_ROUND = 1_000
        private const val FAIR = 10
    }
}

/**
 * `./gradlew :server:rehearseAlarms` plays every alarm of `balance.json` again and writes the strengths back. Needed after every change of the
 * minigame's numbers, takes about ten minutes. `./gradlew :server:siegeSim` shows how far test players come.
 */
object SiegeSim {
    @JvmStatic
    fun main(args: Array<String>) {
        val b = BalanceCodec.default.siege
        if (args.firstOrNull() == "rehearse") rehearse(b, File(args[1])) else measure(b, args.firstOrNull()?.toInt() ?: 40)
    }

    private fun rehearse(b: SiegeBalance, file: File) {
        val rehearsal = SiegeRehearsal(b)
        var text = file.readText()
        b.alarm.list.forEachIndexed { i, old ->
            val new = rehearsal.plan(old.seed, old.theme)
            println("Alarm ${i + 1} ${new.theme}: ${new.strengths().min()} bis ${new.strengths().max()} %, ${new.strengths().zip(old.strengths()).count { (a, o) -> a != o }} von ${new.strengths().size} Stufen geändert")
            // Every alarm has a line of its own, everything else in the file stays as it is.
            val line = Regex("""(\{ "seed": ${old.seed}, "theme": "${old.theme}", "strength": )"[0-9 ]*"""")
            check(line.containsMatchIn(text)) { "Zeile für Alarm ${old.seed} fehlt in ${file.path}" }
            text = line.replace(text) { it.groupValues[1] + "\"${new.strength}\"" }
        }
        file.writeText(text)
    }

    private fun measure(b: SiegeBalance, runs: Int) {
        val ladder = SiegeLadder(b)
        println("Unendlich, je $runs Läufe eines ordentlichen Testspielers\nHQ   Wellen (10 %, Mitte, 90 %)   Minuten   Schaden je Turm in %")
        listOf(1, 5, 12, 20, 35, 60, 100).forEach { hq ->
            val done = ConcurrentLinkedQueue<SiegeRun>()
            IntStream.range(0, runs).parallel().forEach { i -> done += playSiege(b, SiegeConfig(1000 + i * 7919 + hq, hq), 1.0, 110, ladder = ladder) }
            val held = done.map { it.held }.sorted()
            val damage = SiegeTower.entries.associateWith { t -> done.map { it.stats.damage[t.ordinal] / it.stats.damage.sum() }.average() * 100 }.filterValues { it >= 1 }
            println("%-4d %3d %3d %3d %21d       %s".format(hq, held[runs / 10], held[runs / 2], held[runs * 9 / 10], done.map { it.step }.sorted()[runs / 2] / TICKS / 60, damage.entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value.toInt()}" }))
        }
        println("Alarme, je 5 Versuche: gewonnen in %, Mauer auf HQ-Stufe / eine Stufe zurück")
        listOf(5, 8, 11, 16, 24, 38, 57, 83, 100).forEach { hq ->
            fun won(skill: Double, pause: Int, wall: Int): Long {
                val all = b.alarm.list.flatMap { a -> (50 until 55).map { a to it } }
                return all.parallelStream().filter { (a, n) -> playSiege(b, SiegeConfig(a.seed, hq, SiegeMode.ALARM, theme = a.theme, strength = a.strengths()[hq - b.alarm.fromHq], wall = wall), skill, pause, n, ladder = ladder).end == SiegeEnd.WON }.count() * 100 / all.size
            }
            println("%-4d ordentlich %3d / %3d   unsicher %3d / %3d".format(hq, won(1.0, 110, hq), won(1.0, 110, hq - 1), won(0.5, 220, hq), won(0.5, 220, hq - 1)))
        }
    }
}
