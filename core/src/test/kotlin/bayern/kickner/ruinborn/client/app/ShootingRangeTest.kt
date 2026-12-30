package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.render.BaseContent
import bayern.kickner.ruinborn.client.render.BaseLook
import bayern.kickner.ruinborn.client.render.BaseRenderer
import bayern.kickner.ruinborn.client.render.Spot
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.shared.dto.TimerDto
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.UnitType
import com.badlogic.gdx.graphics.OrthographicCamera
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Who stands at the shooting range and when somebody fires there, the way the renderer really draws it (E-149). */
class ShootingRangeTest {
    private val layout = TestApp.game.assets.layout
    private val renderer by lazy { BaseRenderer(TestApp.game.assets) }

    @AfterTest
    fun free() = renderer.dispose()

    /** The names of all pictures of shooters in three seconds, [level] of the range. */
    private fun shooters(level: Int, building: Boolean = false, training: Boolean = true, lively: Boolean = true): List<Set<String>> {
        val types = layout.plots.associate { it.plot to (it.type ?: it.plot.fixedType!!) }
        val spots = layout.arrange(types).values.map { p ->
            val range = p.plot == Plot.SCHIESSSTAND
            Spot(p, types[p.plot], if (range) level else 30, if (range && building) TimerDto(1, TimerKind.BUILD, "", 0, 900_000, 900_000, plot = p.plot) else null)
        }
        val content = BaseContent(30, spots, training = if (training) setOf(UnitType.SHOOTER) else emptySet())
        val cam = OrthographicCamera(900f, 900f).apply { position.set(Iso.screenX(5f, 15f), Iso.screenY(5f, 15f), 0f); update() }
        return (0 until 30).map { i ->
            val seen = RecordedBatch()
            val look = BaseLook(20f + i / 10f, 20_000L + i * 100, 0f, null, lively = lively)
            renderer.show(content)
            renderer.prepare(seen.batch, cam, look)
            renderer.render(seen.batch, cam, look)
            seen.shots.map { it.name }.filter { it.startsWith("unit/shooter/") }.also { assertTrue(it.size in setOf(0, 2), "$it") }.toSet()
        }
    }

    @Test
    fun theyAimWhileShootersAreTrainedAndWaitOtherwise() {
        assertEquals(setOf(setOf("unit/shooter/attack_nw")), shooters(17).toSet())
        assertEquals(setOf(setOf("unit/shooter/idle_nw")), shooters(17, training = false).toSet())
    }

    /** Shooters can be trained while the range is improved. Nobody fires through the scaffold and past the builders then. */
    @Test
    fun nobodyIsThereWhileItIsBuiltOrBeforeItStands() {
        assertEquals(setOf(emptySet()), shooters(17, building = true).toSet())
        assertEquals(setOf(emptySet()), shooters(0, building = true, training = false).toSet())
        assertEquals(setOf(emptySet()), shooters(0, training = false).toSet())
    }
}
