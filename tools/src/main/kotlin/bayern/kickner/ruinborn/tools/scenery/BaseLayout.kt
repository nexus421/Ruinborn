package bayern.kickner.ruinborn.tools.scenery

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue
import java.io.File

/** Building plot. [hq] = headquarters level that unlocks it, from the balance values. */
class PlotSpot(val plot: String, val x: Double, val y: Double, val size: Double, val hq: Int)
class Zone(val type: String, val x0: Double, val y0: Double, val x1: Double, val y1: Double)
class Trail(val type: String, val points: List<P>)
class Prop(val type: String, val x: Double, val y: Double)
class Standing(val unit: String, val x: Double, val y: Double, val dir: String)

/** `assets/base_layout.json`, everything the painters need of it. */
class BaseLayout(root: JsonValue, balance: JsonValue) {
    val plots = root["plots"].map {
        PlotSpot(it.getString("plot"), it.getDouble("x"), it.getDouble("y"), it.getDouble("size"), unlockHq(it.getString("plot"), balance))
    }.filter { it.plot != "MAUER" }
    val wall = points(root["wall"])
    val towers = points(root["towers"])
    val gateY = root["gate"].getDouble("y")
    val gateFrom = root["gate"].getDouble("from")
    val gateTo = root["gate"].getDouble("to")
    val zones = root["zones"].map { Zone(it.getString(0), it.getDouble(1), it.getDouble(2), it.getDouble(3), it.getDouble(4)) }
    val paths = root["paths"].map { Trail(it.getString(0), points(it[1])) }
    val props = root["props"].map { Prop(it.getString(0), it.getDouble(1), it.getDouble(2)) }
    val homes = points(root["homes"])
    val trees = points(root["trees"])
    val walkers = root["walkers"].map { it.getString(0) to it.getInt(1) }

    /** Way of the soldiers who look around outside, and the place where the jeep turns: middle and radius. */
    val patrol = points(root["patrol"])
    val turn = root["turn"].let { P(it.getDouble(0), it.getDouble(1)) }
    val turnRadius = root["turn"].getDouble(2)
    val standing = root["standing"].map { Standing(it.getString(0), it.getDouble(1), it.getDouble(2), it.getString(3)) }

    val gateCenter get() = (gateFrom + gateTo) / 2

    private fun points(v: JsonValue) = v.map { P(it.getDouble(0), it.getDouble(1)) }

    private fun unlockHq(plot: String, balance: JsonValue): Int =
        if (plot.startsWith("R")) balance["resourcePlots"].getInt(plot) else balance["buildings"][BUILDING_OF.getValue(plot)].getInt("unlockHq")

    companion object {
        private val BUILDING_OF = mapOf(
            "HQ" to "HQ", "LAGER" to "WAREHOUSE", "LABOR" to "LAB", "LAZARETT" to "HOSPITAL", "SCHIESSSTAND" to "RANGE", "KASERNE" to "BARRACKS",
            "SAMMELPUNKT" to "RALLY_POINT", "FABRIK" to "FACTORY", "ALLIANZ" to "ALLIANCE_CENTER", "MAUER" to "WALL",
        )

        fun load(root: File): BaseLayout {
            fun json(path: String) = JsonReader().parse(FileHandle(File(root, path)))
            return BaseLayout(json("assets/base_layout.json"), json("shared/balance/balance.json"))
        }
    }
}
