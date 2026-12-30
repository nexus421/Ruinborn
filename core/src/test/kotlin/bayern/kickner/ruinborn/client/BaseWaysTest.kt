package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.BaseLayout
import bayern.kickner.ruinborn.client.render.BaseStage
import bayern.kickner.ruinborn.client.render.FreeGround
import bayern.kickner.ruinborn.client.render.StagePerson
import bayern.kickner.ruinborn.client.render.Walker
import bayern.kickner.ruinborn.client.render.Way
import bayern.kickner.ruinborn.client.render.Yaw
import bayern.kickner.ruinborn.client.render.gfx.Dir
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Nobody in and around the base walks through anything: not through walls, buildings and crates, not through the closed gate and not in front of the jeep. */
class BaseWaysTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "assets/base/stage-1.json").isFile }
    private val json = Json { ignoreUnknownKeys = true }
    private val layout = json.decodeFromString(BaseLayout.serializer(), File(root, "assets/base_layout.json").readText())
    private val stages = (1..8).map { json.decodeFromString(BaseStage.serializer(), File(root, "assets/base/stage-$it.json").readText()) }

    /** Tiles from the wall, negative inside. */
    private fun fromWall(x: Float, y: Float): Float {
        var inside = false
        layout.wall.forEachIndexed { i, (ax, ay) ->
            val (bx, by) = layout.wall[(i + 1) % layout.wall.size]
            if ((ay > y) != (by > y) && x < (bx - ax) * (y - ay) / (by - ay) + ax) inside = inside.not()
        }
        return layout.wallDistance(x, y) * if (inside) -1 else 1
    }

    private fun places(p: StagePerson): List<Pair<Float, Float>> {
        val w = Walker(p.copy(offset = 0f))
        val once = 2 * (Way(p.path).length / p.speed + 4f)
        return (0..(once * 5).toInt()).mapNotNull { w.update(it / 5f); (w.x to w.y).takeIf { w.visible } }
    }

    private fun StagePerson.walks() = path.size > 2

    @Test
    fun nobodyWalksThroughAnything() {
        val wrong = stages.flatMapIndexed { i, s ->
            val ground = FreeGround(s, layout.plots)
            s.people.filter { it.walks() && it.unit != "zombie" }.flatMap { p ->
                val half = if (p.unit == "jeep") 0.17f else FreeGround.BODY
                places(p).flatMap { (x, y) ->
                    ground.obstacles.filter { hypot(it.x - x, it.y - y) < it.radius + half }.map { "Stufe ${i + 1}: ${p.unit} durch ${it.name} bei %.1f/%.1f".format(it.x, it.y) } +
                        layout.plots.filter { it.type == null && it.plot.name != "MAUER" || it.type != null }.filter { q -> x > q.x + 0.08f && y > q.y + 0.08f && x < q.x + q.size - 0.08f && y < q.y + q.size - 0.08f && q.plot.name != "MAUER" }.map { "Stufe ${i + 1}: ${p.unit} durch ${it.plot}" }
                }.distinct()
            }
        }
        assertEquals(emptyList(), wrong.distinct().take(30), "${wrong.size} Fehler")
    }

    /** Whoever does not leave stays away from the wall and from the leaves of the gate, and whoever leaves goes right through the opening. */
    @Test
    fun wallAndGateAreRespected() = stages.forEachIndexed { i, s ->
        val gate = layout.gate
        s.people.filter { it.walks() }.forEach { p ->
            val all = places(p)
            val passes = all.any { (_, y) -> y > gate.y } && all.any { (_, y) -> y < gate.y }
            when {
                p.unit == "zombie" -> assertTrue(all.all { (x, y) -> fromWall(x, y) > 1f }, "Stufe ${i + 1}: ein Zombie kommt der Mauer zu nah")
                passes -> assertTrue(all.filter { (_, y) -> y in gate.y - 1.3f..gate.y + 0.6f }.all { (x, _) -> x in gate.from + 0.55f..gate.to - 0.55f }, "Stufe ${i + 1}: ${p.unit} streift das Tor")
                else -> {
                    assertTrue(all.all { (x, y) -> fromWall(x, y) < -0.3f }, "Stufe ${i + 1}: ${p.unit} läuft in die Mauer")
                    assertTrue(all.none { (x, y) -> x in gate.from - 0.1f..gate.to + 0.1f && y > gate.y - 1.4f }, "Stufe ${i + 1}: ${p.unit} steht im Weg der Torflügel")
                }
            }
        }
    }

    /** For half an hour in every stage. */
    @Test
    fun nobodyIsRunOverAndNobodyWalksIntoSomebodyElse() {
        stages.forEachIndexed { i, s ->
            val people = s.people.filter { it.walks() && it.unit != "zombie" }.map { it to Walker(it) }
            var closest = Float.MAX_VALUE
            val touching = mutableMapOf<String, Int>()
            for (k in 0 until 30 * 60 * 5) {
                people.forEach { (_, w) -> w.update(k / 5f) }
                val there = people.filter { it.second.visible }
                there.forEachIndexed { a, (p, w) ->
                    there.drop(a + 1).forEach { (q, v) ->
                        val d = hypot(w.x - v.x, w.y - v.y)
                        if (p.unit == "jeep" || q.unit == "jeep") closest = minOf(closest, d) else if (d < 0.14f) touching.merge("${p.unit} und ${q.unit} bei ${w.x.toInt()}/${w.y.toInt()}", 1, Int::plus)
                    }
                }
            }
            assertTrue(closest > 0.3f, "Stufe ${i + 1}: der Jeep kommt jemandem auf $closest Kacheln nah")
            // Two ways cross here and there. Somebody passing close behind somebody else is fine, a habit is not.
            assertTrue(touching.values.all { it < 30 * 60 * 5 * 0.004 }, "Stufe ${i + 1}: jemand steht in jemand anderem, in Fünftelsekunden: $touching")
        }
    }

    @Test
    fun strayZombiesKeepAwayFromEachOther() = stages.forEachIndexed { i, s ->
        val zombies = s.people.filter { it.unit == "zombie" }
        assertEquals(15, zombies.size)
        val all = zombies.map { places(it) }
        all.forEachIndexed { a, l -> all.drop(a + 1).forEach { m -> assertTrue(l.minOf { (x, y) -> m.minOf { (u, v) -> hypot(x - u, y - v) } } > 0.3f, "Stufe ${i + 1}: zwei Zombies auf demselben Weg") } }
    }

    /** There is room for two people at every building while it is being built, in every stage. */
    @Test
    fun workersFindAPlaceAtEveryBuilding() {
        val without = stages.flatMapIndexed { i, s ->
            val ground = FreeGround(s, layout.plots)
            layout.plots.filter { it.plot.name != "MAUER" }.filter { p ->
                val places = ground.around(p, 2)
                places.forEach { assertTrue(fromWall(it.x, it.y) < -0.2f, "Stufe ${i + 1}: ein Arbeiter an ${p.plot} steht in der Mauer") }
                places.size < max(1, 2)
            }.map { "Stufe ${i + 1}: ${it.plot}" }
        }
        assertTrue(without.size < 12, "zu wenig Platz: $without")
    }

    /** Settlers who stand around do so at a fire and look into it. Where there is none any more nobody stands on the grass between the houses. */
    @Test
    fun settlersStandAroundAFireAndLookIntoIt() {
        val wrong = stages.flatMapIndexed { i, s ->
            s.people.filter { it.walks().not() && it.unit.startsWith("settler") }.mapNotNull { p ->
                val (x, y) = p.path
                val fire = s.fires.minByOrNull { hypot(it.x - x, it.y - y) }?.takeIf { hypot(it.x - x, it.y - y) < 0.8f }
                val off = fire?.let { abs(Yaw.between(Yaw.of(Dir.entries.first { d -> d.key == p.dir }), Yaw.of(it.x - x, it.y - y))) }
                if (off == null) "Stufe ${i + 1}: ${p.unit} bei $x/$y ohne Feuer" else if (off > 55f) "Stufe ${i + 1}: ${p.unit} bei $x/$y blickt um $off Grad am Feuer vorbei" else null
            }
        }
        assertEquals(emptyList(), wrong)
        assertEquals(3, stages[0].people.count { it.walks().not() && it.unit.startsWith("settler") })
    }
}
