package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.render.BaseContent
import bayern.kickner.ruinborn.client.render.BaseLook
import bayern.kickner.ruinborn.client.render.BaseRenderer
import bayern.kickner.ruinborn.client.render.Glow
import bayern.kickner.ruinborn.client.render.Lamp
import bayern.kickner.ruinborn.client.render.Lamps
import bayern.kickner.ruinborn.client.render.LightMap
import bayern.kickner.ruinborn.client.render.Lit
import bayern.kickner.ruinborn.client.render.MapRenderer
import bayern.kickner.ruinborn.client.render.Yaw
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.state.MapData
import bayern.kickner.ruinborn.shared.dto.MapObjectDto
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Resource
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import java.lang.reflect.Proxy
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Headlights, torches and lamps (E-171): exactly at whoever carries them, and behind everything that stands in front of them. */
class LampsTest {
    private val assets = TestApp.game.assets
    private val map by lazy { MapRenderer(assets) }

    /** The light of the night is a frame buffer, none may be left over. */
    @AfterTest
    fun tearDown() = map.pause()

    /** Something that was drawn: a beam with the middle of where it begins, or the name of a picture. [light]: in the light map, not in the scene. */
    private class Drawn(val name: String, val x: Float, val y: Float, val light: Boolean)

    private val glow = assets.sprites.shape("glow").keyFrames[0]

    /** Beams are bare triangles, those [RecordedBatch] leaves out. */
    private fun record(draw: (Batch) -> Unit, scene: (Batch) -> Unit): List<Drawn> {
        val all = mutableListOf<Drawn>()
        var light = true
        val batch = Proxy.newProxyInstance(Batch::class.java.classLoader, arrayOf(Batch::class.java)) { _, m, args ->
            if (m.name == "draw") {
                val a = args[1]
                if (a is FloatArray) { if (args[0] === glow.texture && args[3] == 20 && a[3] in glow.u..glow.u2 && a[4] in glow.v..glow.v2) all += Drawn("beam", a[0], a[1], light) }
                else (args[0] as? TextureAtlas.AtlasRegion)?.let { r -> all += Drawn(r.name, args[1] as Float + (args.getOrNull(3) as? Float ?: 0f) / 2, args[2] as Float, light) }
            }
            when (m.name) {
                "getColor" -> com.badlogic.gdx.graphics.Color(1f, 1f, 1f, 1f)
                "getPackedColor" -> 0f
                "isBlendingEnabled", "isDrawing" -> true
                "getBlendSrcFunc" -> GL20.GL_SRC_ALPHA
                "getBlendDstFunc" -> GL20.GL_ONE_MINUS_SRC_ALPHA
                else -> null
            }
        } as Batch
        draw(batch)
        light = false
        scene(batch)
        return all
    }

    private fun march(id: Long, kind: MarchKind, to: Pair<Int, Int>, state: MarchState = MarchState.OUTBOUND) = MarchDto(id, ME, kind, state, 20, 60, to.first, to.second, 0, 60_000, 300, playerName = "max")

    private fun state(vararg marches: MarchDto, objects: List<MapObjectDto> = emptyList()): GameState = normalWorld.state.let { s ->
        s.copy(player = s.player!!.copy(marches = emptyList(), incoming = emptyList(), boss = null), map = MapData(objects = objects.associateBy { it.id }, marches = marches.associateBy { it.id }))
    }

    private fun drawMap(s: GameState, night: Float = 1f, now: Long = 30_000, lively: Boolean = true): List<Drawn> {
        val cam = OrthographicCamera(2_400f, 2_400f).apply { position.set(Iso.screenX(20.5f, 60.5f), Iso.screenY(20.5f, 60.5f), 0f); update() }
        return record({ map.prepare(it, cam, s, RULES, now, 5f, night) }, { map.render(it, cam, s, RULES, now, 5f, null, lively) })
    }

    // ---------------------------------------------------------------- Who has what

    @Test
    fun headlightsPointWhereTheJeepLooks() = (0 until 16).forEach { h ->
        val yaw = h * 22.5f
        val jeep = Lamps.jeep(10f, 20f, yaw)
        val beams = jeep.light.filterIsInstance<Lamp.Beam>() + jeep.shine!!
        beams.forEach { b ->
            assertEquals(0.3f, hypot(b.x - 10f, b.y - 20f), 0.001f, "in front, where the lamps are")
            assertTrue((b.x - 10f) * Yaw.x(yaw) + (b.y - 20f) * Yaw.y(yaw) > 0.29f)
            assertEquals(yaw, b.yaw)
            assertTrue(b.near < b.far && b.power <= 1f)
        }
        val back = jeep.light.filterIsInstance<Lamp.Spot>().single { it.glow == Glow.RED }
        assertTrue((back.x - 10f) * Yaw.x(yaw) + (back.y - 20f) * Yaw.y(yaw) < -0.3f, "red lights are at the back")
    }

