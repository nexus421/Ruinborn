package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.OutpostT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.Ctx
import bayern.kickner.ruinborn.server.engine.GameError
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.achievementValue
import bayern.kickner.ruinborn.server.engine.addBadges
import bayern.kickner.ruinborn.server.engine.addItem
import bayern.kickner.ruinborn.server.engine.allianceBonuses
import bayern.kickner.ruinborn.server.engine.allianceTag
import bayern.kickner.ruinborn.server.engine.baseOf
import bayern.kickner.ruinborn.server.engine.battleOutpost
import bayern.kickner.ruinborn.server.engine.battleTime
import bayern.kickner.ruinborn.server.engine.buy
import bayern.kickner.ruinborn.server.engine.cancelRally
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.claimAchievement
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.deleteAccount
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.garrisonOf
import bayern.kickner.ruinborn.server.engine.giveUpOutpost
import bayern.kickner.ruinborn.server.engine.hero
import bayern.kickner.ruinborn.server.engine.heroes
import bayern.kickner.ruinborn.server.engine.items
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.joinRally
import bayern.kickner.ruinborn.server.engine.leaveAlliance
import bayern.kickner.ruinborn.server.engine.mapObject
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.mapSnapshot
import bayern.kickner.ruinborn.server.engine.march
import bayern.kickner.ruinborn.server.engine.marchesOf
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.onDailyReset
import bayern.kickner.ruinborn.server.engine.onHqLevel
import bayern.kickner.ruinborn.server.engine.onSpawn
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.outpost
import bayern.kickner.ruinborn.server.engine.outposts
import bayern.kickner.ruinborn.server.engine.outpostsView
import bayern.kickner.ruinborn.server.engine.rallyMarches
import bayern.kickner.ruinborn.server.engine.rallyRow
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.register
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.sendGarrisonHome
import bayern.kickner.ruinborn.server.engine.setOutpostOwner
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.troops
import bayern.kickner.ruinborn.server.engine.useItem
import bayern.kickner.ruinborn.shared.balance.Balance
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.BattleParticipant
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.ItemUseRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.AchievementKind
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.ReportKind
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotnexlib.ResultOf2
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.update

/** Outposts and territory (E-55 ff.). 01.10.2026 is a Thursday, the tests start at 12:00 local time. */
class OutpostTest {
    /** Many scenarios need marches that are still on their way after minutes, whatever pace the real balance has. */
    private val slowMarches = BalanceCodec.default.let { b -> b.copy(units = b.units.mapValues { it.value.copy(secPerTile = 30.0) }) }
    private var w = TestWorld(balance = slowMarches)

    @AfterTest
    fun tearDown() = w.close()

