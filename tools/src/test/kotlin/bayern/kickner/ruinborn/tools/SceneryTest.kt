package bayern.kickner.ruinborn.tools

import bayern.kickner.ruinborn.shared.world.WorldPlace
import bayern.kickner.ruinborn.tools.scenery.BaseLayout
import bayern.kickner.ruinborn.tools.scenery.BaseRoads
import bayern.kickner.ruinborn.tools.scenery.CityPlan
import bayern.kickner.ruinborn.tools.scenery.CitySprites
import bayern.kickner.ruinborn.tools.scenery.Land
import bayern.kickner.ruinborn.tools.scenery.MAP
import bayern.kickner.ruinborn.tools.scenery.Stage
import bayern.kickner.ruinborn.tools.scenery.StreetKind
import bayern.kickner.ruinborn.tools.scenery.Use
import bayern.kickner.ruinborn.tools.scenery.Waters
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the painter plans before it paints: streets of the city, water, and the roads of the base with everything that stands beside them. */
class SceneryTest {
    private val root = File(".").absoluteFile
    private val city = CityPlan(CitySprites(root))
    private val layout = BaseLayout.load(root)
    private val streets = (0 until MAP).flatMap { x -> (0 until MAP).map { y -> x to y } }.filter { (x, y) -> city.isStreet(x, y) }

    @Test
    fun theCityHasFourKindsOfStreets() {
        val count = streets.mapNotNull { (x, y) -> city.kindOf(x, y) }.groupingBy { it }.eachCount()
        assertEquals(StreetKind.entries.toSet(), count.keys)
        assertTrue(count.values.all { it >= 30 }, "$count")
        streets.filter { (x, y) -> city.isCrossing(x, y) }.forEach { (x, y) -> assertNull(city.kindOf(x, y)) }
        // From one crossing to the next a street never changes.
        streets.forEach { (x, y) ->
            if (x in CityPlan.STREETS && city.kindOf(x, y) != null && city.kindOf(x, y + 1) != null) assertEquals(city.kindOf(x, y), city.kindOf(x, y + 1), "$x/$y")
            if (y in CityPlan.STREETS && city.kindOf(x, y) != null && city.kindOf(x + 1, y) != null) assertEquals(city.kindOf(x, y), city.kindOf(x + 1, y), "$x/$y")
        }
    }

    /** Main roads from outside go on as main streets, and nobody drives a truck through an alley. */
    @Test
    fun streetsFitWhatTheyLeadTo() {
        Land.roads.forEach { road ->
            val ends = listOf(road.points.first(), road.points.last()).map { it.x.toInt() to it.y.toInt() }.filter { (x, y) -> city.isStreet(x, y) && city.isCrossing(x, y).not() }
            ends.forEach { (x, y) -> assertTrue(city.kindOf(x, y)!! >= StreetKind.MAIN, "Straße endet bei $x/$y in ${city.kindOf(x, y)}") }
        }
        streets.filter { (x, y) -> city.kindOf(x, y) == StreetKind.ALLEY }.forEach { (x, y) ->
            listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1).mapNotNull { (a, b) -> city.lotAt(a, b) }.forEach { assertTrue(it.use != Use.CAR_PARK, "Parkplatz an der Gasse $x/$y") }
        }
    }

    @Test
    fun waterStaysInItsBed() {
        val waters = Waters(city)
        val spots = waters.text().lines().map { line -> line.split(' ').map { it.toDouble() } }
        val ponds = city.lots.mapNotNull { it.pond }
        assertTrue(ponds.size >= 5 && spots.count { it[5] == 0.0 } == ponds.size + 1)
        spots.filter { it[5] > 0 }.also { assertTrue(it.size > 150) }.forEach { (x, y) ->
            assertTrue(Land.river.any { bed -> bed.any { hypot(it.x - x, it.y - y) < 1.05 } }, "Rinnsal außerhalb des Flussbetts bei $x/$y")
            assertTrue(hypot(WorldPlace.SHIP.x + 0.1 - x, WorldPlace.SHIP.y - y) > 0.9, "Rinnsal unter dem Schiff bei $x/$y")
        }
        // Four tiles share a pond, whatever stands on one of them stands beside the water.
        ponds.forEach { p -> listOf(-0.5, 0.5).forEach { dx -> listOf(-0.5, 0.5).forEach { dy -> assertTrue(waters.covers(p.x + dx, p.y + dy).not()) } } }
    }

    /** Crates, lamps, containers and trees stand beside the roads in every stage, also where a road gets wider. */
    @Test
    fun nothingStandsOnTheRoads() {
        val size = mapOf("lamp" to 0.05, "crates" to 0.32, "barrel" to 0.1, "bags" to 0.3, "jeep" to 0.35, "logs" to 0.5, "watertank" to 0.35, "line" to 0.3, "fire" to 0.25)
        val wrong = Stage.entries.flatMap { stage ->
            val roads = BaseRoads(layout, stage)
            fun hit(name: String, x: Double, y: Double, r: Double) = if ((0 until 12).any { roads.covers(x + cos(it * PI / 6) * r, y + sin(it * PI / 6) * r) } || roads.covers(x, y)) "Stufe ${stage.number}: $name bei $x/$y" else null
            layout.props.mapNotNull { p ->
                if (p.type.startsWith("container")) listOf(-0.7, -0.35, 0.0, 0.35, 0.7).flatMap { a -> listOf(-0.28, 0.28).map { a to it } }.firstNotNullOfOrNull { (a, b) -> hit(p.type, p.x + a, p.y + b, 0.0) }
                else size[p.type]?.let { hit(p.type, p.x, p.y, it) }
            } + layout.trees.mapNotNull { hit("Baum", it.x, it.y, 0.06) } + layout.standing.mapNotNull { hit(it.unit, it.x, it.y, 0.04) }
        }
        assertEquals(emptyList(), wrong)
    }
}
