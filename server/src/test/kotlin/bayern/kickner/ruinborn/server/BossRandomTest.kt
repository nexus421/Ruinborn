package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.MarchT
import bayern.kickner.ruinborn.server.engine.GameError
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.allianceIdOf
import bayern.kickner.ruinborn.server.engine.alliRallies
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.emergencyRecall
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.joinRally
import bayern.kickner.ruinborn.server.engine.leaveAlliance
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.troops
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotnexlib.ResultOf2
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll

/** Several players do whatever comes to their mind around the boss, day after day. Some rules hold after every step (E-124). */
class BossRandomTest {
    private fun play(seed: Int) = BalanceCodec.default.let { b -> TestWorld(balance = b.copy(boss = b.boss.copy(daysPerWeek = 7), spawn = b.spawn.copy(intervalSec = 86_400))) }.use { w ->
        val rnd = Random(seed)
        val players = listOf("anna", "bert", "carl", "dora").mapIndexed { i, n ->
            w.register(n).also { p ->
                w.setFixedLevels(p, 16)
                w.run { ensureHeroes(p, 16); changeTroops(p, UnitType.INFANTRY, 1, 1_000 + 700 * i, 0) }
            }
        }
        w.exec { createAlliance(players[0], AllianceCreateRequest("Allianz", "AAA", JoinMode.OPEN)) }
        w.exec { joinAlliance(players[1], allianceIdOf(players[0])!!) }
        // Without an alliance nobody may attack the boss (E-128).
        for ((i, p) in players.drop(2).withIndex()) w.exec { createAlliance(p, AllianceCreateRequest("Allianz $i", "BB$i", JoinMode.OPEN)) }
        fun army() = listOf(TroopCount(UnitType.INFANTRY, 1, listOf(1, 50, 400, 1_500, 3_000).random(rnd)))
        var beaten = 0
        val known = mutableSetOf<Long>()
        repeat(4) { day ->
            w.advance(w.state(players[0]).nextDailyResetAt - w.clock.now())
            val b = w.state(players[0]).boss!!
            players.forEachIndexed { i, p -> w.placeBase(p, b.x + (if (b.x < 50) -2 else 2) * (i + 1), b.y) }
            w.advance(b.startsAt - w.clock.now())
            val boss = w.state(players[0]).boss!!
            var left = boss.unitsAtStart
            var parts = 0.0
            repeat(60) { step ->
                val where = "Zufall $seed, Tag $day, Schritt $step"
                val p = players.random(rnd)
                val r: Res<*> = w.tryExec {
                    when (rnd.nextInt(9)) {
                        in 0..3 -> startMarch(p, MarchRequest(MarchKind.ATTACK, HeroId.entries.take(4).random(rnd), army(), boss.x, boss.y))
                        4 -> createRally(p, RallyRequest(boss.x, boss.y, balance.rally.waitMinutes.random(rnd), HeroId.entries.take(4).random(rnd), army()))
                        5 -> joinRally(p, alliRallies(p).randomOrNull(rnd)?.id ?: 0, RallyJoinRequest(HeroId.entries.take(4).random(rnd), army()))
                        6 -> recall(p, MarchT.selectAll().where { MarchT.playerId eq p }.map { it[MarchT.id] }.randomOrNull(rnd) ?: 0)
                        7 -> emergencyRecall(p)
                        else -> if (rnd.nextInt(8) == 0) leaveAlliance(p) else ok(Unit)
                    }
                }
                (r as? ResultOf2.Failure)?.let { assertNotEquals(ErrorCode.INTERNAL, (it.value as GameError).code, where) }
                w.advance(rnd.nextLong(1_000, 110_000))

                val now = w.state(p).boss
                val fights = players.flatMap { q -> w.exec { ok(reportList(q, null, 50)) }.map { it.id to q } }.filter { known.add(it.first) }
                    .mapNotNull { (id, q) -> w.exec { openReport(q, id) }.payload as? BattleReport }.filter { it.targetKind == MapObjectKind.BOSS }
                    .distinctBy { Triple(it.at, it.attackers.map { a -> a.playerId }, it.defenders.single().stacks.single().before) }
                parts += fights.sumOf { it.boss!!.share }
                left = (listOf(left) + fights.map { it.boss!!.unitsLeft }).min()
                assertEquals((boss.unitsAtStart - left).toDouble() / boss.unitsAtStart, parts, 1e-6, "$where: alle Anteile zusammen sind der Schaden")
                val onMap = w.exec { ok(MapObjectT.selectAll().where { MapObjectT.kind eq MapObjectKind.BOSS }.map { it[MapObjectT.amount].toInt() }) }
                assertEquals(listOfNotNull(now?.unitsLeft), onMap, "$where: Karte und Spielstand")
                if (now != null) assertEquals(left, now.unitsLeft, where)
                else assertTrue(left == 0 || w.clock.now() >= boss.endsAt, "$where: weg, obwohl noch $left da waren")
                assertTrue(w.exec { ok(MarchT.selectAll().all { it[MarchT.arriveAt] > 0 }) })
            }
            if (left == 0) beaten++
            w.advance(6 * 3_600_000L)
            players.forEach { p ->
                // Whatever arrived after the last step belongs to today.
                known += w.exec { ok(reportList(p, null, 50)) }.map { it.id }
                assertTrue(w.state(p).marches.isEmpty(), "alle sind wieder zu Hause")
                // Healed and trained for the next day.
                w.run { troops(p).forEach { t -> changeTroops(p, t.type, t.tier, 2_000, -t.wounded) } }
            }
        }
        beaten
    }

    @Test
    fun nothingGetsLostWhateverHappens() {
        val beaten = (1..4).sumOf { play(it) }
        assertTrue(beaten > 0, "wenigstens ein Boss ist gefallen")
    }
}
