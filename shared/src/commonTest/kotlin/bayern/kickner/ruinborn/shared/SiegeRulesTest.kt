package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.problems
import bayern.kickner.ruinborn.shared.siege.MAX_STEPS
import bayern.kickner.ruinborn.shared.siege.SiegeConfig
import bayern.kickner.ruinborn.shared.siege.SiegeEnd
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeLadder
import bayern.kickner.ruinborn.shared.siege.SiegeMode
import bayern.kickner.ruinborn.shared.siege.SiegeMove
import bayern.kickner.ruinborn.shared.siege.SiegeMoves
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.SiegeStep
import bayern.kickner.ruinborn.shared.siege.SiegeTheme
import bayern.kickner.ruinborn.shared.siege.SiegeTile
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.SiegeZombie
import bayern.kickner.ruinborn.shared.siege.TICKS
import bayern.kickner.ruinborn.shared.siege.TimedMove
import bayern.kickner.ruinborn.shared.siege.alarmLives
import bayern.kickner.ruinborn.shared.siege.laterStart
import bayern.kickner.ruinborn.shared.siege.replay
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the owner decided about the minigame. That app and server play the same run is tested in `SiegeGoldenTest`. */
class SiegeRulesTest {
    private val b = BalanceCodec.default.siege

    private fun run(hq: Int = 20, seed: Int = 7, start: Int = 0, mode: SiegeMode = SiegeMode.ENDLESS, theme: SiegeTheme? = null) = SiegeRun(b, SiegeConfig(seed, hq, mode, start, theme))

    /** Plays on until [done], picks the first find and lets nobody through. */
    private fun SiegeRun.until(done: () -> Boolean): SiegeRun {
        var guard = 0
        while (done().not() && end == null && guard++ < 200_000) if (offer != null) act(SiegeMove.Pick(0)) else step()
        assertTrue(done(), "Schritt $step, Welle $wave")
        return this
    }

    @Test
    fun everyHqLevelBringsExactlyOneThing() {
        val ladder = SiegeLadder(b)
        for (hq in 2..100) {
            val (before, now) = ladder.at(hq - 1) to ladder.at(hq)
            val more = now.maxLevel.entries.filter { (t, l) -> l != before.maxLevel[t] }
            when (val s = now.step) {
                is SiegeStep.NewTower -> assertEquals(listOf(s.tower), more.map { it.key }.also { assertNull(before.maxLevel[s.tower]) })
                is SiegeStep.HigherLevel -> assertEquals(listOf(s.tower to s.level), more.map { it.key to it.value }).also { assertEquals(s.level - 1, before.maxLevel[s.tower]) }
                SiegeStep.MorePlots -> assertEquals(emptyList(), more)
                SiegeStep.Start -> error("HQ $hq")
            }
            assertEquals(if (now.step == SiegeStep.MorePlots) 1 else 0, now.plots - before.plots, "HQ $hq")
        }
        assertEquals(mapOf(SiegeTower.MG to 2, SiegeTower.WIRE to 2) to 8, ladder.at(1).let { it.maxLevel to it.plots })
        assertEquals(17, ladder.at(100).plots)
        assertEquals(setOf(13, 14), ladder.at(100).maxLevel.values.toSet())
        assertEquals(listOf(3, 6, 12, 20, 35, 60), (2..100).filter { ladder.at(it).step is SiegeStep.NewTower })
    }

    @Test
    fun pricesNeverRise() {
        val r = run(hq = 100, start = 50).until { true }
        repeat(20) { if (r.offer != null) r.act(SiegeMove.Pick(0)) }
        val mg = b.towers.getValue(SiegeTower.MG)
        repeat(3) { i ->
            val before = r.scrap
            assertTrue(r.act(SiegeMove.Build(i, SiegeTower.MG)))
            assertEquals(mg.cost.toDouble(), before - r.scrap, "MG-Nest ${i + 1}")
        }
        repeat(5) {
            val before = r.scrap
            assertTrue(r.act(SiegeMove.Upgrade(0)))
            assertEquals(mg.upgrade.toDouble(), before - r.scrap)
        }
        val paid = mg.cost + 5 * mg.upgrade
        val before = r.scrap
        r.act(SiegeMove.Sell(0))
        assertEquals((paid * 0.7).roundToInt().toDouble(), r.scrap - before, 0.001)
    }

