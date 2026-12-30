package bayern.kickner.ruinborn.client.render

import kotlinx.serialization.Serializable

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

/** Somebody who watches from a tower. [z] in units of the screen, [dir] = where he looks when nothing happens. Behind a window he is not [seen]. */
@Serializable
data class StageGuard(val x: Float, val y: Float, val z: Float, val depth: Float, val dir: String, val seen: Boolean)

/** Decoration of the base from HQ level [hq] on: `assets/base/stage-<n>.json`, painted by `:tools:paintScenery`. */
@Serializable
data class BaseStage(
    val hq: Int, val sprites: List<StageSprite>, val lights: List<StageLight>, val fires: List<StageFire>, val lamps: List<StageLamp>, val people: List<StagePerson>,
    val guards: List<StageGuard> = emptyList(),
    /** Key of the `GateSprite`, empty while the camp has no gate yet. */
    val gate: String = "",
)

/** Walls, towers and gate of a fortress: `assets/base/fortress.json`. The place is the same for all of them, the pictures are not (E-137). */
@Serializable
data class FortressPlan(val sprites: List<StageSprite>)
