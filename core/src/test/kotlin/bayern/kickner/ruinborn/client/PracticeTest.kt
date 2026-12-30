package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.BaseLayout
import bayern.kickner.ruinborn.client.render.BaseStage
import bayern.kickner.ruinborn.client.render.Practice
import bayern.kickner.ruinborn.client.render.gfx.BaseSprite
import bayern.kickner.ruinborn.client.render.gfx.Dir
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.render.gfx.Look
import bayern.kickner.ruinborn.client.render.gfx.MarkKind
import bayern.kickner.ruinborn.shared.model.Plot
import kotlinx.serialization.json.Json
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Whoever practises at the shooting range aims at a target one can see (E-149). That nothing is in the way is tested on the models, see `test_range.py`. */
class PracticeTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "assets/base/stage-1.json").isFile }
    private val json = Json { ignoreUnknownKeys = true }
    private val layout = json.decodeFromString(BaseLayout.serializer(), File(root, "assets/base_layout.json").readText())
    private val stages = (1..8).map { json.decodeFromString(BaseStage.serializer(), File(root, "assets/base/stage-$it.json").readText()) }
    private val plot = layout.plots.first { it.plot == Plot.SCHIESSSTAND }
    private val looks: List<Look> = BaseSprite.RANGE.looks

    private fun shooters(s: BaseStage) = s.people.filter { it.unit == "shooter" }.map { Practice.of(it.path[0], it.path[1], Dir.entries.first { d -> d.key == it.dir }) }

    private fun each(check: (String, List<Practice>, Look) -> Unit) = stages.forEachIndexed { i, s ->
        looks.forEachIndexed { k, l -> check("Basis ${i + 1}, Schießstand ${k + 1}", shooters(s), l) }
    }

    @Test
    fun everybodyHasATargetOfHisOwnInFrontOfHim() = each { where, people, look ->
        assertEquals(2, people.size, where)
        val targets = people.map { p -> assertNotNull(p.target(look.marks, plot), "$where: keine Scheibe in Schussrichtung von ${p.x}/${p.y}") }
        assertEquals(targets.size, targets.toSet().size, "$where: zwei schießen auf dieselbe Scheibe")
        people.zip(targets).forEach { (p, t) -> assertTrue(p.distance(t, plot) in 1f..2f, "$where: die Scheibe ist ${p.distance(t, plot)} Kacheln weg") }
    }

    /** The middle of every target is red or white in the finished picture, so no house stands in front of it. */
    @Test
    fun everyTargetCanBeSeen() = looks.forEachIndexed { k, look ->
        val img = ImageIO.read(File(root, "assets/${look.def.region}.png"))
        val targets = look.marks.filter { it.kind == MarkKind.TARGET }
        assertTrue(targets.size >= 2, "Schießstand ${k + 1}: ${targets.size} Scheiben")
        targets.forEach { t ->
            val x = (look.def.anchorX + t.x * look.def.scale).toInt()
            val y = (look.def.height - look.def.anchorY - t.y * look.def.scale).toInt()
            val around = (-2..2).flatMap { dx -> (-2..2).map { dy -> img.getRGB(x + dx, y + dy) } }
            val fits = around.count { c ->
                val (r, g, b) = listOf(c shr 16 and 255, c shr 8 and 255, c and 255)
                c ushr 24 > 250 && (r - g > 50 && r - b > 50 || r > 120 && abs(r - g) < 30 && abs(g - b) < 40)
            }
            // Not all of them: the wood of the first targets has dark knots.
            assertTrue(fits > 12, "Schießstand ${k + 1}: an der Scheibe bei ${t.x}/${t.y} ist etwas anderes zu sehen (${around.map { Integer.toHexString(it) }.take(5)})")
        }
    }

    @Test
    fun aShotFliesFromTheMuzzleToTheTargetAndThenDustRises() {
        val p = shooters(stages[0]).first()
        val t = assertNotNull(p.target(looks[0].marks, plot))
        val tx = Iso.screenX(plot.cx, plot.cy) + t.x
        val ty = Iso.screenY(plot.cx, plot.cy) + t.y
        val begin = 2.6f - p.moment(0f)
        val shots = (0 until 2_600).map { it / 1_000f + 0.0005f }.map { it to p.shot(begin + it) }
        val fired = shots.filter { it.second.fires }
        assertTrue(fired.size in 600..1_000, "schießt ${fired.size} ms von 2600")
        assertTrue(fired.all { (_, s) -> s.way in 0f..1f || s.way.isNaN() })
        val lines = fired.map { it.second }.filter { it.way.isNaN().not() }
        assertTrue(lines.any { it.way < 0.1f } && lines.any { it.way > 0.75f }, "die Leuchtspur kommt nicht an")
        assertTrue(shots.first { it.second.dust > 0f }.first > fired.first().first, "Staub vor dem ersten Schuss")
        assertTrue(shots.last { it.second.dust > 0f }.first < 1.6f, "der Staub legt sich, bevor es weitergeht")
        assertTrue(abs(p.muzzleX - Iso.screenX(p.x, p.y)) > 10f && p.muzzleY > Iso.screenY(p.x, p.y) + 20f)
        // He shoots to the left and up on the screen, like everything that leads to world -x.
        assertTrue(tx < p.muzzleX && ty > p.muzzleY)
    }

    /** Two rifles that always go off together sound like one and look like a machine. */
    @Test
    fun theyTakeTurns() {
        val (a, b) = shooters(stages[0])
        val together = (0 until 2_600).count { a.shot(it / 1_000f).fires && b.shot(it / 1_000f).fires }
        assertTrue(together < 100, "$together ms feuern beide")
    }
}
