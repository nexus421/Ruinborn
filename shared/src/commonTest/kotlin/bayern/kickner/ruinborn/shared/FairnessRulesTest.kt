package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.balance.ShopOffer
import bayern.kickner.ruinborn.shared.balance.validate
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Rules of the fairness package (E-36 to E-42). */
class FairnessRulesTest {
    private val balance = BalanceCodec.default
    private val rules = Rules(balance)

    @Test
    fun levelGapOnlyBelowHq15() {
        assertFalse(rules.levelGapBlocks(actorHq = 14, targetHq = 9))
        assertTrue(rules.levelGapBlocks(actorHq = 15, targetHq = 9))
        assertFalse(rules.levelGapBlocks(actorHq = 30, targetHq = 15))
        assertTrue(rules.levelGapBlocks(actorHq = 3, targetHq = 9))
        assertFalse(rules.levelGapBlocks(actorHq = 4, targetHq = 9))
        assertFalse(rules.levelGapBlocks(actorHq = 15, targetHq = 100))
    }

    @Test
    fun donationCostGrowsWithLevel() {
        assertEquals(Cost(food = 750), rules.donationCost(AllianceTech.GATHER, 0))
        assertEquals(Cost(food = 1125), rules.donationCost(AllianceTech.GATHER, 1))
        assertEquals(Cost(wood = 375, steel = 375), rules.donationCost(AllianceTech.DEFENSE, 0))
        assertEquals(Cost(food = 500, wood = 500), rules.donationCost(AllianceTech.MEMBERS, 0))
    }

    @Test
    fun allianceBonusesAndMembers() {
        val b = Bonuses.alliance(balance, mapOf(AllianceTech.GATHER to 5, AllianceTech.ATTACK to 2, AllianceTech.PRODUCTION to 1))
        assertEquals(0.15, b[BonusKind.GATHER_SPEED], 1e-9)
        assertEquals(0.02, b[BonusKind.VEHICLE_ATK], 1e-9)
        assertEquals(0.02, b[BonusKind.PROD_STEEL], 1e-9)
        assertEquals(0.0, b[BonusKind.INFANTRY_DEF], 1e-9)
        assertEquals(5, rules.allianceMemberLimit(0))
        assertEquals(10, rules.allianceMemberLimit(5))
    }

    @Test
    fun maxingEverythingTakesAboutTwoMonthsForFiveMembers() {
        val total = balance.allianceTech.categories.values.sumOf { it.donationsPerLevel.sum() }
        val days = total / (5.0 * balance.allianceTech.donationsPerDay)
        assertTrue(days in 50.0..70.0, "days=$days")
    }

    @Test
    fun newShieldsAndStartValues() {
        assertEquals(listOf(1.0, 8.0, 24.0, 72.0, 168.0), ItemId.entries.filter { it.isShield }.map { balance.items.shields.getValue(it) })
        assertEquals(168.0, balance.protection.newbieHours)
        assertEquals(10, balance.protection.newbieEndsAtHq)
    }

    @Test
    fun validatorRejectsBrokenFairnessValues() {
        assertTrue(balance.validate().isEmpty())
        assertTrue(balance.copy(shop = listOf(ShopOffer(ItemId.SHIELD_3D, 0))).validate().isNotEmpty())
        val tech = balance.allianceTech
        val gather = tech.categories.getValue(AllianceTech.GATHER)
        val broken = tech.copy(categories = tech.categories + (AllianceTech.GATHER to gather.copy(donationsPerLevel = listOf(1, 2))))
        assertTrue(balance.copy(allianceTech = broken).validate().isNotEmpty())
    }
}
