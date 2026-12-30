package bayern.kickner.ruinborn.client.render

import kotlin.math.hypot

/** A place to stand and where somebody looks there. */
class Place(val x: Float, val y: Float, val yaw: Float)

/** Something in the base nobody can walk through, as a circle on the ground in tiles. */
class Obstacle(val name: String, val x: Float, val y: Float, val radius: Float)

/** Where in a stage of the base there is room for people: beside buildings, walls and small things, and out of the way of whoever walks or drives there. */
class FreeGround(stage: BaseStage, private val plots: List<PlotLayout>) {
    val obstacles: List<Obstacle> = stage.sprites.filter { "tower" !in it.region || it.region.startsWith("house") }.map { s -> Obstacle(s.region, s.x, s.y, radius(s)) }
    private val ways: List<Pair<List<Pair<Float, Float>>, Float>> = stage.people.filter { it.path.size > 2 }.map { p ->
        val way = Way(p.path)
        (0..(way.length * 8).toInt()).map { i -> way.at(i / 8f); way.x + Yaw.x(way.yaw + 90f) * p.side to way.y + Yaw.y(way.yaw + 90f) * p.side } to if (p.unit == "jeep") 0.5f else 0.28f
    }

    private fun radius(s: StageSprite): Float = SIZES.entries.firstOrNull { s.region.startsWith(it.key) }?.value ?: 0f

    fun isFree(x: Float, y: Float): Boolean = obstacles.none { hypot(it.x - x, it.y - y) < it.radius + BODY } && plots.none { it.contains(x, y) } &&
        ways.none { (points, room) -> points.any { (px, py) -> hypot(px - x, py - y) < room } }

    /** Up to [count] places on the two sides of a plot one can see. Whoever stands there looks at the building. */
    fun around(p: PlotLayout, count: Int): List<Place> {
        val sides = listOf(0.3f, 0.7f, 0.5f, 0.15f, 0.85f).flatMap { u -> listOf(Place(p.x + p.size * u, p.y + p.size + BESIDE, 270f), Place(p.x + p.size + BESIDE, p.y + p.size * u, 180f)) }
        return sides.filter { isFree(it.x, it.y) }.fold(emptyList()) { taken, s -> if (taken.size < count && taken.all { hypot(it.x - s.x, it.y - s.y) > 0.6f }) taken + s else taken }
    }

    companion object {
        /** Half the width of a body, in tiles. */
        const val BODY = 0.1f
        private const val BESIDE = 0.13f

        /** Beginning of a region → radius in tiles. */
        private val SIZES = mapOf(
            "wall" to 0.22f, "post" to 0.45f, "container" to 0.42f, "crates" to 0.24f, "logs" to 0.3f, "barrel" to 0.09f, "lamp" to 0.05f, "tent" to 0.4f, "firepit" to 0.2f,
            "watertank" to 0.35f, "bags" to 0.22f, "line" to 0.1f, "deco:tree" to 0.1f, "deco:pine" to 0.1f, "deco:bush" to 0.2f, "deco:rock" to 0.22f, "house:home" to 0.42f,
            "house:watchtower" to 0.42f,
        )
    }
}
