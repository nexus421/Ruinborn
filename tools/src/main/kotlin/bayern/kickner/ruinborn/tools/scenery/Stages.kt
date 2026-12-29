package bayern.kickner.ruinborn.tools.scenery

import java.awt.Color

/** Look of a stone wall in the last three stages. */
class Fort(val wall: Color, val cap: Color, val trim: Color?, val height: Double, val tower: Double, val flag: Color, val roof: Color, val eaves: Color)

enum class WallKind { LOGS, SCRAP, CONCRETE, FORT }

/**
 * The eight steps from camp to last bastion (concept section 12). [hq] = first level, [walls] = kinds of wall segments that are mixed,
 * [tower] = 0 none, 1 two watchtowers, 2 watchtowers, 3 concrete, 4 stone, [wild] = trees that still stand inside, [home] = look of the huts.
 */
enum class Stage(
    val hq: Int, val walls: List<WallKind>, val tower: Int, val main: String, val side: String, val wild: Int, val home: Int, val walkers: Int,
    val fort: Fort? = null,
) {
    CAMP(1, listOf(WallKind.LOGS), 0, "foot", "foot", 74, 0, 6),
    SETTLEMENT(5, listOf(WallKind.SCRAP), 1, "gravel", "foot", 40, 0, 9),
    VILLAGE(10, listOf(WallKind.SCRAP), 2, "gravel", "gravel", 18, 1, 11),
    BASE(20, listOf(WallKind.SCRAP, WallKind.CONCRETE), 2, "old", "gravel", 6, 1, 13),
    BULWARK(35, listOf(WallKind.CONCRETE), 3, "asphalt", "gravel", 0, 2, 15),
    FORTRESS(
        50, listOf(WallKind.FORT), 4, "asphalt", "gravel", 0, 2, 17,
        Fort(rgb(166, 160, 146), rgb(190, 184, 170), null, 58.0, 112.0, rgb(58, 118, 196), rgb(120, 116, 108), rgb(190, 184, 170)),
    ),
    CITADEL(
        75, listOf(WallKind.FORT), 4, "asphalt", "asphalt", 0, 3, 19,
        Fort(rgb(112, 122, 136), rgb(142, 150, 162), rgb(196, 72, 54), 66.0, 128.0, rgb(196, 72, 54), rgb(58, 60, 70), rgb(196, 72, 54)),
    ),
    LAST_BASTION(
        100, listOf(WallKind.FORT), 4, "asphalt", "asphalt", 0, 3, 21,
        Fort(rgb(74, 78, 92), rgb(98, 102, 118), rgb(226, 176, 70), 66.0, 128.0, rgb(226, 176, 70), rgb(58, 60, 70), rgb(226, 176, 70)),
    );

    val number get() = ordinal + 1

    /** Distance from the corner of the wall to the side of a tower built into it, in tiles. */
    val towerSide get() = if (tower == 4) 0.74 else 0.64

    /** Highest headquarters level that still has this look. */
    val lastHq get() = entries.getOrNull(ordinal + 1)?.let { it.hq - 1 } ?: hq

    fun wallName(k: WallKind) = k.name.lowercase() + if (k == WallKind.FORT) number.toString() else ""
}
