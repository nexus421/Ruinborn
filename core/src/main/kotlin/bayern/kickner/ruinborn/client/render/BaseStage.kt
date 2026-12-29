package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.Dir
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.hypot

/** One piece of wall, tree or decoration. [region] with a prefix comes from another atlas, see [BaseRenderer]. A fortress replaces whatever is [wall]. */
@Serializable
data class StageSprite(
    val region: String, val index: Int, val x: Float, val y: Float, val z: Float, val depth: Float, val scale: Float, val wall: Boolean = false,
)

@Serializable
data class StageLight(val x: Float, val y: Float, val z: Float, val radius: Float, val kind: String, val wall: Boolean = false)

@Serializable
data class StageFire(val x: Float, val y: Float, val z: Float, val scale: Float)

@Serializable
data class StageLamp(val x: Float, val y: Float, val z: Float, val dx: Float, val wall: Boolean = false)

/** Someone who stands (one point and [dir]) or walks along [path] (x and y in turns). */
@Serializable
data class StagePerson(
    val unit: String, val path: List<Float>, val dir: String = "", val depth: Float = 0f, val z: Float = 0f,
    val speed: Float = 0f, val side: Float = 0f, val offset: Float = 0f, val oneWay: Boolean = false, val wall: Boolean = false,
)

/** Decoration of the base from HQ level [hq] on: `assets/base/stage-<n>.json`, painted by `:tools:paintScenery`. */
@Serializable
data class BaseStage(
    val hq: Int, val sprites: List<StageSprite>, val lights: List<StageLight>, val fires: List<StageFire>, val lamps: List<StageLamp>, val people: List<StagePerson>,
)

/** Walls, towers and gate of a fortress: `assets/base/fortress.json`. The place is the same for all of them, the pictures are not (E-137). */
@Serializable
data class FortressPlan(val sprites: List<StageSprite>)

/** Position of a person at a moment. Walks to the end of the path, waits, walks back and waits again. A jeep only drives in one direction. */
class Walker(private val person: StagePerson) {
    private val points = person.path.size / 2
    private val reached = FloatArray(points)

    var x = person.path[0]
        private set
    var y = person.path[1]
        private set
    var dir: Dir = Dir.entries.firstOrNull { it.key == person.dir } ?: Dir.SW
        private set
    var moving = false
        private set
    var visible = true
        private set

    init {
        for (i in 1 until points) reached[i] = reached[i - 1] + hypot(px(i) - px(i - 1), py(i) - py(i - 1))
    }

    private fun px(i: Int) = person.path[i * 2]
    private fun py(i: Int) = person.path[i * 2 + 1]

    fun update(time: Float) {
        if (points < 2 || person.speed <= 0f) return
        val length = reached.last()
        val walk = length / person.speed
        var back = false
        val way: Float
        if (person.oneWay) {
            val t = (time + person.offset) % (walk * ONE_WAY_BREAK)
            visible = t <= walk
            moving = true
            way = (t * person.speed).coerceAtMost(length)
        } else {
            val t = (time + person.offset) % (walk * 2 + PAUSE * 2)
            moving = t < walk || t >= walk + PAUSE && t < walk * 2 + PAUSE
            back = t >= walk + PAUSE
            way = when {
                t < walk -> t * person.speed
                t < walk + PAUSE -> length
                t < walk * 2 + PAUSE -> length - (t - walk - PAUSE) * person.speed
                else -> 0f
            }
        }
        var i = 1
        while (i < points - 1 && reached[i] < way) i++
        val part = reached[i] - reached[i - 1]
        val f = if (part > 0f) (way - reached[i - 1]) / part else 0f
        val sign = if (back) -1f else 1f
        val dx = (px(i) - px(i - 1)) * sign
        val dy = (py(i) - py(i - 1)) * sign
        val len = hypot(dx, dy).coerceAtLeast(1e-4f)
        // Everyone keeps to one side of the way, so people do not walk through each other.
        x = px(i - 1) + (px(i) - px(i - 1)) * f - dy / len * person.side
        y = py(i - 1) + (py(i) - py(i - 1)) * f + dx / len * person.side
        dir = if (abs(dx) > abs(dy)) (if (dx > 0) Dir.SE else Dir.NW) else if (dy > 0) Dir.SW else Dir.NE
    }

    private companion object {
        const val PAUSE = 4f

        /** The next jeep comes after half the time the way takes. */
        const val ONE_WAY_BREAK = 1.5f
    }
}
