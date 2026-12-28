package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.BuildingSprite
import bayern.kickner.ruinborn.client.render.gfx.Iso
import bayern.kickner.ruinborn.client.render.gfx.SpriteDef
import bayern.kickner.ruinborn.shared.dto.MapObjectDto
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.math.abs

/** Sizes in which the map draws its buildings. */
const val BASE_SIZE = 0.62f
const val OUTPOST_SIZE = 0.78f
const val NEST_SIZE = 0.62f

/** Half the width of the boss with its arms, in units. */
private const val BOSS_HALF = 62f

/** Buildings and groups get narrower towards the top. */
private const val TIP = 0.35f

/** A label of the last frame and the tile it belongs to. ([x], [y]) is its middle. */
class Plate(val tile: Pair<Int, Int>, private val x: Float, private val y: Float, private val halfWidth: Float, private val halfHeight: Float) {
    fun covers(sx: Float, sy: Float): Boolean = abs(sx - x) <= halfWidth && abs(sy - y) <= halfHeight
}

/** How far a figure stands up from the middle of its tile: [half] its width at the ground and [tip] at the [top]. */
private class Reach(val half: Float, val top: Float, val tip: Float = half * TIP) {
    fun covers(dx: Float, up: Float): Boolean = up in 0f..top && abs(dx) <= half + (tip - half) * up / top
}

private fun reach(def: SpriteDef, size: Float = 1f) = Reach(def.width / 2f / def.scale * size, (def.height - def.anchorY) / def.scale * size)

private fun MapObjectDto.reach(rules: Rules): Reach? = when (kind) {
    MapObjectKind.BOSS -> Reach(BOSS_HALF, BOSS_HEIGHT, BOSS_HALF)
    MapObjectKind.BASE -> reach(BuildingSprite.MAPBASE.at(hq), BASE_SIZE)
    MapObjectKind.OUTPOST -> rules.outpostSite(site)?.let { reach(SpriteMap.outpost(it).def, OUTPOST_SIZE) }
    MapObjectKind.NEST -> reach(BuildingSprite.NEST.def, NEST_SIZE)
    MapObjectKind.FIELD -> resType?.let { reach(SpriteMap.field(it).at(level)) }
    MapObjectKind.ZOMBIE -> zombieGroup(level).map { z ->
        val side = abs(Iso.screenX(z.dx, z.dy)) + z.unit.width / 2f / z.unit.scale
        Reach(side, Iso.screenY(z.dx, z.dy) + (z.unit.height - z.unit.anchorY) / z.unit.scale)
    }.let { all -> Reach(all.maxOf { it.half }, all.maxOf { it.top }) }
}

/**
 * The object whose figure is drawn at a point of the map. Figures stand up from their tile and cover the ones behind it, so whoever taps
 * a roof or a head means the figure and not the hidden tile. What stands in front wins. Below the middle of its tile a figure has no say,
 * there the tiles in front of it begin.
 */
fun Collection<MapObjectDto>.figureAt(sx: Float, sy: Float, rules: Rules): MapObjectDto? = filter { o ->
    o.reach(rules)?.covers(sx - Iso.screenX(o.x + 0.5f, o.y + 0.5f), sy - Iso.screenY(o.x + 0.5f, o.y + 0.5f)) == true
}.maxByOrNull { it.x + it.y }