    private fun expectError(code: ErrorCode, r: Res<*>) {
        assertIs<ResultOf2.Failure<*>>(r)
        assertEquals(code, (r.value as GameError).code)
    }

    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))

    /** A player with the given HQ, 3,000 strong infantry and no newcomer protection, base at the given place. */
    private fun player(name: String, x: Int, y: Int, hq: Int = 15): Long {
        val pid = w.register(name)
        w.setLevels(pid, Plot.HQ to hq, Plot.MAUER to hq - 1, Plot.ALLIANZ to 10, Plot.SAMMELPUNKT to hq, Plot.LAZARETT to 10)
        w.run {
            ensureHeroes(pid, hq)
            changeTroops(pid, UnitType.INFANTRY, 5, 3_000, 0)
            PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = 0 }
        }
        moveBase(pid, x, y)
        return pid
    }

    private fun moveBase(pid: Long, x: Int, y: Int) = w.run {
        mapObjectAt(x, y)?.let { o -> MapObjectT.deleteWhere { MapObjectT.id eq o.id } }
        MapObjectT.update({ MapObjectT.id eq baseOf(pid)!!.id }) { it[MapObjectT.x] = x; it[MapObjectT.y] = y; it[zone] = rules.zoneOf(x, y) }
    }

    private fun alliance(tag: String, vararg members: Long): Long {
        val aid = w.exec { createAlliance(members.first(), AllianceCreateRequest("Allianz $tag", tag, JoinMode.OPEN, "")) }
        members.drop(1).forEach { m -> w.exec { joinAlliance(m, aid) } }
        return aid
    }

    private fun post(site: Int) = w.exec { ok(outpost(site)!!) }

    private fun give(site: Int, allianceId: Long?) = w.run { setOutpostOwner(outpost(site)!!, allianceId) }

    /** Puts a field of the given level on the tile. */
    private fun field(x: Int, y: Int) = w.run {
        mapObjectAt(x, y)?.let { o -> MapObjectT.deleteWhere { MapObjectT.id eq o.id } }
        MapObjectT.insert {
            it[kind] = MapObjectKind.FIELD
            it[MapObjectT.x] = x
            it[MapObjectT.y] = y
            it[zone] = rules.zoneOf(x, y)
            it[level] = 1
            it[resType] = Resource.FOOD
            it[amount] = 100_000
            it[playerId] = null
            it[occupiedBy] = null
        }
    }

    private fun titles(pid: Long) = w.exec { ok(reportList(pid, null, 30)) }.map { it.title }

    // ---------------------------------------------------------------- Map and bonuses

    @Test
    fun nineOutpostsExistAndSurviveTheNight() {
        val before = w.exec { ok(outposts().associate { it.site to mapObject(it.objectId)!! }) }
        assertEquals(9, before.size)
        before.forEach { (site, o) ->
            assertEquals(MapObjectKind.OUTPOST, o.kind)
            assertEquals(w.app.balance.outposts.sites.first { it.id == site }.level, o.level)
        }
        repeat(10) { w.run { onDailyReset(); onSpawn() } }
        val after = w.exec { ok(outposts().associate { it.site to mapObject(it.objectId)!! }) }
        assertEquals(before.mapValues { it.value.x to it.value.y }, after.mapValues { it.value.x to it.value.y })
    }

    @Test
    fun outpostTakesItsPlannedTileAndTheBaseThereMovesAside() {
        val site = w.app.balance.outposts.sites.first()
        val pid = w.register("max")
        // Someone settled exactly there before the outposts came.
        w.run { MapObjectT.deleteWhere { MapObjectT.id eq outpost(site.id)!!.objectId } }
        moveBase(pid, site.x, site.y)
        w.run { onSpawn() }
        val o = w.exec { ok(mapObject(outpost(site.id)!!.objectId)!!) }
        assertEquals(site.x to site.y, o.x to o.y)
        // Two tiles away: the yard takes 3 × 3 tiles.
        assertEquals(2.0, w.state(pid).base.let { w.app.game.rules.distance(it.x, it.y, site.x, site.y) })
    }

    @Test
    fun membersGetTheProductionBonusFromTheMomentOfTaking() {
        val a = player("anna", 30, 30)
        val b = player("bert", 32, 30)
        val aid = alliance("AAA", a, b)
        val farm = Plot.entries.first { it.isResourcePlot }
        w.setLevels(b, farm to 10)
        w.setLevels(b, Plot.LAGER to 20)
        val perHour = w.state(b).resources.first { it.resource == Resource.FOOD }.perHour
        w.advance(3_600_000)
        val start = w.amount(b, Resource.FOOD)
        w.advance(3_600_000)
        give(1, aid) // food +5 %
        w.advance(3_600_000)
        val gained = w.amount(b, Resource.FOOD) - start
        val with = w.state(b).resources.first { it.resource == Resource.FOOD }.perHour
        assertEquals((perHour * 1.05).toLong(), with, "Anzeige mit Bonus")
        assertTrue(gained in (perHour + with - 2)..(perHour + with + 2), "eine Stunde ohne, eine mit Bonus: $gained statt ${perHour + with}")
        assertEquals(0.05, w.state(b).allianceBonuses[BonusKind.PROD_FOOD])
        give(1, null)
        assertEquals(perHour, w.state(b).resources.first { it.resource == Resource.FOOD }.perHour)
        assertEquals(emptyMap(), w.state(b).allianceBonuses)
    }

    @Test
    fun gatheringIsFasterOnlyInOwnTerritory() {
        val a = player("anna", 24, 24)
        val b = player("bert", 24, 26)
        val aid = alliance("AAA", a)
        w.setLevels(a, Plot.entries.first { it.isResourcePlot } to 5)
        w.setLevels(b, Plot.entries.first { it.isResourcePlot } to 5)
        give(1, aid)
        fun rate(pid: Long, x: Int, y: Int): Double {
            field(x, y)
            val id = w.exec { startMarch(pid, MarchRequest(MarchKind.GATHER, HeroId.RHEA, inf(50), x, y)) }
            repeat(20) { if (w.exec { ok(march(id)!!.state) } != MarchState.GATHERING) w.advance(20_000) }
            val r = w.exec { ok(march(id)!!.gatherRate) }
            w.exec { recall(pid, id) }
            w.advance(60 * 60_000)
            return r
        }
        val inside = rate(a, 22, 22)
        val outside = rate(a, 34, 24)
        val foreign = rate(b, 22, 22)
        assertEquals(outside * (1 + 0.10), inside, outside * 0.02, "Gebiet: +10 %")
        assertEquals(outside, foreign, 1e-6)
    }

    @Test
    fun onlyMembersMayMoveIntoTheTerritory() {
        val a = player("anna", 40, 5)
        val b = player("bert", 42, 5)
        val aid = alliance("AAA", a)
        give(1, aid)
        fun free(x: Int, y: Int) = w.run { mapObjectAt(x, y)?.let { o -> MapObjectT.deleteWhere { MapObjectT.id eq o.id } } }
        w.run { addItem(a, ItemId.RELOCATE, 1); addItem(b, ItemId.RELOCATE, 1) }
        free(22, 20); free(23, 20)
        expectError(ErrorCode.TARGET_INVALID, w.tryExec { useItem(b, ItemUseRequest(ItemId.RELOCATE, x = 22, y = 20)) })
        w.exec { useItem(a, ItemUseRequest(ItemId.RELOCATE, x = 22, y = 20)) }
        assertEquals(22 to 20, w.state(a).base.let { it.x to it.y })
        give(1, null)
        w.exec { useItem(b, ItemUseRequest(ItemId.RELOCATE, x = 23, y = 20)) }
    }

    // ---------------------------------------------------------------- Taking

    private val site1 get() = w.app.balance.outposts.sites.first { it.id == 1 }
    private fun t5(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 5, n))

    /** Clock to the given local time, day 0 is Thursday, 01.10.2026. */
    private fun goTo(day: Int, hour: Int, minute: Int = 0) = w.advance(T0 + (day * 24L + hour - 12) * 3_600_000 + minute * 60_000L - w.clock.now())

    private fun tryRally(pid: Long, site: Int, n: Int = 1_500, wait: Int = 5): Res<Long> {
        val o = w.exec { ok(mapObject(outpost(site)!!.objectId)!!) }
        return w.tryExec { createRally(pid, RallyRequest(o.x, o.y, wait, HeroId.RHEA, t5(n))) }
    }

    private fun rally(pid: Long, site: Int, n: Int = 1_500, wait: Int = 5): Long = (tryRally(pid, site, n, wait) as? ResultOf2.Success)?.value
        ?: error("Sammelangriff: ${(tryRally(pid, site, n, wait) as ResultOf2.Failure).value}")

    private fun garrison(pid: Long, site: Int, n: Int = 1_500): Res<Long> {
        val o = w.exec { ok(mapObject(outpost(site)!!.objectId)!!) }
        return w.tryExec { startMarch(pid, MarchRequest(MarchKind.GARRISON, HeroId.RHEA, t5(n), o.x, o.y)) }
    }

    /** Sends a garrison and waits until it has arrived. */
    private fun station(pid: Long, site: Int, n: Int = 1_500) {
        assertIs<ResultOf2.Success<*>>(garrison(pid, site, n))
        w.advance(10 * 60_000)
        assertEquals(MarchState.STATIONED, w.state(pid).marches.single().state)
    }

    private fun lastBattle(pid: Long): BattleReport {
        val id = w.exec { ok(reportList(pid, null, 30)) }.first { it.kind == ReportKind.BATTLE }.id
        return w.exec { openReport(pid, id) }.payload as BattleReport
    }

    private fun chests(pid: Long) = w.state(pid).items.filter { it.item.isChest }.sumOf { it.count }
    private fun heroXp(pid: Long) = w.state(pid).heroes.first { it.hero == HeroId.RHEA }.let { it.level * 1_000_000L + it.xp }

    /** 6 tiles from the first outpost: 3 minutes of marching for infantry. */
    private fun near(name: String, dy: Int = 0) = player(name, 26, 20 + dy)

    @Test
    fun rallyTakesAnOutpostFromTheZombiesAndTheMarchesStay() {
        val a = near("anna")
        val b = near("bert", 2)
        val c = near("carl", 4)
        val aid = alliance("AAA", a, b, c)
        val xp = heroXp(a)
        val id = rally(b, 1) // any member may attack zombies at any time
        w.exec { joinRally(a, id, RallyJoinRequest(HeroId.RHEA, t5(500))) }
        w.advance(20 * 60_000)
        assertEquals(aid, post(1).allianceId)
        listOf(a, b).forEach { p ->
            val m = w.state(p).marches.single()
            assertEquals(MarchKind.GARRISON to MarchState.STATIONED, m.kind to m.state)
            assertEquals(0, chests(p), "keine Beute")
            assertEquals(0.05, w.state(p).allianceBonuses[BonusKind.PROD_FOOD])
        }
        assertEquals(xp, heroXp(a), "keine Heldenerfahrung")
        assertEquals(0, w.state(c).openGifts)
        assertTrue(titles(a).any { "Großfarm" in it }, titles(a).toString())
        assertTrue(titles(c).any { "Großfarm" in it }, "auch wer nicht dabei war: ${titles(c)}")
        assertEquals("Großfarm", lastBattle(a).targetName)
        assertTrue(w.state(a).achievements.single { it.id == AchievementId.OUTPOST }.completed)
        w.exec { recall(a, marchId(a)) }
        assertEquals(MarchState.RETURNING, w.state(a).marches.single().state)
        assertEquals(ErrorCode.TARGET_INVALID, ((tryRally(c, 1) as ResultOf2.Failure).value as GameError).code, "schon in eigener Hand")
    }

    @Test
    fun lostAttackOnZombiesChangesNothing() {
        val a = near("anna")
        alliance("AAA", a)
        rally(a, 1, 5)
        w.advance(20 * 60_000)
        assertEquals(null, post(1).allianceId)
        assertTrue(titles(a).any { "Niederlage" in it })
    }

    @Test
    fun heldOutpostOnlyInBattleTimeByOfficers() {
        val a = near("anna")
        val b = near("bert", 2)
        val f = player("fred", 5, 5)
        alliance("AAA", a, b)
        give(1, alliance("FFF", f))
        expectError(ErrorCode.REQUIREMENT_NOT_MET, tryRally(a, 1))
        goTo(0, 17, 59)
        expectError(ErrorCode.REQUIREMENT_NOT_MET, tryRally(a, 1))
        goTo(0, 18)
        expectError(ErrorCode.FORBIDDEN, tryRally(b, 1))
        val id = rally(a, 1)
        w.exec { cancelRally(a, id) }
        goTo(0, 21)
        expectError(ErrorCode.REQUIREMENT_NOT_MET, tryRally(a, 1))
        goTo(1, 20, 59)
        rally(a, 1)
    }

    @Test
    fun joiningAfterBattleTimeIsAllowed() {
        val a = near("anna")
        val b = near("bert", 2)
        val f = player("fred", 5, 5)
        val aid = alliance("AAA", a, b)
        give(1, alliance("FFF", f))
        goTo(0, 20, 58)
        val id = rally(a, 1)
        goTo(0, 21, 0)
        w.exec { joinRally(b, id, RallyJoinRequest(HeroId.RHEA, t5(100))) }
        w.advance(20 * 60_000)
        assertEquals(aid, post(1).allianceId, "die Ankunft zählt nicht zur Kampfzeit")
        assertEquals(2, w.exec { ok(garrisonOf(post0(1))) }.size)
    }

    private fun bayern.kickner.ruinborn.server.engine.Ctx.post0(site: Int) = outpost(site)!!.objectId

    @Test
    fun oneAttackPerEvening() {
        val a = near("anna")
        val f = near("fred", 2)
        alliance("AAA", a)
        val foe = alliance("FFF", f)
        give(1, foe)
        station(f, 1, 2_000)
        goTo(0, 18)
        val cancelled = rally(a, 1, 10)
        w.exec { cancelRally(a, cancelled) } // does not count
        rally(a, 1, 10)
        w.run { ensureHeroes(a, 15) }
        val o = w.exec { ok(mapObject(outpost(1)!!.objectId)!!) }
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { createRally(a, RallyRequest(o.x, o.y, 5, HeroId.VIKTOR, t5(10))) })
        w.advance(60 * 60_000)
        assertEquals(foe, post(1).allianceId)
        expectError(ErrorCode.REQUIREMENT_NOT_MET, tryRally(a, 1, 10))
        goTo(1, 18)
        rally(a, 1, 10)
    }

    @Test
    fun garrisonDefendsWithBonusAndGoesToTheHospital() {
        val a = near("anna")
        val f = near("fred", 2)
        val g = player("gerd", 5, 5)
        val aid = alliance("AAA", a)
        val foe = alliance("FFF", f, g)
        give(1, foe)
        station(f, 1, 2_000)
        goTo(0, 18)
        val xp = heroXp(f)
        rally(a, 1, 2_000)
        w.advance(20 * 60_000)
        assertEquals(foe, post(1).allianceId, "gleich stark, aber mit Verteidigungsbonus")
        val r = lastBattle(f)
        assertTrue(r.won && r.isAttacker.not() && r.fought)
        assertEquals("Großfarm", r.targetName)
        val lost = { p: List<bayern.kickner.ruinborn.shared.dto.BattleParticipant> -> p.single().stacks.sumOf { it.wounded + it.dead } }
        assertTrue(lost(r.defenders) < lost(r.attackers), "Verluste ${lost(r.defenders)} gegen ${lost(r.attackers)}")
        assertTrue(w.state(f).troops.single { it.tier == 5 }.wounded > 0)
        assertTrue(heroXp(f) > xp)
        assertEquals(10L, w.state(f).badges)
        assertEquals(MarchState.STATIONED, w.state(f).marches.single().state)
        // The next evening against the weakened garrison.
        w.run { changeTroops(a, UnitType.INFANTRY, 5, 3_000, 0) }
        goTo(1, 18)
        rally(a, 1, 4_000)
        w.advance(20 * 60_000)
        assertEquals(aid, post(1).allianceId)
        assertTrue(w.state(f).marches.isEmpty(), "Überlebende gehen heim")
        assertTrue(titles(g).any { "Großfarm" in it && "verloren" in it }, titles(g).toString())
        assertEquals(emptyMap(), w.state(g).allianceBonuses)
    }

    @Test
    fun emptyOutpostFallsWithoutAFight() {
        val a = near("anna")
        val f = player("fred", 5, 5)
        val aid = alliance("AAA", a)
        give(1, alliance("FFF", f))
        w.run { setHordes(1, 4) }
        goTo(0, 18)
        rally(a, 1, 1)
        w.advance(20 * 60_000)
        assertEquals(aid, post(1).allianceId)
        assertTrue(lastBattle(a).fought.not())
        assertEquals(0L, w.state(a).badges, "kein Kampf, keine Abzeichen")
        assertEquals(4, post(1).hordes, "Eroberung ändert die Bedrohung nicht")
    }

    private fun bayern.kickner.ruinborn.server.engine.Ctx.setHordes(site: Int, n: Int) {
        OutpostT.update({ OutpostT.site eq site }) { it[hordes] = n }
    }

    @Test
    fun atMostSoManyGarrisonMarchesOnePerPlayer() {
        w.close()
        w = TestWorld(balance = slowMarches.let { it.copy(outposts = it.outposts.copy(maxGarrison = 2)) })
        val a = near("anna")
        val b = near("bert", 2)
        val c = near("carl", 4)
        val f = player("fred", 5, 5)
        alliance("FFF", f)
        expectError(ErrorCode.TARGET_INVALID, garrison(a, 1))
        val aid = alliance("AAA", a, b, c)
        expectError(ErrorCode.TARGET_INVALID, garrison(a, 1))
        give(1, aid)
        expectError(ErrorCode.TARGET_INVALID, garrison(f, 1))
        station(a, 1, 100)
        w.run { ensureHeroes(a, 15) }
        val o = w.exec { ok(mapObject(outpost(1)!!.objectId)!!) }
        expectError(ErrorCode.VALIDATION, w.tryExec { startMarch(a, MarchRequest(MarchKind.GARRISON, HeroId.VIKTOR, t5(10), o.x, o.y)) })
        assertIs<ResultOf2.Success<*>>(garrison(b, 1, 100)) // still on its way, counts already
        expectError(ErrorCode.MARCH_LIMIT, garrison(c, 1, 100))
        w.exec { recall(a, marchId(a)) }
        assertIs<ResultOf2.Success<*>>(garrison(c, 1, 100))
    }

    @Test
    fun defendersSeeTheRallyFromTheStart() {
        val a = near("anna")
        val f = player("fred", 5, 5)
        val g = player("gerd", 7, 5)
        alliance("AAA", a)
        give(1, alliance("FFF", f, g))
        goTo(0, 18)
        rally(a, 1)
        listOf(f, g).forEach { p ->
            val i = w.state(p).incoming.single()
            assertEquals("Großfarm", i.target)
            assertNotNull(i.launchAt)
        }
        w.advance(6 * 60_000)
        assertEquals("Großfarm", w.state(g).incoming.single().target)
        assertTrue(w.state(g).incoming.single().launchAt == null)
        assertTrue(w.state(a).incoming.isEmpty())
        w.advance(20 * 60_000)
        assertTrue(w.state(g).incoming.isEmpty())
        // Rallies against zombies are nobody else's business.
        rally(g, 2)
        assertTrue(listOf(a, f, g).all { w.state(it).incoming.isEmpty() })
    }

    @Test
    fun onlyAttacksOnAlliancesEndTheOwnShield() {
        val a = near("anna")
        val b = near("bert", 2)
        val f = player("fred", 5, 5)
        alliance("AAA", a, b)
        listOf(a, b).forEach { p -> w.run { PlayerT.update({ PlayerT.id eq p }) { it[shieldUntil] = T0 + 100 * 3_600_000 } } }
        val z = rally(a, 1)
        assertTrue(w.state(a).shieldUntil > w.clock.now())
        w.exec { cancelRally(a, z) }
        give(1, alliance("FFF", f))
        goTo(0, 18)
        val id = rally(a, 1)
        assertTrue(w.state(a).shieldUntil <= w.clock.now())
        w.exec { joinRally(b, id, RallyJoinRequest(HeroId.RHEA, t5(10))) }
        assertTrue(w.state(b).shieldUntil <= w.clock.now())
    }

    @Test
    fun givingUpNeedsAnOfficerAndLocksForADay() {
        val a = near("anna")
        val b = near("bert", 2)
        val c = near("carl", 4)
        val f = near("fred", 6)
        alliance("FFF", f)
        give(1, alliance("AAA", a, b, c))
        w.run { setHordes(1, 3) }
        station(b, 1, 100)
        expectError(ErrorCode.FORBIDDEN, w.tryExec { giveUpOutpost(b, 1) })
        expectError(ErrorCode.NOT_FOUND, w.tryExec { giveUpOutpost(f, 1) })
        w.exec { giveUpOutpost(a, 1) }
        assertEquals(null, post(1).allianceId)
        assertEquals(3, post(1).hordes, "die Bedrohung bleibt")
        assertEquals(MarchState.RETURNING, w.state(b).marches.single().state)
        assertTrue(titles(c).any { "Großfarm" in it && "aufgegeben" in it }, titles(c).toString())
        expectError(ErrorCode.REQUIREMENT_NOT_MET, tryRally(a, 1))
        val other = rally(f, 1) // everyone else at once
        w.exec { cancelRally(f, other) }
        w.advance(24 * 3_600_000)
        rally(a, 1)
    }

    @Test
    fun leaderSendsAGarrisonHome() {
        val a = near("anna")
        val b = near("bert", 2)
        give(1, alliance("AAA", a, b))
        station(b, 1, 100)
        expectError(ErrorCode.FORBIDDEN, w.tryExec { sendGarrisonHome(b, marchId(b)) })
        w.exec { sendGarrisonHome(a, marchId(b)) }
        assertEquals(MarchState.RETURNING, w.state(b).marches.single().state)
        expectError(ErrorCode.NOT_FOUND, w.tryExec { sendGarrisonHome(a, marchId(b)) })
    }

    /** For use inside a command. */
    private fun marchId(pid: Long) = marchesOf(pid).single().id

    @Test
    fun leavingTakesTheGarrisonHome() {
        val a = near("anna")
        val b = near("bert", 2)
        val c = near("carl", 4)
        val aid = alliance("AAA", a, b, c)
        give(1, aid)
        station(b, 1, 100)
        assertIs<ResultOf2.Success<*>>(garrison(c, 1, 100))
        w.advance(60_000)
        listOf(b, c).forEach { p ->
            w.exec { leaveAlliance(p) }
            assertEquals(MarchState.RETURNING, w.state(p).marches.single().state)
            assertEquals(emptyMap(), w.state(p).allianceBonuses)
        }
        assertEquals(aid, post(1).allianceId)
    }

    @Test
    fun dissolvedAllianceLosesItsOutposts() {
        val a = near("anna")
        give(1, alliance("AAA", a))
        station(a, 1, 100)
        w.exec { leaveAlliance(a) }
        assertEquals(null, post(1).allianceId)
        assertEquals(MarchState.RETURNING, w.state(a).marches.single().state)
    }

    @Test
    fun deletedAccountLeavesNoGarrison() {
        val a = near("anna")
        val b = near("bert", 2)
        val aid = alliance("AAA", a, b)
        give(1, aid)
        station(b, 1, 100)
        w.run { deleteAccount(b, "Test") }
        assertEquals(0, w.exec { ok(garrisonOf(post0(1))) }.size)
        w.run { deleteAccount(a, "Test") }
        assertEquals(null, post(1).allianceId)
    }

    @Test
    fun garrisonOnTheWayTurnsBackWhenTheOutpostIsLost() {
        val a = near("anna")
        val f = player("fred", 5, 5)
        give(1, alliance("AAA", a))
        assertIs<ResultOf2.Success<*>>(garrison(a, 1, 100))
        give(1, alliance("FFF", f))
        w.advance(4 * 60_000)
        assertEquals(MarchState.RETURNING, w.state(a).marches.single().state)
        assertTrue(titles(a).any { it == "Ziel nicht verfügbar" })
        w.advance(10 * 60_000)
        assertTrue(w.state(a).marches.isEmpty())
    }

    @Test
    fun rallyFightsTheNewHolderButNotTheZombies() {
        val a = near("anna")
        val f = player("fred", 5, 5)
        val g = player("gerd", 7, 5)
        val aid = alliance("AAA", a)
        val foe = alliance("FFF", f)
        val third = alliance("GGG", g)
        give(1, foe)
        goTo(0, 18)
        rally(a, 1)
        w.advance(6 * 60_000) // on its way
        give(1, third)
        w.advance(20 * 60_000)
        assertEquals(aid, post(1).allianceId, "trifft, wer den Außenposten jetzt hält")

        give(1, foe)
        w.advance(10 * 60_000)
        goTo(1, 18)
        rally(a, 1)
        w.advance(6 * 60_000)
        give(1, null)
        w.advance(3 * 60_000)
        assertEquals(null, post(1).allianceId, "Zombies waren nicht das Ziel")
        assertEquals(MarchState.RETURNING, w.state(a).marches.single().state)
        w.advance(20 * 60_000)

        rally(a, 2, 1_500) // against zombies, far away
        w.advance(6 * 60_000)
        give(2, foe)
        w.advance(60 * 60_000)
        assertEquals(foe, post(2).allianceId, "der Angriff galt den Zombies")
    }

    @Test
    fun rallyIsCalledOffIfTheTargetChangesWhileWaiting() {
        val a = near("anna")
        val f = player("fred", 5, 5)
        alliance("AAA", a)
        give(1, alliance("FFF", f))
        goTo(0, 18)
        rally(a, 1)
        give(1, null)
        w.advance(6 * 60_000)
        assertTrue(w.state(a).marches.isEmpty())
        assertTrue(titles(a).any { it == "Sammelangriff abgebrochen" }, titles(a).toString())
    }

    @Test
    fun rallyOfADissolvedAllianceTurnsBack() {
        val a = near("anna")
        alliance("AAA", a)
        rally(a, 1)
        w.advance(6 * 60_000)
        w.exec { leaveAlliance(a) }
        w.advance(20 * 60_000)
        assertEquals(null, post(1).allianceId)
        assertTrue(w.state(a).marches.isEmpty(), "Truppen sind wieder zu Hause")
        assertEquals(3_000, w.state(a).troops.single { it.tier == 5 }.home)
    }

    @Test
    fun garrisonDoesNotBlockMoving() {
        val a = near("anna")
        give(1, alliance("AAA", a))
        station(a, 1, 100)
        w.run { addItem(a, ItemId.RELOCATE, 1); mapObjectAt(20, 23)?.let { o -> MapObjectT.deleteWhere { MapObjectT.id eq o.id } } }
        w.exec { useItem(a, ItemUseRequest(ItemId.RELOCATE, x = 20, y = 23)) }
        assertEquals(MarchState.STATIONED, w.state(a).marches.single().state)
        w.exec { recall(a, marchId(a)) }
        assertEquals(20 to 23, w.state(a).marches.single().let { it.toX to it.toY })
    }

    @Test
    fun atMostThreeOutposts() {
        val a = near("anna")
        val aid = alliance("AAA", a)
        listOf(2, 3).forEach { give(it, aid) }
        rally(a, 1)
        w.run { ensureHeroes(a, 15) }
        val o = w.exec { ok(mapObject(outpost(4)!!.objectId)!!) }
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { createRally(a, RallyRequest(o.x, o.y, 5, HeroId.VIKTOR, t5(10))) })
        w.advance(6 * 60_000)
        give(5, aid) // reached the limit while the rally was on its way
        w.advance(4 * 60_000)
        assertEquals(null, post(1).allianceId)
        expectError(ErrorCode.REQUIREMENT_NOT_MET, w.tryExec { createRally(a, RallyRequest(o.x, o.y, 5, HeroId.VIKTOR, t5(10))) })
    }

    @Test
    fun battleTimeFollowsTheTimeZone() {
        fun window(at: String) = w.exec { ok(battleTime(Instant.parse(at).toEpochMilli())) }.let { Instant.ofEpochMilli(it.first).toString() to Instant.ofEpochMilli(it.last + 1).toString() }
        assertEquals("2026-10-01T16:00:00Z" to "2026-10-01T19:00:00Z", window("2026-10-01T10:00:00Z"))
        assertEquals("2026-10-01T16:00:00Z" to "2026-10-01T19:00:00Z", window("2026-10-01T16:00:00Z"))
        assertEquals("2026-10-02T16:00:00Z" to "2026-10-02T19:00:00Z", window("2026-10-01T19:00:00Z"))
        assertEquals("2026-11-05T17:00:00Z" to "2026-11-05T20:00:00Z", window("2026-11-05T10:00:00Z"), "Winterzeit")
    }

    // ---------------------------------------------------------------- Horde

    @Test
    fun hordeBeatenOffRaisesTheThreatAndPaysTheGarrison() {
        val a = near("anna")
        val b = near("bert", 2)
        val aid = alliance("AAA", a, b)
        give(1, aid)
        station(a, 1, 2_500)
        val xp = heroXp(a)
        goTo(2, 13) // Saturday: nothing happens
        assertEquals(0, post(1).hordes)
        goTo(3, 12)
        assertEquals(aid to 1, post(1).let { it.allianceId to it.hordes })
        assertTrue(chests(a) > 0)
        assertEquals(0, chests(b))
        assertTrue(heroXp(a) > xp)
        assertEquals(listOf(1, 1), listOf(a, b).map { w.state(it).openGifts })
        assertTrue(titles(a).any { "Horde" in it } && titles(b).any { "Horde" in it }, "${titles(a)} ${titles(b)}")
        assertEquals(MarchState.STATIONED, w.state(a).marches.single().state)
        goTo(10, 12)
        assertEquals(2, post(1).hordes)
    }

    @Test
    fun defenseBonusCountsAgainstTheHorde() {
        fun losses(balance: Balance): Int {
            w.close()
            w = TestWorld(balance = balance)
            val a = near("anna")
            give(1, alliance("AAA", a))
            w.run { setHordes(1, 1) }
            station(a, 1, 2_500)
            goTo(3, 12)
            return lastBattle(a).also { assertTrue(it.won) }.defenders.single().stacks.sumOf { it.wounded + it.dead }
        }
        val o = w.balance.outposts
        val without = losses(w.balance.copy(outposts = o.copy(levels = o.levels.mapValues { it.value.copy(defenseBonus = 0.0) })))
        val with = losses(slowMarches)
        assertTrue(with in 1 until without, "Verluste $with mit und $without ohne Bonus")
    }

    @Test
    fun hordeTakesAnUndefendedOutpost() {
        val a = near("anna")
        val f = near("fred", 2)
        alliance("FFF", f)
        val aid = alliance("AAA", a)
        listOf(1, 2).forEach { give(it, aid) }
        w.run { setHordes(1, 3); setHordes(2, 3) }
        station(a, 2 - 1, 5) // far too weak
        goTo(3, 12)
        listOf(1, 2).forEach { assertEquals(null to 0, post(it).let { p -> p.allianceId to p.hordes }) }
        assertEquals(emptyMap(), w.state(a).allianceBonuses)
        assertEquals(0, w.state(a).openGifts)
        assertTrue(titles(a).count { "verloren" in it } >= 2, titles(a).toString())
        w.advance(30 * 60_000)
        assertTrue(w.state(a).marches.isEmpty())
        expectError(ErrorCode.REQUIREMENT_NOT_MET, tryRally(a, 1))
        rally(f, 1)
    }

    @Test
    fun zombieOutpostsFallBackToTheBaseThreatOnSunday() {
        w.run { setHordes(1, 4) }
        goTo(2, 23)
        assertEquals(4, post(1).hordes)
        goTo(3, 12)
        assertEquals(0, post(1).hordes)
    }

    @Test
    fun hordeRunsOnceAfterDowntime() {
        val a = near("anna")
        give(1, alliance("AAA", a))
        station(a, 1, 2_500)
        goTo(24, 15) // three Sundays later in a single step
        assertEquals(1, post(1).hordes)
        goTo(31, 14) // winter time since 25.10.
        assertEquals(2, post(1).hordes)
    }

    // ---------------------------------------------------------------- Relocation vouchers and view

    private fun vouchers(pid: Long) = w.state(pid).items.firstOrNull { it.item == ItemId.RELOCATE }?.count ?: 0

    @Test
    fun giftsAndTheFirstOutpostGiveARelocationVoucher() {
        val a = near("anna")
        assertEquals(2, vouchers(a), "zum Start")
        w.run { onHqLevel(a, 10, now) }
        assertEquals(3, vouchers(a))
        w.run { onHqLevel(a, 15, now) }
        assertEquals(4, vouchers(a))
        alliance("AAA", a)
        w.exec { claimAchievement(a, AchievementId.JOIN_ALLIANCE) }
        rally(a, 1)
        w.advance(20 * 60_000)
        w.exec { claimAchievement(a, AchievementId.OUTPOST) }
        assertEquals(6, vouchers(a))
    }

    @Test
    fun shopSellsOneVoucherPerWeek() {
        val a = near("anna")
        w.run { addBadges(a, 1_000) }
        w.exec { buy(a, ItemId.RELOCATE, 1) }
        assertEquals(3 to 800L, vouchers(a) to w.state(a).badges)
        assertIs<ResultOf2.Failure<*>>(w.tryExec { buy(a, ItemId.RELOCATE, 1) })
    }

    @Test
    fun viewShowsOwnerGarrisonAndTimes() {
        val a = near("anna")
        val f = near("fred", 2)
        val aid = alliance("AAA", a)
        alliance("FFF", f)
        listOf(1, 5).forEach { give(it, aid) }
        w.run { setHordes(1, 2) }
        station(a, 1, 300)
        fun view(pid: Long) = w.exec { ok(outpostsView(pid)) }
        val mine = view(a)
        assertEquals(9, mine.outposts.size)
        assertEquals(T0 + 6 * 3_600_000, mine.battleFrom)
        assertEquals(T0 + 9 * 3_600_000, mine.battleUntil)
        assertEquals(T0 + 72 * 3_600_000, mine.hordeAt)
        val o = mine.outposts.first { it.site == 1 }
        assertEquals(listOf<Any?>(aid, "AAA", "Allianz AAA", 3, 1, 300L), listOf(o.allianceId, o.allianceTag, o.allianceName, o.threat, o.garrisonMarches, o.garrisonUnits))
        assertEquals(a, o.garrison.single().playerId)
        val foreign = view(f).outposts.first { it.site == 1 }
        assertEquals(1 to 300L, foreign.garrisonMarches to foreign.garrisonUnits)
        assertTrue(foreign.garrison.isEmpty(), "Namen sieht nur die eigene Allianz")
        assertEquals(5, view(f).outposts.first { it.site == 9 }.threat)
        // Attack used and retake lock.
        goTo(0, 18)
        rally(f, 1, 1)
        assertTrue(view(f).outposts.first { it.site == 1 }.attacked && view(a).outposts.none { it.attacked })
        w.exec { giveUpOutpost(a, 5) }
        assertEquals(w.clock.now() + 24 * 3_600_000, view(a).outposts.first { it.site == 5 }.lockedUntil)
        assertEquals(0L, view(f).outposts.first { it.site == 5 }.lockedUntil)
        // The map shows the holder to everyone.
        val dto = w.exec { ok(mapSnapshot(f)) }.objects.filter { it.kind == MapObjectKind.OUTPOST }.associateBy { it.site }
        assertEquals(listOf<Any?>(aid, "AAA", 2), dto.getValue(1).let { listOf(it.allianceId, it.allianceTag, it.hordes) })
        assertEquals(null, dto.getValue(5).allianceId)
    }

    // ---------------------------------------------------------------- Findings of the final review

    /** Without this two alliances could avoid every horde: give up before it, let the friend take it, take it back. */
    @Test
    fun friendsCannotKeepTheThreatLowOrTheLockShort() {
        val a = near("anna")
        val b = near("bert", 2)
        give(1, alliance("XXX", a))
        val other = alliance("YYY", b)
        w.run { setHordes(1, 2) }
        goTo(3, 11, 50)
        w.exec { giveUpOutpost(a, 1) }
        goTo(3, 12, 1)
        assertEquals(2, post(1).hordes, "zehn Minuten vor der Horde aufgegeben: die Bedrohung bleibt")
        give(1, other)
        w.exec { giveUpOutpost(b, 1) }
        expectError(ErrorCode.REQUIREMENT_NOT_MET, tryRally(a, 1))
        expectError(ErrorCode.REQUIREMENT_NOT_MET, tryRally(b, 1))
        goTo(4, 11, 51)
        val again = rally(a, 1) // 24 hours after giving it up
        w.exec { cancelRally(a, again) }
        goTo(10, 12, 1)
        assertEquals(2, post(1).hordes, "noch keine volle Woche bei den Zombies")
        goTo(17, 12, 1)
        assertEquals(0, post(1).hordes)
    }

    @Test
    fun marchesOfTheFormerHolderDoNotTakePlacesInTheGarrison() {
        val a = near("anna")
        val b = near("bert", 2)
        val aid = alliance("AAA", a, b)
        val far = (0..3).map { player("fred$it", 90, 80 + 2 * it) }
        give(1, alliance("FFF", *far.toLongArray()))
        goTo(0, 18)
        far.forEach { assertIs<ResultOf2.Success<*>>(garrison(it, 1, 100)) }
        rally(a, 1)
        w.advance(10 * 60_000)
        assertEquals(aid, post(1).allianceId)
        assertTrue(far.all { w.state(it).marches.single().state == MarchState.OUTBOUND }, "die Hilfe ist noch unterwegs")
        station(b, 1, 500)
    }

    @Test
    fun aRallyAlreadyWaitingDoesNotAvoidTheLock() {
        val a = near("anna")
        val b = near("bert", 2)
        val c = near("carl", 4)
        alliance("AAA", a, b, c)
        rally(b, 1, wait = 30)
        rally(a, 1, wait = 5)
        w.advance(12 * 60_000)
        assertNotNull(post(1).allianceId)
        assertTrue(w.state(c).incoming.isEmpty(), "der eigene Sammelangriff auf die Zombies ist kein Angriff: ${w.state(c).incoming}")
        w.exec { giveUpOutpost(a, 1) }
        w.advance(40 * 60_000)
        assertEquals(null, post(1).allianceId)
        assertTrue(w.state(b).marches.isEmpty(), "der zweite Sammelangriff ist abgesagt")
    }

    /** Restart with a changed balance file. */
    private fun restartWith(balance: Balance, check: (TestWorld) -> Unit) {
        runBlocking { w.app.stop() }
        w = TestWorld(dir = w.dir, start = w.clock.now(), balance = balance)
        check(w)
    }

    @Test
    fun aRemovedOutpostIsGoneRightAfterTheRestart() {
        val a = near("anna")
        val aid = alliance("AAA", a)
        give(9, aid)
        val o = w.balance.outposts
        restartWith(w.balance.copy(outposts = o.copy(sites = o.sites.filter { it.id != 9 }))) { w ->
            val sites = w.exec { ok(mapSnapshot(a)) }.objects.filter { it.kind == MapObjectKind.OUTPOST }.map { it.site }
            assertEquals((1..8).toList(), sites.sorted())
            assertEquals(0, w.state(a).allianceBonuses.size)
        }
    }

    @Test
    fun aChangedHordeTimeCountsFromTheRestart() {
        val a = near("anna")
        give(1, alliance("AAA", a))
        restartWith(w.balance.copy(outposts = w.balance.outposts.copy(hordeDay = 6))) {
            assertEquals(T0 + 2 * 24 * 3_600_000, w.exec { ok(outpostsView(a)) }.hordeAt)
            goTo(2, 12, 1)
            assertEquals(null, post(1).allianceId, "unbesetzt überrannt am Samstag")
        }
    }

    @Test
    fun recallingAGarrisonUpdatesTheOtherMembers() {
        val a = near("anna")
        val b = near("bert", 2)
        give(1, alliance("AAA", a, b))
        station(a, 1, 100)
        val told = w.exec {
            recall(a, marchesOf(a).single().id)
            ok(messages.filter { it.second == WsEvent.AllianceChanged }.map { it.first })
        }
        assertTrue(b in told, told.toString())
    }

    @Test
    fun aRepelledAttackUpdatesTheOtherMembers() {
        val a = near("anna")
        val b = near("bert", 2)
        val f = near("fred", 4)
        give(1, alliance("AAA", a, b))
        alliance("FFF", f)
        station(a, 1, 2_500)
        goTo(0, 18)
        val id = rally(f, 1, 100)
        val told = w.exec {
            battleOutpost(rallyRow(id)!!, rallyMarches(id), mapObject(outpost(1)!!.objectId)!!)
            ok(messages.filter { it.second == WsEvent.AllianceChanged }.map { it.first })
        }
        assertNotNull(post(1).allianceId)
        assertTrue(a in told && b in told, told.toString())
    }

    private fun title(pid: Long, part: String) = titles(pid).filter { "Großfarm" in it && part in it }.distinct()

    @Test
    fun aRepelledAttackCostsBothSidesUnits() {
        val a = near("anna")
        val f = near("fred", 2)
        val g = player("gerd", 5, 5)
        alliance("AAA", a)
        give(1, alliance("FFF", f, g))
        station(f, 1, 2_000)
        goTo(0, 18)
        val id = rally(a, 1, 1_000)
        w.advance(20 * 60_000)
        val r = lastBattle(f)
        val left = r.defenders.single().stacks.sumOf { it.survived }
        assertTrue(r.won && left in 1..1_999, "Überlebende $left")
        assertEquals(left, w.state(f).marches.single().troopCount)
        assertEquals(w.balance.badges.perRally.toLong() to w.balance.badges.perReinforcement.toLong(), w.state(a).badges to w.state(f).badges)
        assertEquals(listOf("Niederlage bei Großfarm gegen [FFF]"), title(a, "Niederlage"))
        assertEquals(listOf("Großfarm gehalten gegen [AAA]"), title(f, "gehalten"))
        assertEquals(listOf("Großfarm gehalten"), title(g, "gehalten"))
        assertEquals(0, w.exec { ok(rallyMarches(id)) }.count { it.state != MarchState.RETURNING })
    }

    @Test
    fun aLostOutpostBringsTheConquerorsExperience() {
        val a = near("anna")
        val f = near("fred", 2)
        val g = player("gerd", 5, 5)
        val h = player("hans", 8, 5)
        alliance("AAA", a, h)
        give(1, alliance("FFF", f, g))
        station(f, 1, 500)
        goTo(0, 18)
        val xp = heroXp(a) to heroXp(f)
        rally(a, 1, 3_000)
        w.advance(20 * 60_000)
        assertTrue(heroXp(a) > xp.first)
        assertEquals(xp.second, heroXp(f))
        val r = lastBattle(a)
        assertEquals(r.attackers.single().stacks.sumOf { it.survived }, w.state(a).marches.single().troopCount)
        assertEquals(listOf("Großfarm verloren gegen [AAA]"), title(f, "verloren"))
        assertEquals(listOf("Großfarm verloren"), title(g, "verloren"))
        assertEquals(listOf(listOf("Großfarm erobert"), listOf("Großfarm erobert")), listOf(a, h).map { title(it, "erobert") })
    }

    @Test
    fun everyMemberHearsHowTheHordeWent() {
        val a = near("anna")
        val b = player("bert", 5, 5)
        val aid = alliance("AAA", a, b)
        give(1, aid)
        station(a, 1, 2_500)
        goTo(3, 12)
        assertEquals(aid, post(1).allianceId)
        listOf(a, b).forEach { assertEquals(listOf("Horde bei Großfarm abgewehrt"), title(it, "Horde")) }
        val r = lastBattle(a)
        assertEquals(r.defenders.single().stacks.sumOf { it.survived }, w.state(a).marches.single().troopCount)
        assertEquals(w.balance.badges.perReinforcement.toLong() to 0L, w.state(a).badges to w.state(b).badges)
        assertEquals(1 to 1, w.state(a).openGifts to w.state(b).openGifts)
        // The next one is far too strong.
        w.run { setHordes(1, 9) }
        goTo(10, 12)
        assertEquals(null, post(1).allianceId)
        listOf(a, b).forEach { assertEquals(listOf("Großfarm verloren an eine Horde"), title(it, "verloren")) }
        assertEquals(2 * w.balance.badges.perReinforcement.toLong(), w.state(a).badges)
    }
}
