package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.Ground
import bayern.kickner.ruinborn.server.engine.SPAWNED
import bayern.kickner.ruinborn.server.engine.baseOf
import bayern.kickner.ruinborn.server.engine.mapObjects
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.onDailyReset
import bayern.kickner.ruinborn.server.engine.onSpawn
import bayern.kickner.ruinborn.server.engine.relocate
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.OutpostSite
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.world.Tile
import bayern.kickner.ruinborn.shared.world.WorldPlace
import bayern.kickner.ruinborn.shared.world.WorldPlan
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.random.Random

/** What may stand where on the map, for everything that spawns, moves or gets relocated (E-131, E-133). */
class PlacementTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun objects(world: TestWorld = w) = world.exec { ok(mapObjects()) }

    /** Everything stands on land that suits it, and nothing that spawned has a neighbor. */
    private fun assertTidy(world: TestWorld = w, note: String = "") {
        val all = objects(world)
        val ground = Ground(all)
        all.filter { it.kind != MapObjectKind.OUTPOST }.forEach { assertTrue(ground.suits(it.kind, it.x, it.y), "$note ${it.kind} auf ${WorldPlan.at(it.x, it.y)} bei ${it.x}/${it.y}") }
        all.filter { it.kind in SPAWNED }.forEach { o ->
            val near = all.filter { it.id != o.id && it.kind != MapObjectKind.BASE && max(abs(it.x - o.x), abs(it.y - o.y)) <= (if (it.kind == MapObjectKind.OUTPOST) 2 else 1) }
            assertTrue(near.isEmpty(), "$note ${o.kind} ${o.x}/${o.y} neben ${near.map { "${it.kind} ${it.x}/${it.y}" }}")
        }
    }

    private fun counts(world: TestWorld = w) = objects(world).filter { it.kind in SPAWNED }.groupingBy { it.zone to it.kind }.eachCount()

    private val wanted = w.balance.spawn.zones.flatMap { z ->
        listOf(MapObjectKind.ZOMBIE to z.zombies.count, MapObjectKind.NEST to z.nests.count, MapObjectKind.FIELD to z.fields.count).filter { it.second > 0 }.map { (k, n) -> (z.zone to k) to n }
    }.toMap()

    private fun tile(kind: Tile, near: Pair<Int, Int> = 30 to 60): Pair<Int, Int> =
        (0 until 100).flatMap { x -> (0 until 100).map { y -> x to y } }.filter { (x, y) -> WorldPlan.at(x, y) == kind && w.app.game.rules.zoneOf(x, y) < 3 || kind == Tile.HIDDEN_ROAD && WorldPlan.at(x, y) == kind }
            .minBy { (x, y) -> abs(x - near.first) + abs(y - near.second) }

    @Test
    fun aNewWorldIsFullAndTidy() {
        w.advance(1_000)
        assertEquals(wanted, counts(), "jede Zone wird voll, auch die Stadt")
        assertTidy()
        // Every level of the city has its share.
        val levels = objects().filter { it.kind == MapObjectKind.ZOMBIE && it.zone == 3 }.groupingBy { it.level }.eachCount()
        assertEquals((13..30).associateWith { 3 }, levels.toSortedMap())
    }

    @Test
    fun theCityGetsFullInEveryOrder() {
        repeat(6) { round ->
            w.run {
                MapObjectT.deleteWhere { MapObjectT.kind eq MapObjectKind.ZOMBIE }
                MapObjectT.deleteWhere { MapObjectT.kind eq MapObjectKind.FIELD }
                onSpawn()
            }
            val now = counts()
            assertEquals(wanted.filterKeys { it.second != MapObjectKind.NEST }, now.filterKeys { it.second != MapObjectKind.NEST }, "Runde $round")
            assertTidy(note = "Runde $round:")
        }
    }

    /** Bases take the room of zombies, but the city never gets empty. */
    @Test
    fun manyBasesInTheCityLeaveRoomForTheRest() {
        val spots = (36..64).flatMap { x -> (36..64).map { y -> x to y } }.filter { (x, y) -> w.app.game.rules.zoneOf(x, y) == 3 && WorldPlan.at(x, y).base }
        val ids = (1..15).map { w.register("spieler$it") }
        ids.forEachIndexed { i, id -> w.placeBase(id, spots[i * 13].first, spots[i * 13].second) }
        w.run {
            SPAWNED.forEach { k -> MapObjectT.deleteWhere { MapObjectT.kind eq k } }
            onSpawn()
        }
        assertTidy()
        val now = counts()
        assertTrue(now.getValue(3 to MapObjectKind.ZOMBIE) >= 40 && now.getValue(3 to MapObjectKind.FIELD) >= 25, "$now")
        assertEquals(wanted.filterKeys { it.first < 3 && it.second != MapObjectKind.NEST }, now.filterKeys { it.first < 3 && it.second != MapObjectKind.NEST })
    }

    @Test
    fun everyNightTheMapStaysTidyAndNothingGetsLost() {
        w.advance(1_000)
        val before = counts()
        var moved = 0
        repeat(5) { night ->
            val old = objects().associate { it.id to (it.x to it.y) }
            w.run { onDailyReset() }
            moved += objects().count { old[it.id] != null && old[it.id] != it.x to it.y }
            assertTidy(note = "Nacht $night:")
            assertEquals(before, counts(), "Nacht $night")
        }
        assertTrue(moved > 400, "nur $moved von etwa 850 in fünf Nächten")
    }

    @Test
    fun newBasesNeverStandOnRoadsOrPlaces() {
        val ids = (1..45).map { w.register("spieler$it") }
        val ground = Ground(objects())
        ids.forEach { id ->
            val b = w.exec { ok(baseOf(id)!!) }
            assertTrue(WorldPlan.at(b.x, b.y).base && ground.suits(MapObjectKind.BASE, b.x, b.y))
        }
        w.advance(1_000)
        assertTidy()
    }

    @Test
    fun aBaseMovesIntoTheForestAndOntoARuinedHouseButNotOntoRoadsYardsAndPlaces() {
        val a = w.register("anna")
        w.setLevels(a, Plot.HQ to 30)
        val base = w.state(a).base
        fun refused(at: Pair<Int, Int>, text: String) {
            w.run { MapObjectT.deleteWhere { (MapObjectT.x eq at.first) and (MapObjectT.y eq at.second) } }
            assertRefused(ErrorCode.TARGET_INVALID, w.tryExec { relocate(a, at.first, at.second) }, text)
            assertEquals(base, w.state(a).base, "sie steht noch da")
        }
        refused(tile(Tile.ROAD), "Auf einer Straße kann keine Basis stehen.")
        refused(tile(Tile.HIDDEN_ROAD), "Auf einer Straße kann keine Basis stehen.")
        WorldPlace.entries.forEach { refused(it.x - 1 to it.y + 1, "Hier steht ${it.here}.") }
        // Beside the middle of an outpost, the middle itself is taken.
        refused(19 to 19, "Hier ist Platz für einen Außenposten.")
        assertRefused(ErrorCode.TARGET_INVALID, w.tryExec { relocate(a, 20, 20) }, "Das Feld ist nicht frei.")

        val house = (40..60).flatMap { x -> (33..48).map { y -> x to y } }.first { (x, y) -> WorldPlan.at(x, y) == Tile.HOUSE }
        w.run { MapObjectT.deleteWhere { (MapObjectT.x eq house.first) and (MapObjectT.y eq house.second) } }
        w.exec { relocate(a, house.first, house.second) }
        assertEquals(house, w.state(a).base.let { it.x to it.y })
    }

    /** An admin may put outposts elsewhere. Their land is blocked although nobody painted a yard there. */
    @Test
    fun ownOutpostsOfAServerKeepTheirLandFree() {
        val sites = BalanceCodec.default.outposts.sites
        val balance = BalanceCodec.default.let { b -> b.copy(outposts = b.outposts.copy(sites = sites.map { if (it.id == 1) it.copy(x = 30, y = 62) else it })) }
        TestWorld(balance = balance).use { t ->
            val a = t.register("anna")
            t.setLevels(a, Plot.HQ to 30)
            t.advance(1_000)
            assertTidy(t)
            assertRefused(ErrorCode.TARGET_INVALID, t.tryExec { relocate(a, 31, 63) }, "Hier ist Platz für einen Außenposten.")
            assertRefused(ErrorCode.TARGET_INVALID, t.tryExec { relocate(a, 19, 19) }, "Hier ist Platz für einen Außenposten.")
            assertEquals(30 to 62, objects(t).first { it.kind == MapObjectKind.OUTPOST && it.x == 30 }.let { it.x to it.y })
        }
    }

    /** From the evening before nothing settles where the boss will appear, so it comes exactly there and stands alone. */
    @Test
    fun theBossComesWhereItWasAnnouncedAndStandsAloneOnOpenLand() {
        val a = w.register("anna")
        w.setLevels(a, Plot.HQ to 25)
        var seen = 0
        repeat(21) {
            w.advance(w.state(a).nextDailyResetAt - w.clock.now())
            w.run { PlayerT.update({ PlayerT.id eq a }) { it[lastActiveAt] = now } }
            val plan = w.state(a).boss ?: return@repeat
            w.advance(plan.startsAt - w.clock.now())
            val id = w.state(a).boss!!.objectId!!
            val all = objects()
            val boss = all.single { it.id == id }
            seen++
            assertEquals(plan.x to plan.y, boss.x to boss.y)
            assertTrue((-1..1).all { x -> (-1..1).all { y -> WorldPlan.at(boss.x + x, boss.y + y) == Tile.OPEN } })
            assertTrue(all.none { it.id != id && it.kind != MapObjectKind.BASE && max(abs(it.x - boss.x), abs(it.y - boss.y)) <= 2 })
        }
        assertTrue(seen >= 6, "drei Wochen mit je drei Bossen, gesehen: $seen")
    }

    /** With many bases in the zone nothing stands as free as it should. Then the boss at least gets its nine tiles of open land. */
    @Test
    fun onACrowdedMapTheBossStillStandsOnOpenLand() {
        val rnd = Random(4)
        val zone = w.app.game.rules.zoneTiles.getValue(w.balance.boss.zone).filter { (x, y) -> WorldPlan.at(x, y).base }.shuffled(rnd)
        val ids = (1..48).map { w.register("spieler$it") }
        ids.forEachIndexed { i, id -> w.placeBase(id, zone[i * 7].first, zone[i * 7].second) }
        w.advance(1_000)
        var seen = 0
        repeat(35) {
            w.advance(w.state(ids[0]).nextDailyResetAt - w.clock.now())
            val plan = w.state(ids[0]).boss ?: return@repeat
            seen++
            val ground = Ground(objects())
            assertTrue(ground.bossHasRoom(plan.x, plan.y), "Nacht $it: ${plan.x}/${plan.y} auf ${WorldPlan.at(plan.x, plan.y)}")
        }
        assertTrue(seen >= 10, "$seen")
    }

    @Test
    fun nobodyMovesOntoTheNineTilesOfTheBoss() {
        val a = w.register("anna")
        w.setLevels(a, Plot.HQ to 25)
        while (w.state(a).boss == null) {
            w.advance(w.state(a).nextDailyResetAt - w.clock.now())
            w.run { PlayerT.update({ PlayerT.id eq a }) { it[lastActiveAt] = now } }
        }
        w.advance(w.state(a).boss!!.startsAt - w.clock.now())
        val boss = w.state(a).boss!!
        assertRefused(ErrorCode.TARGET_INVALID, w.tryExec { relocate(a, boss.x + 1, boss.y - 1) }, "Hier steht der Boss.")
        assertEquals(1, objects().count { max(abs(it.x - boss.x), abs(it.y - boss.y)) <= 1 })
    }

    @Test
    fun theSitesOfTheBalanceAreThePaintedYards() = w.balance.outposts.sites.forEach { s: OutpostSite ->
        assertTrue((-1..1).all { a -> (-1..1).all { b -> WorldPlan.at(s.x + a, s.y + b) == Tile.OUTPOST } }, s.name)
    }
}
