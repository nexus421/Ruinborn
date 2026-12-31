package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.sim.SiegeRehearsal
import bayern.kickner.ruinborn.server.sim.playSiege
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeLadder
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Demanding, but everybody can do it: that is what the owner wants from an alarm. */
class SiegeAlarmTest {
    private val b = BalanceCodec.default.siege
    private val first = b.alarm.fromHq

    /** Whoever changes a number of the minigame has to rehearse the alarms again. Checks a few of them, all of them take ten minutes. */
    @Test
    fun theAlarmsWereRehearsedWithTheseNumbers() {
        val rehearsal = SiegeRehearsal(b)
        listOf(0 to 0, 5 to 1, 10 to 4, 15 to 6, 19 to 2, 23 to 7).forEach { (i, block) ->
            val a = b.alarm.list[i]
            val level = block * SiegeRehearsal.BLOCK
            assertEquals(listOf(a.strengths()[level]), rehearsal.block(a.seed, a.theme, level, level + 1), "Alarm ${i + 1} auf HQ ${first + level} ist nicht geprobt: ./gradlew :server:rehearseAlarms")
        }
    }

    /** Nobody is asked for more than one try, but in the 24 hours everybody has as many as they like. */
    @Test
    fun everybodyCanWinThem() {
        val ladder = SiegeLadder(b)
        listOf(5, 8, 11, 17, 26, 41, 63, 88, 100).forEach { hq ->
            fun won(skill: Double, pause: Int, wall: Int): List<Double> = b.alarm.list.parallelStream().map { a ->
                (100 until 100 + TRIES).count { n -> playSiege(b, SiegeConfig(a.seed, hq, SiegeMode.ALARM, theme = a.theme, strength = a.strengths()[hq - first], wall = wall), skill, pause, n, ladder = ladder).end == SiegeEnd.WON } / TRIES.toDouble()
            }.toList()
            listOf(hq, hq - 1).forEach { wall ->
                val decent = won(1.0, 110, wall)
                val slow = won(0.5, 220, wall)
                assertTrue(decent.average() >= 0.9, "HQ $hq, Mauer $wall: ordentlicher Spieler gewinnt nur ${decent.average()}")
                assertTrue(slow.average() >= 0.6, "HQ $hq, Mauer $wall: unsicherer Spieler gewinnt nur ${slow.average()}")
                assertTrue((decent.zip(slow) { d, s -> maxOf(d, s) }).min() >= 0.35, "HQ $hq, Mauer $wall: ein Alarm ist zu schwer")
            }
        }
    }

    /** A higher HQ is worth something here as well. */
    @Test
    fun aHigherHqComesFarther() {
        val ladder = SiegeLadder(b)
        val waves = listOf(1, 5, 12, 20, 35, 60, 100).map { hq ->
            (0 until 24).toList().parallelStream().map { i -> playSiege(b, SiegeConfig(1000 + i * 7919 + hq, hq), 1.0, 110, ladder = ladder).held }.toList().average()
        }
        waves.zipWithNext().forEachIndexed { i, (a, b) -> assertTrue(b > a, "Stufe $i: $waves") }
    }

    private companion object {
        const val TRIES = 8
    }
}