    @Test
    fun upgradesMakeATowerStrongerAndSometimesSeeFarther() {
        val r = run(hq = 100, start = 50)
        while (r.offer != null) r.act(SiegeMove.Pick(0))
        val p = r.plots.first()
        val levels = (1..9).map { r.preview(SiegeTower.MG, p, it) }
        levels.forEachIndexed { i, power -> assertEquals(levels[0].damage * (i + 1), power.damage, 1e-9) }
        assertEquals(listOf(1.0, 1.0, 1.1, 1.1, 1.1, 1.2, 1.2, 1.2, 1.3), levels.map { (it.range / levels[0].range * 1000).roundToInt() / 1000.0 })
        assertEquals(14 / 3, run(hq = 100).startLevel(SiegeTower.MG), "neue Türme beginnen bei einem Drittel")
    }

    /** Wire holds whoever is on a tile with wire, and nobody else. */
    @Test
    fun wireWorksWhereItLies() {
        val r = run(hq = 1, seed = 11)
        assertTrue(r.act(SiegeMove.Build(0, SiegeTower.WIRE)))
        r.act(SiegeMove.Call)
        val t = r.towers.single()
        assertTrue(t.power.wire.isNotEmpty())
        assertEquals(r.map.tiles.filter { (it.x - t.x) * (it.x - t.x) + (it.y - t.y) * (it.y - t.y) <= t.power.range * t.power.range }.toSet(), t.power.wire)
        var held = 0
        while (r.wave < 2 && r.end == null) {
            r.step()
            if (r.step % 5 != 0) continue
            r.zombies.forEach { z ->
                val on = SiegeTile(z.x.roundToInt(), z.y.roundToInt()) in t.power.wire
                assertEquals(on, z.slowUntil == r.step + 7, "Schritt ${r.step}, Zombie bei ${z.x}/${z.y}")
                if (on) held++
            }
        }
        assertTrue(held > 20)
    }

    @Test
    fun fogShortensTheSightButNotTheWire() {
        val r = run(hq = 5, mode = SiegeMode.ALARM, theme = SiegeTheme.FOG)
        while (r.offer != null) r.act(SiegeMove.Pick(0))
        val clear = listOf(SiegeTower.MG, SiegeTower.WIRE).map { r.preview(it, r.plots.first()).range }
        r.act(SiegeMove.Call)
        r.until { r.wave == 1 }
        val fog = listOf(SiegeTower.MG, SiegeTower.WIRE).map { r.preview(it, r.plots.first()).range }
        assertEquals(clear[0] * 0.8, fog[0], 1e-9)
        assertEquals(clear[1], fog[1])
    }

    @Test
    fun beforeTheFirstWaveNobodyIsInAHurry() {
        val r = run()
        repeat(10 * 60 * TICKS) { r.step() }
        assertEquals(0, r.wave)
        assertNull(r.stepsToNext)
        assertFalse(r.act(SiegeMove.Grenade(400, 500)), "Granaten erst, wenn jemand kommt")
        assertTrue(r.act(SiegeMove.Call))
        r.step()
        assertEquals(1, r.wave)
    }

    @Test
    fun grenadesStayRare() {
        val r = run(hq = 100, start = 0)
        assertEquals(3, r.grenades)
        r.plots.take(3).forEachIndexed { i, _ -> r.act(SiegeMove.Build(i, SiegeTower.MG)) }
        r.act(SiegeMove.Call)
        r.until { r.held == 1 }
        assertEquals(4, r.grenades)
        r.until { r.held == 4 }
        assertEquals(5, r.grenades, "höchstens fünf auf Vorrat")
        assertTrue(r.act(SiegeMove.Grenade(400, 500)))
        assertFalse(r.act(SiegeMove.Grenade(400, 500)), "nicht zwei auf einmal")
        assertEquals(4, r.grenades)
    }

    @Test
    fun aGrenadeHitsAndCountsInTheSummary() {
        val r = run(hq = 1)
        r.act(SiegeMove.Call)
        while (r.zombies.isEmpty() || r.zombies.first().y < 3) r.step()
        val z = r.zombies.first()
        assertTrue(r.act(SiegeMove.Grenade((z.x * 100).roundToInt(), (z.y * 100).roundToInt())))
        assertEquals(0.0, r.stats.grenadeDamage)
        repeat(2 * TICKS) { r.step() }
        assertTrue(r.stats.grenadeDamage > 0)
        assertEquals(0.0, r.stats.damage.sum(), "sonst steht noch nichts auf dem Feld")
    }

    /** The app draws more pictures than the rules make steps. */
    @Test
    fun everybodyRemembersWhereTheyWereAStepAgo() {
        val r = run(hq = 1)
        r.act(SiegeMove.Call)
        var seen = 0
        repeat(40 * TICKS) {
            val before = r.zombies.associate { it.id to (it.x to it.y) }
            r.step()
            r.zombies.forEach { z -> before[z.id]?.let { assertEquals(it, z.lastX to z.lastY, "Schritt ${r.step}, Zombie ${z.id}"); seen++ } }
        }
        assertTrue(seen > 1_000)
    }

