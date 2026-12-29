package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.RankingGroup
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.state.MapData
import bayern.kickner.ruinborn.client.testPlayer
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.AchievementDto
import bayern.kickner.ruinborn.shared.dto.AdminDto
import bayern.kickner.ruinborn.shared.dto.AdminPlayerDto
import bayern.kickner.ruinborn.shared.dto.AllianceDetailDto
import bayern.kickner.ruinborn.shared.dto.AllianceMemberDto
import bayern.kickner.ruinborn.shared.dto.AllianceRef
import bayern.kickner.ruinborn.shared.dto.AllianceRequestDto
import bayern.kickner.ruinborn.shared.dto.AllianceSummaryDto
import bayern.kickner.ruinborn.shared.dto.AllianceTechDto
import bayern.kickner.ruinborn.shared.dto.BattleParticipant
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.BossDto
import bayern.kickner.ruinborn.shared.dto.BuildingDto
import bayern.kickner.ruinborn.shared.dto.ChatMessageDto
import bayern.kickner.ruinborn.shared.dto.ChatReportDto
import bayern.kickner.ruinborn.shared.dto.CosmeticsDto
import bayern.kickner.ruinborn.shared.dto.DailyDto
import bayern.kickner.ruinborn.shared.dto.GatherReport
import bayern.kickner.ruinborn.shared.dto.GiftDto
import bayern.kickner.ruinborn.shared.dto.HelpRequestDto
import bayern.kickner.ruinborn.shared.dto.HeroDto
import bayern.kickner.ruinborn.shared.dto.IncomingDto
import bayern.kickner.ruinborn.shared.dto.InviteDto
import bayern.kickner.ruinborn.shared.dto.ItemCount
import bayern.kickner.ruinborn.shared.dto.LimitsDto
import bayern.kickner.ruinborn.shared.dto.MapObjectDto
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.OutpostDto
import bayern.kickner.ruinborn.shared.dto.OutpostsDto
import bayern.kickner.ruinborn.shared.dto.PlayerProfileDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.Pos
import bayern.kickner.ruinborn.shared.dto.RallyDto
import bayern.kickner.ruinborn.shared.dto.RallyParticipantDto
import bayern.kickner.ruinborn.shared.dto.RankingDto
import bayern.kickner.ruinborn.shared.dto.RankingEntryDto
import bayern.kickner.ruinborn.shared.dto.ReportDto
import bayern.kickner.ruinborn.shared.dto.ResourceDto
import bayern.kickner.ruinborn.shared.dto.RulesDto
import bayern.kickner.ruinborn.shared.dto.ScoutReport
import bayern.kickner.ruinborn.shared.dto.ScoutResource
import bayern.kickner.ruinborn.shared.dto.StackReport
import bayern.kickner.ruinborn.shared.dto.StatDto
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.dto.TimerDto
import bayern.kickner.ruinborn.shared.dto.TroopDto
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.DailyTask
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.RallyState
import bayern.kickner.ruinborn.shared.model.ReportKind
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Role
import bayern.kickner.ruinborn.shared.model.Stat
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Rules
import bayern.kickner.ruinborn.shared.world.Tile
import bayern.kickner.ruinborn.shared.world.WorldPlace
import bayern.kickner.ruinborn.shared.world.WorldPlan
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer

/** What the app shows and what the server answers. The tests change single things with [with]. */
class World(val state: GameState, internal val answers: Map<String, String>) {
    val player: PlayerState get() = state.player!!

    fun with(change: (PlayerState) -> PlayerState): World = change(player).let { p -> World(state.copy(player = p), answers) }

    /** Reads get their data, commands the unchanged game state. */
    fun answer(s: Sent): String? = answers[s.path] ?: if (s.method != "GET" && NO_STATE.none { s.path.startsWith(it) }) ApiJson.encodeToString(PlayerState.serializer(), player) else null

    private companion object {
        /** The answer to these is no game state. Without one the app only shows an error. */
        val NO_STATE = listOf("/api/auth", "/api/admin", "/api/chat", "/api/reports")
    }
}

val RULES = Rules(BalanceCodec.default)

private const val HOUR = 3_600_000L
private val NOW = System.currentTimeMillis()

