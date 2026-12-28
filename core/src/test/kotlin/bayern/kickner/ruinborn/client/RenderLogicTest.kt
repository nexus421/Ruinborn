package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.BaseContent
import bayern.kickner.ruinborn.client.render.BaseLayout
import bayern.kickner.ruinborn.client.render.BaseStage
import bayern.kickner.ruinborn.client.render.Scatter
import bayern.kickner.ruinborn.client.render.StagePerson
import bayern.kickner.ruinborn.client.render.TerritoryBorders
import bayern.kickner.ruinborn.client.render.ThreatLevels
import bayern.kickner.ruinborn.client.render.Walker
import bayern.kickner.ruinborn.client.render.gfx.BaseSprite
import bayern.kickner.ruinborn.client.render.gfx.DecoSprite
import bayern.kickner.ruinborn.client.render.gfx.Dir
import bayern.kickner.ruinborn.client.render.gfx.UnitAction
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import bayern.kickner.ruinborn.client.render.healthyTroops
import bayern.kickner.ruinborn.client.render.hordeSize
import bayern.kickner.ruinborn.client.render.zombieGroup
import bayern.kickner.ruinborn.client.render.positionOf
import bayern.kickner.ruinborn.client.render.strongest
import bayern.kickner.ruinborn.client.state.TerritoryTile
import bayern.kickner.ruinborn.client.ui.DisplaySettings
import bayern.kickner.ruinborn.client.ui.LevelBadges
import bayern.kickner.ruinborn.client.ui.LightMode
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.BuildingDto
import bayern.kickner.ruinborn.shared.dto.LimitsDto
import bayern.kickner.ruinborn.shared.dto.MapObjectDto
import bayern.kickner.ruinborn.shared.dto.TroopDto
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.FightRating
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.Rules
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Everything the pictures of base and map are calculated from, without OpenGL. */
class RenderLogicTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "assets/atlas/game.atlas").isFile }
    private fun asset(path: String) = File(root, "assets/$path")
    private val json = Json { ignoreUnknownKeys = true }
    private val layout = json.decodeFromString(BaseLayout.serializer(), asset("base_layout.json").readText())
    private val rules = Rules(BalanceCodec.default)
    private val resourcePlots = Plot.entries.filter { it.fixedType == null }

    // ---------------------------------------------------------------- Places in the base

    private fun checkPlaces(types: Map<Plot, BuildingType>) {
        val places = layout.arrange(types)
        assertEquals(Plot.entries.toSet(), places.keys)
        assertEquals(Plot.entries.size, places.values.map { it.x to it.y }.toSet().size, "ein Platz doppelt vergeben: $types")
        places.forEach { (plot, place) -> assertEquals(plot, place.plot) }
    }

    @Test
    fun equalResourceBuildingsStandTogether() {
        // Built mixed up, as the server only knows numbers.
        val kinds = listOf(BuildingType.STEEL_MILL, BuildingType.FARM, BuildingType.SAWMILL)
        val types = resourcePlots.take(9).mapIndexed { i, p -> p to kinds[i % 3] }.toMap()
        checkPlaces(types)
        val quarters = layout.plots.filter { it.type != null }.groupBy { it.type!! }.mapValues { (_, l) -> l.map { it.x to it.y }.toSet() }
        val places = layout.arrange(types)
        kinds.forEach { kind ->
            val own = types.filterValues { it == kind }.keys.map { places.getValue(it).let { p -> p.x to p.y } }
            val inQuarter = own.count { it in quarters.getValue(kind) }
            assertEquals(minOf(own.size, quarters.getValue(kind).size), inQuarter, "$kind")
        }
    }

    @Test
    fun everyCombinationFindsAPlace() {
        checkPlaces(emptyMap())
        val kinds = listOf(BuildingType.FARM, BuildingType.SAWMILL, BuildingType.STEEL_MILL)
        kinds.forEach { k -> checkPlaces(resourcePlots.associateWith { k }) }
        val random = kotlin.random.Random(7)
        repeat(500) { checkPlaces(resourcePlots.filter { random.nextBoolean() }.associateWith { kinds.random(random) }) }
    }

    @Test
    fun buildingInTheRightQuarterNeverMoves() {
        val home = layout.plots.first { it.type == BuildingType.FARM }
        val alone = layout.arrange(mapOf(home.plot to BuildingType.FARM)).getValue(home.plot)
        assertEquals(home, alone)
        val full = layout.arrange(resourcePlots.associateWith { BuildingType.FARM }).getValue(home.plot)
        assertEquals(home, full)
    }

    /** Seen from the gate, all three training buildings stand on one side, rally point and alliance center on the other (E-78). */
    @Test
    fun militaryAndRallyPointStandOnTheirSidesOfTheGate() {
        fun place(plot: Plot) = layout.plots.single { it.plot == plot }
        listOf(Plot.KASERNE, Plot.SCHIESSSTAND, Plot.FABRIK).forEach { assertTrue(place(it).x + place(it).size <= layout.gate.from, "$it steht nicht im Südwesten") }
        listOf(Plot.SAMMELPUNKT, Plot.ALLIANZ).forEach { assertTrue(place(it).x >= layout.gate.to, "$it steht nicht im Südosten") }
    }

    @Test
    fun allPlacesLieInsideTheWall() {
        fun inside(x: Float, y: Float): Boolean {
            var c = false
            val w = layout.wall
            for (i in w.indices) {
                val (ax, ay) = w[i]
                val (bx, by) = w[(i + 1) % w.size]
                if ((ay > y) != (by > y) && x < (bx - ax) * (y - ay) / (by - ay) + ax) c = c.not()
            }
            return c
        }
        // The wall building is the gate house, it stands in the opening of the wall.
        val gate = layout.plots.single { it.plot == Plot.MAUER }
        assertTrue(gate.x >= layout.gate.from && gate.x + gate.size <= layout.gate.to && layout.gate.y in gate.y..gate.y + gate.size)
        (layout.plots - gate).forEach { p ->
            listOf(p.x to p.y, p.x + p.size to p.y, p.x to p.y + p.size, p.x + p.size to p.y + p.size).forEach { (x, y) ->
                assertTrue(inside(x, y), "${p.plot} ragt bei ($x, $y) über die Mauer")
            }
        }
        assertEquals(0f, layout.wallDistance(layout.wall[0][0], layout.wall[0][1]), 1e-4f)
    }

    @Test
    fun contentShowsLockedPlotsAndPossibleUpgrades() {
        val farm = resourcePlots.first()
        val site = resourcePlots[1]
        val p = testPlayer(hq = 3).let { it.copy(buildings = it.buildings + BuildingDto(farm, BuildingType.FARM, 2), timers = listOf(testTimer(TimerKind.BUILD, 50, plot = site, type = BuildingType.SAWMILL))) }
        val c = BaseContent.of(p, layout, requiredHq = { rules.balance.resourcePlots[it] ?: 1 }, upgradable = { plot, _, level -> plot == farm && level == 3 })
        val spots = c.spots.associateBy { it.plot }
        assertEquals(3, c.hq)
        assertEquals(Plot.entries.toSet(), spots.keys)
        assertTrue(spots.getValue(farm).upgradable)
        assertEquals(0, spots.getValue(site).level)
        assertEquals(BuildingType.SAWMILL, spots.getValue(site).type)
        assertFalse(spots.getValue(site).upgradable, "wird gerade gebaut")
        val last = resourcePlots.last()
        assertEquals(rules.balance.resourcePlots.getValue(last), spots.getValue(last).lockedUntilHq)
        assertNull(spots.getValue(last).type)
        assertTrue(BaseContent.showcase(layout).spots.all { it.type != null && it.lockedUntilHq == 0 })
    }

    // ---------------------------------------------------------------- Stages and people

    private fun stages() = (1..8).map { json.decodeFromString(BaseStage.serializer(), asset("base/stage-$it.json").readText()) }

    @Test
    fun everyStageHasAllItsPictures() {
        val regions = TextureAtlas.TextureAtlasData(FileHandle(asset("base/base.atlas")), FileHandle(asset("base")), false).regions.map { it.name to it.index }.toSet()
        val problems = stages().flatMapIndexed { i, s ->
            val missing = s.sprites.filterNot { p ->
                val name = p.region.substringAfter(":")
                when (p.region.substringBefore(":", "")) {
                    "deco" -> DecoSprite.entries.any { it.name == name.uppercase() }
                    "house" -> BaseSprite.entries.firstOrNull { it.name == name.uppercase() }?.let { p.index - 1 in it.looks.indices } == true
                    else -> name to p.index in regions
                }
            }.map { "Stufe ${i + 1}: ${it.region} ${it.index}" }
            missing + s.people.filter { p -> UnitSprite.entries.none { it.key == p.unit } }.map { "Stufe ${i + 1}: ${it.unit}" } +
                (0..2).flatMap { c -> (0..1).map { r -> "base/ground-${i + 1}-$c-$r.jpg" } }.filterNot { asset(it).isFile }
        }
        assertEquals(emptyList(), problems)
        assertEquals(BaseSprite.HQ.looks.map { it.level }, stages().map { it.hq }, "Umgebung und Hauptquartier wechseln zusammen")
    }

    @Test
    fun peopleStayOnTheirWay() {
        stages().flatMap { it.people }.filter { it.path.size > 2 }.forEach { p ->
            val xs = p.path.filterIndexed { i, _ -> i % 2 == 0 }
            val ys = p.path.filterIndexed { i, _ -> i % 2 == 1 }
            val w = Walker(p)
            for (t in 0..2_000 step 7) {
                w.update(t / 10f)
                val margin = abs(p.side) + 0.01f
                assertTrue(w.x in xs.min() - margin..xs.max() + margin && w.y in ys.min() - margin..ys.max() + margin, "$p bei $t: ${w.x}, ${w.y}")
            }
        }
    }

    @Test
    fun aWalkerGoesThereWaitsAndComesBack() {
        val w = Walker(StagePerson("worker", listOf(0f, 0f, 10f, 0f), speed = 1f))
        w.update(5f)
        assertEquals(5f, w.x, 1e-3f)
        assertEquals(Dir.SE, w.dir)
        assertTrue(w.moving)
        w.update(12f)
        assertEquals(10f, w.x, 1e-3f)
        assertFalse(w.moving, "Pause am Ende")
        w.update(19f)
        assertEquals(5f, w.x, 1e-3f)
        assertEquals(Dir.NW, w.dir)
        w.update(26f)
        assertEquals(0f, w.x, 1e-3f)
        assertFalse(w.moving)
    }

    @Test
    fun whoStandsNeverMovesAndAJeepDrivesAwayOnlyOnce() {
        val guard = Walker(StagePerson("soldier", listOf(3f, 4f), dir = "ne"))
        guard.update(100f)
        assertEquals(listOf(3f, 4f), listOf(guard.x, guard.y))
        assertEquals(Dir.NE, guard.dir)
        assertFalse(guard.moving)
        val jeep = Walker(StagePerson("jeep", listOf(0f, 0f, 0f, 10f), speed = 2f, oneWay = true))
        jeep.update(4f)
        assertTrue(jeep.visible)
        assertEquals(Dir.SW, jeep.dir)
        jeep.update(6f)
        assertFalse(jeep.visible, "weg bis zur nächsten Runde")
        jeep.update(8f)
        assertTrue(jeep.visible)
        assertEquals(1f, jeep.y, 1e-3f)
    }

    // ---------------------------------------------------------------- Map

    @Test
    fun scatterIsReadPerTile() {
        // Two tiles in each direction, one of them border: tile (0, 0) holds a tree in the middle.
        val s = Scatter(byteArrayOf(0, 0, 0, 1, 3, 127, 255.toByte(), 150.toByte()), size = 2, border = 1)
        val found = mutableListOf<List<Float>>()
        s.each(0, 0) { kind, dx, dy, scale -> found += listOf(kind.toFloat(), dx, dy, scale) }
        assertEquals(1, found.size)
        assertEquals(listOf(3f, 127 / 255f, 1f, 1.5f), found.single())
        listOf(-1 to -1, 5 to 5, -2 to 0).forEach { (x, y) -> s.each(x, y) { _, _, _, _ -> error("nichts auf ($x, $y)") } }
        assertFailsWith<IllegalArgumentException> { Scatter(byteArrayOf(0, 0, 0, 0, 0), 2, 0) }
    }

    @Test
    fun listOfGroundPicturesFitsTheFiles() {
        val listed = asset("world/tiles.txt").readLines().filter { it.isNotBlank() }.toSet()
        val files = asset("world").list()!!.filter { it.startsWith("ground-") }.toSet()
        assertEquals(files, listed)
    }

    @Test
    fun strongerHordesHaveMoreFigures() {
        val sizes = (1..BalanceCodec.default.zombies.maxLevel).map(::hordeSize)
        assertEquals(sizes.sorted(), sizes)
        assertTrue(sizes.first() >= 1 && sizes.last() > sizes.first())
    }

    /** Every five levels another look, the leader in front (E-123). */
    @Test
    fun zombiesLookDifferentEveryFiveLevels() {
        val groups = listOf(
            listOf(UnitSprite.ZOMBIE, UnitSprite.ZOMBIE),
            listOf(UnitSprite.BITER, UnitSprite.ZOMBIE, UnitSprite.BITER),
            listOf(UnitSprite.BITER, UnitSprite.ARMORED, UnitSprite.ARMORED),
            listOf(UnitSprite.ARMORED, UnitSprite.ARMORED, UnitSprite.BASHER),
            listOf(UnitSprite.BASHER, UnitSprite.BASHER, UnitSprite.MUTANT),
            listOf(UnitSprite.MUTANT, UnitSprite.MUTANT, UnitSprite.NIGHTMARE),
        )
        val max = BalanceCodec.default.zombies.maxLevel
        assertEquals(30, max)
        (1..max).forEach { l -> assertEquals(groups[(l - 1) / 5], zombieGroup(l).map { it.unit }, "Stufe $l") }
        assertEquals(groups.last(), zombieGroup(99).map { it.unit }, "ein älterer Server mit mehr Stufen")
        groups.forEach { g -> zombieGroup(groups.indexOf(g) * 5 + 1).zipWithNext { a, b -> assertTrue(a.dx + a.dy <= b.dx + b.dy + 1e-3f, "von hinten nach vorn") } }
        groups.flatten().distinct().forEach { u -> assertTrue(UnitAction.IDLE in u.actions && UnitAction.ATTACK in u.actions, "$u steht und kämpft") }
    }

    @Test
    fun marchesMoveFromStartToTargetAndStopThere() {
        val m = testMarch(1, MarchKind.ATTACK, MarchState.OUTBOUND, departAt = 100, arriveAt = 200)
        assertEquals(0.5f to 0.5f, positionOf(m, 0))
        assertEquals(5.5f to 2.5f, positionOf(m, 150))
        assertEquals(10.5f to 4.5f, positionOf(m, 999))
        assertEquals(10.5f to 4.5f, positionOf(m.copy(arriveAt = 100), 101), "Marsch ohne Dauer")
    }

    @Test
    fun bordersOnlyRunWhereTheLandEnds() {
        fun held(alliance: Long) = TerritoryTile(MapObjectDto(alliance, MapObjectKind.OUTPOST, 0, 0, allianceId = alliance), edge = true)
        // Two tiles of alliance 1 and one of alliance 2 in a row.
        val t = TerritoryBorders(mapOf((0 to 0) to held(1), (1 to 0) to held(1), (2 to 0) to held(2))).tiles.associateBy { it.x }
        fun sides(x: Int) = t.getValue(x).let { listOf(it.x0, it.x1, it.y0, it.y1) }
        assertEquals(listOf(true, false, true, true), sides(0))
        assertEquals(listOf(false, true, true, true), sides(1), "Grenze zur anderen Allianz")
        assertEquals(listOf(true, true, true, true), sides(2))
    }

    // ---------------------------------------------------------------- How hard zombies are

    @Test
    fun aMarchTakesTheHighestTiersFirst() {
        val have = listOf(TroopCount(UnitType.INFANTRY, 1, 100), TroopCount(UnitType.VEHICLE, 3, 30), TroopCount(UnitType.SHOOTER, 2, 0))
        assertEquals(listOf(TroopCount(UnitType.VEHICLE, 3, 30), TroopCount(UnitType.INFANTRY, 1, 20)), strongest(have, 50))
        assertEquals(listOf(TroopCount(UnitType.VEHICLE, 3, 10)), strongest(have, 10))
        assertEquals(emptyList(), strongest(have, 0))
        assertEquals(130, strongest(have, 10_000).sumOf { it.count })
    }

    @Test
    fun troopsOnTheWayCountButNotTheWounded() {
        val p = testPlayer().copy(
            troops = listOf(TroopDto(UnitType.INFANTRY, 1, 10, 99)),
            marches = listOf(testMarch(1, MarchKind.GATHER, MarchState.GATHERING, troops = listOf(TroopCount(UnitType.INFANTRY, 1, 5)))),
        )
        assertEquals(listOf(TroopCount(UnitType.INFANTRY, 1, 15)), p.healthyTroops())
    }

    @Test
    fun colorsOfZombiesFollowTheOwnTroops() {
        val threats = ThreatLevels()
        val weak = testPlayer().copy(limits = LimitsDto(marchSize = 5_000))
        threats.update(weak, rules, Bonuses.NONE)
        assertNull(threats.of(1, rules), "ohne Truppen")
        threats.update(weak.copy(troops = listOf(TroopDto(UnitType.INFANTRY, 1, 200, 0))), rules, Bonuses.NONE)
        assertEquals(FightRating.SUPERIOR, threats.of(1, rules))
        assertEquals(FightRating.HOPELESS, threats.of(20, rules))
        threats.update(weak.copy(troops = listOf(TroopDto(UnitType.INFANTRY, 8, 5_000, 0))), rules, Bonuses.NONE)
        assertEquals(FightRating.SUPERIOR, threats.of(20, rules), "neue Truppen gelten sofort")
    }

    // ---------------------------------------------------------------- Display settings

    private class MemoryStore : KeyValueStore {
        val values = mutableMapOf<String, String>()
        override fun get(key: String) = values[key]
        override fun put(key: String, value: String?) {
            if (value == null) values -= key else values[key] = value
        }
    }

    @Test
    fun nightIsFromEightInTheEveningToEightInTheMorning() {
        listOf(20f, 23.9f, 0f, 3f, 7.4f, 7.8f, 7.99f).forEach { assertEquals(1f, DisplaySettings.nightAt(it), "um $it Uhr") }
        listOf(8.5f, 12f, 19.4f).forEach { assertEquals(0f, DisplaySettings.nightAt(it), "um $it Uhr") }
        assertTrue(DisplaySettings.nightAt(19.75f) in 0.4f..0.6f)
        assertTrue(DisplaySettings.nightAt(8.25f) in 0.4f..0.6f)
        // No jump of the light at any moment of the day.
        (0 until 24 * 60).map { DisplaySettings.nightAt(it / 60f) }.zipWithNext().forEach { (a, b) -> assertTrue(abs(a - b) < 0.05f) }
    }

    @Test
    fun displaySettingsStayAfterARestart() {
        val store = MemoryStore()
        DisplaySettings(store).run {
            assertEquals(listOf(LightMode.AUTO, LevelBadges.NUMBER, false), listOf(light, badges, saver))
            light = LightMode.NIGHT; badges = LevelBadges.NAME; saver = true
        }
        DisplaySettings(store).run {
            assertEquals(listOf(LightMode.NIGHT, LevelBadges.NAME, true), listOf(light, badges, saver))
            assertEquals(1f, night(12f))
            light = LightMode.DAY
            assertEquals(0f, night(23f))
        }
        store.values.keys.toList().forEach { store.values[it] = "?" }
        assertEquals(listOf(LightMode.AUTO, LevelBadges.NUMBER, false), DisplaySettings(store).run { listOf(light, badges, saver) })
    }
}