    @Test
    fun afterEveryFifthWaveAFindIsPicked() {
        val r = run(hq = 100)
        r.plots.take(3).forEachIndexed { i, _ -> r.act(SiegeMove.Build(i, SiegeTower.MG)) }
        r.act(SiegeMove.Call)
        r.until { r.held == 4 }
        while (r.offer == null) r.step()
        assertEquals(5 to 5, r.held to r.wave)
        assertEquals(0, r.zombies.size, "erst muss das Feld leer sein")
        assertEquals(3, r.offer!!.toSet().size)
        val at = r.step
        repeat(100) { r.step() }
        assertEquals(at, r.step, "bis zur Wahl steht alles still")
        assertFalse(r.act(SiegeMove.Pick(3)))
        val find = r.offer!![2]
        assertTrue(r.act(SiegeMove.Pick(2)))
        assertEquals(listOf(find), r.finds)
        // Finds with a task only turn up once they are discovered.
        assertTrue(b.finds.getValue(find).task == null)
    }

    @Test
    fun repairingCostsTheSameEveryTimeAndEndsAtTheFullNumber() {
        val r = run(hq = 1, seed = 3)
        r.act(SiegeMove.Call)
        while (r.lives > 15 && r.end == null) r.step()
        val (lives, scrap) = r.lives to r.scrap
        if (scrap >= 60) assertTrue(r.act(SiegeMove.Repair)).also { assertEquals(lives + 1 to scrap - 60, r.lives to r.scrap) }
        val full = run(hq = 1)
        assertFalse(full.act(SiegeMove.Repair), "mehr als alle Lebenspunkte gibt es nicht")
    }

    @Test
    fun aLaterStartIsHalfTheRecord() {
        assertEquals(listOf(0, 0, 5, 10, 10, 15, 25), listOf(0, 9, 10, 28, 29, 34, 51).map { laterStart(b, it) })
        val r = run(hq = 20, start = 15)
        assertTrue(r.scrap > b.scrap + 300)
        repeat(3) { assertTrue(r.act(SiegeMove.Pick(0)), "für jede fünfte übersprungene Welle ein Fund") }
        assertNull(r.offer)
        assertEquals(16, r.nextWave)
        r.act(SiegeMove.Call)
        r.until { r.wave == 16 }
        r.step()
        assertEquals(15, r.held, "die übersprungenen Wellen zählen mit")
    }

    @Test
    fun anAlarmHasTenWavesAndTheWallDecidesAboutTheLives() {
        assertEquals(listOf(20, 16, 12, 4, 4), listOf(30, 29, 28, 26, 1).map { alarmLives(b, 30, it) })
        val r = SiegeRun(b, SiegeConfig(1, 30, SiegeMode.ALARM, theme = SiegeTheme.TWINS, strength = 1, wall = 29))
        assertEquals(16, r.lives)
        while (r.offer != null) r.act(SiegeMove.Pick(0))
        r.plots.forEachIndexed { i, _ -> r.act(SiegeMove.Build(i, SiegeTower.MG)) }
        assertEquals(2, r.waveInfo(10).units.single { it.zombie == SiegeZombie.BOSS }.count, "Zwillinge")
        r.act(SiegeMove.Call)
        r.until { r.end != null }
        assertEquals(10, r.held)
        assertTrue(SiegeFind.RISK in r.discovered(0))
    }

    @Test
    fun aRunGoesOnExactlyWhereItWasLeft() {
        val whole = run(hq = 30, seed = 99)
        val left = 60 * TICKS
        fun play(r: SiegeRun, to: Int) {
            while (r.step < to && r.end == null) {
                if (r.offer != null) r.act(SiegeMove.Pick(1))
                if (r.step == 0) { r.act(SiegeMove.Build(0, SiegeTower.MG)); r.act(SiegeMove.Build(1, SiegeTower.WIRE)); r.act(SiegeMove.Call) }
                r.step()
                if (r.step % 300 == 0) r.act(SiegeMove.Upgrade(0))
            }
        }
        play(whole, left)
        val again = replay(b, whole.config, whole.moves.toList(), whole.step)
        assertTrue(again.clean)
        assertEquals(whole.digest(), again.run.digest())
        play(whole, 3 * left)
        play(again.run, 3 * left)
        assertEquals(whole.digest(), again.run.digest())
    }

