package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.dto.PlayerState
import com.badlogic.gdx.graphics.Color
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp

/** How much room the hospital has left. [color] belongs to its plate and its lamps, [shine] is how far the lamps light up their surroundings. */
enum class HospitalState(val color: Color, val shine: Float) {
    CALM(Color(0.81f, 0.83f, 0.85f, 1f), 0f),

    /** Little room left, only a warning. */
    TIGHT(Color(1f, 0.59f, 0.12f, 1f), 0.55f),

    /** From now on the wounded die. */
    FULL(Color(1f, 0.18f, 0.14f, 1f), 1f),
}

/** The wounded in the hospital, as the base shows them (concept section 12, E-99). */
class HospitalLoad(val wounded: Long, val capacity: Long) {
    val state: HospitalState = when {
        wounded >= capacity -> HospitalState.FULL
        (capacity - wounded) * WARN_PART < capacity -> HospitalState.TIGHT
        else -> HospitalState.CALM
    }
    val fraction: Float get() = if (state == HospitalState.FULL) 1f else (wounded.toDouble() / capacity).toFloat()

    fun text(): String = if (state == HospitalState.FULL) tr("base.hospital.full") else Fmt.num(wounded)

    companion object {
        /** It warns when less than one of so many parts is free, 5 = less than 20 %. */
        private const val WARN_PART = 5

        /** `null` without wounded. */
        fun of(p: PlayerState): HospitalLoad? =
            p.troops.sumOf { it.wounded.toLong() }.takeIf { it > 0 }?.let { HospitalLoad(it, p.limits.hospitalCapacity) }
    }
}

/** How bright the two lamps on the hospital shine, 0 to 1. */
object WarningLight {
    /** Both lamps go on and off together, as calm as a warning light at a construction site. */
    private const val CALM_ROUND = 2.4f

    /** Two flashes on one side, then two on the other. This stays below three per second because of photosensitivity. */
    private const val FLASH_ROUND = 1.4f
    private const val FLASH = 0.13f
    private const val SECOND_FLASH = 0.24f
    private const val FADE = 14f
    private const val STEADY = 0.75f

    /** [lamp] 0 = left, 1 = right. Without [blinks] the lamps shine all the time. */
    fun power(state: HospitalState, time: Float, lamp: Int, blinks: Boolean): Float = when {
        state == HospitalState.CALM -> 0f
        blinks.not() -> STEADY
        state == HospitalState.TIGHT -> 0.5f - 0.5f * cos(time / CALM_ROUND * 2f * PI.toFloat())
        else -> ((time / FLASH_ROUND + lamp * 0.5f) % 1f * FLASH_ROUND).let { t -> maxOf(flash(t), flash(t - SECOND_FLASH)) }
    }

    private fun flash(t: Float) = when {
        t < 0f -> 0f
        t < FLASH -> 1f
        else -> exp((FLASH - t) * FADE)
    }
}

/** A lamp on a roof in units from the middle of the plot, y points up. */
class RoofLamp(val x: Float, val y: Float)

/** The left and the right lamp for every look of `BaseSprite.HOSPITAL`. */
val HOSPITAL_LAMPS: List<List<RoofLamp>> = listOf(
    listOf(RoofLamp(-63.5f, 41f), RoofLamp(-19f, 63f)),
    listOf(RoofLamp(-87.5f, 46.5f), RoofLamp(74.5f, 48.5f)),
    listOf(RoofLamp(-68f, 104f), RoofLamp(100f, 87f)),
)
