package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.SiegeAlarmT
import bayern.kickner.ruinborn.server.engine.EventType
import bayern.kickner.ruinborn.server.engine.alarmWeek
import bayern.kickner.ruinborn.server.engine.bossDays
import bayern.kickner.ruinborn.server.engine.deleteAccount
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openAlarm
import bayern.kickner.ruinborn.server.engine.rollAlarmWeek
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.AlarmDto
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.time.Instant
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** When an alarm comes, when it begins for a player and when it is over (concept section 8, E-160). */
class AlarmPlanTest {
    private var w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun player(name: String = "max", hq: Int = 5): Long = w.register(name).also { w.setLevels(it, Plot.HQ to hq, Plot.MAUER to hq) }
    private fun alarm(pid: Long): AlarmDto? = w.state(pid).siege!!.alarm
    private fun rows() = w.exec { ok(SiegeAlarmT.selectAll().count()) }
    private fun ends() = w.app.game.events.all().filter { it.type == EventType.ALARM_END }
    private fun at(text: String): Long = Instant.parse(text).toEpochMilli()
    private fun goTo(text: String) = w.advance(at(text) - w.clock.now())

    @Test
    fun neverOnADayOfTheBoss() {
        val first = LocalDate.parse("2026-10-05")
        // The first week a server hears of it is left out.
        w.run { rollAlarmWeek(first.minusWeeks(1)) }
        val weeks = (0L until 30L).map { n ->
            val monday = first.plusWeeks(n)
            w.exec { rollAlarmWeek(monday); ok(assertNotNull(alarmWeek(monday)) to bossDays(monday)) }
        }
        weeks.forEach { (a, boss) -> assertTrue(a.day in 1..7 && a.day !in boss, "${a.day} in $boss") }
        assertTrue(weeks.map { it.first.day }.toSet().size > 3, "nicht immer am selben Tag")
        assertEquals((0 until 24).toList(), weeks.take(24).map { it.first.plan }.sorted(), "erst alle, dann von vorn")
        assertTrue(weeks.take(24).map { it.first.plan } != (0 until 24).toList(), "in zufälliger Reihenfolge")
        // Rolled once, whoever asks.
        val monday = first.plusWeeks(29)
        assertEquals(weeks.last().first, w.exec { rollAlarmWeek(monday); ok(alarmWeek(monday)) })
    }

    @Test
    fun withABossEveryDayAnyDayWillDo() {
        w.close()
        val b = BalanceCodec.default
        w = TestWorld(balance = b.copy(boss = b.boss.copy(daysPerWeek = 7)))
        val monday = LocalDate.parse("2026-10-05")
        w.run { rollAlarmWeek(monday.minusWeeks(1)); rollAlarmWeek(monday) }
        assertTrue(w.exec { ok(alarmWeek(monday)) }!!.day in 1..7)
    }

    /** After the update to this version nobody gets an alarm in the middle of the week. The next one comes for sure. */
    @Test
    fun theFirstWeekIsLeftOut() {
        val pid = player()
        while (w.today != 7) w.advance(24 * HOURS).also { assertNull(alarm(pid)) }
        w.advance(23 * HOURS)
        val waiting = (1..7).count { w.advance(24 * HOURS); alarm(pid)?.waiting == true }
        assertTrue(waiting > 0, "in der ersten vollen Woche kommt einer")
    }

    /** The app may load the state as often as it likes. */
    @Test
    fun onlyTheFirstTapStartsIt() {
        val pid = player()
        w.alarmOn(w.today, plan = 2)
        repeat(10) { assertEquals(AlarmDto(waiting = true), alarm(pid), "die Sorte wird nicht verraten") }
        assertEquals(0, rows())
        assertEquals(emptyList(), ends())
        w.exec { openAlarm(pid) }
        val now = w.clock.now()
        val plan = BalanceCodec.default.siege.alarm.list[2]
        val running = AlarmDto(waiting = false, theme = plan.theme, seed = plan.seed, endsAt = now + 24 * HOURS, lives = 20)
        assertEquals(running, alarm(pid))
        assertEquals(listOf(now + 24 * HOURS), ends().map { it.dueAt })
        w.clock.advance(5 * MIN)
        w.exec { openAlarm(pid) }
        assertEquals(running, alarm(pid), "ein zweites Mal ändert nichts")
        assertEquals(1, ends().size)
    }

