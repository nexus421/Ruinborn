package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.admin.AdminCommand
import bayern.kickner.ruinborn.server.admin.adminCommand
import bayern.kickner.ruinborn.server.db.DailyProgressT
import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.db.ScheduledEventT
import bayern.kickner.ruinborn.server.engine.Ctx
import bayern.kickner.ruinborn.server.engine.EventType
import bayern.kickner.ruinborn.server.engine.GameError
import bayern.kickner.ruinborn.server.engine.Notifier
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.activateShield
import bayern.kickner.ruinborn.server.engine.addItem
import bayern.kickner.ruinborn.server.engine.allianceTag
import bayern.kickner.ruinborn.server.engine.baseOf
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.defenseHero
import bayern.kickner.ruinborn.server.engine.economyOf
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.fail
import bayern.kickner.ruinborn.server.engine.hero
import bayern.kickner.ruinborn.server.engine.heroes
import bayern.kickner.ruinborn.server.engine.itemCount
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.leaveAlliance
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.mapSnapshot
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.onHorde
import bayern.kickner.ruinborn.server.engine.onHqLevel
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.outpost
import bayern.kickner.ruinborn.server.engine.outposts
import bayern.kickner.ruinborn.server.engine.placeBase
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.register
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.setBuilding
import bayern.kickner.ruinborn.server.engine.setOutpostOwner
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.troops
import bayern.kickner.ruinborn.server.engine.useItem
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.ItemUseRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.ScoutReport
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.DailyTask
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
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.serializer
import kotnexlib.ResultOf2
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

/** What players see of each other and what happens on the map between two battles. */
class MapFlowTest {
    private val w = TestWorld()
    private val sent = mutableListOf<Pair<Long, WsEvent>>()
    private val map = mutableListOf<WsEvent.MapChanged>()

    init {
        w.app.game.notifier = object : Notifier {
            override fun send(playerId: Long, event: WsEvent) { sent += playerId to event }
            override fun broadcast(event: WsEvent) { (event as? WsEvent.MapChanged)?.let { map += it } }
            override fun endSessions(playerId: Long, reason: String) = Unit
        }
    }

