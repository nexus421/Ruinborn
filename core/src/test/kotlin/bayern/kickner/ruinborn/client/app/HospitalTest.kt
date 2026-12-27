package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.render.BaseContent
import bayern.kickner.ruinborn.client.render.BaseLook
import bayern.kickner.ruinborn.client.render.BaseRenderer
import bayern.kickner.ruinborn.client.render.HOSPITAL_LAMPS
import bayern.kickner.ruinborn.client.render.HospitalLoad
import bayern.kickner.ruinborn.client.render.HospitalState
import bayern.kickner.ruinborn.client.render.WarningLight
import bayern.kickner.ruinborn.client.render.gfx.BaseSprite
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.testPlayer
import bayern.kickner.ruinborn.client.testTimer
import bayern.kickner.ruinborn.client.ui.LevelBadges
import bayern.kickner.ruinborn.shared.dto.LimitsDto
import bayern.kickner.ruinborn.shared.dto.TroopDto
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.UnitType
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.g2d.Batch
import java.io.File
import java.lang.reflect.Proxy
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The hospital in the base shows its wounded and warns before new ones die (concept section 12, E-99). */
class HospitalTest {
    private fun player(vararg wounded: Int, capacity: Long = 1_000) = testPlayer().copy(
        troops = wounded.mapIndexed { i, n -> TroopDto(UnitType.INFANTRY, i + 1, 50, n) },
        limits = LimitsDto(hospitalCapacity = capacity),
    )

    private fun state(wounded: Int) = HospitalLoad.of(player(wounded))?.state

    // ---------------------------------------------------------------- When it warns

    @Test
    fun anEmptyHospitalShowsNothing() {
        assertNull(HospitalLoad.of(player()))
        assertNull(HospitalLoad.of(player(0, 0)))
        assertNotNull(HospitalLoad.of(player(0, 1)))
    }

    @Test
    fun itWarnsWithLessThanAFifthFreeAndIsFullWithoutAnyRoom() {
        assertEquals(HospitalState.CALM, state(1))
        assertEquals(HospitalState.CALM, state(800), "genau 20 % frei")
        assertEquals(HospitalState.TIGHT, state(801))
        assertEquals(HospitalState.TIGHT, state(999))
        assertEquals(HospitalState.FULL, state(1_000))
        assertEquals(HospitalState.FULL, state(1_200), "mehr Verwundete als Plätze, etwa nach dem Ende eines Bonus")
    }

    @Test
    fun allTiersCountEvenWithTheLargestNumbers() {
        val load = assertNotNull(HospitalLoad.of(player(Int.MAX_VALUE, Int.MAX_VALUE, capacity = 5_000_000_000)))
        assertEquals(2L * Int.MAX_VALUE, load.wounded)
        assertEquals(HospitalState.TIGHT, load.state)
        assertEquals(0.859f, load.fraction, 0.001f)
    }

    @Test
    fun theSignSaysHowManyLieThereOrThatItIsFull() {
        TestApp.settle()
        assertEquals("640", HospitalLoad.of(player(600, 40))?.text())
        assertEquals("12k", HospitalLoad.of(player(12_000, capacity = 99_000))?.text())
        assertEquals("voll", HospitalLoad.of(player(1_000))?.text())
    }

    // ---------------------------------------------------------------- How it blinks

    private val times = (0 until 1_400).map { it / 100f }
    private fun powers(state: HospitalState, lamp: Int, blinks: Boolean = true) = times.map { WarningLight.power(state, it, lamp, blinks) }

    /** How often the light goes on within the 14 s of [times]. */
    private fun flashes(powers: List<Float>) = powers.zipWithNext().count { (a, b) -> a < 0.5f && b >= 0.5f }

    @Test
    fun orangeGlowsCalmlyAndBothLampsTogether() {
        val left = powers(HospitalState.TIGHT, 0)
        assertEquals(left, powers(HospitalState.TIGHT, 1))
        assertTrue(left.all { it in 0f..1f } && left.max() > 0.8f && left.min() < 0.2f, "blinkt nicht")
        assertTrue(left.zipWithNext().all { (a, b) -> abs(a - b) < 0.03f }, "springt, statt ruhig an- und auszugehen")
        assertTrue(flashes(left) in 5..7, "alle 2 bis 3 Sekunden einmal, war ${flashes(left)}")
    }

    @Test
    fun redFlashesFromSideToSideButNeverThreeTimesPerSecond() {
        val (left, right) = listOf(0, 1).map { powers(HospitalState.FULL, it) }
        assertTrue((left + right).all { it in 0f..1f })
        assertTrue(left.zip(right).none { (a, b) -> a > 0.5f && b > 0.5f }, "beide Seiten zugleich")
        val all = flashes(left) + flashes(right)
        assertTrue(all > 3 * flashes(powers(HospitalState.TIGHT, 0)), "Rot muss dringender wirken als Orange")
        assertTrue(all < 3 * 14, "$all Blitze in 14 s sind zu viele")
    }

