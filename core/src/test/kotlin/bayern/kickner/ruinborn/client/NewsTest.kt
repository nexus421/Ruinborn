package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.dialog.inviteText
import bayern.kickner.ruinborn.client.dialog.relocateProblem
import bayern.kickner.ruinborn.client.ui.Protection
import bayern.kickner.ruinborn.client.ui.QueueInfo
import bayern.kickner.ruinborn.client.ui.QueueKind
import bayern.kickner.ruinborn.client.ui.SeenItems
import bayern.kickner.ruinborn.client.ui.claimable
import bayern.kickner.ruinborn.client.ui.protection
import bayern.kickner.ruinborn.client.ui.queue
import bayern.kickner.ruinborn.client.ui.researchWaits
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.AchievementDto
import bayern.kickner.ruinborn.shared.dto.DailyDto
import bayern.kickner.ruinborn.shared.dto.LimitsDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.ResearchDto
import bayern.kickner.ruinborn.shared.dto.TroopDto
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.DailyTask
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.dto.ItemCount
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the app shows as new, free, protected or possible. Without loaded texts `tr` returns the key. */
class NewsTest {
    private val rules = Rules(BalanceCodec.default)

    private class MemoryStore : KeyValueStore {
        val values = mutableMapOf<String, String>()
        override fun get(key: String) = values[key]
        override fun put(key: String, value: String?) {
            if (value == null) values -= key else values[key] = value
        }
    }

    // ---------------------------------------------------------------- Badges

    @Test
    fun onlyFinishedAndUnclaimedTasksCount() {
        val p = testPlayer().copy(
            daily = listOf(DailyDto(DailyTask.entries[0], 5, 5, false), DailyDto(DailyTask.entries[1], 5, 5, true), DailyDto(DailyTask.entries[2], 4, 5, false)),
            achievements = listOf(
                AchievementDto(AchievementId.entries[0], 1, 1, completed = true, claimed = false),
                AchievementDto(AchievementId.entries[1], 1, 1, completed = true, claimed = true),
                AchievementDto(AchievementId.entries[2], 0, 1, completed = false, claimed = false),
            ),
        )
        assertEquals(2, p.claimable())
        assertEquals(0, testPlayer().claimable())
    }

    @Test
    fun researchWaitsOnlyWhenItCouldStartNow() {
        val open = testPlayer(stock = 1_000_000).copy(research = Tech.entries.map { ResearchDto(it, 0) })
        assertTrue(open.researchWaits(rules))
        assertFalse(open.copy(timers = listOf(testTimer(TimerKind.RESEARCH, 5))).researchWaits(rules), "Labor arbeitet")
        assertFalse(open.without(BuildingType.LAB).researchWaits(rules), "kein Labor")
        assertFalse(testPlayer(stock = 10).copy(research = open.research).researchWaits(rules), "zu wenig Ressourcen")
        assertFalse(open.copy(research = Tech.entries.map { ResearchDto(it, rules.balance.research.maxLevel) }).researchWaits(rules), "alles erforscht")
    }

    @Test
    fun newItemsCountUntilTheInventoryWasOpened() {
        val seen = SeenItems(MemoryStore())
        val a = testPlayer(items = listOf(ItemCount(ItemId.SPEED_5M, 2)))
        assertEquals(0, seen.new(a), "beim ersten Start ist nichts neu")
        val b = a.copy(items = listOf(ItemCount(ItemId.SPEED_5M, 3), ItemCount(ItemId.RELOCATE, 1)))
        assertEquals(2, seen.new(b))
        assertEquals(2, seen.new(b), "Fragen allein ändert nichts")
        seen.markSeen(b)
        assertEquals(0, seen.new(b))
    }

    @Test
    fun usedItemsCountAsNewWhenTheyComeBack() {
        val seen = SeenItems(MemoryStore())
        fun shields(n: Int) = testPlayer(items = if (n > 0) listOf(ItemCount(ItemId.SHIELD_8H, n)) else emptyList())
        seen.markSeen(shields(1))
        assertEquals(0, seen.new(shields(0)))
        assertEquals(1, seen.new(shields(1)))
    }

    @Test
    fun everyAccountHasItsOwnMemoryAndBrokenEntriesDoNoHarm() {
        val store = MemoryStore()
        val seen = SeenItems(store)
        val one = testPlayer(items = listOf(ItemCount(ItemId.SPEED_5M, 1)))
        seen.markSeen(one)
        assertEquals(0, seen.new(one.copy(playerId = 2, items = listOf(ItemCount(ItemId.SPEED_5M, 9)))))
        store.values.keys.toList().forEach { store.values[it] = "UNKNOWN:3,SPEED_5M:x,,:" }
        assertEquals(1, seen.new(one))
    }

    // ---------------------------------------------------------------- Queues

    @Test
    fun buildQueueShowsTheNextFinishedOrder() {
        val p = testPlayer().copy(limits = LimitsDto(buildQueues = 3), timers = listOf(testTimer(TimerKind.BUILD, 900, 100), testTimer(TimerKind.BUILD, 500, 50), testTimer(TimerKind.TRAIN, 10)))
        assertEquals(QueueInfo(2, 3, 50, 500), p.queue(QueueKind.BUILD, rules))
        assertTrue(p.queue(QueueKind.BUILD, rules).free)
        assertFalse(p.copy(limits = LimitsDto(buildQueues = 2)).queue(QueueKind.BUILD, rules).free)
        assertEquals(2, p.copy(limits = LimitsDto(buildQueues = 1)).queue(QueueKind.BUILD, rules).total, "nie mehr belegt als vorhanden")
    }

