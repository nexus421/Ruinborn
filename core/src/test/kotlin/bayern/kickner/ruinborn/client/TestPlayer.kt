package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.shared.dto.BuildingDto
import bayern.kickner.ruinborn.shared.dto.CosmeticsDto
import bayern.kickner.ruinborn.shared.dto.HeroDto
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.Pos
import bayern.kickner.ruinborn.shared.dto.ResourceDto
import bayern.kickner.ruinborn.shared.dto.TimerDto
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.dto.ItemCount
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.TroopCount

/** A player whose fixed buildings all have [hq] as level. [stock] of every resource. Everything else through `copy`. */
fun testPlayer(hq: Int = 10, stock: Long = 0, items: List<ItemCount> = emptyList()) = PlayerState(
    serverTime = 0, playerId = 1, name = "max",
    resources = Resource.entries.map { ResourceDto(it, stock, stock, 0, 0) },
    buildings = Plot.entries.mapNotNull { p -> p.fixedType?.let { BuildingDto(p, it, hq) } },
    timers = emptyList(), research = emptyList(), troops = emptyList(), heroes = emptyList(), items = items, marches = emptyList(),
    base = Pos(1, 1), cosmetics = CosmeticsDto(emptyList(), Cosmetic.SKIN_DEFAULT, Cosmetic.FRAME_DEFAULT),
)

fun PlayerState.without(type: BuildingType) = copy(buildings = buildings.filter { it.type != type })

fun testTimer(kind: TimerKind, endsAt: Long, startedAt: Long = 0, plot: Plot? = null, type: BuildingType? = null) =
    TimerDto(endsAt, kind, "", startedAt, endsAt, endsAt - startedAt, plot = plot, buildingType = type)

fun testHero(id: HeroId, unlocked: Boolean = true) = HeroDto(id, 1, 0, 100, unlocked = unlocked)

fun testMarch(id: Long, kind: MarchKind, state: MarchState, departAt: Long = 0, arriveAt: Long = 100, troops: List<TroopCount>? = null) =
    MarchDto(id, 1, kind, state, 0, 0, 10, 4, departAt, arriveAt, troops?.sumOf { it.count } ?: 1, troops = troops)
