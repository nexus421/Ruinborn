package bayern.kickner.ruinborn.client.state

import bayern.kickner.ruinborn.shared.balance.Balance
import bayern.kickner.ruinborn.shared.dto.ChatMessageDto
import bayern.kickner.ruinborn.shared.dto.MapObjectDto
import bayern.kickner.ruinborn.shared.dto.MapSnapshot
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.VersionInfo
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.rules.Rules

/** Map data on the client, quick to update by ID. */
data class MapData(
    val width: Int = 100,
    val height: Int = 100,
    val objects: Map<Long, MapObjectDto> = emptyMap(),
    val marches: Map<Long, MarchDto> = emptyMap(),
) {
    /** Object on a tile (each tile holds at most one object). */
    val byTile: Map<Pair<Int, Int>, MapObjectDto> by lazy { objects.values.associateBy { it.x to it.y } }

    val outposts: List<MapObjectDto> by lazy { objects.values.filter { it.kind == MapObjectKind.OUTPOST } }

    fun apply(e: WsEvent.MapChanged): MapData = copy(
        objects = (objects - e.removedObjectIds.toSet()) + e.objects.associateBy { it.id },
        marches = (marches - e.removedMarchIds.toSet()) + e.marches.associateBy { it.id },
    )

    companion object {
        fun of(s: MapSnapshot) = MapData(s.width, s.height, s.objects.associateBy { it.id }, s.marches.associateBy { it.id })
    }
}

/** Tile in the territory of a held outpost. [edge]: at least one neighbour lies outside. */
data class TerritoryTile(val outpost: MapObjectDto, val edge: Boolean)

/** All tiles that belong to an alliance (E-55). Outposts of the zombies have no territory. */
fun MapData.territory(rules: Rules): Map<Pair<Int, Int>, TerritoryTile> = outposts.filter { it.allianceId != null }.flatMap { o ->
    val radius = rules.outpostLevel(rules.outpostSite(o.site) ?: return@flatMap emptyList()).radius
    val r = radius.toInt()
    fun inside(x: Int, y: Int) = rules.distance(x, y, o.x, o.y) <= radius
    (o.x - r..o.x + r).flatMap { x -> (o.y - r..o.y + r).map { y -> x to y } }
        .filter { (x, y) -> x in 0 until width && y in 0 until height && inside(x, y) }
        .map { (x, y) -> (x to y) to TerritoryTile(o, listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1).any { (nx, ny) -> inside(nx, ny).not() }) }
}.toMap()

/** Extra gather speed on a field in the land of the own alliance (E-55). */
fun MapData.gatherBonus(rules: Rules, field: MapObjectDto, mine: Long?): Double {
    if (mine == null) return 0.0
    val o = outposts.filter { it.allianceId != null }.firstOrNull { o ->
        rules.outpostSite(o.site)?.let { rules.distance(field.x, field.y, o.x, o.y) <= rules.outpostLevel(it).radius } == true
    }
    return if (o?.allianceId == mine) rules.outpostLevel(rules.outpostSite(o.site)!!).gatherBonus else 0.0
}

/** How long the maps show a battle that is already decided. */
const val BATTLE_SHOW_MS = 4_000L

/** So long something is left of it on the map after that: first the fallen, then only smoke. */
const val AFTERMATH_MS = 60_000L

/** The time of the server is an estimate and may step back a little. A battle that begins later than this belongs to a clock that was wrong. */
private const val AHEAD_MS = 10_000L

/** More of them are not kept, the oldest ones go first. */
const val MAX_BATTLEFIELDS = 12

/** A battle to show on the map until [until] (server time). */
data class BattleFlash(val event: WsEvent.Battle, val from: Long, val until: Long)

/**
 * Immutable app state. Only replaced on the render thread (concept section 12).
 */
data class GameState(
    val loggedIn: Boolean = false,
    val connected: Boolean = false,
    val player: PlayerState? = null,
    val map: MapData = MapData(),
    val balance: Balance? = null,
    val rules: Rules? = null,
    val chat: Map<String, List<ChatMessageDto>> = emptyMap(),
    val version: VersionInfo? = null,
    /** The server no longer accepts this app. */
    val outdated: Boolean = false,
    /** The server is older than this app, its game rules cannot be read. */
    val serverOutdated: Boolean = false,
    /** Counts alliance changes. Open alliance dialogs reload when it changes. */
    val allianceVersion: Int = 0,
    val reportVersion: Int = 0,
    val notices: List<String> = emptyList(),
    /** Battles of the last seconds (E-73). */
    val battles: List<BattleFlash> = emptyList(),
) {
    /** Own marches come completely from the game state, other players' marches from the map. */
    val allMarches: List<MarchDto>
        get() {
            val own = player?.marches.orEmpty()
            val ownIds = own.map { it.id }.toSet()
            return own + map.marches.values.filter { it.id !in ownIds }
        }
}

/** Holds the state and notifies observers. Not thread-safe: use only from the render thread. */
class GameStore {
    var state: GameState = GameState()
        private set

    private val listeners = mutableListOf<(GameState) -> Unit>()

    fun update(change: (GameState) -> GameState) {
        val next = change(state)
        if (next == state) return
        state = next
        listeners.toList().forEach { it(next) }
    }

    fun listen(l: (GameState) -> Unit): () -> Unit {
        listeners += l
        return { listeners -= l }
    }
}

/** Pages the server hands out. A full one may leave out messages before it. */
private const val CHAT_PAGE = 50

/** The newest messages after a break. If they do not reach back to the known ones, those go, so that "older" loads on without a gap. */
fun latestChat(existing: List<ChatMessageDto>, newest: List<ChatMessageDto>): List<ChatMessageDto> {
    val gap = newest.size >= CHAT_PAGE && existing.isNotEmpty() && newest.first().id > existing.last().id
    return if (gap) newest else mergeChat(existing, newest)
}

/** Merges chat history: append new messages, replace deletions, sort by ID. Older messages the player has loaded stay. */
fun mergeChat(existing: List<ChatMessageDto>, incoming: List<ChatMessageDto>, keep: Int = maxOf(200, existing.size)): List<ChatMessageDto> =
    (existing.associateBy { it.id } + incoming.associateBy { it.id }).values.sortedBy { it.id }.takeLast(keep)

/** Battles that are still shown. Older ones stay in the list until the next one begins. */
fun GameState.runningBattles(now: Long): List<BattleFlash> = battles.filter { now < it.until && it.from - now < AHEAD_MS }

/** Running battles and places where something of one is still to be seen. */
fun List<BattleFlash>.lasting(now: Long): List<BattleFlash> = filter { now < it.until + AFTERMATH_MS && it.from - now < AHEAD_MS }.takeLast(MAX_BATTLEFIELDS)
