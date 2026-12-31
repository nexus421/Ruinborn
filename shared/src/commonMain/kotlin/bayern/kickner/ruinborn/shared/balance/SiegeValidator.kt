package bayern.kickner.ruinborn.shared.balance

import bayern.kickner.ruinborn.shared.siege.FIELD_H
import bayern.kickner.ruinborn.shared.siege.FIELD_W
import bayern.kickner.ruinborn.shared.siege.SiegeBoss
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeSpecial
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.SiegeZombie
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

private val everything = Json { encodeDefaults = true }

/** No number of the minigame may be negative, so all of them are checked at once. */
private fun JsonElement.negative(path: String): List<String> = when (this) {
    is JsonObject -> flatMap { (k, v) -> v.negative("$path.$k") }
    is JsonArray -> flatMapIndexed { i, v -> v.negative("$path[$i]") }
    is JsonPrimitive -> if (isString.not() && (doubleOrNull ?: 0.0) < 0) listOf("$path darf nicht negativ sein (ist $content)") else emptyList()
}

/** Problems in the numbers of the minigame, empty if it can be played with them. [maxHq] = highest level of the HQ. */
fun SiegeBalance.problems(maxHq: Int): List<String> {
    val p = everything.encodeToJsonElement(SiegeBalance.serializer(), this).negative("siege").toMutableList()
    fun pos(name: String, v: Number) { if (v.toDouble().isNaN() || v.toDouble() <= 0.0) p += "siege.$name muss > 0 sein (ist $v)" }
    fun share(name: String, v: Double) { if (v.isNaN() || v < 0.0 || v > 1.0) p += "siege.$name muss zwischen 0 und 1 liegen (ist $v)" }
    fun <K> complete(name: String, keys: Set<K>, all: Collection<K>) { all.filterNot { it in keys }.takeIf { it.isNotEmpty() }?.let { p += "siege.$name: fehlende Schlüssel $it" } }

    listOf("startMaxLevel" to startMaxLevel, "newTowerShare" to newTowerShare, "rangeEvery" to rangeEvery, "plots" to plots, "lives" to lives, "repairCost" to repairCost, "findEvery" to findEvery,
        "findChoices" to findChoices, "maxSpeed" to maxSpeed, "waveGapSec" to waveGapSec, "clearGapSec" to clearGapSec, "findGapSec" to findGapSec, "ownTowerWeight" to ownTowerWeight, "otherTowerWeight" to otherTowerWeight,
        "grenade.radius" to grenade.radius, "grenade.damage" to grenade.damage, "waves.hp" to waves.hp, "waves.count" to waves.count, "waves.spawnSec" to waves.spawnSec).forEach { (n, v) -> pos(n, v) }
    listOf("sellShare" to sellShare, "skipShare" to skipShare, "startShare" to startShare, "splashCore" to splashCore, "splashEdge" to splashEdge, "spread" to spread, "bossSlow" to bossSlow, "alarm.loss" to alarm.loss).forEach { (n, v) -> share(n, v) }

    complete("towers", towers.keys, SiegeTower.entries); complete("zombies", zombies.keys, SiegeZombie.entries); complete("bosses", bosses.keys, SiegeBoss.entries)
    complete("finds", finds.keys, SiegeFind.entries); complete("waves.specials", waves.specials.keys, SiegeSpecial.entries)
    if (towers.values.none { it.unlockHq == 1 }) p += "siege.towers: ab HQ 1 braucht es mindestens einen Turm"
    if (towers.values.map { it.unlockHq }.filter { it > 1 }.let { it.size != it.toSet().size || it.any { hq -> hq in extraPlotHq } }) p += "siege: jede HQ-Stufe darf nur eine Sache bringen"
    towers.forEach { (t, n) ->
        pos("towers.$t.cost", n.cost); pos("towers.$t.upgrade", n.upgrade); pos("towers.$t.range", n.range)
        if (n.damage > 0) pos("towers.$t.every", n.every)
        if (n.minRange >= n.range) p += "siege.towers.$t.minRange muss kleiner als range sein"
        n.against.forEach { (z, v) -> pos("towers.$t.against.$z", v) }
    }
    zombies.forEach { (z, n) -> pos("zombies.$z.hp", n.hp); pos("zombies.$z.speed", n.speed); pos("zombies.$z.leak", n.leak); pos("zombies.$z.scrap", n.scrap) }
    finds.forEach { (f, n) -> pos("finds.$f.max", n.max); pos("finds.$f.value", n.value); if (n.task != null) pos("finds.$f.target", n.target) }
    finds[SiegeFind.SCOPE]?.let { pos("finds.SCOPE.second", it.second) }

    if (maps.isEmpty()) p += "siege.maps darf nicht leer sein"
    (maps + alarm.map).forEach { m ->
        pos("maps.${m.name}.ease", m.ease)
        val lanes = runCatching { m.corners() }.getOrNull() ?: return@forEach Unit.also { p += "siege.maps.${m.name}: Straßen müssen so aussehen: \"1,-1 1,2 7,2\"" }
        if (lanes.isEmpty() || lanes.map { it.last() }.toSet().singleOrNull()?.second != FIELD_H) p += "siege.maps.${m.name}: alle Straßen müssen durch dasselbe Tor in Zeile $FIELD_H führen"
        lanes.forEach { lane ->
            if (lane.any { (x, y) -> x !in 0 until FIELD_W || y !in -1..FIELD_H } || lane.first().second != -1) p += "siege.maps.${m.name}: Straßen beginnen in Zeile -1 und bleiben im Feld"
            else if (lane.zipWithNext().any { (a, b) -> (a.first == b.first) == (a.second == b.second) }) p += "siege.maps.${m.name}: Straßen laufen nur waagrecht oder senkrecht"
        }
    }

    pos("alarm.fromHq", alarm.fromHq); pos("alarm.waves", alarm.waves); pos("alarm.hours", alarm.hours); pos("alarm.minLives", alarm.minLives)
    if (alarm.typicalWave.isEmpty() || (alarm.typicalWave.keys.maxOrNull() ?: 0) < maxHq) p += "siege.alarm.typicalWave muss bis HQ $maxHq reichen"
    if (alarm.list.isEmpty()) p += "siege.alarm.list darf nicht leer sein"
    alarm.list.forEachIndexed { i, a ->
        val strengths = runCatching { a.strengths() }.getOrDefault(emptyList())
        if (strengths.size != maxHq - alarm.fromHq + 1 || strengths.any { it <= 0 }) p += "siege.alarm.list[$i].strength braucht eine Zahl über 0 für jede HQ-Stufe von ${alarm.fromHq} bis $maxHq"
    }
    return p
}
