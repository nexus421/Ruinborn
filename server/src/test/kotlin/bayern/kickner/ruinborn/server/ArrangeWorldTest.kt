package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.AccountT
import bayern.kickner.ruinborn.server.db.Db
import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.OutpostT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.db.ScheduledEventT
import bayern.kickner.ruinborn.server.db.ServerMetaT
import bayern.kickner.ruinborn.server.engine.EventType
import bayern.kickner.ruinborn.server.engine.Ground
import bayern.kickner.ruinborn.server.engine.SPAWNED
import bayern.kickner.ruinborn.server.engine.accountByName
import bayern.kickner.ruinborn.server.engine.allMarches
import bayern.kickner.ruinborn.server.engine.allianceIdOf
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.mapObject
import bayern.kickner.ruinborn.server.engine.mapObjects
import bayern.kickner.ruinborn.server.engine.metaValue
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.onDailyReset
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.outpost
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.setOutpostOwner
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Role
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.world.Tile
import bayern.kickner.ruinborn.shared.world.WorldPlan
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlinx.coroutines.runBlocking

/** A world from before the new landscape finds its place in it at the first start, and nobody loses anything (E-133). */
class ArrangeWorldTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun player(name: String, x: Int, y: Int, troops: Int = 1_000): Long {
        val id = w.register(name)
        w.setFixedLevels(id, 16)
        w.setLevels(id, Plot.R1 to 10)
        w.placeBase(id, x, y)
        w.run {
            changeTroops(id, UnitType.INFANTRY, 1, troops - 200, 0)
            PlayerT.update({ PlayerT.id eq id }) { it[protectionUntil] = 0 }
        }
        return id
    }

    private fun add(kind: MapObjectKind, x: Int, y: Int, level: Int, res: Resource? = null): Long = w.exec {
        ok(MapObjectT.insert {
            it[MapObjectT.kind] = kind
            it[MapObjectT.x] = x
            it[MapObjectT.y] = y
            it[zone] = rules.zoneOf(x, y)
            it[MapObjectT.level] = level
            it[resType] = res
            it[amount] = if (res != null) 500_000 else 0
            it[playerId] = null
            it[occupiedBy] = null
        }[MapObjectT.id])
    }

    private fun objects() = w.exec { ok(mapObjects()) }
    private fun at(id: Long) = w.exec { ok(mapObject(id)!!) }.let { it.x to it.y }
    private fun base(pid: Long) = w.state(pid).base.let { it.x to it.y }
    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))
    private fun march(pid: Long) = w.state(pid).marches.single()
    private fun units(pid: Long) = w.state(pid).let { s -> s.troops.sumOf { it.home + it.wounded } + s.marches.sumOf { it.troopCount } }

    /** Starts the server with the new landscape for the first time. */
    private fun update() {
        w.run { ServerMetaT.deleteWhere { ServerMetaT.key eq "world_plan" } }
        w.restart()
    }

    /** Nothing but the bases and the outposts, so that every test knows what stands where. */
    private fun emptyLand() = w.run { SPAWNED.forEach { k -> MapObjectT.deleteWhere { MapObjectT.kind eq k } } }

    @Test
    fun basesStepAsideForFreeAndTheirOwnersAreTold() {
        emptyLand()
        val road = (20..80).map { it to (0 until 100).first { y -> WorldPlan.at(it, y) == Tile.ROAD } }.first { (x, y) -> w.app.game.rules.zoneOf(x, y) == 1 }
        val places = listOf("anna" to road, "bert" to (12 to 62), "carl" to (21 to 19), "dora" to (45 to 48), "emil" to (60 to 10))
        val ids = places.associate { (n, p) -> player(n, p.first, p.second) to p }
        update()
        val ground = Ground(objects())
        ids.forEach { (id, old) ->
            val new = base(id)
            assertTrue(ground.suits(MapObjectKind.BASE, new.first, new.second), "$new")
            assertEquals(w.app.game.rules.zoneOf(old.first, old.second), w.app.game.rules.zoneOf(new.first, new.second))
            val stood = WorldPlan.at(old.first, old.second).base
            assertTrue(max(abs(new.first - old.first), abs(new.second - old.second)) <= if (stood) 0 else 3, "$old → $new")
            val told = w.exec { ok(reportList(id, null, 9)) }.map { r -> w.exec { openReport(id, r.id) }.payload }.filterIsInstance<SystemReport>().map { it.text }
            assertEquals(if (stood) 0 else 1, told.count { "Der Umzug war kostenlos" in it }, "$told")
            if (stood.not()) assertTrue(told.any { "${new.first}/${new.second}" in it })
        }
        assertTrue(ids.keys.map { base(it) }.distinct().size == ids.size)
    }

    @Test
    fun marchesFollowWhateverMovesAndEverybodyComesHome() {
        emptyLand()
        val a = player("anna", 40, 60)
        val road = (25..60).flatMap { x -> (55..75).map { y -> x to y } }.filter { (x, y) -> WorldPlan.at(x, y) == Tile.ROAD }
        val b = road.first().let { player("bert", it.first, it.second) }
        w.exec { createAlliance(a, AllianceCreateRequest("Allianz", "AAA", JoinMode.OPEN)) }
        w.exec { joinAlliance(b, allianceIdOf(a)!!) }
        // One reinforcement stands in the base that has to move, a gatherer works on a field on the road, a third march is on its way to it.
        val c = player("carl", 44, 62)
        w.exec { joinAlliance(c, allianceIdOf(a)!!) }
        val old = base(b)
        w.exec { startMarch(a, MarchRequest(MarchKind.REINFORCE, HeroId.RHEA, inf(300), old.first, old.second)) }
        w.advance(march(a).arriveAt - w.clock.now())
        assertEquals(MarchState.STATIONED, march(a).state)
        val fieldAt = road.last()
        val field = add(MapObjectKind.FIELD, fieldAt.first, fieldAt.second, 1, Resource.FOOD)
        w.exec { startMarch(b, MarchRequest(MarchKind.GATHER, HeroId.RHEA, inf(200), fieldAt.first, fieldAt.second)) }
        w.advance(march(b).arriveAt - w.clock.now())
        assertEquals(MarchState.GATHERING, march(b).state)
        w.exec { startMarch(c, MarchRequest(MarchKind.REINFORCE, HeroId.RHEA, inf(250), old.first, old.second)) }
        w.advance(5_000)
        val arrive = march(c).arriveAt
        val all = listOf(a, b, c).associateWith { units(it) }

        update()
        val new = base(b)
        assertTrue(WorldPlan.at(new.first, new.second).base)
        assertEquals(fieldAt, at(field), "wo jemand sammelt, bleibt alles stehen")
        assertEquals(listOf(new, new), listOf(a, c).map { p -> march(p).let { it.toX to it.toY } }, "die Verstärkungen gehören zur neuen Stelle")
        assertEquals(arrive, march(c).arriveAt, "niemand braucht länger")
        w.advance(arrive - w.clock.now())
        assertEquals(MarchState.STATIONED, march(c).state)
        listOf(a, b, c).forEach { p -> val id = march(p).id; w.exec { recall(p, id) } }
        w.advance(6 * 3_600_000L)
        assertTrue(listOf(a, b, c).all { w.state(it).marches.isEmpty() })
        assertEquals(all, listOf(a, b, c).associateWith { units(it) })
        // Now that nobody is there any more, the field moves off the road with the next night.
        w.run { onDailyReset() }
        w.exec { ok(mapObject(field)) }?.let { assertTrue(WorldPlan.at(it.x, it.y).fields) }
    }

    @Test
    fun outpostsMoveToTheirYardsAndKeepOwnerAndGarrison() {
        emptyLand()
        val a = player("anna", 30, 30)
        w.exec { createAlliance(a, AllianceCreateRequest("Allianz", "AAA", JoinMode.OPEN)) }
        val site = w.balance.outposts.sites.first()
        val o = w.exec { ok(outpost(site.id)!!) }
        // Three tiles away from where it belongs, as if somebody had settled there before it came. That somebody still lives there.
        w.run {
            MapObjectT.update({ MapObjectT.id eq o.objectId }) { it[x] = site.x + 3; it[y] = site.y }
            setOutpostOwner(outpost(site.id)!!, allianceIdOf(a))
        }
        val b = player("bert", site.x, site.y)
        w.exec { startMarch(a, MarchRequest(MarchKind.GARRISON, HeroId.RHEA, inf(300), site.x + 3, site.y)) }
        w.advance(march(a).arriveAt - w.clock.now())
        assertEquals(MarchState.STATIONED, march(a).state)
        update()
        assertEquals(site.x to site.y, at(o.objectId))
        assertEquals(w.exec { ok(allianceIdOf(a)) }, w.exec { ok(outpost(site.id)!!) }.allianceId)
        assertEquals(MarchState.STATIONED to (site.x to site.y), march(a).let { it.state to (it.toX to it.toY) })
        assertTrue(base(b).let { (x, y) -> max(abs(x - site.x), abs(y - site.y)) == 2 }, "${base(b)}")
        assertEquals(1_000, units(a))
    }

    @Test
    fun theCrowdedCityGetsRoomAndTargetsStay() {
        w.advance(1_000)
        // The city of 0.3.0: 160 groups and 60 fields, wherever chance had put them.
        val rnd = Random(5)
        w.run { SPAWNED.forEach { k -> MapObjectT.deleteWhere { (MapObjectT.kind eq k) } } }
        val tiles = (35..65).flatMap { x -> (35..65).map { y -> x to y } }.filter { (x, y) -> w.app.game.rules.zoneOf(x, y) == 3 && max(abs(x - 50), abs(y - 50)) > 0 }.shuffled(rnd)
        val zombies = tiles.take(160).mapIndexed { i, (x, y) -> add(MapObjectKind.ZOMBIE, x, y, 13 + i % 18) }
        tiles.drop(160).take(60).forEachIndexed { i, (x, y) -> add(MapObjectKind.FIELD, x, y, 3 + i % 8, Resource.entries[i % 3]) }
        tiles.drop(220).take(8).forEachIndexed { i, (x, y) -> add(MapObjectKind.NEST, x, y, 3 + i) }
        val a = player("anna", 34, 50, 3_000)
        val target = zombies.first { id -> at(id).let { (x, y) -> WorldPlan.at(x, y) == Tile.HOUSE } }
        val spot = at(target)
        w.run { PlayerT.update({ PlayerT.id eq a }) { it[maxZombieLevel] = 30 } }
        w.exec { startMarch(a, MarchRequest(MarchKind.ATTACK, HeroId.RHEA, inf(800), spot.first, spot.second)) }
        update()

        val city = objects().filter { it.zone == 3 && it.kind in SPAWNED }
        val zone = w.balance.spawn.zones.first { it.zone == 3 }
        assertEquals(listOf(zone.zombies.count, zone.fields.count, zone.nests.count), listOf(MapObjectKind.ZOMBIE, MapObjectKind.FIELD, MapObjectKind.NEST).map { k -> city.count { it.kind == k } })
        assertEquals(spot, at(target), "zu wem jemand unterwegs ist, der wartet")
        val ground = Ground(objects())
        val wrong = city.filter { it.id != target && ground.standsWrong(it) }
        assertTrue(wrong.all { max(abs(it.x - spot.first), abs(it.y - spot.second)) <= 1 }, "nur um das Ziel herum darf es noch eng sein: ${wrong.map { it.x to it.y }}")
        val levels = city.filter { it.kind == MapObjectKind.ZOMBIE }.groupingBy { it.level }.eachCount()
        assertTrue(levels.keys == (13..30).toSet() && levels.values.max() - levels.values.min() <= 1, "$levels")
        // The fight takes place as planned.
        w.advance(march(a).arriveAt - w.clock.now())
        assertEquals(MarchState.RETURNING, march(a).state)
    }

    @Test
    fun itHappensOnlyOnce() {
        val a = player("anna", 30, 60)
        update()
        val road = (25..60).flatMap { x -> (55..75).map { y -> x to y } }.first { (x, y) -> WorldPlan.at(x, y) == Tile.ROAD }
        w.placeBase(a, road.first, road.second)
        val before = objects().map { Triple(it.id, it.x, it.y) }
        w.restart()
        assertEquals(before, objects().map { Triple(it.id, it.x, it.y) }, "nur beim ersten Start")
    }

    @Test
    fun aBigOldWorldEndsTidy() {
        w.advance(1_000)
        val rnd = Random(9)
        val ids = (1..40).map { i ->
            val id = w.register("spieler$i")
            generateSequence { rnd.nextInt(2, 98) to rnd.nextInt(2, 98) }.first { (x, y) -> objects().none { it.x == x && it.y == y } }.let { (x, y) -> w.placeBase(id, x, y) }
            id
        }
        // Scatter everything that spawned over the whole zone without looking at the land.
        w.run {
            val taken = mapObjects().filter { it.kind !in SPAWNED }.map { it.x to it.y }.toMutableSet()
            val spawned = mapObjects().filter { it.kind in SPAWNED }
            spawned.forEach { o -> MapObjectT.update({ MapObjectT.id eq o.id }) { it[MapObjectT.x] = -o.id.toInt() } }
            spawned.forEach { o ->
                val (x, y) = generateSequence { rnd.nextInt(100) to rnd.nextInt(100) }.first { (x, y) -> rules.zoneOf(x, y) == o.zone && taken.add(x to y) }
                MapObjectT.update({ MapObjectT.id eq o.id }) { it[MapObjectT.x] = x; it[MapObjectT.y] = y }
            }
        }
        update()
        val all = objects()
        val ground = Ground(all)
        assertEquals(40, all.count { it.kind == MapObjectKind.BASE })
        assertEquals(all.size, all.map { it.x to it.y }.distinct().size)
        assertTrue(all.filter { it.kind == MapObjectKind.BASE }.all { ground.suits(MapObjectKind.BASE, it.x, it.y) })
        assertTrue(all.filter { it.kind in SPAWNED }.none { ground.standsWrong(it) })
        assertTrue(w.exec { ok(allMarches()) }.isEmpty() && ids.map { base(it) }.distinct().size == 40)
    }

    // ---------------------------------------------------------------- Servers with own outpost sites

    private val sites = w.balance.outposts.sites
    private fun siteOf(id: Int) = sites.first { it.id == id }.let { it.x to it.y }
    private fun outpostAt(id: Int) = at(w.exec { ok(outpost(id)!!) }.objectId)

    /** Puts outposts somewhere else, as if the balance file had named these places when they came. */
    private fun outpostsStood(vararg places: Pair<Int, Pair<Int, Int>>) = w.run {
        places.forEach { (id, _) -> MapObjectT.update({ MapObjectT.id eq outpost(id)!!.objectId }) { it[x] = -id } }
        places.forEach { (id, spot) -> MapObjectT.update({ MapObjectT.id eq outpost(id)!!.objectId }) { it[x] = spot.first; it[y] = spot.second } }
    }

    /** Until 0.3.0 a change of `x` and `y` in the balance file had no effect. Whoever swapped two sites then still gets a tidy world. */
    @Test
    fun outpostsThatWouldHaveToSwapStayWhereTheyAre() {
        emptyLand()
        outpostsStood(1 to siteOf(2), 2 to siteOf(1), 5 to (60 to 30), 6 to siteOf(5))
        val a = player("anna", 45, 48)
        update()
        assertEquals(listOf(siteOf(2), siteOf(1)), listOf(1, 2).map { outpostAt(it) }, "keiner kann zuerst")
        assertEquals(listOf(siteOf(5), siteOf(6)), listOf(5, 6).map { outpostAt(it) }, "hier wartet der eine auf den anderen")
        assertEquals("1", w.exec { ok(metaValue("world_plan")!!) })
        assertTrue(WorldPlan.at(base(a).first, base(a).second).base)
        assertEquals(sites.size, objects().count { it.kind == MapObjectKind.OUTPOST })
    }

    /** The admin moved site 5 in the balance file, which had no effect, and added a new one where the old outpost still stands. */
    @Test
    fun aNewSiteBesideAnOldOutpostTakesTheClosestPlace() {
        w.advance(1_000)
        w.run {
            val gone = outpost(6)!!
            MapObjectT.deleteWhere { MapObjectT.id eq gone.objectId }
            OutpostT.deleteWhere { OutpostT.site eq 6 }
        }
        outpostsStood(5 to siteOf(6))
        w.restart()
        val (x, y) = outpostAt(6)
        assertEquals(siteOf(6), outpostAt(5))
        val away = max(abs(x - siteOf(6).first), abs(y - siteOf(6).second))
        assertTrue(away in 3..6, "neben dem Hof des anderen, nicht darin: $away")
        // Everything goes on: what is gone comes back.
        w.run { SPAWNED.forEach { k -> MapObjectT.deleteWhere { MapObjectT.kind eq k } } }
        w.advance(6 * 60_000)
        assertTrue(objects().count { it.kind in SPAWNED } > 600)
    }

    /** What has to be done at the start does not depend on each other. */
    @Test
    fun oneStepThatFailsLeavesTheOthersAlone() {
        val admin = w.register("admin")
        w.run {
            AccountT.update({ AccountT.id eq admin }) { it[role] = Role.PLAYER }
            ServerMetaT.deleteWhere { ServerMetaT.key eq "old_reports_counted" }
            ScheduledEventT.deleteWhere { ScheduledEventT.type eq EventType.HORDE.name }
        }
        runBlocking { w.app.stop() }
        Db(w.config.dbPath).newConnection(false).use { c -> c.createStatement().use { it.execute("ALTER TABLE report RENAME TO report_gone") } }
        w.restart()
        assertEquals(Role.ADMIN, w.exec { ok(accountByName("admin")!!.role) })
        assertEquals(1, w.exec { ok(ScheduledEventT.selectAll().where { ScheduledEventT.type eq EventType.HORDE.name }.count()) })
    }
}