    /** The server gets the moves from outside. Whatever they are, it must neither hang nor believe them. */
    @Test
    fun nonsenseStopsTheReplay() {
        val c = SiegeConfig(7, 20)
        fun at(vararg m: Pair<Int, SiegeMove>) = m.map { TimedMove(it.first, it.second) }
        val bad = listOf(
            at(0 to SiegeMove.Build(99, SiegeTower.MG)), at(0 to SiegeMove.Build(-1, SiegeTower.MG)), at(0 to SiegeMove.Build(0, SiegeTower.ROCKET)), at(0 to SiegeMove.Upgrade(0)),
            at(0 to SiegeMove.Build(0, SiegeTower.MG), 0 to SiegeMove.Upgrade(0, 0)), at(0 to SiegeMove.Pick(0)), at(5 to SiegeMove.Call, 3 to SiegeMove.Repair), at(-5 to SiegeMove.Call), at(0 to SiegeMove.Repair),
        )
        bad.forEach { assertFalse(replay(b, c, it, 1_000).clean, "$it") }
        // Without the pick that is missing, the run stays where it is.
        val stuck = replay(b, c.copy(start = 15), emptyList(), 100_000)
        assertEquals(0, stuck.run.step)
        assertTrue(replay(b, c, emptyList(), 1_000).clean)
    }

    @Test
    fun movesAreWrittenAsAShortText() {
        val moves = listOf(
            TimedMove(0, SiegeMove.Build(3, SiegeTower.MG)), TimedMove(35, SiegeMove.Upgrade(3, 2)), TimedMove(35, SiegeMove.Call), TimedMove(700, SiegeMove.Grenade(412, -35)), TimedMove(800, SiegeMove.Pick(2)),
            TimedMove(900, SiegeMove.Repair), TimedMove(1_000, SiegeMove.Sell(3)),
        )
        assertEquals("0b3,0 35u3,2 0c 665g412,-35 100f2 100r 100s3", SiegeMoves.encode(moves))
        assertEquals(moves, SiegeMoves.decode(SiegeMoves.encode(moves)))
        assertEquals(emptyList(), SiegeMoves.decode(""))
        listOf(" ", "b3,0", "0b3", "0b3,8", "0c1", "0x1", "0b3,0,1", "-5c", "99999999999c", "0g1.5,2", "0b3,0  0c").forEach { assertNull(SiegeMoves.decode(it), "„$it“") }
        val longest = SiegeMoves.encode(List(SiegeMoves.MAX) { TimedMove(it * 999, SiegeMove.Grenade(999, 1_250)) })
        assertNotNull(SiegeMoves.decode(longest))
        assertTrue(longest.length < 40_000, "passt mit allem anderen in eine Anfrage")
        assertNull(SiegeMoves.decode("$longest 0c"), "höchstens ${SiegeMoves.MAX} Züge")
    }

    /** Longer ones would not fit into a request, or keep the server busy. */
    @Test
    fun aRunEndsAfterThreeHoursOrTooManyMoves() {
        val r = run(hq = 100)
        repeat(MAX_STEPS - 1) { r.step() }
        assertNull(r.end)
        r.step()
        assertEquals(SiegeEnd.LOST, r.end)
        val busy = SiegeRun(b.copy(sellShare = 1.0), SiegeConfig(7, 20))
        repeat(SiegeMoves.MAX / 2) {
            assertNull(busy.end)
            assertTrue(busy.act(SiegeMove.Build(0, SiegeTower.MG)) && busy.act(SiegeMove.Sell(0)))
        }
        assertEquals(SiegeEnd.LOST, busy.end)
        assertEquals(busy.moves, SiegeMoves.decode(SiegeMoves.encode(busy.moves)))
    }

    @Test
    fun wrongNumbersAreFound() {
        assertEquals(emptyList(), b.problems(100))
        val wrong = listOf(
            "towers" to b.copy(towers = b.towers - SiegeTower.RADIO), "cost" to b.copy(towers = b.towers + (SiegeTower.MG to b.towers.getValue(SiegeTower.MG).copy(cost = 0))),
            "eine Sache" to b.copy(extraPlotHq = b.extraPlotHq + 12), "sellShare" to b.copy(sellShare = 1.5), "finds" to b.copy(finds = b.finds - SiegeFind.AMMO), "maps" to b.copy(maps = emptyList()),
            "waagrecht" to b.copy(maps = b.maps.map { it.copy(lanes = listOf("4,-1 5,3 4,13")) }), "Tor" to b.copy(maps = b.maps.map { it.copy(lanes = listOf("4,-1 4,12")) }),
            "aussehen" to b.copy(maps = b.maps.map { it.copy(lanes = listOf("4;-1")) }), "strength" to b.copy(alarm = b.alarm.copy(list = b.alarm.list.map { it.copy(strength = "80 80") })),
            "typicalWave" to b.copy(alarm = b.alarm.copy(typicalWave = mapOf(1 to 20.0))),
        )
        wrong.forEach { (word, bad) -> assertTrue(bad.problems(100).any { word in it }, "$word: ${bad.problems(100)}") }
    }
}