    @Test
    fun theSaverKeepsTheLampsOnWithoutBlinking() {
        listOf(HospitalState.TIGHT, HospitalState.FULL).forEach { s ->
            assertEquals(1, (powers(s, 0, blinks = false) + powers(s, 1, blinks = false)).toSet().size)
            assertTrue(WarningLight.power(s, 0f, 0, false) > 0.5f)
        }
    }

    // ---------------------------------------------------------------- What is drawn

    /** One thing that was drawn: its color and its place. */
    private class Drawn(val color: Color, val x: Float, val y: Float)

    private val renderer by lazy { BaseRenderer(TestApp.game.assets) }

    /** Draws the base over several seconds, with everything the renderer hands to the graphics card. */
    private fun draw(wounded: Int, badges: LevelBadges = LevelBadges.NUMBER, building: Boolean = false, lively: Boolean = true): List<Drawn> {
        TestApp.settle()
        val drawn = mutableListOf<Drawn>()
        val color = Color(Color.WHITE)
        val batch = Proxy.newProxyInstance(Batch::class.java.classLoader, arrayOf(Batch::class.java)) { _, m, args ->
            when (m.name) {
                "setColor" -> if (args.size == 1) color.set(args[0] as Color) else color.set(args[0] as Float, args[1] as Float, args[2] as Float, args[3] as Float)
                "draw" -> if (args[1] is Float) drawn += Drawn(Color(color), args[1] as Float, args[2] as Float)
            }
            when (m.name) {
                "getColor" -> color
                "getPackedColor" -> color.toFloatBits()
                "isBlendingEnabled", "isDrawing" -> true
                else -> null
            }
        } as Batch
        val timers = if (building) listOf(testTimer(TimerKind.BUILD, 60_000, plot = Plot.LAZARETT, type = BuildingType.HOSPITAL)) else emptyList()
        val layout = TestApp.game.assets.layout
        renderer.show(BaseContent.of(player(wounded).copy(timers = timers), layout, requiredHq = { 1 }, upgradable = { _, _, _ -> false }))
        val place = layout.plots.single { it.plot == Plot.LAZARETT }
        val cam = OrthographicCamera(1_080f, 2_400f).apply { position.set(Iso.screenX(place.cx, place.cy), Iso.screenY(place.cx, place.cy), 0f); update() }
        for (t in 0..30) {
            val look = BaseLook(t / 10f, 0, night = 0f, badges = badges, lively = lively)
            renderer.prepare(batch, cam, look)
            renderer.render(batch, cam, look)
        }
        return drawn
    }

    private fun List<Drawn>.of(state: HospitalState) = filter { d -> state.color.let { it.r == d.color.r && it.g == d.color.g && it.b == d.color.b } }

    @Test
    fun everyStateHasOnlyItsOwnColor() {
        assertEquals(HospitalState.entries.size, HospitalState.entries.map { it.color.toIntBits() }.toSet().size)
        fun shown(wounded: Int, lively: Boolean = true) = draw(wounded, lively = lively).let { d -> HospitalState.entries.filter { d.of(it).isNotEmpty() } }
        assertEquals(emptyList(), shown(0))
        assertEquals(listOf(HospitalState.CALM), shown(640))
        assertEquals(listOf(HospitalState.TIGHT), shown(900), "eine Warnung ist nur orange")
        assertEquals(listOf(HospitalState.FULL), shown(1_000), "nur voll ist rot")
        assertEquals(listOf(HospitalState.FULL), shown(1_000, lively = false))
    }

    @Test
    fun theSignStaysWithoutLevelsAndMakesRoomForACountdown() {
        fun low(d: List<Drawn>) = d.of(HospitalState.CALM).minOf { it.y }
        LevelBadges.entries.forEach { b -> assertTrue(draw(640, badges = b).of(HospitalState.CALM).isNotEmpty(), "$b") }
        assertTrue(low(draw(640, building = true)) < low(draw(640)) - 20f, "verdeckt den Countdown")
    }

    @Test
    fun theLampsStandOnTheRoofOfEveryLook() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "assets/building").isDirectory }
        val looks = BaseSprite.HOSPITAL.looks
        assertEquals(looks.size, HOSPITAL_LAMPS.size)
        looks.zip(HOSPITAL_LAMPS).forEach { (look, lamps) ->
            val def = look.def
            val picture = ImageIO.read(File(root, "assets/${def.region}.png"))
            assertEquals(2, lamps.size)
            assertTrue(lamps[0].x < lamps[1].x, "links zuerst")
            lamps.forEach { l ->
                val px = (def.anchorX + l.x * def.scale).toInt()
                val py = (def.height - def.anchorY - l.y * def.scale).toInt()
                fun solid(y: Int) = y in 0 until picture.height && picture.getRGB(px, y) ushr 24 > 200
                assertTrue(solid(py + 3), "${def.region}: Lampe schwebt bei $px, $py")
                assertTrue((py - 14 downTo 0).none(::solid), "${def.region}: über der Lampe bei $px, $py steht noch etwas")
            }
        }
    }
}
