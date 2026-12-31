package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.admin.AdminCommand
import bayern.kickner.ruinborn.server.admin.adminCommand
import bayern.kickner.ruinborn.server.db.SiegeAlarmT
import bayern.kickner.ruinborn.server.engine.EventType
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.startSiege
import bayern.kickner.ruinborn.server.engine.train
import bayern.kickner.ruinborn.server.engine.upgrade
import bayern.kickner.ruinborn.server.sim.playSiege
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.SiegeReportRequest
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.dto.SiegeRunDto
import bayern.kickner.ruinborn.shared.dto.SiegeStartRequest
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.dto.TrainRequest
import bayern.kickner.ruinborn.shared.dto.UpgradeRequest
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeMove
import bayern.kickner.ruinborn.shared.siege.SiegeMoves
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.SiegeTheme
import kotnexlib.ResultOf2
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Attempts of an alarm and how it ends: exactly one outcome, exactly one gift (concept section 8, E-161 and E-162). */
class AlarmOutcomeTest {
    private val w = TestWorld()
    private val max = player("max")
    private val b get() = w.balance.siege

    @AfterTest
    fun tearDown() = w.close()

    /** HQ 10 with everything at the same level and without troops. */
    private fun player(name: String, hq: Int = 10): Long = w.register(name).also { pid ->
        w.setFixedLevels(pid, hq)
        w.run { w.stateTroops(pid).forEach { changeTroops(pid, it.type, it.tier, -it.count, 0) } }
    }

    private fun TestWorld.stateTroops(pid: Long) = bayern.kickner.ruinborn.server.engine.homeTroops(pid)
    private fun troops(pid: Long, vararg t: Pair<UnitType, Int>) = w.run { t.forEach { (type, n) -> changeTroops(pid, type, 1, n, 0) } }
    private fun alarm(pid: Long = max) = w.state(pid).siege!!.alarm
    private fun start(pid: Long = max): SiegeRunDto = w.exec { startSiege(pid, SiegeStartRequest(SiegeMode.ALARM)) }
    private fun wounded(pid: Long = max) = w.state(pid).troops.associate { it.type to it.wounded }.filterValues { it > 0 }
    private fun reports(pid: Long = max): List<SystemReport> = w.exec { ok(reportList(pid, null, 50).map { (openReport(pid, it.id) as ResultOf2.Success).value }) }.mapNotNull { it.payload as? SystemReport }
    private fun send(run: SiegeRunDto, r: SiegeReportRequest, pid: Long = max): Res<SiegeResultDto> = SiegePlayer(w, pid, run).send(r)
    private fun report(run: SiegeRunDto, r: SiegeReportRequest, pid: Long = max): SiegeResultDto = assertIs<ResultOf2.Success<SiegeResultDto>>(send(run, r, pid)).value

    private fun request(run: SiegeRun, over: Boolean = run.end != null) = SiegeReportRequest(SiegeMoves.encode(run.moves), run.step, run.held, over)

    /** A decent player holds all ten waves. The clock of the world goes on as if it had been played at triple speed. */
    private fun won(run: SiegeRunDto, passes: Boolean = true): SiegeReportRequest {
        val r = (0..5).firstNotNullOf { n -> playSiege(b, run.config, 1.0, 110, n).takeIf { it.end == SiegeEnd.WON } }
        if (passes) w.clock.advance(r.step * 1_000L / 90)
        return request(r)
    }

    /** Calls the waves and builds nothing. */
    private fun lost(run: SiegeRunDto): SiegeReportRequest {
        val r = SiegeRun(b, run.config)
        while (r.end == null) {
            if (r.offer != null) r.act(SiegeMove.Pick(0)) else if (r.canCall && r.wave == 0) r.act(SiegeMove.Call)
            r.step()
        }
        assertEquals(SiegeEnd.LOST, r.end)
        w.clock.advance(r.step * 1_000L / 90)
        return request(r)
    }

    // ---------------------------------------------------------------- Attempts

    @Test
    fun anAttemptIsMadeOfTheHordeAndThePlayer() {
        w.setLevels(max, Plot.MAUER to 9)
        w.beginAlarm(max, plan = 6)
        val run = start()
        val plan = b.alarm.list[6]
        val c = run.config
        assertEquals(listOf(plan.seed, 10, 9), listOf(c.seed, c.hq, c.wall))
        assertEquals(plan.theme to plan.strengths()[10 - b.alarm.fromHq], c.theme to c.strength)
        assertNull(c.seeds)
        assertEquals(1, alarm()?.attempts)
        assertEquals(c, start().config, "immer dieselbe Horde")
        assertEquals(2, alarm()?.attempts)
    }