    @Test
    fun healingIsAPlaceOnlyWhileSomeoneIsWounded() {
        val trainers = BuildingType.entries.count { it.trains != null }
        assertEquals(QueueInfo(0, trainers), testPlayer().queue(QueueKind.TROOPS, rules))
        val wounded = testPlayer().copy(troops = listOf(TroopDto(UnitType.INFANTRY, 1, 0, 5)))
        assertEquals(trainers + 1, wounded.queue(QueueKind.TROOPS, rules).total)
        val healing = testPlayer().copy(timers = listOf(testTimer(TimerKind.HEAL, 70)))
        assertEquals(QueueInfo(1, trainers + 1, 0, 70), healing.queue(QueueKind.TROOPS, rules))
        assertEquals(trainers - 1, testPlayer().without(BuildingType.FACTORY).queue(QueueKind.TROOPS, rules).total)
    }

    @Test
    fun withoutALaboratoryThereIsNoResearchQueue() {
        assertEquals(QueueInfo(0, 1), testPlayer().queue(QueueKind.RESEARCH, rules))
        val none = testPlayer().without(BuildingType.LAB).queue(QueueKind.RESEARCH, rules)
        assertEquals(0, none.total)
        assertFalse(none.free)
    }

    @Test
    fun everyUnlockedHeroIsOneMarchAndScoutsCountOnTheirOwn() {
        val p = testPlayer().copy(
            heroes = listOf(testHero(HeroId.RHEA), testHero(HeroId.VIKTOR), testHero(HeroId.KAYA, unlocked = false)),
            marches = listOf(
                testMarch(1, MarchKind.GATHER, MarchState.GATHERING, 0, 10), testMarch(2, MarchKind.ATTACK, MarchState.RETURNING, 20, 80), testMarch(3, MarchKind.SCOUT, MarchState.OUTBOUND, 5, 60),
            ),
        )
        assertEquals(QueueInfo(2, 2, 20, 80), p.queue(QueueKind.MARCHES, rules), "Ohne bekanntes Ende kein Countdown")
        val gathering = p.copy(marches = listOf(testMarch(1, MarchKind.GATHER, MarchState.GATHERING, 0, 10).copy(gatherStartAt = 10, gatherEndAt = 70)) + p.marches.drop(1))
        assertEquals(QueueInfo(2, 2, 10, 70), gathering.queue(QueueKind.MARCHES, rules), "Das Sammeln endet vor dem Rückweg des anderen Marschs")
        val garrison = p.copy(marches = listOf(testMarch(1, MarchKind.GARRISON, MarchState.STATIONED, 0, 10)))
        assertEquals(QueueInfo(1, 2), garrison.queue(QueueKind.MARCHES, rules))
        assertEquals(QueueInfo(1, rules.balance.marches.maxScouts, 5, 60), p.queue(QueueKind.SCOUTS, rules))
    }

    // ---------------------------------------------------------------- Protection and relocation

    @Test
    fun theLongestProtectionIsShown() {
        val p = testPlayer().copy(protectionUntil = 100, shieldUntil = 300, offlineUntil = 200)
        assertEquals(Protection.SHIELD to 300L, p.protection(50))
        assertEquals(Protection.NEWBIE to 400L, p.copy(protectionUntil = 400).protection(50))
        assertEquals(Protection.OFFLINE to 200L, p.copy(shieldUntil = 0).protection(150))
        assertNull(p.protection(300), "endet genau in diesem Moment")
        assertNull(testPlayer().protection(0))
    }

    private fun relocate(p: PlayerState, zone: Int = 1, foreign: Boolean = false, now: Long = 0) = relocateProblem(p, rules, zone, foreign, now)

    @Test
    fun relocationNamesTheReasonThatStopsIt() {
        val zones = rules.balance.relocation.minHqByZone
        val p = testPlayer(hq = zones.getValue(3), items = listOf(ItemCount(ItemId.RELOCATE, 1)))
        for (zone in 1..3) assertNull(relocate(p, zone), "Zone $zone")
        assertEquals(tr("tile.relocateForeign"), relocate(p, foreign = true))
        assertEquals(tr("tile.relocateNeedHq", zones.getValue(3)), relocate(testPlayer(hq = zones.getValue(3) - 1, items = p.items), 3))
        assertEquals(tr("tile.relocateNoVoucher"), relocate(p.copy(items = emptyList())))
        assertEquals(tr("tile.relocateNoVoucher"), relocate(p.copy(items = listOf(ItemCount(ItemId.RELOCATE, 0)))))
        val attacked = p.copy(relocationLockedUntil = 1_000)
        assertEquals(tr("tile.relocateLocked", "00:01"), relocate(attacked, now = 999))
        assertNull(relocate(attacked, now = 1_000))
    }

    @Test
    fun onlyAStationedGarrisonMayStayOutDuringARelocation() {
        val p = testPlayer(items = listOf(ItemCount(ItemId.RELOCATE, 1)))
        fun with(kind: MarchKind, state: MarchState) = relocate(p.copy(marches = listOf(testMarch(1, kind, state))))
        assertNull(with(MarchKind.GARRISON, MarchState.STATIONED))
        assertEquals(tr("tile.relocateMarches"), with(MarchKind.GARRISON, MarchState.OUTBOUND))
        assertEquals(tr("tile.relocateMarches"), with(MarchKind.REINFORCE, MarchState.STATIONED))
        assertEquals(tr("tile.relocateMarches"), with(MarchKind.GATHER, MarchState.GATHERING))
    }

    @Test
    fun invitationsNameTheAppOnlyIfThereIsOne() {
        assertEquals(tr("admin.shareText", "https://example.org", "ABCD"), inviteText("https://example.org", "ABCD", null))
        assertEquals(tr("admin.shareText", "https://example.org", "ABCD") + "\n" + tr("admin.shareApp", "https://example.org/app"), inviteText("https://example.org", "ABCD", "https://example.org/app"))
    }
}
