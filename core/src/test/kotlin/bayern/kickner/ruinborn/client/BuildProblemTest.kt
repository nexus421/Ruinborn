package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.dialog.buildProblem
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.BuildingDto
import bayern.kickner.ruinborn.shared.dto.CosmeticsDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.Pos
import bayern.kickner.ruinborn.shared.dto.ResourceDto
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The reason shown on a disabled build button. Without loaded texts `tr` returns the key. */
class BuildProblemTest {
    private val rules = Rules(BalanceCodec.default)

    /** HQ 19, warehouse 15, everything else 18: the next HQ level costs more than the warehouse holds. */
    private fun player(amount: Long): PlayerState {
        val capacity = rules.storageCapacity(15, 0.0)
        return PlayerState(
            serverTime = 0, playerId = 1, name = "max",
            resources = Resource.entries.map { ResourceDto(it, amount, capacity, 0, 0) },
            buildings = Plot.entries.mapNotNull { p -> p.fixedType?.let { t -> BuildingDto(p, t, when (t) { BuildingType.HQ -> 19; BuildingType.WAREHOUSE -> 15; else -> 19 }) } },
            timers = emptyList(), research = emptyList(), troops = emptyList(), heroes = emptyList(), items = emptyList(), marches = emptyList(),
            base = Pos(1, 1), cosmetics = CosmeticsDto(emptyList(), Cosmetic.SKIN_DEFAULT, Cosmetic.FRAME_DEFAULT),
        )
    }

    private fun problem(amount: Long) = buildProblem(player(amount), rules, Plot.HQ, BuildingType.HQ, 20)

    @Test
    fun smallWarehouseIsNoObstacleWithEnoughFromChests() {
        assertEquals(tr("build.warehouseTooSmall"), problem(rules.storageCapacity(15, 0.0)), "voll, reicht aber nicht")
        assertNull(problem(1_000_000), "Kisten dürfen über das Lager hinaus füllen")
    }
}
