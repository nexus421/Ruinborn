package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.AllianceStatT
import bayern.kickner.ruinborn.server.db.PlayerStatT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.db.ReportT
import bayern.kickner.ruinborn.server.db.ServerMetaT
import bayern.kickner.ruinborn.server.engine.BattleSetup
import bayern.kickner.ruinborn.server.engine.addCombatBadges
import bayern.kickner.ruinborn.server.engine.addHelpBadges
import bayern.kickner.ruinborn.server.engine.addStat
import bayern.kickner.ruinborn.server.engine.allianceIdOf
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.countBoss
import bayern.kickner.ruinborn.server.engine.countOldReports
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.deleteOwnAccount
import bayern.kickner.ruinborn.server.engine.donate
import bayern.kickner.ruinborn.server.engine.fight
import bayern.kickner.ruinborn.server.engine.homeFighter
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.leaveAlliance
import bayern.kickner.ruinborn.server.engine.manageMember
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.player
import bayern.kickner.ruinborn.server.engine.profile
import bayern.kickner.ruinborn.server.engine.ranking
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.splitByPower
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.StatDto
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Stat
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteAll
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

/** Defeated units, loot, bosses, zombies and help for the rankings and the profile (E-130). The test starts on a Thursday. */
class StatsTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun player(name: String, x: Int, infantry: Int = 1_000): Long {
        val id = w.register(name)
        w.setFixedLevels(id, 16)
        w.placeBase(id, x, 40)
        w.run {
            changeTroops(id, UnitType.INFANTRY, 1, infantry - 200, 0)
            PlayerT.update({ PlayerT.id eq id }) { it[protectionUntil] = 0 }
        }
        return id
    }

    private fun alliance(name: String, vararg members: Long): Long {
        w.exec { createAlliance(members[0], AllianceCreateRequest(name, name.take(3).uppercase(), JoinMode.OPEN)) }
        val id = w.exec { ok(allianceIdOf(members[0])!!) }
        members.drop(1).forEach { m -> w.exec { joinAlliance(m, id) } }
        return id
    }

    private fun stats(pid: Long): Map<Stat, StatDto> = w.exec { profile(pid) }.stats.associateBy { it.stat }
    private fun total(pid: Long, stat: Stat) = stats(pid).getValue(stat).total
    private fun ranked(viewer: Long, kind: String) = w.exec { ranking(viewer, kind) }.entries.map { it.name to it.value }
    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))
    private fun base(pid: Long) = w.state(pid).base
    private fun arrive(pid: Long) = w.advance((w.state(pid).marches.minOf { it.arriveAt } - w.clock.now()).coerceAtLeast(1))
    private fun battle(pid: Long): BattleReport =
        w.exec { ok(reportList(pid, null, 10)) }.map { r -> w.exec { openReport(pid, r.id) }.payload }.filterIsInstance<BattleReport>().first()

    private fun attack(from: Long, on: Long, n: Int): BattleReport {
        val to = base(on)
        w.exec { startMarch(from, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(n), to.x, to.y)) }
        arrive(from)
        return battle(from).also { w.advance(3_600_000) }
    }

    private fun lost(r: BattleReport, attackers: Boolean) = (if (attackers) r.attackers else r.defenders).sumOf { p -> p.stacks.sumOf { it.wounded.toLong() + it.dead } }

    // ---------------------------------------------------------------- What counts

    @Test
    fun bothSidesOfAFightCountTheUnitsTheyDefeated() {
        val a = player("anna", 40)
        val b = player("bert", 44, 400)
        val r = attack(a, b, 900)
        assertTrue(r.attackerWon && lost(r, true) > 0 && lost(r, false) == 400L)
        assertEquals(400L to lost(r, true), total(a, Stat.KILLS) to total(b, Stat.KILLS), "auch wer verliert, hat Einheiten besiegt")
        assertEquals(listOf("anna" to 400L, "bert" to lost(r, true)), ranked(a, "kills"))
        assertEquals(ranked(a, "kills"), ranked(b, "kills-week"))
        w.run { changeTroops(b, UnitType.INFANTRY, 1, 300, 0) }
        val second = attack(b, a, 300)
        assertEquals(400L + lost(second, true), total(a, Stat.KILLS))
        assertEquals(lost(r, true) + lost(second, false), total(b, Stat.KILLS))
    }

    @Test
    fun zombiesDoNotCountAsUnitsButAsGroups() {
        val a = player("anna", 40)
        repeat(3) { i ->
            val (x, y) = w.placeObject(a, MapObjectKind.ZOMBIE, 1, 2, i)
            w.exec { startMarch(a, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(300), x, y)) }
            arrive(a)
            w.advance(3_600_000)
        }
        assertEquals(listOf(0L, 0L, 0L), listOf(Stat.KILLS, Stat.PLUNDER, Stat.BOSSES).map { total(a, it) })
        assertEquals(StatDto(Stat.ZOMBIES, 3, 3), stats(a)[Stat.ZOMBIES])
        // What a player had beaten before there were statistics is part of the total only.
        w.run { PlayerT.update({ PlayerT.id eq a }) { it[zombiesDefeated] = 50 } }
        assertEquals(StatDto(Stat.ZOMBIES, 50, 3), stats(a)[Stat.ZOMBIES])
        assertEquals(listOf("anna" to 50L), ranked(a, "zombies"))
        assertEquals(listOf("anna" to 3L), ranked(a, "zombies-week"))
    }

    @Test
    fun lootFromBasesAndGatherersCounts() {
        val a = player("anna", 40)
        val b = player("bert", 44, 200)
        val c = player("carl", 48)
        w.setLevels(b, Plot.R1 to 1)
        w.run { credit(b, Cost(9_000_000, 9_000_000, 9_000_000)) }
        val robbed = attack(a, b, 900).loot.total
        assertTrue(robbed > 0)
        assertEquals(robbed, total(a, Stat.PLUNDER))
        // A gatherer: what the winner takes over is loot, what it gathers itself afterwards is not.
        val field = w.placeObject(b, MapObjectKind.FIELD, 1, 2, 3, Resource.FOOD, 100_000)
        w.run { changeTroops(b, UnitType.INFANTRY, 1, 200, 0) }
        w.exec { startMarch(b, MarchRequest(MarchKind.GATHER, HeroId.RHEA, inf(100), field.first, field.second)) }
        arrive(b)
        w.advance(300_000)
        w.setLevels(c, Plot.R1 to 1)
        w.exec { startMarch(c, MarchRequest(MarchKind.GATHER, HeroId.RHEA, inf(800), field.first, field.second)) }
        arrive(c)
        val taken = battle(c)
        assertTrue(taken.againstGatherer && taken.loot.total > 0, "$taken")
        w.advance(24 * 3_600_000L)
        assertTrue(w.state(c).marches.isEmpty())
        assertEquals(taken.loot.total, total(c, Stat.PLUNDER))
        assertEquals(0, total(b, Stat.PLUNDER), "bestohlen zu werden zählt nicht")
        assertEquals(listOf("anna", "carl").sortedByDescending { if (it == "anna") robbed else taken.loot.total }, ranked(b, "plunder").map { it.first })
    }

    @Test
    fun severalWinnersShareByTheStrengthTheyBrought() {
        val a = player("anna", 40, 3_000)
        val b = player("bert", 44, 1_000)
        val c = player("carl", 48, 1_700)
        val out = w.exec { ok(fight(BattleSetup(vsMonsters = false, wallBonus = 0.0).apply { attackers += listOf(homeFighter(b), homeFighter(a)); defenders += homeFighter(c) })) }
        assertTrue(out.attackerWon)
        assertEquals(listOf(425L, 1_275L), listOf(total(b, Stat.KILLS), total(a, Stat.KILLS)))
        assertEquals((out.attackers.sumOf { it.losses.values.sum() }).toLong(), total(c, Stat.KILLS))
    }

    @Test
    fun nothingGetsLostWhenSharing() {
        val rnd = Random(3)
        repeat(2_000) {
            val powers = List(rnd.nextInt(1, 7)) { if (rnd.nextInt(5) == 0) 0L else rnd.nextLong(1, 5_000_000) }
            val total = if (powers.sum() == 0L) 0 else rnd.nextLong(0, 40_000)
            val parts = splitByPower(total, powers)
            assertEquals(total, parts.sum(), "$total auf $powers")
            assertTrue(parts.zip(powers).all { (n, p) -> n >= 0 && (p > 0 || n == 0L) }, "$total auf $powers: $parts")
        }
        assertEquals(listOf(4L, 3L, 3L), splitByPower(10, listOf(5, 4, 4)))
        assertEquals(emptyList(), splitByPower(0, emptyList()))
    }

    @Test
    fun aBossCountsForEverybodyButOnlyOnceForTheAlliance() {
        val a = player("anna", 40)
        val b = player("bert", 44)
        val c = player("carl", 48)
        alliance("Erste", a, b)
        alliance("Zweite", c)
        w.run { countBoss(listOf(a, b)); countBoss(listOf(c)); countBoss(listOf(b)) }
        assertEquals(listOf("bert" to 2L, "anna" to 1L, "carl" to 1L), ranked(a, "bosses"))
        assertEquals(listOf("Erste" to 2L, "Zweite" to 1L), ranked(a, "alliance-bosses"))
    }

    // ---------------------------------------------------------------- Alliances

    @Test
    fun anAllianceKeepsWhatItsMembersDidWhileTheyBelongedToIt() {
        val a = player("anna", 40)
        val b = player("bert", 44, 300)
        val c = player("carl", 48)
        w.run { addStat(a, Stat.KILLS, 1_000) }
        val first = alliance("Erste", a, c)
        val won = attack(a, b, 900)
        assertEquals(1_300L, total(a, Stat.KILLS))
        assertEquals(listOf("Erste" to 300L), ranked(a, "alliance-kills"), "was davor war, zählt nicht")
        w.exec { manageMember(a, c, "make-leader") }
        w.exec { leaveAlliance(a) }
        w.run { addStat(a, Stat.KILLS, 50) }
        assertEquals(listOf("Erste" to 300L), ranked(c, "alliance-kills"), "es bleibt auch, wenn jemand geht")
        assertEquals(1_350L, total(a, Stat.KILLS))
        assertEquals(300L, w.exec { ranking(c, "alliance-kills") }.own!!.value)
        assertNull(w.exec { ranking(a, "alliance-kills") }.own, "ohne Allianz gibt es keinen eigenen Platz")
        assertTrue(lost(won, true) > 0 && ranked(c, "alliance-kills").size == 1, "Bert hat keine Allianz")
        w.exec { leaveAlliance(c) }
        assertTrue(ranked(c, "alliance-kills").isEmpty(), "mit der Allianz verschwindet ihre Zahl")
        assertEquals(0, w.exec { ok(AllianceStatT.selectAll().where { AllianceStatT.ownerId eq first }.count()) })
    }

    @Test
    fun helpAndDonationsStayInsideTheAlliance() {
        val a = player("anna", 40)
        val b = player("bert", 44)
        val c = player("carl", 48)
        val d = player("dora", 52)
        alliance("Erste", a, b)
        alliance("Zweite", c)
        w.run {
            addHelpBadges(a, 4)
            addHelpBadges(b, 2)
            addHelpBadges(c, 9)
            // Rallies and reinforcements are fights, not help.
            addCombatBadges(b, 40)
            credit(b, Cost(100_000, 100_000, 100_000))
        }
        repeat(3) { w.exec { donate(b, AllianceTech.entries.first()) } }
        assertEquals(listOf("bert" to 5L, "anna" to 4L), ranked(a, "support"))
        assertEquals(listOf("carl" to 9L), ranked(c, "support-week"))
        assertRefused(ErrorCode.NOT_IN_ALLIANCE, w.tryExec { ranking(d, "support") }, "Diese Rangliste gibt es nur in einer Allianz.")
        assertTrue(Stat.SUPPORT !in stats(a), "im Profil steht das nicht, das können alle sehen")
        // Badges above the daily limit do not exist, so they do not count either.
        w.run { addHelpBadges(a, 1_000) }
        assertEquals(w.balance.badges.helpPerDay, ranked(b, "support").first { it.first == "anna" }.second)
        w.run { addStat(b, Stat.KILLS, 7) }
        w.exec { leaveAlliance(b) }
        assertEquals(listOf("anna" to w.balance.badges.helpPerDay), ranked(a, "support"))
        assertEquals(7L, total(b, Stat.KILLS), "nur die Hilfe fängt neu an")
        w.run { PlayerT.update({ PlayerT.id eq b }) { it[allianceBlockUntil] = 0 } }
        w.exec { joinAlliance(b, allianceIdOf(c)!!) }
        assertEquals(listOf("carl" to 9L), ranked(b, "support"))
    }

    @Test
    fun whoeverIsThrownOutStartsAnewAsWell() {
        val a = player("anna", 40)
        val b = player("bert", 44)
        alliance("Erste", a, b)
        w.run { addHelpBadges(b, 5) }
        w.exec { manageMember(a, b, "kick") }
        assertEquals(0, w.exec { ok(PlayerStatT.selectAll().where { PlayerStatT.ownerId eq b }.count()) })
    }

    // ---------------------------------------------------------------- Week, rankings, deletion

    @Test
    fun aNewWeekStartsAtZeroAndTheTotalGoesOn() {
        val a = player("anna", 40)
        val b = player("bert", 44)
        alliance("Erste", a)
        w.run { addStat(a, Stat.KILLS, 10); addStat(b, Stat.KILLS, 30) }
        val sunday = java.time.Instant.parse("2026-10-04T21:59:59Z").toEpochMilli()
        w.advance(sunday - w.clock.now())
        w.run { addStat(a, Stat.KILLS, 5) }
        assertEquals(StatDto(Stat.KILLS, 15, 15), stats(a)[Stat.KILLS])
        w.advance(1_000)
        assertEquals(StatDto(Stat.KILLS, 15, 0), stats(a)[Stat.KILLS], "Montag, 0 Uhr in Deutschland")
        assertTrue(ranked(a, "kills-week").isEmpty() && ranked(a, "alliance-kills-week").isEmpty())
        assertNull(w.exec { ranking(a, "kills-week") }.own)
        assertEquals(listOf("bert" to 30L, "anna" to 15L), ranked(a, "kills"))
        w.run { addStat(a, Stat.KILLS, 1) }
        assertEquals(StatDto(Stat.KILLS, 16, 1), stats(a)[Stat.KILLS])
        assertEquals(listOf("Erste" to 1L), ranked(a, "alliance-kills-week"))
        assertEquals(listOf("Erste" to 16L), ranked(a, "alliance-kills"))
        w.restart()
        assertEquals(StatDto(Stat.KILLS, 16, 1), stats(a)[Stat.KILLS])
    }

    @Test
    fun allRankingsAnswerAndUnknownOnesAreRefused() {
        val a = player("anna", 40)
        alliance("Erste", a)
        val players = Stat.entries.map { it.name.lowercase() }
        (players + "alliance-kills" + "alliance-bosses").flatMap { listOf(it, "$it-week") }.plus(listOf("player-power", "alliance-power")).forEach { kind ->
            assertEquals(kind, w.exec { ranking(a, kind) }.kind)
        }
        listOf("", "-week", "alliance-", "KILLS", "kills-week-week", "alliance-plunder", "alliance-support", "alliance-zombies-week", "player-power-week", "alliance-power-week", "power")
            .forEach { kind -> assertRefused(ErrorCode.NOT_FOUND, w.tryExec { ranking(a, kind) }, "Unbekannte Rangliste.") }
    }

    @Test
    fun aLongRankingEndsButShowsTheOwnPlace() {
        val ids = (1..w.balance.rankings.topN.coerceAtMost(40) + 2).map { w.register("spieler$it") }
        w.run { ids.forEachIndexed { i, id -> addStat(id, Stat.BOSSES, 1_000L - i) } }
        val r = w.exec { ranking(ids.last(), "bosses") }
        assertEquals(minOf(ids.size, w.balance.rankings.topN), r.entries.size)
        assertEquals(ids.size, r.own!!.rank)
        // Equal values are sorted by name, so the order does not jump.
        w.run { PlayerStatT.update { it[total] = 5 } }
        assertEquals(w.exec { ranking(ids[0], "bosses") }.entries.map { it.name }.sorted(), ranked(ids[0], "bosses").map { it.first })
    }

    @Test
    fun deletedPlayersVanishFromAllRankings() {
        val a = player("anna", 40)
        val b = player("bert", 44)
        w.run { Stat.entries.forEach { addStat(b, it, 3) } }
        w.exec { deleteOwnAccount(b, "bert") }
        assertTrue(listOf("kills", "plunder", "bosses").all { ranked(a, it).isEmpty() })
        assertEquals(0, w.exec { ok(PlayerStatT.selectAll().count()) })
    }

    // ---------------------------------------------------------------- Old battle reports

    /** The reports of real fights give exactly the numbers that were counted live. */
    @Test
    fun theOldReportsAreCountedOnceAndGiveTheSameNumbers() {
        val a = player("anna", 40, 3_000)
        val b = player("bert", 44, 400)
        val c = player("carl", 48, 1_500)
        alliance("Erste", a, c)
        w.run { listOf(a, b, c).forEach { credit(it, Cost(9_000_000, 9_000_000, 9_000_000)) } }
        assertTrue(attack(a, b, 900).attackerWon)
        w.run { changeTroops(b, UnitType.INFANTRY, 1, 450, 0) }
        attack(b, a, 150)
        val to = base(a)
        w.exec { startMarch(c, MarchRequest(MarchKind.REINFORCE, HeroId.RHEA, inf(400), to.x, to.y)) }
        arrive(c)
        w.advance(4 * 24 * 3_600_000L)
        attack(b, a, 300)
        val (x, y) = w.placeObject(a, MapObjectKind.ZOMBIE, 1)
        w.exec { startMarch(a, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(300), x, y)) }
        arrive(a)
        fun numbers() = listOf(a, b, c).map { p -> stats(p).filterKeys { it == Stat.KILLS || it == Stat.PLUNDER } }
        val live = numbers()
        assertTrue(live.all { it.getValue(Stat.KILLS).total > 0 } && live[0].getValue(Stat.PLUNDER).total > 0, "$live")
        assertTrue(live.any { it.getValue(Stat.KILLS).week < it.getValue(Stat.KILLS).total }, "der erste Kampf war in der Woche davor")
        w.run { PlayerStatT.deleteAll(); AllianceStatT.deleteAll(); ServerMetaT.deleteWhere { ServerMetaT.key eq "old_reports_counted" } }
        assertEquals(0, total(a, Stat.KILLS))
        w.restart()
        assertEquals(live, numbers())
        assertTrue(ranked(a, "alliance-kills").isEmpty(), "Allianzen fangen bei null an")
        w.restart()
        assertEquals(live, numbers(), "nur beim ersten Start")
    }

    @Test
    fun anUnreadableReportDoesNotStopTheServer() {
        val a = player("anna", 40, 3_000)
        val b = player("bert", 44)
        attack(a, b, 700)
        attack(a, b, 700)
        val live = total(a, Stat.KILLS)
        w.run {
            val broken = ReportT.selectAll().where { ReportT.playerId eq b }.first()[ReportT.id]
            ReportT.update({ ReportT.id eq broken }) { it[payload] = "{kaputt" }
            PlayerStatT.deleteAll()
            ServerMetaT.deleteWhere { ServerMetaT.key eq "old_reports_counted" }
            countOldReports()
        }
        assertEquals(live, total(a, Stat.KILLS))
    }

    @Test
    fun aNewServerHasNothingToCount() {
        val a = player("anna", 40)
        assertTrue(stats(a).values.all { it.total == 0L && it.week == 0L })
        assertEquals(listOf(Stat.KILLS, Stat.PLUNDER, Stat.BOSSES, Stat.ZOMBIES), stats(a).keys.toList())
        assertEquals(0L, w.exec { ok(player(a).zombiesDefeated) })
    }
}
