package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.validate
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Rules of alliance territory (E-55 ff.). */
class OutpostRulesTest {
    private val balance = BalanceCodec.default
    private val rules = Rules(balance)
    private val home = balance.outposts.sites.associate { it.id to (it.x to it.y) }

    @Test
    fun nineSitesWithDifferentBonusesDoNotOverlap() {
        val sites = balance.outposts.sites
        assertEquals(9, sites.size)
        assertEquals(9, sites.map { it.bonus }.toSet().size, "jeder Außenposten hat einen eigenen Bonus")
        val fight = setOf(BonusKind.INFANTRY_ATK, BonusKind.VEHICLE_ATK, BonusKind.SHOOTER_ATK, BonusKind.INFANTRY_DEF, BonusKind.VEHICLE_DEF, BonusKind.SHOOTER_DEF)
        assertTrue(sites.none { s -> s.bonus.keys.any { it in fight } }, "kein Kampfbonus")
        sites.forEach { a ->
            sites.filter { it.id > a.id }.forEach { b ->
                val gap = hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble())
                assertTrue(gap > rules.outpostLevel(a).radius + rules.outpostLevel(b).radius, "${a.name} und ${b.name} überlappen")
            }
        }
    }

    @Test
    fun tileBelongsToTheOutpostWithinRadius() {
        val core = balance.outposts.sites.first { it.level == 3 }
        val r = rules.outpostLevel(core).radius.toInt()
        assertEquals(core.id, rules.outpostSiteAt(core.x, core.y, home)?.id)
        assertEquals(core.id, rules.outpostSiteAt(core.x + r, core.y, home)?.id)
        assertNull(rules.outpostSiteAt(core.x + r + 1, core.y, home))
        assertNull(rules.outpostSiteAt(core.x + r, core.y + r, home), "ein Kreis, kein Quadrat")
        // The circle follows the real position, which may differ from the planned one.
        assertEquals(core.id, rules.outpostSiteAt(core.x + r + 1, core.y, home + (core.id to (core.x + 1 to core.y)))?.id)
    }

    @Test
    fun threatRisesWithHordesUpToTheLimit() {
        val outer = balance.outposts.sites.first { it.level == 1 }
        assertEquals(1, rules.outpostThreat(outer, 0))
        assertEquals(4, rules.outpostThreat(outer, 3))
        assertEquals(15, rules.outpostThreat(outer, 50))
        assertEquals(5, rules.outpostThreat(balance.outposts.sites.first { it.level == 3 }, 0))
    }

    @Test
    fun validatorFindsBadOutposts() {
        assertEquals(emptyList(), balance.validate())
        val o = balance.outposts
        fun problems(changed: bayern.kickner.ruinborn.shared.balance.OutpostsBalance) = balance.copy(outposts = changed).validate()
        val first = o.sites.first()
        assertTrue(problems(o.copy(sites = o.sites + first.copy(id = 10, x = first.x + 3))).any { "überlappt" in it }, "Überlappung")
        assertTrue(problems(o.copy(sites = o.sites + first)).any { "doppelt" in it }, "doppelte Id")
        assertTrue(problems(o.copy(sites = o.sites.map { if (it.id == first.id) it.copy(level = 7) else it })).isNotEmpty(), "unbekannte Stufe")
        assertTrue(problems(o.copy(sites = o.sites.map { if (it.id == first.id) it.copy(x = 200) else it })).isNotEmpty(), "außerhalb der Karte")
        assertTrue(problems(o.copy(battleStartHour = 24)).isNotEmpty(), "Stunde")
        assertTrue(problems(o.copy(battleStartHour = 22, battleHours = 3)).isNotEmpty(), "Kampfzeit über Mitternacht")
        assertTrue(problems(o.copy(hordeDay = 8)).isNotEmpty(), "Wochentag")
        assertTrue(problems(o.copy(levels = o.levels.mapValues { it.value.copy(threat = 16) })).isNotEmpty(), "Bedrohung")
        assertTrue(problems(o.copy(maxGarrison = balance.rally.maxJoiners)).any { "maxGarrison" in it }, "ein siegreicher Sammelangriff passt nicht hinein")
        assertTrue(problems(o.copy(sites = o.sites.map { if (it.id == first.id) it.copy(bonus = mapOf(BonusKind.INFANTRY_ATK to 0.5)) else it })).any { "Kampf" in it }, "Kampfbonus")
    }
}