    @Test
    fun aNewDayBeginsAtFour() {
        // Thursday 1.10., the alarm comes on Friday. In Berlin it is two hours later than in UTC.
        val pid = player()
        w.alarmOn(5)
        assertNull(alarm(pid))
        goTo("2026-10-02T01:59:00Z")
        assertNull(alarm(pid))
        w.exec { openAlarm(pid) }
        assertEquals(0, rows(), "zu früh passiert nichts")
        goTo("2026-10-02T02:00:01Z")
        assertEquals(true, alarm(pid)?.waiting)
        goTo("2026-10-04T20:00:00Z")
        assertEquals(true, alarm(pid)?.waiting, "auch am Sonntag noch")
        goTo("2026-10-05T01:59:00Z")
        assertEquals(true, alarm(pid)?.waiting)
        val before = w.state(pid)
        goTo("2026-10-05T02:00:01Z")
        assertTrue(alarm(pid)?.outcome == null && alarm(pid)?.endsAt.let { it == null || it == 0L })
        assertEquals(before.unreadReports, w.state(pid).unreadReports, "wer nicht da war, hat nichts verpasst")
        assertEquals(0, rows())
    }

    @Test
    fun onlyFromHqFiveOn() {
        val small = player("klein", hq = 4)
        val big = player("groß", hq = 5)
        w.alarmOn(w.today)
        assertNull(alarm(small))
        w.exec { openAlarm(small) }
        assertEquals(0, rows())
        assertEquals(true, alarm(big)?.waiting)
        // Whoever gets there on the day still gets it.
        w.setLevels(small, Plot.HQ to 5)
        assertEquals(true, alarm(small)?.waiting)
    }

    /** The wall counts for the life points of the gate, as it is right now. */
    @Test
    fun aLowerWallHasFewerLives() {
        val pid = player(hq = 20)
        w.setLevels(pid, Plot.MAUER to 19)
        w.beginAlarm(pid)
        assertEquals(16, alarm(pid)?.lives)
        w.setLevels(pid, Plot.MAUER to 20)
        assertEquals(20, alarm(pid)?.lives)
        w.setLevels(pid, Plot.MAUER to 1)
        assertEquals(4, alarm(pid)?.lives)
    }

    /** First it stops, then time passes. The other way round it could still do what gets due in between. */
    private fun offFor(ms: Long) {
        runBlocking { w.app.stop() }
        w.clock.advance(ms)
        w.restart()
    }

    /** Nobody loses anything because the server was off. */
    @Test
    fun aDowntimeDoesNotCount() {
        val pid = player()
        w.beginAlarm(pid)
        val end = alarm(pid)!!.endsAt
        w.advance(21 * HOURS)
        offFor(10 * HOURS)
        val moved = alarm(pid)!!.endsAt - end
        assertTrue(moved in 10 * HOURS - 5 * MIN..10 * HOURS, "$moved")
        assertEquals(listOf(end + moved), ends().map { it.dueAt })
        assertNull(alarm(pid)!!.outcome)
        // Shorter than what counts for anything else, but right around the end.
        w.advance(alarm(pid)!!.endsAt - 20 * MIN - w.clock.now())
        offFor(45 * MIN)
        assertNull(alarm(pid)!!.outcome)
        assertTrue(alarm(pid)!!.endsAt - w.clock.now() in 15 * MIN..20 * MIN, "${(alarm(pid)!!.endsAt - w.clock.now()) / MIN}")
        w.advance(21 * MIN)
        assertEquals(SiegeEnd.LOST, alarm(pid)?.outcome)
    }

    /** A quick restart, before the next regular job was due. */
    @Test
    fun aRestartNeverShortensIt() {
        val pid = player()
        w.beginAlarm(pid)
        val end = alarm(pid)!!.endsAt
        offFor(1_000)
        assertEquals(end, alarm(pid)!!.endsAt)
        assertEquals(1, ends().size)
    }

    @Test
    fun overTheEndOfTheWeek() {
        val pid = player()
        goTo("2026-10-04T18:00:00Z")
        w.beginAlarm(pid, plan = 3)
        val seed = alarm(pid)!!.seed
        goTo("2026-10-05T10:00:00Z")
        w.alarmOn(1, plan = 7)
        assertTrue(alarm(pid)!!.let { it.waiting.not() && it.outcome == null && it.seed == seed }, "der alte läuft weiter: ${alarm(pid)}")
        w.exec { openAlarm(pid) }
        assertEquals(seed, alarm(pid)!!.seed)
        goTo("2026-10-05T18:00:01Z")
        assertEquals(AlarmDto(waiting = true), alarm(pid), "erst danach der nächste")
        w.exec { openAlarm(pid) }
        assertEquals(BalanceCodec.default.siege.alarm.list[7].seed, alarm(pid)!!.seed)
    }

    @Test
    fun aDeletedAccountLeavesNothingBehind() {
        val pid = player()
        w.beginAlarm(pid)
        w.run { deleteAccount(pid, "Test") }
        assertEquals(0, rows())
        assertEquals(emptyList(), ends())
        w.advance(25 * HOURS)
    }
}