    @Test
    fun anAttemptCanBeReportedInTheMiddle() {
        w.beginAlarm(max)
        val run = start()
        val game = SiegePlayer(w, max, run)
        listOf(5, 8).forEach { waves ->
            game.hold(waves)
            val r = game.report()
            assertEquals(Triple(waves, false, emptyList()), Triple(r.held, r.over, r.seeds))
            assertNull(r.alarm)
        }
        assertNull(alarm()?.outcome)
        assertEquals(0, w.state(max).siege!!.record, "ein Alarm zählt nicht als Rekord")
    }

    @Test
    fun aLostAttemptCostsNothing() {
        troops(max, UnitType.INFANTRY to 1_000)
        w.beginAlarm(max)
        val seeds = (1..3).map {
            val run = start()
            val r = report(run, lost(run))
            assertTrue(r.over && r.alarm == null)
            run.config.seed
        }
        assertEquals(1, seeds.toSet().size)
        assertEquals(emptyMap(), wounded())
        assertNull(alarm()?.outcome)
        // Giving up is the same.
        val r = report(start(), SiegeReportRequest(over = true))
        assertTrue(r.over && r.alarm == null)
    }

    // ---------------------------------------------------------------- Won

    @Test
    fun aWinBringsTheGiftOnce() {
        troops(max, UnitType.INFANTRY to 1_000)
        w.beginAlarm(max)
        val first = start()
        val before = w.state(max)
        val win = won(first)
        val result = report(first, win)
        assertEquals(SiegeEnd.WON, result.alarm)
        assertTrue(SiegeFind.RISK in result.discovered, "die Aufgabe mit dem Alarm")
        val after = w.state(max)
        val gift = w.app.game.rules.alarmGift(10)
        gift.mapNotNull { r -> r.item?.let { it to r.count } }.forEach { (item, n) -> assertEquals((before.items.firstOrNull { it.item == item }?.count ?: 0) + n, after.items.first { it.item == item }.count, "$item") }
        assertNotEquals(before.items.toSet(), after.items.toSet())
        assertEquals(SiegeEnd.WON, alarm()?.outcome)
        assertEquals(emptyList(), w.app.game.events.all().filter { it.type == EventType.ALARM_END })
        assertEquals(listOf("Zombieangriff abgewehrt"), reports().map { it.title })
        // The same report again, another attempt, and the time that runs out.
        assertEquals(result, report(first, win))
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { startSiege(max, SiegeStartRequest(SiegeMode.ALARM)) }, "Der Zombieangriff ist schon vorbei.")
        w.advance(25 * HOURS)
        assertEquals(after.items.toSet(), w.state(max).items.toSet())
        assertEquals(emptyMap(), wounded())
        assertEquals(1, reports().size)
    }

    /** A lost answer, or a second phone: the report arrives again while the first one has settled everything. */
    @Test
    fun theSameWinFromTwoPhones() {
        w.beginAlarm(max)
        val run = start()
        val win = won(run)
        val result = report(run, win)
        val items = w.state(max).items.toSet()
        repeat(3) { assertEquals(result, report(run, win), "wer noch einmal fragt, hört dasselbe") }
        assertEquals(items, w.state(max).items.toSet())
        assertEquals(1, reports().size)
    }

    @Test
    fun anUpgradeMeanwhile() {
        w.beginAlarm(max)
        val run = start()
        val win = won(run)
        w.setLevels(max, Plot.HQ to 11, Plot.MAUER to 11)
        val before = w.state(max).items.associate { it.item to it.count }
        assertEquals(SiegeEnd.WON, report(run, win).alarm, "der Versuch behält seine Stufe")
        val after = w.state(max).items.associate { it.item to it.count }
        w.app.game.rules.alarmGift(11).mapNotNull { r -> r.item?.let { it to r.count } }.forEach { (item, n) -> assertEquals((before[item] ?: 0) + n, after[item], "Geschenk der neuen Stufe: $item") }
    }

    @Test
    fun protectionChangesNothing() {
        troops(max, UnitType.INFANTRY to 100)
        val shield = w.clock.now() + 200 * HOURS
        w.run { bayern.kickner.ruinborn.server.db.PlayerT.update { it[shieldUntil] = shield; it[protectionUntil] = shield } }
        w.beginAlarm(max)
        w.advance(24 * HOURS + 1)
        assertEquals(mapOf(UnitType.INFANTRY to 20), wounded())
        assertEquals(shield to shield, w.state(max).let { it.shieldUntil to it.protectionUntil })
    }

    // ---------------------------------------------------------------- Lost

    /** 1,000 healthy units, 300 of them on a march. A fifth of all is taken from home, by share. */
    @Test
    fun ignoringItWoundsAFifth() {
        w.placeBase(max, 40, 40)
        troops(max, UnitType.INFANTRY to 650, UnitType.VEHICLE to 201, UnitType.SHOOTER to 149)
        w.beginAlarm(max)
        w.advance(24 * HOURS - 10 * MIN)
        val (x, y) = w.placeObject(max, MapObjectKind.FIELD, 1, res = Resource.FOOD, amount = 100_000)
        w.exec { startMarch(max, MarchRequest(MarchKind.GATHER, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 1, 300)), x, y)) }
        w.advance(10 * MIN + 1)
        // 350 + 201 + 149 at home: 100, 57.4 and 42.6 of 200, the one that is left over goes to the largest group.
        assertEquals(mapOf(UnitType.INFANTRY to 101, UnitType.VEHICLE to 57, UnitType.SHOOTER to 42), wounded())
        val s = w.state(max)
        assertEquals(1_000, s.troops.sumOf { it.home + it.wounded } + s.marches.sumOf { m -> m.troops.orEmpty().sumOf { it.count } }, "niemand stirbt")
        assertEquals(SiegeEnd.LOST to 200L, alarm()?.let { it.outcome to it.wounded })
        assertEquals(listOf(SystemReport("Die Horde war in deiner Basis", "200 deiner Einheiten wurden verwundet und liegen im Lazarett. Niemand ist gestorben.")), reports())
    }

    /** Whoever is being trained does not exist yet, whoever is being upgraded does. */
    @Test
    fun trainingDoesNotCountButUpgradingDoes() {
        w.setFixedLevels(max, 20)
        w.run { credit(max, Cost(5_000_000, 5_000_000, 5_000_000)) }
        troops(max, UnitType.INFANTRY to 1_000)
        w.exec { train(max, TrainRequest(BuildingType.RANGE, 1, 100)) }
        w.exec { upgrade(max, UpgradeRequest(BuildingType.BARRACKS, 1, 2, 400)) }
        w.beginAlarm(max)
        w.run { SiegeAlarmT.update { it[endsAt] = now + 1 } }
        w.run { cancelEvents(EventType.ALARM_END) { true }; schedule(EventType.ALARM_END, now + 1, bayern.kickner.ruinborn.server.engine.EventPayload(playerId = max)) }
        w.advance(2)
        assertEquals(200, w.state(max).troops.sumOf { it.wounded })
    }

    @Test
    fun neverMoreThanThereAreBeds() {
        troops(max, UnitType.INFANTRY to 40_000)
        val beds = w.state(max).limits.hospitalCapacity
        w.run { changeTroops(max, UnitType.INFANTRY, 1, 0, (beds - 7).toInt()) }
        w.beginAlarm(max)
        w.advance(24 * HOURS + 1)
        assertEquals(beds, w.state(max).troops.sumOf { it.wounded.toLong() })
        assertEquals(7, alarm()?.wounded)
        assertTrue(reports().single().text.startsWith("7 deiner Einheiten"))
    }

    @Test
    fun nobodyThere() {
        w.beginAlarm(max)
        w.advance(24 * HOURS + 1)
        assertEquals(SiegeEnd.LOST to 0L, alarm()?.let { it.outcome to it.wounded })
        assertEquals(listOf(SystemReport("Die Horde war in deiner Basis", "Verwundet wurde niemand.")), reports())
    }

    @Test
    fun aSingleOneIsNotCalledSeveral() {
        troops(max, UnitType.INFANTRY to 5)
        w.beginAlarm(max)
        w.advance(24 * HOURS + 1)
        assertEquals("Eine deiner Einheiten wurde verwundet und liegt im Lazarett. Niemand ist gestorben.", reports().single().text)
    }

    // ---------------------------------------------------------------- Around the end

    @Test
    fun whoeverBeganInTimeMayFinish() {
        troops(max, UnitType.INFANTRY to 1_000)
        w.beginAlarm(max)
        w.advance(24 * HOURS - MIN)
        val run = start()
        w.advance(2 * MIN)
        assertNull(alarm()?.outcome, "der Versuch läuft noch")
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { startSiege(max, SiegeStartRequest(SiegeMode.ALARM)) }, "Der Zombieangriff ist schon vorbei.")
        w.advance(18 * MIN)
        assertEquals(SiegeEnd.WON, report(run, won(run)).alarm)
        w.advance(HOURS)
        assertEquals(emptyMap(), wounded())
        assertEquals(listOf("Zombieangriff abgewehrt"), reports().map { it.title })
    }

    @Test
    fun aLastAttemptThatFailsSettlesIt() {
        troops(max, UnitType.INFANTRY to 1_000)
        w.beginAlarm(max)
        w.advance(24 * HOURS - MIN)
        val run = start()
        val loss = lost(run)
        w.advance(2 * MIN)
        assertEquals(SiegeEnd.LOST, report(run, loss).alarm)
        assertEquals(mapOf(UnitType.INFANTRY to 200), wounded())
        assertEquals(SiegeEnd.LOST, alarm()?.outcome)
        w.advance(HOURS)
        assertEquals(1, reports().size, "nur einmal")
    }

    @Test
    fun afterThirtyMinutesItIsOver() {
        troops(max, UnitType.INFANTRY to 1_000)
        w.beginAlarm(max)
        w.advance(24 * HOURS - MIN)
        val run = start()
        val win = won(run, passes = false)
        w.advance(30 * MIN)
        assertNull(alarm()?.outcome)
        w.advance(MIN + 1)
        assertEquals(SiegeEnd.LOST, alarm()?.outcome)
        val items = w.state(max).items.toSet()
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, send(run, win), "Der Zombieangriff ist schon vorbei.")
        assertEquals(items, w.state(max).items.toSet(), "kein Geschenk mehr")
    }

    /** An attempt that is over is no reason to wait any longer. */
    @Test
    fun aFinishedAttemptDoesNotDelayTheEnd() {
        troops(max, UnitType.INFANTRY to 1_000)
        w.beginAlarm(max)
        val run = start()
        report(run, lost(run))
        w.advance(24 * HOURS + 1)
        assertEquals(SiegeEnd.LOST, alarm()?.outcome)
    }

    /** The admin has shortened the list of hordes meanwhile. Nobody can win this one any more, so nobody loses it. */
    @Test
    fun aHordeThatNoLongerExistsHurtsNobody() {
        troops(max, UnitType.INFANTRY to 1_000)
        w.beginAlarm(max, plan = 1)
        w.run { SiegeAlarmT.update { it[plan] = 99 } }
        assertNull(alarm())
        w.advance(24 * HOURS + 1)
        assertEquals(emptyMap(), wounded())
        assertEquals(emptyList(), reports())
        w.beginAlarm(max)
        assertEquals(b.alarm.list[1].seed, alarm()?.seed, "der nächste kommt trotzdem")
    }

    /** The one who was faster in the last second decides, and only once. */
    @Test
    fun aWinInTheLastSecond() {
        troops(max, UnitType.INFANTRY to 1_000)
        w.beginAlarm(max)
        val run = start()
        val win = won(run)
        w.advance(w.state(max).siege!!.alarm!!.endsAt - w.clock.now())
        assertEquals(SiegeEnd.WON, report(run, win).alarm)
        w.advance(HOURS)
        assertEquals(emptyMap(), wounded())
        assertEquals(1, reports().size)
    }

    // ---------------------------------------------------------------- Development

    @Test
    fun theDevelopmentCommand() {
        fun command(text: String) = w.tryExec { adminCommand(max, AdminCommand.parse(text)!!) }
        command("/alarm max tank").let { assertIs<ResultOf2.Success<*>>(it, "$it") }
        assertEquals(SiegeTheme.TANK, alarm()?.theme)
        start()
        assertIs<ResultOf2.Success<*>>(command("/alarm max"), "auch mitten in einem anderen")
        assertEquals(0, alarm()?.attempts)
        assertEquals(1, w.app.game.events.all().count { it.type == EventType.ALARM_END })
        assertRefused(ErrorCode.VALIDATION, command("/alarm max drachen"))
        assertRefused(ErrorCode.VALIDATION, command("/alarm niemand"))
        val strict = TestWorld(devMode = false)
        strict.use { s ->
            val pid = s.register("max")
            assertRefused(ErrorCode.FORBIDDEN, s.tryExec { adminCommand(pid, AdminCommand.parse("/alarm max")!!) })
        }
    }
}
