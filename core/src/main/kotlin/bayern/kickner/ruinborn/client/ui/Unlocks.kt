package bayern.kickner.ruinborn.client.ui

import bayern.kickner.ruinborn.client.render.SpriteMap
import bayern.kickner.ruinborn.client.render.gfx.BuildingSprite
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.rules.Rules

/** Something new at an HQ level. Everything comes from the balance values, so the guide can never be out of date (E-69). */
sealed class Unlock {
    /** The base looks different, [stage] counts from 1. */
    data class Stage(val stage: Int) : Unlock()

    /** One more hero is also one more march: [marches] at the same time. */
    data class Hero(val hero: HeroId, val marches: Int) : Unlock()
    data class BuildQueue(val queues: Int) : Unlock()
    data class Building(val type: BuildingType) : Unlock()
    data class Zone(val zone: Int) : Unlock()
    data class Tier(val tier: Int) : Unlock()

    /** Number of resource plots from now on. */
    data class Plots(val count: Int) : Unlock()
    data object FoundAlliance : Unlock()

    /** A new tower for the minigame. Its higher levels are not listed, otherwise every level would have a line. */
    data class SiegeTower(val tower: bayern.kickner.ruinborn.shared.siege.SiegeTower) : Unlock()
    data object EmergencyRecall : Unlock()
    data object Blitz : Unlock()
    data object ProtectionEnds : Unlock()
    data object OpenForAll : Unlock()
}

/** Everything that starts at exactly this HQ level, most important first. Level 1 is the start of the game, nothing is new there. */
fun Rules.unlocksAt(hq: Int): List<Unlock> = if (hq <= 1) emptyList() else buildList {
    val stage = BuildingSprite.MAPBASE.looks.indexOfFirst { it.level == hq }
    if (stage > 0) add(Unlock.Stage(stage + 1))
    val heroes = balance.heroes.heroes
    HeroId.entries.filter { heroes[it]?.unlockHq == hq }.forEach { h -> add(Unlock.Hero(h, heroes.values.count { it.unlockHq <= hq })) }
    if (hq in balance.timers.extraBuildQueueHq) add(Unlock.BuildQueue(buildQueues(hq)))
    BuildingType.entries.filter { building(it).unlockHq == hq }.forEach { add(Unlock.Building(it)) }
    balance.relocation.minHqByZone.filterValues { it == hq }.keys.forEach { add(Unlock.Zone(it)) }
    if (hq == balance.alliance.foundMinHq) add(Unlock.FoundAlliance)
    balance.tiers.unlockLevels.indexOf(hq).takeIf { it >= 0 }?.let { add(Unlock.Tier(it + 1)) }
    if (balance.resourcePlots.values.any { it == hq }) add(Unlock.Plots(balance.resourcePlots.values.count { it <= hq }))
    if (hq == balance.marches.emergencyRecall.unlockHq) add(Unlock.EmergencyRecall)
    if (hq == balance.marches.blitz.unlockHq) add(Unlock.Blitz)
    bayern.kickner.ruinborn.shared.siege.SiegeTower.entries.filter { balance.siege.towers.getValue(it).unlockHq == hq }.forEach { add(Unlock.SiegeTower(it)) }
    if (hq == balance.protection.newbieEndsAtHq) add(Unlock.ProtectionEnds)
    if (hq == balance.protection.levelGap.openFromHq) add(Unlock.OpenForAll)
}

fun Unlock.icon(): IconSprite = when (this) {
    is Unlock.Stage -> IconSprite.STAR
    is Unlock.Hero -> SpriteMap.hero(hero)
    is Unlock.BuildQueue -> IconSprite.CLOCK
    is Unlock.Building -> SpriteMap.buildingIcon(type)
    is Unlock.Zone -> IconSprite.MAP
    is Unlock.Tier -> IconSprite.TROOPS
    is Unlock.Plots -> IconSprite.FOOD
    Unlock.FoundAlliance -> IconSprite.ALLIANCE
    is Unlock.SiegeTower -> IconSprite.SKULL
    Unlock.EmergencyRecall -> IconSprite.SIREN
    Unlock.Blitz -> IconSprite.SWORD
    Unlock.ProtectionEnds, Unlock.OpenForAll -> IconSprite.SHIELD
}

fun stageName(stage: Int): String = tr("stage.$stage")

/** Short name, several of them stand in one line of the guide. */
fun Unlock.title(): String = when (this) {
    is Unlock.Stage -> tr("unlock.stage", stageName(stage))
    is Unlock.Hero -> tr("unlock.hero", hero.label())
    is Unlock.BuildQueue -> tr("unlock.queue", queues)
    is Unlock.Building -> type.label()
    is Unlock.Zone -> tr("unlock.zone", zone)
    is Unlock.Tier -> tr("unlock.tier", tier)
    is Unlock.Plots -> tr("unlock.plots", count)
    Unlock.FoundAlliance -> tr("unlock.alliance")
    is Unlock.SiegeTower -> tr("unlock.siegeTower", tower.label())
    Unlock.EmergencyRecall -> tr("recall.title")
    Unlock.Blitz -> tr("blitz.title")
    Unlock.ProtectionEnds -> tr("unlock.protection")
    Unlock.OpenForAll -> tr("unlock.open")
}

/** What it means for the player. */
fun Unlock.text(): String = when (this) {
    is Unlock.Stage -> tr("unlock.stage.text")
    is Unlock.Hero -> tr("unlock.hero.text", marches)
    is Unlock.BuildQueue -> tr("unlock.queue.text", queues)
    is Unlock.Building -> tr("desc.${type.name}")
    is Unlock.Zone -> tr("unlock.zone.text")
    is Unlock.Tier -> tr("unlock.tier.text")
    is Unlock.Plots -> tr("unlock.plots.text")
    Unlock.FoundAlliance -> tr("unlock.alliance.text")
    is Unlock.SiegeTower -> tr("unlock.siegeTower.text")
    Unlock.EmergencyRecall -> tr("unlock.recall.text")
    Unlock.Blitz -> tr("unlock.blitz.text")
    Unlock.ProtectionEnds -> tr("unlock.protection.text")
    Unlock.OpenForAll -> tr("unlock.open.text")
}