    @Test
    fun theTorchIsInTheHandOfTheFirst() {
        val t: Lit = Lamps.torch(5f, 6f, 90f)
        assertTrue((t.light.filterIsInstance<Lamp.Beam>() + t.shine!!).all { hypot(it.x - 5f, it.y - 6f) < 0.1f && it.length < 2f })
        assertEquals(null, Lamps.gatherer(1f, 1f).shine)
    }

    // ---------------------------------------------------------------- Map

    @Test
    fun everyMarchHasItsLight() {
        val scout = drawMap(state(march(1, MarchKind.SCOUT, 26 to 60)))
        val foot = drawMap(state(march(1, MarchKind.ATTACK, 26 to 60)))
        assertTrue(scout.any { it.name == "beam" && it.light } && scout.any { it.name == "beam" && it.light.not() })
        assertTrue(foot.any { it.name == "beam" })
        assertEquals(0, drawMap(state()).count { it.name == "beam" })
    }

    /** The light of this moment, not of the last picture. */
    @Test
    fun theBeamStartsAtTheJeepOfTheSamePicture() {
        val s = state(march(1, MarchKind.SCOUT, 26 to 60))
        for (now in listOf(10_000L, 50_000L, 20_000L)) {
            val all = drawMap(s, now = now)
            val jeep = all.first { it.name.startsWith("unit/jeep") }
            val shine = all.first { it.name == "beam" && it.light.not() }
            assertTrue(abs(shine.x - jeep.x) < 60f, "$now: Kegel bei ${shine.x}, Jeep bei ${jeep.x}")
        }
    }

    /** Trees and figures come after the shine, so they cover it. */
    @Test
    fun whateverStandsThereCoversTheBeam() {
        val scene = drawMap(state(march(1, MarchKind.SCOUT, 26 to 60))).filter { it.light.not() }
        val last = scene.indexOfLast { it.name == "beam" }
        val first = scene.indexOfFirst { it.name.startsWith("deco/") || it.name.startsWith("unit/") || it.name.startsWith("building/") || it.name.startsWith("city/") }
        assertTrue(last in 0 until first, "$last $first")
    }

    @Test
    fun whoeverGathersHasALampAndNobodyElseByDay() {
        val field = MapObjectDto(5, MapObjectKind.FIELD, 22, 60, 1, Resource.WOOD, amount = 1_000)
        val s = state(march(1, MarchKind.GATHER, 22 to 60, MarchState.GATHERING), objects = listOf(field))
        fun glows(all: List<Drawn>) = all.count { it.light && it.name == "ui/glow" || it.light && it.name.endsWith("glow") }
        assertEquals(1, glows(drawMap(s)) - glows(drawMap(state(objects = listOf(field)))))
        val day = drawMap(state(march(1, MarchKind.SCOUT, 26 to 60)), night = 0f)
        assertEquals(0, day.count { it.name == "beam" })
    }

    /** Nothing moves in the saver mode, but marches are there and so is their light. */
    @Test
    fun theSaverModeKeepsTheLight() = assertTrue(drawMap(state(march(1, MarchKind.SCOUT, 26 to 60)), lively = false).any { it.name == "beam" })

    // ---------------------------------------------------------------- Base

    @Test
    fun jeepsInTheBaseLightTheirWayOnlyWhileTheyDrive() {
        val renderer = BaseRenderer(assets)
        renderer.show(BaseContent.of(hugeWorld.player, assets.layout, { 1 }, { _, _, _ -> false }))
        val cam = OrthographicCamera(4_000f, 3_000f).apply { position.set(0f, Iso.screenY(10f, 10f), 0f); update() }
        var driving = 0
        (0..120).forEach { t ->
            val look = BaseLook(t.toFloat(), 0, night = 1f, lively = true)
            val all = record({ renderer.prepare(it, cam, look) }, { renderer.render(it, cam, look) })
            // Searchlights are triangles as well, but they come later.
            val beams = all.filter { it.light.not() }.takeWhile { Regex("(unit|building|deco|fort|base)/.*").matches(it.name).not() }.filter { it.name == "beam" }
            val jeeps = all.filter { it.light.not() && it.name.startsWith("unit/jeep/drive") }
            if (jeeps.isEmpty()) assertEquals(0, beams.size, "a beam without a jeep at $t s") else driving++
            jeeps.forEach { j -> assertTrue(beams.any { abs(it.x - j.x) < 60f && abs(it.y - j.y) < 80f }, "jeep without light at $t s") }
        }
        renderer.pause()
        assertTrue(driving > 20, "$driving")
    }

    @Test
    fun theNightIsBrighterThanItWas() {
        val n = LightMap.NIGHT
        assertTrue(n.r > 0.33f * 1.25f && n.g > 0.37f * 1.25f && n.b > 0.525f * 1.15f && n.b < 0.7f, "$n")
    }
}
