package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.TimerDto
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.UnitType
import kotlinx.serialization.Serializable
import kotlin.math.hypot

/** Place in the base in tiles: smallest corner and edge length. [type] is the quarter of a resource plot. */
@Serializable
data class PlotLayout(val plot: Plot, val x: Float, val y: Float, val size: Int, val type: BuildingType? = null) {
    val cx: Float get() = x + size / 2f
    val cy: Float get() = y + size / 2f

    fun contains(wx: Float, wy: Float) = wx >= x && wy >= y && wx < x + size && wy < y + size
}

/** Opening in the wall: from [from] to [to] along the edge at [y]. */
@Serializable
data class GateLayout(val y: Float, val from: Float, val to: Float)

/** The part of `assets/base_layout.json` the client needs. The rest is painted by `:tools:paintScenery`. */
@Serializable
data class BaseLayout(
    val plots: List<PlotLayout>, val wall: List<List<Float>>, val gate: GateLayout,
    /** Way of the own marches from the rally point through the gate into the fog. */
    val marches: List<List<Float>> = emptyList(),
) {
    /** Distance to the nearest piece of the wall in tiles. */
    fun wallDistance(wx: Float, wy: Float): Float = wall.indices.minOf { i ->
        val (ax, ay) = wall[i]
        val (bx, by) = wall[(i + 1) % wall.size]
        val len = (bx - ax) * (bx - ax) + (by - ay) * (by - ay)
        val t = (((wx - ax) * (bx - ax) + (wy - ay) * (by - ay)) / len).coerceIn(0f, 1f)
        hypot(ax + (bx - ax) * t - wx, ay + (by - ay) * t - wy)
    }

    /**
     * Where every plot stands. For the server a resource plot is only a number, so the app decides on the place: equal buildings stand
     * next to each other in their quarter (E-72). [types] are the buildings on the plots, built or under construction.
     *
     * A building that already is in the right quarter never moves because of another one.
     */
    fun arrange(types: Map<Plot, BuildingType>): Map<Plot, PlotLayout> {
        val (resource, fixed) = plots.partition { it.type != null }
        val free = resource.toMutableList()
        val result = fixed.associateBy { it.plot }.toMutableMap()
        fun place(home: PlotLayout, place: PlotLayout?) {
            place ?: return
            free -= place
            result[home.plot] = place.copy(plot = home.plot)
        }
        fun open() = resource.filter { it.plot !in result }
        open().filter { types[it.plot] == it.type }.forEach { place(it, it) }
        open().filter { types[it.plot] != null }.forEach { p -> place(p, free.firstOrNull { it.type == types[p.plot] }) }
        // The quarter is full, or nothing is built yet: the own place if possible, otherwise the next free one.
        open().sortedBy { types[it.plot] == null }.forEach { p -> place(p, free.firstOrNull { it.plot == p.plot } ?: free.first()) }
        return result
    }
}

/** Everything the base view shows of one plot. */
class Spot(
    val place: PlotLayout,
    val type: BuildingType?,
    /** 0 while the first level is still under construction. */
    val level: Int,
    val timer: TimerDto?,
    /** HQ level that unlocks this plot, 0 if it is free. */
    val lockedUntilHq: Int = 0,
    val upgradable: Boolean = false,
) {
    val plot: Plot get() = place.plot
}

/** Content of the base view, only rebuilt when the game state changes. */
class BaseContent(
    val hq: Int, val spots: List<Spot>, val hospital: HospitalLoad? = null,
    /** Units that are trained right now. */
    val training: Set<UnitType> = emptySet(),
) {
    companion object {
        /** [requiredHq] and [upgradable] come from the rules, so this stays free of numbers. */
        fun of(p: PlayerState, layout: BaseLayout, requiredHq: (Plot) -> Int, upgradable: (Plot, BuildingType, Int) -> Boolean): BaseContent {
            val buildings = p.buildings.associateBy { it.plot }
            val timers = p.timers.filter { it.kind == TimerKind.BUILD }.associateBy { it.plot }
            val types = Plot.entries.mapNotNull { plot -> (buildings[plot]?.type ?: timers[plot]?.buildingType)?.let { plot to it } }.toMap()
            val places = layout.arrange(types)
            val hq = buildings[Plot.HQ]?.level ?: 1
            return BaseContent(hq, places.values.map { place ->
                val b = buildings[place.plot]
                val t = timers[place.plot]
                Spot(
                    place, types[place.plot] ?: place.plot.fixedType, b?.level ?: 0, t,
                    lockedUntilHq = if (b == null && t == null) requiredHq(place.plot).takeIf { it > hq } ?: 0 else 0,
                    upgradable = b != null && t == null && upgradable(place.plot, b.type, b.level + 1),
                )
            }, HospitalLoad.of(p), p.timers.filter { it.kind == TimerKind.TRAIN }.mapNotNull { it.unitType }.toSet())
        }

        /** A finished base for the login screen. */
        fun showcase(layout: BaseLayout): BaseContent {
            val types = layout.plots.associate { it.plot to (it.type ?: it.plot.fixedType!!) }
            return BaseContent(SHOWCASE, layout.arrange(types).values.map { Spot(it, types[it.plot], SHOWCASE, null) })
        }

        private const val SHOWCASE = 50
    }
}
