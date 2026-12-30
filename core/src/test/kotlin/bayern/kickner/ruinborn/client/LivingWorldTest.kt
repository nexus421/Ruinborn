package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.BaseLayout
import bayern.kickner.ruinborn.client.render.Convoy
import bayern.kickner.ruinborn.client.render.Marcher
import bayern.kickner.ruinborn.client.render.Water
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import bayern.kickner.ruinborn.client.render.throughTheGateOf
import bayern.kickner.ruinborn.client.ui.DisplaySettings
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import kotlinx.serialization.json.Json
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val json = Json { ignoreUnknownKeys = true }

/** Water, own marches at the gate, the setting for the fallen, and the colors of the finished pictures. */
class LivingWorldTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "assets/base/stage-1.json").isFile }

    /** Light on the water never leaves it, appears and disappears softly and does not jump. */
    @Test
    fun lightStaysOnTheWater() {
        val lines = File(root, "assets/world/water.txt").readText()
        val waters = Water.read(lines)
        assertEquals(lines.lines().count { it.isNotBlank() }, waters.size)
        assertTrue(waters.size > 150)
        lines.lines().filter { it.isNotBlank() }.zip(waters).filterIndexed { i, _ -> i % 9 == 0 || i < 12 }.forEach { (line, w) ->
            val (_, _, long, wide) = line.split(' ').map { it.toFloat() }
            var before = emptyList<Triple<Float, Float, Float>>()
            for (i in 0..200) {
                val now = buildList { w.each(1_000f + i * 0.05f) { x, y, s -> add(Triple(x, y, s)) } }
                assertEquals(w.count, now.size)
                now.forEach { (x, y, s) ->
                    assertTrue(s in 0f..1f)
                    // The stream carries it along a little.
                    assertTrue(hypot(x - w.x, y - w.y) <= maxOf(long, wide) + 0.25f, "$line: ${hypot(x - w.x, y - w.y)}")
                }
                if (before.isNotEmpty()) now.zip(before).forEach { (a, b) ->
                    assertTrue(abs(a.third - b.third) < 0.14f, "Licht springt")
                    if (a.third > 0.15f && b.third > 0.15f) assertTrue(hypot(a.first - b.first, a.second - b.second) < 0.02f, "Licht springt")
                }
                before = now
            }
        }
    }

    private val layout = json.decodeFromString(BaseLayout.serializer(), File(root, "assets/base_layout.json").readText())
    private fun march(id: Long, state: MarchState, depart: Long, arrive: Long, kind: MarchKind = MarchKind.ATTACK, troops: Int = 5_000) = MarchDto(id, 1, kind, state, 1, 1, 9, 9, depart, arrive, troops)

    @Test
    fun ownMarchesLeaveThroughTheGate() {
        val convoy = Convoy(layout.marches, layout.gate.y)
        val m = march(1, MarchState.OUTBOUND, 0, 600_000)
        assertEquals(0, convoy.marchers(listOf(m), 0).size)
        val after = convoy.marchers(listOf(m), 12_000)
        assertEquals(4, after.size)
        after.zipWithNext { a, b -> assertTrue(hypot(a.x - b.x, a.y - b.y) > 0.3f, "sie stehen ineinander") }
        // All of them pass the gate in its opening, and after a while nobody is left.
        val crossing = (0..120).flatMap { t -> convoy.marchers(listOf(m), t * 1_000L) }.filter { abs(it.y - layout.gate.y) < 0.5f }
        assertTrue(crossing.isNotEmpty() && crossing.all { it.x > layout.gate.from + 0.4f && it.x < layout.gate.to - 0.4f })
        assertEquals(0, convoy.marchers(listOf(m), 200_000).size)
        assertEquals(listOf(UnitSprite.JEEP), convoy.marchers(listOf(march(2, MarchState.OUTBOUND, 0, 600_000, MarchKind.SCOUT, 1)), 8_000).map { it.unit })
    }

    /** At the moment a march arrives its first figure is in the gate. The server has forgotten it by then, the picture goes on. */
    @Test
    fun ownMarchesComeHomeThroughTheGate() {
        val convoy = Convoy(layout.marches, layout.gate.y)
        val m = march(1, MarchState.RETURNING, 0, 100_000)
        assertEquals(0, convoy.marchers(listOf(m), 10_000).size)
        assertTrue(convoy.marchers(listOf(m), 90_000).isNotEmpty())
        assertEquals(layout.gate.y, convoy.marchers(listOf(m), 100_000).first().y, 0.15f)
        assertTrue(convoy.marchers(emptyList(), 104_000).isNotEmpty(), "er geht noch über den Hof")
        assertEquals(0, convoy.marchers(emptyList(), 160_000).size)
        // Fifty marches that come home at once do not fill the yard.
        assertTrue(convoy.marchers((1L..50L).map { march(it, MarchState.RETURNING, 0, 300_000) }, 300_000).size <= 8 * 4)
    }

    /** Short ways, somebody is called back, or nobody returns: all of them walk on, and nobody appears or vanishes in the open. */
    @Test
    fun nobodyJumpsAtTheGate() {
        class Trip(val name: String, val out: Long, val back: Long, val returns: Boolean = true, val kind: MarchKind = MarchKind.ATTACK)
        val trips = listOf(
            Trip("kurzer Weg", 18_000, 18_000), Trip("sehr kurz", 4_000, 4_000), Trip("zurückgerufen", 8_000, 8_000), Trip("bis kurz vor den Nebel", 40_000, 40_000),
            Trip("mittel", 47_000, 47_000), Trip("weit", 200_000, 200_000), Trip("alle gefallen", 15_000, 0, returns = false), Trip("Späher", 9_000, 9_000, kind = MarchKind.SCOUT),
            Trip("mit Beute langsamer", 20_000, 32_000),
        )
        trips.forEach { trip ->
            val convoy = Convoy(layout.marches, layout.gate.y)
            var before = emptyList<Marcher>()
            var most = 0
            for (t in 0L..trip.out + trip.back + 60_000 step 100) {
                val state = when {
                    t < trip.out -> listOf(march(1, MarchState.OUTBOUND, 0, trip.out, trip.kind))
                    trip.returns && t < trip.out + trip.back -> listOf(march(1, MarchState.RETURNING, trip.out, trip.out + trip.back, trip.kind))
                    else -> emptyList()
                }
                val now = convoy.marchers(state, t)
                now.forEach { a -> if (a.fade > 0.2f) assertTrue(before.any { b -> hypot(a.x - b.x, a.y - b.y) < 0.13f && abs(a.fade - b.fade) < 0.3f }, "${trip.name}: bei $t taucht einer auf") }
                before.forEach { b -> if (b.fade > 0.2f) assertTrue(now.any { a -> hypot(a.x - b.x, a.y - b.y) < 0.13f }, "${trip.name}: bei $t verschwindet einer") }
                before = now
                most = maxOf(most, now.size)
            }
            assertEquals(emptyList(), before, trip.name)
            assertTrue(most in 1..if (trip.kind == MarchKind.SCOUT) 1 else 4, "${trip.name}: $most auf einmal")
        }
    }

    /** Whoever has joined a rally leaves his own base once: on his way to the base of the leader. */
    @Test
    fun aRallyLeavesThroughTheGateOfItsLeader() {
        val joins = MarchDto(1, 1, MarchKind.RALLY, MarchState.OUTBOUND, 5, 5, 8, 8, 0, 60_000, 100)
        val attacks = joins.copy(fromX = 8, fromY = 8, toX = 20, toY = 20, departAt = 300_000, arriveAt = 400_000)
        val home = attacks.copy(state = MarchState.RETURNING, fromX = 20, fromY = 20, toX = 5, toY = 5)
        assertEquals(listOf(joins), listOf(joins, attacks).throughTheGateOf(5, 5))
        assertEquals(listOf(attacks, home), listOf(joins, attacks, home).throughTheGateOf(8, 8).filter { it != joins })
        assertEquals(listOf(home), listOf(attacks, home).throughTheGateOf(5, 5))
    }

    @Test
    fun theFallenCanBeSwitchedOffForGood() {
        val kept = HashMap<String, String>()
        val store = object : KeyValueStore {
            override fun get(key: String) = kept[key]
            override fun put(key: String, value: String?) { if (value == null) kept -= key else kept[key] = value }
        }
        assertTrue(DisplaySettings(store).dead)
        DisplaySettings(store).dead = false
        assertEquals(false, DisplaySettings(store).dead)
    }

    /** Making the pictures small once scattered pink dots over a roof (E-146). There is nothing of that color in the game. */
    @Test
    fun noPictureHasInventedColors() {
        val files = File(root, "assets").walk().filter { it.extension == "png" && it.parentFile.name in setOf("building", "base", "atlas") }.toList()
        assertTrue(files.size > 100, "${files.size}")
        val wrong = files.mapNotNull { f ->
            val img = ImageIO.read(f)
            val px = img.getRGB(0, 0, img.width, img.height, null, 0, img.width)
            val n = px.count { c -> c ushr 24 > 128 && (c shr 16 and 255) - (c shr 8 and 255) > 90 && (c and 255) - (c shr 8 and 255) > 40 }
            if (n > 0) "${f.name}: $n" else null
        }
        assertEquals(emptyList(), wrong)
    }
}
