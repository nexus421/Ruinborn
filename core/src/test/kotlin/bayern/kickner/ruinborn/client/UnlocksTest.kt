package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.render.gfx.BaseSprite
import bayern.kickner.ruinborn.client.render.gfx.BuildingSprite
import bayern.kickner.ruinborn.client.ui.Unlock
import bayern.kickner.ruinborn.client.ui.unlocksAt
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The guide "what comes when" must tell everything the rules unlock, and nothing twice. */
class UnlocksTest {
    private val rules = Rules(BalanceCodec.default)
    private val all = (1..100).associateWith { rules.unlocksAt(it) }
    private inline fun <reified U : Unlock> levels() = all.flatMap { (hq, list) -> list.filterIsInstance<U>().map { hq to it } }

    @Test
    fun theStartBringsNothingNew() = assertEquals(emptyList(), all.getValue(1))

    @Test
    fun everyHeroExceptTheFirstIsAnnouncedWithItsMarch() {
        assertEquals(
            listOf(4 to HeroId.VIKTOR, 15 to HeroId.KAYA, 35 to HeroId.BROCK, 50 to HeroId.NOVA, 75 to HeroId.HERMES, 100 to HeroId.ZEUS),
            levels<Unlock.Hero>().map { (hq, u) -> hq to u.hero },
        )
        assertEquals((2..HeroId.entries.size).toList(), levels<Unlock.Hero>().map { it.second.marches })
    }

    @Test
    fun theBaseChangesInSevenSteps() {
        assertEquals((2..8).toList(), levels<Unlock.Stage>().map { it.second.stage })
        assertEquals(listOf(5, 10, 20, 35, 50, 75, 100), levels<Unlock.Stage>().map { it.first })
        // The base looks the same from inside and on the map.
        assertEquals(BaseSprite.HQ.looks.map { it.level }, BuildingSprite.MAPBASE.looks.map { it.level })
    }

    @Test
    fun announcedValuesAreThoseOfTheRules() {
        levels<Unlock.BuildQueue>().forEach { (hq, u) ->
            assertEquals(rules.buildQueues(hq), u.queues)
            assertEquals(rules.buildQueues(hq - 1) + 1, u.queues)
        }
        levels<Unlock.Tier>().forEach { (hq, u) -> assertEquals(hq, rules.tierUnlockLevel(u.tier)) }
        levels<Unlock.Zone>().forEach { (hq, u) -> assertEquals(hq, rules.balance.relocation.minHqByZone[u.zone]) }
        assertEquals(rules.balance.tiers.unlockLevels.size - 1, levels<Unlock.Tier>().size)
        assertEquals(rules.balance.resourcePlots.size, levels<Unlock.Plots>().last().second.count)
        val later = BuildingType.entries.filter { rules.building(it).unlockHq > 1 }.toSet()
        assertEquals(later, levels<Unlock.Building>().map { it.second.type }.toSet())
        assertEquals(1, levels<Unlock.ProtectionEnds>().size)
        assertEquals(1, levels<Unlock.OpenForAll>().size)
        assertEquals(1, levels<Unlock.FoundAlliance>().size)
    }

    /** Buildings change now and then, military ones with every new tier. */
    @Test
    fun trainingBuildingsLookNewWithEveryTier() {
        for (b in listOf(BaseSprite.BARRACKS, BaseSprite.FACTORY, BaseSprite.RANGE)) assertEquals(rules.balance.tiers.unlockLevels, b.looks.map { it.level }, b.name)
        BaseSprite.entries.forEach { b ->
            assertEquals(1, b.looks.first().level, b.name)
            assertTrue(b.looks.zipWithNext().all { (a, c) -> a.level < c.level }, b.name)
        }
    }
}
