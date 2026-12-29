package bayern.kickner.ruinborn.shared.world

/** What a tile of the map is for and what may stand on it (E-131). [sign] stands for it in `shared/world/tiles.txt`. */
enum class Tile(val sign: Char, val base: Boolean, val monsters: Boolean, val fields: Boolean) {
    /** Open land, and the parks and car parks of the city. */
    OPEN('.', base = true, monsters = true, fields = true),

    /** A ruined house, or a spot hidden behind something tall. The house disappears as long as a base stands there. */
    HOUSE(':', base = true, monsters = false, fields = false),

    /** Roads, streets, squares, the runway and rails. */
    ROAD('#', base = false, monsters = true, fields = false),
    HIDDEN_ROAD('+', base = false, monsters = false, fields = false),
    PLACE('P', base = false, monsters = false, fields = false),
    OUTPOST('O', base = false, monsters = false, fields = false),
}

/** Special places without any effect (E-135). ([x], [y]) is the middle of their 3 × 3 tiles. [here] completes "Hier steht …". */
enum class WorldPlace(val title: String, val here: String, val x: Int, val y: Int) {
    PLANE_WRECK("Flugzeugwrack", "das Flugzeugwrack", 13, 62),
    FUNFAIR("Rummelplatz", "der Rummelplatz", 88, 42),
    SHIP("Gestrandetes Schiff", "das gestrandete Schiff", 39, 13),
    TRAIN("Entgleister Zug", "der entgleiste Zug", 66, 10),
    BRIDGE("Eingestürzte Brücke", "die eingestürzte Brücke", 28, 32),
    VILLAGE("Verlassenes Dorf", "das verlassene Dorf", 12, 9),
    WIND_FARM("Windpark", "der Windpark", 68, 88),
    CHECKPOINT("Militärsperre", "die Militärsperre", 48, 88),
    PIT_EXCAVATOR("Tagebaubagger", "der Tagebaubagger", 9, 80),
    RADIO_TELESCOPE("Radioteleskop", "das Radioteleskop", 91, 78),
    CAMP_SITE("Campingplatz am See", "der Campingplatz am See", 34, 92),
}

/**
 * The landscape as the rules see it: one sign per tile, painted into `shared/world/tiles.txt` together with the pictures of the map
 * (`:tools:paintScenery`). So what looks like a road is one, on the server as well as in the app.
 */
object WorldPlan {
    private val rows: List<String> = DefaultTiles.TEXT.lines().filter { it.isNotEmpty() }
    private val bySign = Tile.entries.associateBy { it.sign }

    val size: Int get() = rows.size

    /** Whatever lies beyond the plan is open land, the map of a server may be larger. */
    fun at(x: Int, y: Int): Tile = rows.getOrNull(y)?.getOrNull(x)?.let { bySign.getValue(it) } ?: Tile.OPEN

    /** The special place a tile belongs to. The pit and the lake are larger than the others. */
    fun placeAt(x: Int, y: Int): WorldPlace? =
        if (at(x, y) != Tile.PLACE) null else WorldPlace.entries.minBy { (it.x - x) * (it.x - x) + (it.y - y) * (it.y - y) }

    /** Why no base can stand on this tile, `null` if one can. The text of the server and the hint in the app are the same. */
    fun baseProblem(x: Int, y: Int): String? = when (at(x, y)) {
        Tile.OPEN, Tile.HOUSE -> null
        Tile.ROAD, Tile.HIDDEN_ROAD -> "Auf einer Straße kann keine Basis stehen."
        Tile.OUTPOST -> "Hier ist Platz für einen Außenposten."
        Tile.PLACE -> "Hier steht ${placeAt(x, y)!!.here}."
    }
}
