package bayern.kickner.ruinborn.client.ui

import bayern.kickner.ruinborn.client.KeyValueStore
import bayern.kickner.ruinborn.client.dialog.canAfford
import bayern.kickner.ruinborn.client.dialog.levelOf
import bayern.kickner.ruinborn.shared.dto.AchievementDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.TimerDto
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.rules.Rules

/** Finished daily tasks whose reward only needs to be picked up. */
fun PlayerState.claimableDaily(): Int = daily.count { it.claimed.not() && it.progress >= it.target }

fun PlayerState.claimableAchievements(): Int = achievements.count { it.completed && it.claimed.not() }

fun PlayerState.claimable(): Int = claimableDaily() + claimableAchievements()

/** Tab of the tasks where a reward waits. Daily ones first, they expire (E-84). */
fun PlayerState.tasksTab(): String = if (claimableDaily() == 0 && claimableAchievements() > 0) "achievements" else "daily"

/** The first achievement that is still open. Scouting needs another player, so it comes last and never holds up the rest (E-95). */
fun PlayerState.nextGoal(): AchievementDto? =
    achievements.filter { it.completed.not() }.let { open -> open.firstOrNull { it.id != AchievementId.SCOUT_PLAYER } ?: open.firstOrNull() }

/** Everything that waits in the alliance, the number in the bottom bar. */
fun PlayerState.allianceNews(): Int = openRallies + openRequests + openGifts + openAllianceHelps

/** Tab of the alliance the number in the bottom bar is about (E-84). What does not wait long comes first (E-113). */
fun PlayerState.allianceTab(): String = when {
    openRallies > 0 -> "rallies"
    openRequests > 0 -> "requests"
    openGifts > 0 -> "gifts"
    openAllianceHelps > 0 -> "help"
    else -> "overview"
}

/** The laboratory is idle and even the lowest technology needs a better one. */
fun PlayerState.labTooSmall(rules: Rules): Boolean = research.none { r ->
    r.level < rules.balance.research.maxLevel && levelOf(BuildingType.LAB) >= rules.labRequiredFor(r.level + 1)
}

/** The laboratory stands idle although a technology could start right now. */
fun PlayerState.researchWaits(rules: Rules): Boolean {
    val lab = levelOf(BuildingType.LAB)
    if (lab == 0 || timers.any { it.kind == TimerKind.RESEARCH }) return false
    return research.any { r ->
        val next = r.level + 1
        next <= rules.balance.research.maxLevel && lab >= rules.labRequiredFor(next) && canAfford(rules.researchCost(next))
    }
}

/**
 * Remembers on this device which items the player has already seen in the inventory, so "More" can say what is new.
 * Without a memory (first start) nothing counts as new.
 */
class SeenItems(private val store: KeyValueStore) {
    private fun key(p: PlayerState) = "seenItems-${p.playerId}"
    private fun counts(p: PlayerState) = p.items.filter { it.count > 0 }.associate { it.item to it.count }
    private fun save(p: PlayerState, counts: Map<ItemId, Int>) = store.put(key(p), counts.entries.joinToString(",") { "${it.key}:${it.value}" })

    /** How many kinds of items have grown since the last look. */
    fun new(p: PlayerState): Int {
        val now = counts(p)
        val saved = store.get(key(p)) ?: return 0.also { save(p, now) }
        val seen = saved.split(",").mapNotNull { e ->
            val item = ItemId.entries.firstOrNull { it.name == e.substringBefore(":") }
            val n = e.substringAfter(":").toIntOrNull()
            if (item == null || n == null) null else item to n
        }.toMap()
        // Used items lower the mark, otherwise the next one of them would not count as new.
        val lowered = seen.mapNotNull { (item, n) -> now[item]?.let { item to minOf(n, it) } }.toMap()
        if (lowered != seen) save(p, lowered)
        return now.count { (item, n) -> n > (lowered[item] ?: 0) }
    }

    fun markSeen(p: PlayerState) = save(p, counts(p))
}

/** One of the boxes above the bottom bar (concept section 12). */
enum class QueueKind { BUILD, TROOPS, RESEARCH, MARCHES, SCOUTS }

/** Used and existing places of a queue. [from] and [until] belong to the entry that finishes next. */
data class QueueInfo(val used: Int, val total: Int, val from: Long = 0, val until: Long? = null) {
    val free: Boolean get() = used < total
}

/** Training buildings that stand, each one trains on its own. */
fun PlayerState.trainers(): List<BuildingType> = BuildingType.entries.filter { it.trains != null && levelOf(it) > 0 }

fun PlayerState.timersOf(kind: QueueKind): List<TimerDto> = when (kind) {
    QueueKind.BUILD -> timers.filter { it.kind == TimerKind.BUILD }
    QueueKind.TROOPS -> timers.filter { it.kind == TimerKind.TRAIN || it.kind == TimerKind.HEAL }
    QueueKind.RESEARCH -> timers.filter { it.kind == TimerKind.RESEARCH }
    else -> emptyList()
}.sortedBy { it.endsAt }

fun PlayerState.queue(kind: QueueKind, rules: Rules): QueueInfo {
    fun of(list: List<TimerDto>, total: Int) = QueueInfo(list.size, maxOf(total, list.size), list.firstOrNull()?.startedAt ?: 0, list.firstOrNull()?.endsAt)
    return when (kind) {
        QueueKind.BUILD -> of(timersOf(kind), limits.buildQueues)
        // Healing is one more place, but only while there is something to heal.
        QueueKind.TROOPS -> of(timersOf(kind), trainers().size + if (timers.any { it.kind == TimerKind.HEAL } || troops.any { it.wounded > 0 }) 1 else 0)
        QueueKind.RESEARCH -> of(timersOf(kind), if (levelOf(BuildingType.LAB) > 0) 1 else 0)
        QueueKind.MARCHES, QueueKind.SCOUTS -> {
            val scouts = kind == QueueKind.SCOUTS
            val list = marches.filter { (it.kind == MarchKind.SCOUT) == scouts }
            // From and until. Garrisons and waiting rallies have no end.
            val next = list.mapNotNull { m ->
                when (m.state) {
                    MarchState.OUTBOUND, MarchState.RETURNING -> m.departAt to m.arriveAt
                    MarchState.GATHERING -> m.gatherEndAt?.let { (m.gatherStartAt ?: m.arriveAt) to it }
                    else -> null
                }
            }.minByOrNull { it.second }
            val total = if (scouts) rules.balance.marches.maxScouts else heroes.count { it.unlocked }
            QueueInfo(list.size, maxOf(total, list.size), next?.first ?: 0, next?.second)
        }
    }
}
