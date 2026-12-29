package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.rules.Rules
import bayern.kickner.ruinborn.shared.world.Tile
import bayern.kickner.ruinborn.shared.world.WorldPlace
import bayern.kickner.ruinborn.shared.world.WorldPlan
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The signs of `shared/world/tiles.txt`, which the painter of the map writes and the rules read (E-131). */
class WorldPlanTest {
    private val balance = BalanceCodec.default
    private val rules = Rules(balance)
    private val all = (0 until 100).flatMap { x -> (0 until 100).map { y -> x to y } }
    private fun around(x: Int, y: Int) = (-1..1).flatMap { a -> (-1..1).map { b -> x + a to y + b } }

    @Test
    fun thePlanCoversTheWholeMap() {
        assertEquals(balance.map.width, WorldPlan.size)
        val count = all.groupingBy { (x, y) -> WorldPlan.at(x, y) }.eachCount()
        assertEquals(Tile.entries.toSet(), count.keys, "jede Sorte kommt vor")
        assertTrue(count.getValue(Tile.OPEN) > 8_000, "das meiste ist offenes Land: $count")
        // Beyond the plan nothing is blocked, the map of a server may be larger.
        listOf(-1 to 5, 5 to -1, 100 to 5, 5 to 100, 250 to 250).forEach { (x, y) -> assertEquals(Tile.OPEN, WorldPlan.at(x, y)) }
    }

    @Test
    fun outpostsStandInTheMiddleOfTheirYards() {
        val yards = balance.outposts.sites.flatMap { around(it.x, it.y) }.toSet()
        assertEquals(yards, all.filter { (x, y) -> WorldPlan.at(x, y) == Tile.OUTPOST }.toSet())
    }

    @Test
    fun everyTileOfASpecialPlaceKnowsItsName() {
        assertEquals(11, WorldPlace.entries.size)
        WorldPlace.entries.forEach { p -> around(p.x, p.y).forEach { (x, y) -> assertEquals(p, WorldPlan.placeAt(x, y), "$p bei $x/$y") } }
        all.forEach { (x, y) -> assertEquals(WorldPlan.at(x, y) == Tile.PLACE, WorldPlan.placeAt(x, y) != null) }
        // The pit and the lake are larger than 3 × 3, the ramps of the bridge as well.
        listOf(WorldPlace.PIT_EXCAVATOR, WorldPlace.CAMP_SITE, WorldPlace.BRIDGE).forEach { p -> assertTrue(all.count { (x, y) -> WorldPlan.placeAt(x, y) == p } > 9, "$p") }
        assertEquals(WorldPlace.entries.size, WorldPlace.entries.map { it.title }.distinct().size)
    }

    @Test
    fun whatMayStandWhere() {
        fun may(t: Tile) = Triple(t.base, t.monsters, t.fields)
        assertEquals(
            listOf(Triple(true, true, true), Triple(true, false, false), Triple(false, true, false), Triple(false, false, false), Triple(false, false, false), Triple(false, false, false)),
            Tile.entries.map { may(it) },
        )
        all.forEach { (x, y) -> assertEquals(WorldPlan.at(x, y).base, WorldPlan.baseProblem(x, y) == null) }
        assertEquals("Hier steht das gestrandete Schiff.", WorldPlan.baseProblem(39, 13))
        assertEquals("Hier ist Platz für einen Außenposten.", WorldPlan.baseProblem(50, 50))
        val street = all.first { (x, y) -> WorldPlan.at(x, y) == Tile.HIDDEN_ROAD }
        assertEquals("Auf einer Straße kann keine Basis stehen.", WorldPlan.baseProblem(street.first, street.second))
    }

    /** Fields first, then nests, then zombies, each with a free tile around it: the way the server fills a zone (E-133). */
    @Test
    fun theCityHasRoomForAllItsZombiesInAnyOrder() {
        val zone = balance.spawn.zones.maxBy { it.zone }
        val tiles = all.filter { (x, y) -> rules.zoneOf(x, y) == zone.zone }
        repeat(150) { seed ->
            val r = Random(seed)
            val used = balance.outposts.sites.flatMap { around(it.x, it.y) }.toMutableSet()
            fun place(n: Int, ok: (Tile) -> Boolean): Int = tiles.filter { (x, y) -> ok(WorldPlan.at(x, y)) }.shuffled(r).let { l ->
                var left = n
                l.forEach { (x, y) -> if (left > 0 && around(x, y).none { it in used }) { used += x to y; left-- } }
                left
            }
            assertEquals(0, place(zone.fields.count) { it.fields } + place(zone.nests.count + zone.zombies.count) { it.monsters }, "Reihenfolge $seed")
        }
    }

    @Test
    fun theBossHasPlentyOfOpenLand() {
        val free = all.filter { (x, y) -> rules.zoneOf(x, y) == balance.boss.zone && around(x, y).all { (a, b) -> WorldPlan.at(a, b) == Tile.OPEN } }
        assertTrue(free.size > 500, "${free.size}")
    }

    /** Roads are lines and squares, never a single tile somewhere in the forest. */
    @Test
    fun noRoadTileStandsAlone() {
        val road = all.filter { (x, y) -> WorldPlan.at(x, y).let { it == Tile.ROAD || it == Tile.HIDDEN_ROAD } }.toSet()
        road.forEach { (x, y) -> assertTrue(around(x, y).any { it != x to y && it in road } || x in setOf(0, 99) || y in setOf(0, 99), "$x/$y") }
        // The two boulevards run through the whole city.
        (35..65).filter { it !in 49..51 }.forEach { v -> listOf(49 to v, 51 to v, v to 49, v to 51).forEach { assertTrue(it in road, "$it") } }
    }

    @Test
    fun placesLieOutsideTheZoneOfTheCityAndNeverOnAnOutpost() = WorldPlace.entries.forEach { p ->
        assertTrue(rules.zoneOf(p.x, p.y) < 3, "$p")
        assertTrue(balance.outposts.sites.all { maxOf(abs(it.x - p.x), abs(it.y - p.y)) > 4 }, "$p")
        assertNotNull(WorldPlan.placeAt(p.x, p.y))
        assertNull(WorldPlan.placeAt(20, 20))
    }
}