    @AfterTest
    fun tearDown() = w.close()

    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))

    /** HQ 5, 200 infantry, no newcomer protection, base at a known place. */
    private fun player(name: String, x: Int, y: Int): Long {
        val pid = w.register(name)
        w.setLevels(pid, Plot.HQ to 5, Plot.MAUER to 4, Plot.ALLIANZ to 5, Plot.SAMMELPUNKT to 5, Plot.R1 to 1)
        w.run { PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = 0 } }
        w.placeBase(pid, x, y)
        return pid
    }

    private fun ally(leader: Long, member: Long) {
        val aid = w.exec { createAlliance(leader, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN)) }
        w.exec { joinAlliance(member, aid) }
    }

    private fun field(owner: Long, amount: Long = 100_000) = w.placeObject(owner, MapObjectKind.FIELD, 1, res = Resource.WOOD, amount = amount)
    private fun trySend(pid: Long, kind: MarchKind, to: Pair<Int, Int>, n: Int = 50, hero: HeroId = HeroId.RHEA) =
        w.tryExec { startMarch(pid, MarchRequest(kind, if (kind == MarchKind.SCOUT) null else hero, if (kind == MarchKind.SCOUT) emptyList() else inf(n), to.first, to.second)) }

    private fun send(pid: Long, kind: MarchKind, to: Pair<Int, Int>, n: Int = 50): Long =
        assertIs<ResultOf2.Success<Long>>(trySend(pid, kind, to, n).also { check(it is ResultOf2.Success) { "$it" } }).value

    private fun march(pid: Long) = w.state(pid).marches.single()
    private fun arrive(pid: Long) = w.advance(march(pid).arriveAt - w.clock.now())
    private fun titles(pid: Long) = w.exec { ok(reportList(pid, null, 50)) }.map { it.title }

    // ---------------------------------------------------------------- Scouting

    @Test
    fun scoutReportTellsTheTruth() {
        val a = player("anna", 40, 40)
        val b = player("bert", 44, 40)
        val c = player("carl", 46, 40)
        ally(b, c)
        send(c, MarchKind.REINFORCE, 44 to 40, 30)
        arrive(c)
        w.run { credit(b, Cost(30_000, 20_000, 10_000)) }
        send(a, MarchKind.SCOUT, 44 to 40)
        arrive(a)
        val r = w.exec { openReport(a, reportList(a, null, 10).single { it.kind == ReportKind.SCOUT }.id) }.payload as ScoutReport
        val truth = w.state(b)
        assertEquals(truth.resources.map { it.resource to it.amount }, r.resources.map { it.resource to it.amount })
        val safe = w.exec { ok(economyOf(b).protectedAmount) }
        assertTrue(safe > 0)
        assertEquals(truth.resources.map { (it.amount - safe).coerceAtLeast(0) }, r.resources.map { it.plunderable })
        assertEquals(inf(200), r.troopsHome)
        assertEquals(listOf<Any?>("bert", 44, 40, 4, 30, HeroId.RHEA, 1), listOf(r.targetName, r.x, r.y, r.wallLevel, r.reinforcementsTotal, r.defenseHero, r.defenseHeroLevel))
        assertTrue("Du wurdest von anna aufgeklärt" in titles(b))
        assertTrue(w.state(a).achievements.single { it.id == AchievementId.SCOUT_PLAYER }.completed)
        arrive(a)
        assertEquals(0, w.state(a).marches.size)
    }

    @Test
    fun onlyStrangersCanBeScoutedOrAttacked() {
        val a = player("anna", 40, 40)
        val b = player("bert", 44, 40)
        val c = player("carl", 40, 44)
        ally(a, b)
        val zombie = w.placeObject(a, MapObjectKind.ZOMBIE, 1)
        listOf(40 to 40, 44 to 40, zombie, 41 to 41).forEach { assertRefused(ErrorCode.TARGET_INVALID, trySend(a, MarchKind.SCOUT, it)) }
        listOf(40 to 40, 44 to 40).forEach { assertRefused(ErrorCode.TARGET_INVALID, trySend(a, MarchKind.ATTACK, it)) }
        listOf(zombie, 40 to 44).forEach { assertRefused(ErrorCode.TARGET_INVALID, trySend(a, MarchKind.GATHER, it)) }
        listOf(zombie, 40 to 44, 40 to 40).forEach { assertRefused(ErrorCode.TARGET_INVALID, trySend(a, MarchKind.REINFORCE, it)) }
        // Scouts have their own limit and do not take the place of a march.
        repeat(w.balance.marches.maxScouts) { send(a, MarchKind.SCOUT, 40 to 44) }
        assertRefused(ErrorCode.MARCH_LIMIT, trySend(a, MarchKind.SCOUT, 40 to 44))
        send(a, MarchKind.ATTACK, zombie)
        assertTrue(w.state(c).incoming.isNotEmpty() && w.state(c).incoming.all { it.attacker == "anna" && it.kind == MarchKind.SCOUT })
    }

    @Test
    fun targetThatJoinsTheAllianceIsLeftAlone() {
        val a = player("anna", 40, 40)
        val b = player("bert", 44, 40)
        send(a, MarchKind.ATTACK, 44 to 40, 150)
        assertTrue(sent.any { (to, e) -> to == b && e is WsEvent.Incoming }, "der Angegriffene wird sofort gewarnt")
        assertEquals("anna", w.state(b).incoming.single().attacker)
        ally(a, b)
        arrive(a)
        assertEquals(MarchState.RETURNING, march(a).state)
        assertEquals(200, w.state(b).troops.single().home, "kein Kampf")
        assertEquals(0, w.state(b).incoming.size)
    }

    @Test
    fun everyoneSeesWhoseSideAMarchIsOn() {
        val a = player("anna", 40, 40)
        val id = send(a, MarchKind.GATHER, field(a))
        fun shown() = map.last { m -> m.marches.any { it.id == id } }.marches.single { it.id == id }.let { it.playerName to it.allianceTag }
        assertEquals("anna" to null, shown())
        w.exec { createAlliance(a, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN)) }
        assertEquals("anna" to "ERS", shown())
        w.exec { adminCommand(a, AdminCommand.parse("/rename anna berta")!!, null) }
        assertEquals("berta" to "ERS", shown())
        w.exec { leaveAlliance(a) }
        assertEquals("berta" to null, shown())
    }

    @Test
    fun mapShowsWhoIsLeftAfterABattle() {
        val a = player("anna", 40, 40)
        w.run { changeTroops(a, UnitType.INFANTRY, 5, 3_000, 0); ensureHeroes(a, 15) }
        val aid = w.exec { createAlliance(a, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN)) }
        val site = w.balance.outposts.sites.first()
        w.placeBase(a, site.x + 3, site.y)
        w.run { setOutpostOwner(outpost(site.id)!!, aid) }
        val id = w.exec { startMarch(a, MarchRequest(MarchKind.GARRISON, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 5, 1_000)), site.x, site.y)) }
        arrive(a)
        w.run { onHorde() }
        val left = march(a).troopCount
        assertTrue(left in 1..999, "Verluste nötig: $left")
        assertEquals(left, map.last { m -> m.marches.any { it.id == id } }.marches.single { it.id == id }.troopCount)
    }

    // ---------------------------------------------------------------- Gathering

    @Test
    fun gatheringIsPaidByTheHour() {
        val a = player("anna", 40, 40)
        val b = player("bert", 44, 44)
        val spot = field(a)
        val id = send(a, MarchKind.GATHER, spot, 200)
        arrive(a)
        val m = march(a)
        val rate = m.gatherRatePerHour!!
        assertEquals(m.gatherStartAt!! + kotlin.math.ceil(m.load!! / rate * MS_PER_HOUR).toLong(), m.gatherEndAt)
        w.advance(MS_PER_HOUR / 2)
        val expected = kotlin.math.floor(rate / 2).toLong()
        w.exec { recall(a, id) }
        assertEquals(expected, march(a).cargo!!.wood)
        assertEquals(100_000 - expected, w.exec { ok(mapObjectAt(spot.first, spot.second)!!.amount) })
        // Others see the march but neither its hero nor what it carries.
        val seen = w.exec { ok(mapSnapshot(b)) }.marches.single { it.id == id }
        assertEquals(listOf<Any?>(null, null, null, null, 200, "anna"), listOf(seen.heroId, seen.troops, seen.cargo, seen.load, seen.troopCount, seen.playerName))
        assertEquals(HeroId.RHEA, w.exec { ok(mapSnapshot(a)) }.marches.single { it.id == id }.heroId)
        val before = w.amount(a, Resource.WOOD)
        val perHour = w.state(a).resources.single { it.resource == Resource.WOOD }.perHour
        val way = march(a).arriveAt - w.clock.now()
        w.advance(way)
        val gained = w.amount(a, Resource.WOOD) - before
        assertTrue(gained - expected - perHour * way / MS_PER_HOUR in 0..1, "Ladung plus Produktion auf dem Heimweg: $gained")
        assertEquals(expected, w.exec { ok(DailyProgressT.selectAll().where { DailyProgressT.task eq DailyTask.GATHERER }.single()[DailyProgressT.progress]) })
        assertEquals(200, w.state(a).troops.single().home)
    }

    @Test
    fun recalledMarchTurnsRoundWhereItIs() {
        val a = player("anna", 40, 40)
        player("bert", 60, 40)
        val id = send(a, MarchKind.ATTACK, 60 to 40)
        val way = march(a).arriveAt - w.clock.now()
        w.advance(way / 4)
        w.exec { recall(a, id) }
        val back = march(a)
        assertEquals(MarchState.RETURNING, back.state)
        assertEquals(listOf(45, 40, 40, 40), listOf(back.fromX, back.fromY, back.toX, back.toY))
        assertTrue(kotlin.math.abs(back.arriveAt - w.clock.now() - way / 8) <= 1_000, "der Rückweg dauert halb so lange wie der Hinweg bis hier")
        arrive(a)
        assertEquals(200, w.state(a).troops.single().home)
        assertNull(w.state(a).heroes.single { it.hero == HeroId.RHEA }.marchId)
    }

    @Test
    fun targetAndHostLearnWhenAMarchTurnsBack() {
        val a = player("anna", 40, 40)
        val b = player("bert", 60, 40)
        val c = player("carl", 62, 40)
        ally(b, c)
        val attack = send(a, MarchKind.ATTACK, 60 to 40)
        assertEquals(1, w.state(b).incoming.size)
        sent.clear()
        w.exec { recall(a, attack) }
        assertEquals(0, w.state(b).incoming.size)
        assertTrue(b to WsEvent.StateChanged in sent, "die Angriffswarnung bleibt sonst stehen")

        val help = send(c, MarchKind.REINFORCE, 60 to 40)
        arrive(c)
        assertEquals(50, w.state(b).limits.reinforcementsStationed)
        sent.clear()
        w.exec { recall(c, help) }
        assertEquals(0, w.state(b).limits.reinforcementsStationed)
        assertTrue(b to WsEvent.StateChanged in sent, "die Verstärkung steht sonst noch in der Anzeige")
    }

    // ---------------------------------------------------------------- Relocation

    @Test
    fun movingTheBase() {
        val a = player("anna", 10, 10)
        val b = player("bert", 12, 10)
        val c = player("carl", 30, 10)
        ally(a, b)
        w.run { addItem(a, ItemId.RELOCATE, 1) }
        fun move(x: Int, y: Int) = w.tryExec { useItem(a, ItemUseRequest(ItemId.RELOCATE, x = x, y = y)) }
        fun free(x: Int, y: Int) = w.run { mapObjectAt(x, y)?.let { o -> MapObjectT.deleteWhere { MapObjectT.id eq o.id } } }
        free(8, 12)
        val need = w.balance.relocation.minHqByZone.getValue(2)
        assertRefused(ErrorCode.VALIDATION, move(-1, 5))
        assertRefused(ErrorCode.VALIDATION, move(w.balance.map.width, 5))
        assertRefused(ErrorCode.TARGET_INVALID, move(12, 10))
        // Not while an own march is out or a stranger is on the way.
        val own = send(a, MarchKind.SCOUT, 30 to 10)
        assertRefused(ErrorCode.VALIDATION, move(8, 12))
        w.exec { recall(a, own) }
        arrive(a)
        val foreign = send(c, MarchKind.ATTACK, 10 to 10)
        assertRefused(ErrorCode.VALIDATION, move(8, 12))
        w.exec { recall(c, foreign) }
        // Guests are sent home, the base stands in the new zone.
        send(b, MarchKind.REINFORCE, 10 to 10)
        assertRefused(ErrorCode.VALIDATION, move(8, 12))
        arrive(b)
        // The next zone asks for a higher HQ.
        val target = (0 until 50).map { 50 to it }.first { (x, y) -> w.app.game.rules.zoneOf(x, y) == 2 }
        free(target.first, target.second)
        w.setLevels(a, Plot.HQ to need - 1)
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, move(target.first, target.second))
        w.setLevels(a, Plot.HQ to need)
        assertIs<ResultOf2.Success<*>>(move(target.first, target.second))
        assertEquals(target, w.state(a).base.let { it.x to it.y })
        assertEquals(w.app.game.rules.zoneOf(target.first, target.second), w.exec { ok(baseOf(a)!!.zone) })
        assertEquals(MarchState.RETURNING, march(b).state)
        assertEquals(10 to 10, march(b).let { it.fromX to it.fromY })
        assertEquals(2, w.exec { ok(itemCount(a, ItemId.RELOCATE)) }, "die beiden vom Start")
        assertNull(w.exec { ok(mapObjectAt(10, 10)) })
    }

    // ---------------------------------------------------------------- Protection and duplicate requests

    @Test
    fun protectionEndsWithTheHqAndWithTheFirstAttack() {
        val a = player("anna", 40, 40)
        val b = player("bert", 44, 40)
        fun protect() = w.run { listOf(a, b).forEach { p -> PlayerT.update({ PlayerT.id eq p }) { it[protectionUntil] = now + MS_PER_DAY } } }
        protect()
        w.run { onHqLevel(a, w.balance.protection.newbieEndsAtHq - 1, now) }
        assertTrue(w.state(a).protectionUntil > w.clock.now())
        w.run { onHqLevel(a, w.balance.protection.newbieEndsAtHq, now) }
        assertEquals(listOf(true, false), listOf(b, a).map { w.state(it).protectionUntil > w.clock.now() })
        assertRefused(ErrorCode.TARGET_SHIELDED, trySend(a, MarchKind.ATTACK, 44 to 40))
        protect()
        w.run { activateShield(a, MS_PER_DAY, "Test"); PlayerT.update({ PlayerT.id eq b }) { it[protectionUntil] = 0 } }
        send(a, MarchKind.ATTACK, 44 to 40)
        w.state(a).let { s -> assertTrue(s.protectionUntil <= w.clock.now() && s.shieldUntil <= w.clock.now()) }
        assertEquals(0, w.exec { ok(ScheduledEventT.selectAll().where { ScheduledEventT.type eq EventType.SHIELD_END.name }.count { "\"playerId\":$a" in it[ScheduledEventT.payload] }) })
    }

    @Test
    fun repeatedRequestIsAnsweredButNotExecutedAgain() {
        val a = player("anna", 40, 40)
        var runs = 0
        fun http(id: String?, block: Ctx.() -> Res<Int>) = runBlocking { w.app.engine.http(a, id, Int.serializer()) { runs++; block() } }
        assertEquals(http("r1") { ok(1) }, http("r1") { ok(2) })
        val refused = http("r2") { fail(ErrorCode.VALIDATION, "nein") }
        assertEquals(400, refused.status)
        assertEquals(refused, http("r2") { ok(3) }, "auch eine Ablehnung gilt")
        assertEquals(2, runs)
        assertEquals(500, http("r3") { error("kaputt") }.status)
        assertEquals(200, http("r3") { ok(4) }.status, "nach einem Serverfehler darf man es noch einmal versuchen")
        listOf(null, "", " ").forEach { id -> assertEquals(listOf("5", "6"), listOf(5, 6).map { n -> http(id) { ok(n) }.body }) }
    }

    @Test
    fun bigFieldsNeedTheOwnProduction() {
        val a = player("anna", 40, 40)
        val (level, need) = w.balance.fields.minProductionLevel.minBy { it.key }
        Resource.entries.zip(listOf("eine Farm", "ein Sägewerk", "ein Stahlwerk")).forEach { (res, building) ->
            fun production(level: Int) = w.run { setBuilding(a, Plot.R4, rules.producerOf(res), level) }
            val spot = w.placeObject(a, MapObjectKind.FIELD, level, res = res, amount = 100_000)
            production(need - 1)
            val r = trySend(a, MarchKind.GATHER, spot)
            assertRefused(ErrorCode.REQUIREMENT_NOT_MET, r)
            assertEquals("Für dieses Feld brauchst du $building Stufe $need.", ((r as ResultOf2.Failure).value as GameError).message)
            production(need)
            send(a, MarchKind.GATHER, spot)
            // The building is gone when the march arrives.
            production(need - 1)
            arrive(a)
            assertEquals(MarchState.RETURNING, march(a).state)
            val report = w.exec { ok(reportList(a, null, 1)) }.single()
            assertTrue("$need." in (w.exec { openReport(a, report.id) }.payload as SystemReport).text, "der Bericht nennt den Grund")
            arrive(a)
        }
        val small = w.placeObject(a, MapObjectKind.FIELD, level - 1, res = Resource.WOOD, amount = 100_000)
        send(a, MarchKind.GATHER, small)
    }

    @Test
    fun anEmptyFieldDisappears() {
        val a = player("anna", 40, 40)
        val spot = field(a, 300)
        val fieldId = w.exec { ok(mapObjectAt(spot.first, spot.second)!!.id) }
        send(a, MarchKind.GATHER, spot, 200)
        arrive(a)
        w.advance(march(a).gatherEndAt!! - w.clock.now())
        assertEquals(MarchState.RETURNING to 300L, march(a).let { it.state to it.cargo!!.wood })
        assertEquals(0, w.exec { ok(listOfNotNull(mapObjectAt(spot.first, spot.second))) }.size)
        assertTrue(map.any { fieldId in it.removedObjectIds }, "auch die Apps erfahren es")
    }

    @Test
    fun onlyRealArmiesMayLeave() {
        val a = player("anna", 40, 40)
        val zombie = w.placeObject(a, MapObjectKind.ZOMBIE, 1)
        fun go(vararg troops: TroopCount, hero: HeroId? = HeroId.RHEA) =
            w.tryExec { startMarch(a, MarchRequest(MarchKind.ATTACK, hero, troops.toList(), zombie.first, zombie.second)) }
        fun inf(n: Int, tier: Int = 1) = TroopCount(UnitType.INFANTRY, tier, n)
        w.run { changeTroops(a, UnitType.INFANTRY, 1, 5_000, 0) }
        val max = w.app.game.rules.marchSize(5).toInt()
        assertRefused(ErrorCode.VALIDATION, go(inf(10), hero = null))
        assertRefused(ErrorCode.REQUIREMENT_NOT_MET, go(inf(10), hero = HeroId.NOVA))
        assertRefused(ErrorCode.VALIDATION, go(inf(10, tier = 0)))
        assertRefused(ErrorCode.VALIDATION, go(inf(10, tier = w.balance.tiers.maxTier + 1)))
        assertRefused(ErrorCode.VALIDATION, go(inf(10), inf(-1)))
        assertRefused(ErrorCode.MARCH_SIZE, go())
        assertRefused(ErrorCode.MARCH_SIZE, go(inf(0)))
        assertRefused(ErrorCode.MARCH_SIZE, go(inf(max), inf(1)))
        assertRefused(ErrorCode.MARCH_SIZE, go(inf(Int.MAX_VALUE), inf(Int.MAX_VALUE)))
        assertRefused(ErrorCode.NOT_ENOUGH_TROOPS, go(inf(10, tier = w.balance.tiers.maxTier)))
        assertRefused(ErrorCode.NOT_ENOUGH_TROOPS, go(TroopCount(UnitType.VEHICLE, 1, 1)))
        assertEquals(5_200, w.state(a).troops.single().home)
        assertIs<ResultOf2.Success<*>>(go(inf(max - 1), inf(1)))
        assertRefused(ErrorCode.HERO_BUSY, go(inf(1)))
        assertEquals(5_200 - max, w.state(a).troops.single().home)
    }
}