// Players and tiles of both worlds
const val ME = 1L
const val ALLY = 2L
const val ENEMY = 3L
const val OFFICER = 4L
/** At the edge of the map, where everybody may move. */
val FREE_TILE = 5 to 6
val ZOMBIES = 41 to 41
val NEST = 42 to 41
val FIELD = 43 to 41
val ALLY_BASE = 44 to 41
val ENEMY_BASE = 45 to 41
val OWN_OUTPOST = 26 to 50
val HORDE_OUTPOST = 74 to 50

/** Ground of the painted map: a road, a ruined house of the city and a special place. */
val ROAD_TILE = tile { x, y -> WorldPlan.at(x, y) == Tile.ROAD }
val HOUSE_TILE = tile { x, y -> WorldPlan.at(x, y) == Tile.HOUSE && RULES.zoneOf(x, y) == 3 }
val PLACE_TILE = WorldPlace.CAMP_SITE.let { it.x to it.y }

private fun tile(wanted: (Int, Int) -> Boolean) = (0 until WorldPlan.size).flatMap { x -> (0 until WorldPlan.size).map { y -> x to y } }.first { (x, y) -> wanted(x, y) }

/** Building a farm on R1 and training infantry, running for another hour. */
const val BUILD_TIMER = 71L
const val TRAIN_TIMER = 72L
const val GATHER_MARCH = 81L

/** Someone else in the list of the administration. */
val ADMIN_PLAYER = AdminPlayerDto(ALLY, "Kim", Role.PLAYER, 10, 120_000, "FLK", NOW, NOW)

/** Where [withBoss] puts the boss. */
val BOSS = 46 to 41

/** This world with the boss: 704 of 1,100 parts of it are left. With [here] = false it is only announced. */
fun World.withBoss(here: Boolean = true, units: Int = 1_100, tier: Int = 1): World {
    val s = RULES.unitStats(UnitType.VEHICLE, tier)
    val left = (units * 0.64).toInt()
    val power = RULES.power(listOf(TroopCount(UnitType.VEHICLE, tier, units)))
    val boss = BossDto(NOW - 22 * 60_000, NOW + 38 * 60_000 + 30_000, BOSS.first, BOSS.second, 8, left, units, s.atk, s.def, s.hp, power, rewardLevel = 20)
    val later = BossDto(NOW + 5 * HOUR, NOW + 6 * HOUR, BOSS.first, BOSS.second)
    val objects = if (here) state.map.objects + (8L to MapObjectDto(8, MapObjectKind.BOSS, BOSS.first, BOSS.second, 20, amount = left.toLong())) else state.map.objects
    return World(state.copy(player = player.copy(boss = if (here) boss else later), map = state.map.copy(objects = objects)), answers)
}

/** This world with a march of [owner] on the [FIELD], whose base has HQ [hq]. */
fun World.contested(owner: Long = ENEMY, alliance: Long? = 6, hq: Int = 10): World {
    val march = MarchDto(95, owner, MarchKind.GATHER, MarchState.GATHERING, 45, 41, FIELD.first, FIELD.second, 0, 0, 400, playerName = "Kim", allianceId = alliance)
    val objects = state.map.objects.mapValues { (_, o) ->
        if (o.x to o.y == FIELD) o.copy(occupiedByMarchId = 95) else if (o.playerId == owner) o.copy(hq = hq) else o
    }
    return World(state.copy(map = state.map.copy(objects = objects, marches = state.map.marches + (95L to march))), emptyMap())
}

/** An account after a few days: everything is unlocked that has a button. */
val normalWorld: World by lazy { world(hq = 10, stock = 5_000_000, troops = 50, items = 9, name = "max", other = "Kim", alliance = "Falken", tag = "FLK", power = 120_000) }

/** The biggest numbers and the longest names the game allows. */
val hugeWorld: World by lazy {
    val top = RULES.balance.buildings.getValue(BuildingType.HQ).maxLevel
    world(hq = top, stock = RULES.storageCapacity(top, 2.0), troops = 999_999, items = 9_999, name = "W".repeat(16), other = "M".repeat(16), alliance = "W".repeat(20), tag = "WWW", power = 9_999_999_999)
}

/** Leads an alliance without any other member. */
val lonelyLeader: World by lazy { world(hq = 10, stock = 5_000_000, troops = 50, items = 9, name = "max", other = "Kim", alliance = "Falken", tag = "FLK", power = 120_000, members = false) }

/** A new account without anything. */
val emptyWorld: World by lazy {
    val p = testPlayer(hq = 1).copy(buildings = listOf(BuildingDto(Plot.HQ, BuildingType.HQ, 1)), base = Pos(40, 41))
    World(GameState(loggedIn = true, connected = true, player = p, balance = BalanceCodec.default, rules = RULES), emptyMap())
}

@Suppress("LongParameterList", "LongMethod")
private fun world(hq: Int, stock: Long, troops: Int, items: Int, name: String, other: String, alliance: String, tag: String, power: Long, members: Boolean = true): World {
    val tiers = if (hq > 10) 1..RULES.balance.tiers.maxTier else 1..1
    val stacks = tiers.flatMap { t -> UnitType.entries.map { TroopCount(it, t, troops) } }
    val outbound = MarchDto(82, ME, MarchKind.ATTACK, MarchState.OUTBOUND, 40, 41, 41, 41, NOW, NOW + HOUR, stacks.sumOf { it.count }, HeroId.ZEUS, name, troops = stacks)
    val gathering = MarchDto(
        GATHER_MARCH, ME, MarchKind.GATHER, MarchState.GATHERING, 40, 41, 47, 41, NOW - HOUR, NOW, troops, HeroId.HERMES, name, troops = stacks.take(1),
        cargo = Cost(stock, stock, stock), gatherEndAt = NOW + 20 * HOUR, gatherStartAt = NOW, gatherRatePerHour = stock.toDouble(), load = stock,
    )
    val player = testPlayer(hq, stock).copy(
        serverTime = NOW, playerId = ME, name = name, role = Role.ADMIN, base = Pos(40, 41), power = power, badges = stock, donationsLeft = 20,
        resources = Resource.entries.map { ResourceDto(it, stock, stock * 2, stock, stock) },
        // Everything except the headquarters one level lower, so there is something to build.
        buildings = testPlayer(hq).buildings.map { if (it.type == BuildingType.HQ) it else it.copy(level = hq - 1) } +
            listOf(BuildingDto(Plot.R1, BuildingType.FARM, hq - 1), BuildingDto(Plot.R2, BuildingType.SAWMILL, hq - 1), BuildingDto(Plot.R3, BuildingType.STEEL_MILL, hq - 1)),
        timers = listOf(
            TimerDto(BUILD_TIMER, TimerKind.BUILD, "LAGER", NOW - HOUR, NOW + HOUR + 60_000, 3 * HOUR, helpMax = 3, plot = Plot.LAGER, buildingType = BuildingType.WAREHOUSE, level = hq),
            TimerDto(TRAIN_TIMER, TimerKind.TRAIN, "RANGE", NOW - HOUR, NOW + 99 * HOUR, 100 * HOUR, buildingType = BuildingType.RANGE, unitType = UnitType.SHOOTER, tier = tiers.last, count = troops),
        ),
        troops = stacks.map { TroopDto(it.type, it.tier, troops, troops) },
        heroes = HeroId.entries.map { HeroDto(it, hq, 100, 200, marchId = if (it == HeroId.ZEUS) 82 else if (it == HeroId.HERMES) GATHER_MARCH else null) },
        items = ItemId.entries.map { ItemCount(it, items) },
        marches = listOf(outbound, gathering), alliance = AllianceRef(5, alliance, tag, AllianceRank.LEADER),
        daily = DailyTask.entries.map { DailyDto(it, 999_999, 5, claimed = it == DailyTask.DRILL) },
        achievements = AchievementId.entries.map { AchievementDto(it, 1, if (it < AchievementId.HQ_5) 1 else 999_999, completed = it < AchievementId.HQ_5, claimed = false) },
        cosmetics = CosmeticsDto(Cosmetic.entries, Cosmetic.SKIN_DEFAULT, Cosmetic.FRAME_DEFAULT),
        limits = LimitsDto(buildQueues = 4, marchSize = stock, hospitalCapacity = stock, reinforceCapacity = stock, reinforcementsStationed = stock, freeHeroes = 5, maxZombieAttackLevel = 50),
        unreadReports = 999, openAllianceHelps = 99, openGifts = 99, openChatReports = 99, zombiesDefeated = power,
        incoming = listOf(IncomingDto(91, other, MarchKind.RALLY, NOW + HOUR, target = "Regierungsviertel")),
    )
    val level = if (hq > 10) 50 else 5
    val objects = listOf(
        MapObjectDto(1, MapObjectKind.ZOMBIE, ZOMBIES.first, ZOMBIES.second, level),
        MapObjectDto(2, MapObjectKind.NEST, NEST.first, NEST.second, if (hq > 10) 15 else 1),
        MapObjectDto(3, MapObjectKind.FIELD, FIELD.first, FIELD.second, if (hq > 10) 6 else 1, Resource.STEEL, amount = stock),
        MapObjectDto(4, MapObjectKind.BASE, ALLY_BASE.first, ALLY_BASE.second, playerId = ALLY, playerName = other, allianceId = 5, allianceTag = tag, hq = hq, power = power),
        MapObjectDto(5, MapObjectKind.BASE, ENEMY_BASE.first, ENEMY_BASE.second, playerId = ENEMY, playerName = other, allianceId = 6, allianceTag = tag, hq = hq, power = power),
        MapObjectDto(6, MapObjectKind.OUTPOST, OWN_OUTPOST.first, OWN_OUTPOST.second, 2, allianceId = 5, allianceTag = tag, site = 8),
        MapObjectDto(7, MapObjectKind.OUTPOST, HORDE_OUTPOST.first, HORDE_OUTPOST.second, 2, site = 6),
    )
    fun fighter(who: String) = BattleParticipant(ENEMY, who, HeroId.BROCK, 100, power, stacks.map { StackReport(it.type, it.tier, troops, troops, troops, troops) }, reinforcement = true)
    val loot = Cost(stock, stock, stock)
    val battle = BattleReport(
        NOW, 41, 41, MarchKind.ATTACK, MapObjectKind.OUTPOST, level, true, true, true, true, 99, listOf(fighter(name)), listOf(fighter(other)), loot,
        ItemId.entries.take(4).map { ItemCount(it, items) }, loot, lucky = true, targetName = "Regierungsviertel", attackerLuck = 1.05, defenderLuck = 0.95, firstWin = ItemId.entries.take(4).map { ItemCount(it, items) },
    )
    val scout = ScoutReport(NOW, ENEMY, other, 45, 41, Resource.entries.map { ScoutResource(it, stock, stock) }, stacks, hq, troops, HeroId.BROCK, 100)
    val reports = listOf(
        ReportDto(101, ReportKind.BATTLE, NOW, false, "Sieg gegen $other", battle),
        ReportDto(102, ReportKind.SCOUT, NOW, true, "Aufklärung: $other", scout),
        ReportDto(103, ReportKind.GATHER, NOW, true, "Sammeln beendet", GatherReport(NOW, 43, 41, Resource.STEEL, stock)),
        ReportDto(104, ReportKind.SYSTEM, NOW, true, "Nachricht", SystemReport("Nachricht", "Text der Nachricht")),
    )
    val summary = AllianceSummaryDto(5, alliance, tag, 5, power, JoinMode.REQUEST, name, memberLimit = 10)
    fun member(id: Long, who: String, rank: AllianceRank) = AllianceMemberDto(id, who, rank, power, hq, NOW)
    val detail = AllianceDetailDto(
        summary, "W".repeat(60), NOW,
        listOf(member(ME, name, AllianceRank.LEADER), member(OFFICER, "offi", AllianceRank.OFFICER), member(ALLY, other, AllianceRank.MEMBER)).take(if (members) 3 else 1),
        AllianceTech.entries.map { AllianceTechDto(it, if (hq > 10) 4 else 0, 10, 380, loot) }, 10,
    )
    fun participant(id: Long, who: String) = RallyParticipantDto(id, who, 90 + id, stacks.sumOf { it.count }, MarchState.WAITING, NOW)
    fun rally(id: Long, leader: Long, who: String) = RallyDto(id, 5, leader, who, 2, MapObjectKind.BASE, other, 15, 42, 41, NOW + HOUR, RallyState.WAITING, listOf(participant(leader, who)))
    fun profile(id: Long, who: String) = PlayerProfileDto(id, who, 5, tag, alliance, power, hq, Cosmetic.SKIN_DEFAULT, Cosmetic.FRAME_DEFAULT, power, Pos(44, 41), NOW, Stat.entries.map { StatDto(it, power, power) })
    fun ranking(kind: String) = RankingDto(kind, (1..3).map { RankingEntryDto(98 + it, it.toLong(), other, power, tag) }, RankingEntryDto(100, ME, name, power, tag))
    val invites = listOf(InviteDto("RUIN-WWWW-WWWW", "Notiz", 100, 99, NOW + HOUR, players = listOf(name, other)), InviteDto("RUIN-ALT", revoked = true, active = false))
    val admin = AdminDto(
        "https://ruinborn.example.org", "RUIN-WWWW-MMMM", true, invites,
        listOf(AdminPlayerDto(ME, name, Role.ADMIN, hq, power, tag, NOW, NOW), AdminPlayerDto(ALLY, other, Role.PLAYER, hq, power, tag, NOW, NOW)),
        listOf(ChatReportDto(61, 501, "Schimpfwort", other, name, NOW)), 100,
    )
    val outposts = OutpostsDto(
        NOW - HOUR, NOW + HOUR, NOW + HOUR,
        listOf(OutpostDto(8, 26, 50, 5, tag, alliance, NOW, 15, 2, power, listOf(participant(ALLY, other), participant(OFFICER, "offi"))), OutpostDto(6, 74, 50, threat = 15)),
    )
    val chat = listOf(ChatMessageDto(501, "world", ENEMY, other, text = "Hallo zusammen", createdAt = NOW), ChatMessageDto(502, "world", ME, name, text = "W".repeat(300), createdAt = NOW))

    fun <T> json(ser: KSerializer<T>, value: T) = ApiJson.encodeToString(ser, value)
    val answers = mapOf(
        "/api/alliances" to json(ListSerializer(AllianceSummaryDto.serializer()), listOf(summary, summary.copy(id = 7, name = "Offene", joinMode = JoinMode.OPEN))),
        "/api/alliances/5" to json(AllianceDetailDto.serializer(), detail),
        "/api/alliance/requests" to json(ListSerializer(AllianceRequestDto.serializer()), listOf(AllianceRequestDto(9, other, hq, power, NOW))),
        "/api/alliance/help" to json(ListSerializer(HelpRequestDto.serializer()), listOf(HelpRequestDto(73, ALLY, other, TimerKind.BUILD, "HQ", 9, 10, NOW + HOUR))),
        "/api/alliance/rallies" to json(ListSerializer(RallyDto.serializer()), listOf(rally(31, ME, name), rally(32, ALLY, other))),
        "/api/alliance/gifts" to json(ListSerializer(GiftDto.serializer()), listOf(GiftDto(21, 15, NOW, NOW + HOUR))),
        "/api/outposts" to json(OutpostsDto.serializer(), outposts),
        "/api/reports" to json(ListSerializer(ReportDto.serializer()), reports.map { it.copy(payload = null) }),
        "/api/admin" to json(AdminDto.serializer(), admin),
        "/api/rules" to json(RulesDto.serializer(), RulesDto("Seid nett zueinander.")),
        "/api/players/$ME" to json(PlayerProfileDto.serializer(), profile(ME, name)),
        "/api/players/$ALLY" to json(PlayerProfileDto.serializer(), profile(ALLY, other)),
        "/api/players/$ENEMY" to json(PlayerProfileDto.serializer(), profile(ENEMY, other)),
    ) + reports.associate { "/api/reports/${it.id}" to json(ReportDto.serializer(), it) } +
        RankingGroup.entries.flatMap { g -> g.lists.flatMap { listOf(it, "$it-week") } }.associate { "/api/rankings/$it" to json(RankingDto.serializer(), ranking(it)) }
    val state = GameState(
        loggedIn = true, connected = true, player = player, map = MapData(objects = objects.associateBy { it.id }), balance = BalanceCodec.default, rules = RULES,
        chat = mapOf("world" to chat), notices = listOf("Heute Abend gibt es eine kurze Wartung"),
    )
    return World(state, answers)
}
