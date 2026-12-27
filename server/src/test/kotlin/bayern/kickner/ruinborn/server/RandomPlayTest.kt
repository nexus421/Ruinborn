package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.AllianceGiftT
import bayern.kickner.ruinborn.server.db.AllianceMemberT
import bayern.kickner.ruinborn.server.db.AllianceRequestT
import bayern.kickner.ruinborn.server.db.AllianceT
import bayern.kickner.ruinborn.server.db.AllianceTechT
import bayern.kickner.ruinborn.server.db.BuildingT
import bayern.kickner.ruinborn.server.db.HeroT
import bayern.kickner.ruinborn.server.db.ItemT
import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.MarchT
import bayern.kickner.ruinborn.server.db.OutpostT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.db.RallyT
import bayern.kickner.ruinborn.server.db.ReportT
import bayern.kickner.ruinborn.server.db.ScheduledEventT
import bayern.kickner.ruinborn.server.db.ShopPurchaseT
import bayern.kickner.ruinborn.server.db.TimerT
import bayern.kickner.ruinborn.server.db.TroopT
import bayern.kickner.ruinborn.server.engine.Ctx
import bayern.kickner.ruinborn.server.engine.EventPayload
import bayern.kickner.ruinborn.server.engine.EventType
import bayern.kickner.ruinborn.server.engine.Notifier
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.StoredReport
import bayern.kickner.ruinborn.server.engine.addDaily
import bayern.kickner.ruinborn.server.engine.addItem
import bayern.kickner.ruinborn.server.engine.allMarches
import bayern.kickner.ruinborn.server.engine.alliRallies
import bayern.kickner.ruinborn.server.engine.allianceSettings
import bayern.kickner.ruinborn.server.engine.answerRequest
import bayern.kickner.ruinborn.server.engine.baseOf
import bayern.kickner.ruinborn.server.engine.build
import bayern.kickner.ruinborn.server.engine.buy
import bayern.kickner.ruinborn.server.engine.cancelRally
import bayern.kickner.ruinborn.server.engine.cancelTimer
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.claimAchievement
import bayern.kickner.ruinborn.server.engine.claimDaily
import bayern.kickner.ruinborn.server.engine.claimGift
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.demolish
import bayern.kickner.ruinborn.server.engine.disbandAlliance
import bayern.kickner.ruinborn.server.engine.donate
import bayern.kickner.ruinborn.server.engine.emergencyRecall
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.fail
import bayern.kickner.ruinborn.server.engine.giveAllianceGifts
import bayern.kickner.ruinborn.server.engine.giveUpOutpost
import bayern.kickner.ruinborn.server.engine.heal
import bayern.kickner.ruinborn.server.engine.helpAll
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.joinRally
import bayern.kickner.ruinborn.server.engine.leaveAlliance
import bayern.kickner.ruinborn.server.engine.manageMember
import bayern.kickner.ruinborn.server.engine.mapObject
import bayern.kickner.ruinborn.server.engine.mapSnapshot
import bayern.kickner.ruinborn.server.engine.memberLimit
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openChests
import bayern.kickner.ruinborn.server.engine.outpost
import bayern.kickner.ruinborn.server.engine.outpostOf
import bayern.kickner.ruinborn.server.engine.outposts
import bayern.kickner.ruinborn.server.engine.outpostsOf
import bayern.kickner.ruinborn.server.engine.outpostsView
import bayern.kickner.ruinborn.server.engine.placeBase
import bayern.kickner.ruinborn.server.engine.playerState
import bayern.kickner.ruinborn.server.engine.rallyRow
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.register
import bayern.kickner.ruinborn.server.engine.requestHelp
import bayern.kickner.ruinborn.server.engine.research
import bayern.kickner.ruinborn.server.engine.sendGarrisonHome
import bayern.kickner.ruinborn.server.engine.sendHome
import bayern.kickner.ruinborn.server.engine.setOutpostOwner
import bayern.kickner.ruinborn.server.engine.speedup
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.timers
import bayern.kickner.ruinborn.server.engine.toMapObject
import bayern.kickner.ruinborn.server.engine.toTimer
import bayern.kickner.ruinborn.server.engine.train
import bayern.kickner.ruinborn.server.engine.useItem
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.AllianceSettingsRequest
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.BuildRequest
import bayern.kickner.ruinborn.shared.dto.HealRequest
import bayern.kickner.ruinborn.shared.dto.ItemUseRequest
import bayern.kickner.ruinborn.shared.dto.MapObjectDto
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.TrainRequest
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.DailyTask
import bayern.kickner.ruinborn.shared.model.ErrorCode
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
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.jsonObject
import kotnexlib.ResultOf2
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.junit.jupiter.api.Timeout

/**
 * Many random commands of several players, sensible ones and nonsense. Nobody knows the outcome, but some rules must hold
 * after every single step. Finds what nobody thought of. A failure names the seed, the step and the last commands.
 */
class RandomPlayTest {
    private lateinit var w: TestWorld
    private lateinit var rnd: Random
    private val players = mutableListOf<Long>()
    private val done = sortedMapOf<String, Int>()
    private val trace = ArrayDeque<String>()

    /** What an open app knows: the map from the last snapshot plus everything pushed since, and the last state it fetched. */
    private var viewer = 0L
    private val appObjects = mutableMapOf<Long, MapObjectDto>()
    private val appMarches = mutableMapOf<Long, MarchDto>()
    private val appState = mutableMapOf<Long, PlayerState>()
    private val told = mutableSetOf<Long>()
    private val fetchedAt = mutableMapOf<Long, Long>()

    /** When timers end that exist or existed. */
    private val timerEnds = sortedSetOf<Long>()

    /** Units each player started with. */
    private val start = mutableMapOf<Long, Long>()

    @Test
    @Timeout(5, unit = TimeUnit.MINUTES) // slow build machines
    fun rulesHoldWhateverPlayersDo() {
        (FIRST_SEED until FIRST_SEED + GAMES).forEach { playSeed(it) }
        val never = EXPECTED - done.keys
        if (GAMES >= 3) assertTrue(never.size <= 3, "Der Test spielt nicht mehr richtig, nie erfolgreich: $never, sonst $done")
    }

    private fun playSeed(seed: Int) {
        players.clear()
        start.clear()
        trace.clear()
        dead.clear()
        rnd = Random(seed)
        w = TestWorld()
        w.app.game.notifier = object : Notifier {
            override fun send(playerId: Long, event: WsEvent) { if (event is WsEvent.StateChanged) told += playerId }
            override fun endSessions(playerId: Long, reason: String) = Unit
            override fun broadcast(event: WsEvent) {
                if (event !is WsEvent.MapChanged) return
                appObjects -= event.removedObjectIds.toSet()
                appMarches -= event.removedMarchIds.toSet()
                event.objects.forEach { appObjects[it.id] = it }
                event.marches.forEach { appMarches[it.id] = it }
            }
        }
        runCatching { play() }
            .also { w.close() }
            .onFailure { throw AssertionError("Startwert $seed: ${it.message}\nzuletzt:\n${trace.joinToString("\n")}", it) }
    }

    private fun play() {
        repeat(PLAYERS) { i ->
            val pid = w.register("spieler$i")
            players += pid
            w.setLevels(pid, *Plot.entries.filter { it.isResourcePlot.not() }.map { it to if (it == Plot.HQ) 15 + i % 3 else 14 }.toTypedArray(), Plot.R1 to 10)
            w.run {
                ensureHeroes(pid, 15 + i % 3)
                UnitType.entries.forEach { u -> changeTroops(pid, u, 3, 400, 0) }
                PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = 0; it[badges] = 500 }
                ItemId.entries.forEach { addItem(pid, it, 3) }
                credit(pid, Cost(300_000, 300_000, 300_000))
            }
            // Close together and next to an outpost so that everyone meets everyone.
            w.balance.outposts.sites.first().let { s -> w.placeBase(pid, s.x + 3 + i % 4 * 2, s.y + 3 + i / 4 * 2) }
            start[pid] = w.exec { ok(units().getValue(pid)) }
        }
        // Two alliances to begin with, one player on their own. One alliance already holds the outpost.
        val alliances = listOf(players.take(4) to JoinMode.OPEN, players.drop(4).dropLast(1) to JoinMode.REQUEST).mapIndexed { i, (members, mode) ->
            val aid = w.exec { createAlliance(members.first(), AllianceCreateRequest("Bund $i", "B$i$i", JoinMode.OPEN)) }
            members.drop(1).forEach { m -> w.exec { joinAlliance(m, aid) } }
            w.exec { allianceSettings(members.first(), AllianceSettingsRequest(mode, "")) }
            aid
        }
        w.run {
            setOutpostOwner(outpost(1)!!, alliances.first())
            alliances.forEach { giveAllianceGifts(it, 3) }
            players.forEach { p -> DailyTask.entries.forEach { addDaily(p, it, 1_000_000) } }
        }
        val gate = w.exec { ok(mapObject(outpost(1)!!.objectId)!!) }
        players.take(2).map { p -> w.exec { startMarch(p, MarchRequest(MarchKind.GARRISON, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 3, 200)), gate.x, gate.y)) } }
        w.advance(5 * MS_PER_HOUR) // shortly before the battle time of the outposts
        viewer = w.register("zuschauer")
        start[viewer] = w.exec { ok(units().getValue(viewer)) }
        openApps()
        repeat(STEPS) {
            if (rnd.nextInt(3) == 0) pause()
            command()
            check()
            appsAreUpToDate()
        }
        // Without new commands everybody comes home again and nothing gets stuck.
        w.advance(3 * MS_PER_DAY)
        check()
        val left = w.exec { ok(allMarches().filter { it.state != MarchState.STATIONED }) }
        assertEquals(emptyList(), left, "Märsche hängen fest")
    }

    private fun openApps() {
        val map = w.exec { ok(mapSnapshot(viewer)) }
        appObjects.clear()
        appMarches.clear()
        map.objects.associateByTo(appObjects) { it.id }
        map.marches.associateByTo(appMarches) { it.id }
        players.forEach { appState[it] = w.state(it); fetchedAt[it] = w.clock.now() }
        told.clear()
        timerEnds.clear()
    }

    /** Everybody sees what is true, without having to restart the app. */
    private fun appsAreUpToDate() {
        val map = w.exec { ok(mapSnapshot(viewer)) }
        assertSame(map.objects.associateBy { it.id }, appObjects, "Karte in der App veraltet")
        assertSame(map.marches.associateBy { it.id }, appMarches, "Märsche in der App veraltet")
        timerEnds += w.exec { ok(allTimers().map { it.endsAt }) }
        players.shuffled(rnd).take(3).forEach { p ->
            val old = appState.getValue(p)
            val new = w.state(p)
            val ended = timerEnds.subSet(fetchedAt.getValue(p), w.clock.now() + 1).isNotEmpty()
            // The app fetches the state by itself when one of its own timers has ended.
            if (told.remove(p).not() && old.timers.none { it.endsAt <= w.clock.now() }) assertSame(new.lasting(ended), old.lasting(ended), "Spieler $p wurde nicht benachrichtigt")
            appState[p] = new
            fetchedAt[p] = w.clock.now()
        }
    }

    /**
     * Everything that does not simply go on with time, by field. After the end of a timer the allies learn that no help is
     * needed any more only when its owner is settled.
     */
    private fun PlayerState.lasting(timerEnded: Boolean): Map<String, Any> = ApiJson.encodeToJsonElement(
        PlayerState.serializer(),
        copy(serverTime = 0, resources = resources.map { it.copy(amount = 0) }, openAllianceHelps = if (timerEnded) 0 else openAllianceHelps),
    ).jsonObject

    private fun <K, V> assertSame(truth: Map<K, V>, app: Map<K, V>, text: String) {
        val wrong = (truth.keys + app.keys).filter { truth[it] != app[it] }
        assertTrue(wrong.isEmpty(), "$text: " + wrong.take(2).joinToString { "$it Server ${truth[it]}, App ${app[it]}" })
    }

    private fun pause() {
        val ms = listOf(5_000L, 30_000L, 60_000L, 3 * 60_000L, 10 * 60_000L, if (rnd.nextInt(6) == 0) 4 * MS_PER_HOUR else 60_000L).random(rnd) * rnd.nextInt(1, 4) / 2
        note("${ms / 1_000} s warten")
        w.advance(ms)
    }

    private fun note(text: String) {
        trace += text
        if (trace.size > 25) trace.removeFirst()
    }

    // ---------------------------------------------------------------- Commands

    private fun army(): List<TroopCount> = List(rnd.nextInt(1, 4)) {
        TroopCount(UnitType.entries.random(rnd), if (rnd.nextInt(10) == 0) rnd.nextInt(-1, 12) else 3, listOf(1, 20, 100, 300, 5_000, -5).random(rnd))
    }.let { a -> if (rnd.nextInt(8) == 0) a else a.map { it.copy(count = it.count.coerceIn(1, 300)) } }

    /** A tile, mostly one where something of the wanted kind is. */
    private fun Ctx.tile(vararg wanted: MapObjectKind): Pair<Int, Int> {
        val kind = if (wanted.isEmpty() || rnd.nextInt(6) == 0) MapObjectKind.entries.random(rnd) else wanted.random(rnd)
        val base = baseOf(players.random(rnd))!!
        val near = MapObjectT.selectAll().where { MapObjectT.kind eq kind }.map { it.toMapObject() }
            .sortedBy { rules.distance(it.x, it.y, base.x, base.y) }.take(6)
        return if (near.isEmpty() || rnd.nextInt(8) == 0) rnd.nextInt(-1, 101) to rnd.nextInt(-1, 101) else near.random(rnd).let { it.x to it.y }
    }

    private fun command() {
        val pid = players.random(rnd)
        val other = players.random(rnd)
        val hero = HeroId.entries.random(rnd)
        // Whoever may decide in an alliance, sometimes anybody.
        val boss = w.exec { ok(AllianceT.selectAll().map { it[AllianceT.leaderId] }) }.takeIf { rnd.nextInt(6) > 0 }?.randomOrNull(rnd) ?: pid
        val name = if (rnd.nextInt(3) > 0) EXPECTED.random(rnd) else listOf("marschieren", "marschieren", "Sammelangriff", "mitmachen", "mitmachen").random(rnd)
        var args = ""
        fun <T> Ctx.pick(list: List<T>): T? = list.randomOrNull(rnd)
        // Comparing the whole database is slow, a sample is enough.
        val before = if (rnd.nextInt(5) == 0) w.exec { ok(dump()) } else null
        val r: Res<*> = w.tryExec {
            when (name) {
                "bauen" -> build(pid, BuildRequest(Plot.entries.random(rnd), BuildingType.entries.random(rnd).takeIf { rnd.nextBoolean() }))
                "abreißen" -> demolish(pid, Plot.entries.random(rnd))
                "forschen" -> research(pid, Tech.entries.random(rnd))
                "ausbilden" -> train(pid, TrainRequest(listOf(BuildingType.BARRACKS, BuildingType.FACTORY, BuildingType.RANGE).random(rnd), rnd.nextInt(0, 5), rnd.nextInt(-1, 200)))
                "heilen" -> heal(pid, HealRequest(UnitType.entries.map { TroopCount(it, 3, rnd.nextInt(-1, 12)) }.filter { it.count > 0 || rnd.nextInt(5) == 0 }))
                "abbrechen" -> pick(allTimers()).let { t -> cancelTimer(if (rnd.nextInt(5) == 0) pid else t?.playerId ?: pid, t?.id ?: 0) }
                "beschleunigen" -> pick(allTimers()).let { t -> speedup(t?.playerId ?: pid, t?.id ?: 0, ItemId.entries.filter { it.isSpeedup || rnd.nextInt(8) == 0 }.random(rnd), rnd.nextInt(0, 3)) }
                "benutzen" -> tile().let { (x, y) -> useItem(pid, ItemUseRequest(ItemId.entries.random(rnd), rnd.nextInt(0, 3), hero, x + rnd.nextInt(3), y)) }
                "Kisten öffnen" -> openChests(pid, Resource.entries.random(rnd).takeIf { rnd.nextInt(4) > 0 })
                "marschieren" -> MarchKind.entries.random(rnd).let { kind ->
                    val (x, y) = when (kind) {
                        MarchKind.ATTACK -> tile(MapObjectKind.BASE, MapObjectKind.ZOMBIE, MapObjectKind.FIELD)
                        MarchKind.GATHER -> tile(MapObjectKind.FIELD)
                        MarchKind.GARRISON -> tile(MapObjectKind.OUTPOST)
                        else -> tile(MapObjectKind.BASE)
                    }
                    val req = MarchRequest(kind, hero.takeIf { kind != MarchKind.SCOUT }, if (kind == MarchKind.SCOUT) emptyList() else army(), x, y)
                    args = "$req"
                    startMarch(pid, req)
                }
                "zurückrufen" -> pick(allMarches()).let { m -> recall(if (rnd.nextInt(5) == 0) pid else m?.playerId ?: pid, m?.id ?: 0) }
                "Notfall-Rückruf" -> emergencyRecall(pid)
                "heimschicken" -> pick(allMarches().filter { it.hostId != null }).let { m -> sendHome(if (rnd.nextInt(5) == 0) pid else m?.hostId ?: pid, m?.id ?: 0) }
                "Sammelangriff" -> tile(MapObjectKind.NEST, MapObjectKind.OUTPOST, MapObjectKind.BASE).let { (x, y) -> createRally(pid, RallyRequest(x, y, balance.rally.waitMinutes.random(rnd), hero, army()).also { args = "$it" }) }
                "mitmachen" -> joinRally(pid, pick(alliRallies(pid))?.id ?: 0, RallyJoinRequest(hero, army()).also { args = "$it" })
                "Sammelangriff absagen" -> cancelRally(pid, pick(alliRallies(pid))?.id ?: 0)
                "Besatzung heimschicken" -> sendGarrisonHome(boss, pick(allMarches().filter { it.kind == MarchKind.GARRISON })?.id ?: 0)
                "Außenposten aufgeben" -> giveUpOutpost(boss, if (rnd.nextInt(3) == 0) 1 else rnd.nextInt(0, 10))
                "Allianz gründen" -> createAlliance(pid, AllianceCreateRequest("Allianz $pid", "A$pid$pid".take(4), JoinMode.entries.random(rnd)))
                "beitreten" -> joinAlliance(pid, pick(AllianceT.selectAll().map { it[AllianceT.id] }) ?: 0)
                "Anfrage beantworten" -> answerRequest(boss, pick(AllianceRequestT.selectAll().map { it[AllianceRequestT.playerId] }) ?: other, rnd.nextInt(4) > 0)
                "austreten" -> if (rnd.nextInt(4) == 0) leaveAlliance(pid) else fail(ErrorCode.VALIDATION, "")
                "auflösen" -> disbandAlliance(boss)
                "Mitglied verwalten" -> manageMember(boss, other, listOf("promote", "promote", "demote", "kick", "make-leader").random(rnd))
                "Hilfe anfordern" -> pick(allTimers()).let { t -> requestHelp(t?.playerId ?: pid, t?.id ?: 0) }
                "helfen" -> helpAll(pid)
                "spenden" -> donate(pid, AllianceTech.entries.random(rnd))
                "einkaufen" -> buy(pid, ItemId.entries.random(rnd), rnd.nextInt(0, 3))
                "Tagesaufgabe" -> claimDaily(pid, DailyTask.entries.random(rnd))
                "Erfolg" -> claimAchievement(pid, AchievementId.entries.random(rnd))
                "Geschenk" -> pick(AllianceGiftT.selectAll().map { it[AllianceGiftT.playerId] to it[AllianceGiftT.id] }).let { g -> claimGift(if (rnd.nextInt(5) == 0) pid else g?.first ?: pid, g?.second ?: 0) }
                else -> error("unbekannt: $name")
            }
        }
        val error = (r as? ResultOf2.Failure)?.value
        note("$pid $name $args → ${error?.let { "${it.code} ${it.message}" } ?: "ok"}")
        if (error == null) done.merge(name, 1, Int::plus)
        else {
            assertNotEquals(ErrorCode.INTERNAL, error.code, "Absturz: $error")
            before?.let { assertEquals(it, w.exec { ok(dump()) }, "abgelehnt und trotzdem etwas geändert") }
        }
    }

    private fun allTimers() = TimerT.selectAll().map { it.toTimer() }

    /** Everything a refused command must not touch. */
    private fun dump(): List<String> =
        listOf(PlayerT, BuildingT, TimerT, TroopT, HeroT, ItemT, MarchT, RallyT, AllianceT, AllianceMemberT, AllianceRequestT, AllianceTechT, OutpostT, ShopPurchaseT, ScheduledEventT)
            .flatMap { t -> t.selectAll().map { r -> t.tableName + t.columns.joinToString { "${r[it]}" } } }

    // ---------------------------------------------------------------- Rules that always hold

    private fun units(): Map<Long, Long> =
        (TroopT.selectAll().map { it[TroopT.playerId] to (it[TroopT.home] + it[TroopT.wounded]).toLong() } + allMarches().map { it.playerId to it.units.toLong() })
            .groupBy({ it.first }) { it.second }.mapValues { it.value.sum() }

    /** Own dead of each battle report, so that every report is read only once. */
    private val dead = mutableMapOf<Long, Long>()

    private fun fallen(): Map<Long, Long> =
        ReportT.select(ReportT.id, ReportT.playerId).where { ReportT.kind eq ReportKind.BATTLE }.map { it[ReportT.id] to it[ReportT.playerId] }
            .groupBy({ it.second }) { (id, pid) ->
                dead.getOrPut(id) {
                    val text = ReportT.selectAll().where { ReportT.id eq id }.single()[ReportT.payload]
                    val b = ApiJson.decodeFromString(StoredReport.serializer(), text).data as BattleReport
                    (b.attackers + b.defenders).filter { it.playerId == pid }.sumOf { p -> p.stacks.sumOf { it.dead.toLong() } }
                }
            }.mapValues { it.value.sum() }

    /** A failed assertion must not be swallowed by the engine, so it is carried out of the transaction. */
    private fun check() = w.exec { ok(runCatching { rulesHold() }.exceptionOrNull()) }?.let { throw it } ?: Unit

    private fun Ctx.rulesHold() {
        val marches = allMarches()
        val events = ScheduledEventT.selectAll().map { it[ScheduledEventT.type] to ApiJson.decodeFromString(EventPayload.serializer(), it[ScheduledEventT.payload]) }
        fun scheduled(type: EventType, marchId: Long) = events.count { it.first == type.name && it.second.marchId == marchId }
        val alliance = AllianceMemberT.selectAll().associate { it[AllianceMemberT.playerId] to it[AllianceMemberT.allianceId] }
        val objects = MapObjectT.selectAll().map { it.toMapObject() }.associateBy { it.id }

        // Nothing is ever negative.
        TroopT.selectAll().forEach { assertTrue(it[TroopT.home] >= 0 && it[TroopT.wounded] >= 0, "Truppen $it") }
        ItemT.selectAll().forEach { assertTrue(it[ItemT.count] >= 0, "Gegenstände $it") }
        val rows = PlayerT.selectAll().toList()
        rows.forEach { assertTrue(minOf(it[PlayerT.food], it[PlayerT.wood], it[PlayerT.steel]) >= 0 && it[PlayerT.badges] >= 0, "Vorrat $it") }

        // No unit appears from nowhere or disappears: start + trained − fallen.
        val fallen = fallen()
        assertEquals(rows.associate { it[PlayerT.id] to start.getValue(it[PlayerT.id]) + it[PlayerT.troopsTrained] - (fallen[it[PlayerT.id]] ?: 0) }, units(), "Einheiten je Spieler")

        // A hero is with exactly the march that says so.
        val heroes = HeroT.selectAll().filter { it[HeroT.marchId] != null }.map { Triple(it[HeroT.playerId], it[HeroT.hero], it[HeroT.marchId]!!) }
        assertEquals(marches.filter { it.hero != null }.map { Triple(it.playerId, it.hero!!, it.id) }.toSet(), heroes.toSet(), "Helden")

        // Whoever is on the way arrives some time.
        marches.forEach { m ->
            assertTrue(m.units > 0 || m.kind == MarchKind.SCOUT || m.state == MarchState.RETURNING, "leerer Marsch $m")
            when (m.state) {
                MarchState.OUTBOUND -> if (m.kind != MarchKind.RALLY || m.hostId != null) assertEquals(1, scheduled(EventType.MARCH_ARRIVE, m.id), "Ankunft von $m")
                else assertEquals(1, events.count { it.first == EventType.MARCH_ARRIVE.name && it.second.rallyId == m.rallyId && it.second.marchId in marches.filter { o -> o.rallyId == m.rallyId }.map { o -> o.id } }, "Ankunft der Gruppe von $m")
                MarchState.RETURNING -> assertEquals(1, scheduled(EventType.MARCH_HOME, m.id), "Heimkehr von $m")
                MarchState.GATHERING -> {
                    assertEquals(1, scheduled(EventType.GATHER_END, m.id), "Sammelende von $m")
                    assertEquals(m.id, objects[m.targetId]?.occupiedBy, "Feld von $m")
                }
                MarchState.WAITING -> {
                    assertEquals(RallyState.WAITING, rallyRow(m.rallyId!!)?.state, "Gruppe von $m")
                    assertEquals(1, events.count { it.first == EventType.RALLY_LAUNCH.name && it.second.rallyId == m.rallyId }, "Start von $m")
                }
                MarchState.STATIONED -> {
                    val host = if (m.kind == MarchKind.GARRISON) outpostOf(m.targetId!!)!!.allianceId else alliance[m.hostId]
                    assertTrue(host != null && host == alliance[m.playerId], "fremde Truppen $m")
                }
            }
        }
        val gathering = marches.filter { it.state == MarchState.GATHERING }.map { it.id }.toSet()
        assertEquals(gathering, objects.values.mapNotNull { it.occupiedBy }.toSet(), "besetzte Felder")

        // One thing per tile, one base per player.
        assertEquals(objects.size, objects.values.map { it.x to it.y }.toSet().size, "zwei Objekte auf einem Feld")
        assertTrue(objects.values.all { rules.inBounds(it.x, it.y) && it.zone == rules.zoneOf(it.x, it.y) || it.kind == MapObjectKind.BASE })
        assertEquals(start.keys, objects.values.filter { it.kind == MapObjectKind.BASE }.map { it.playerId }.toSet())

        // Alliances have exactly one leader and never too many members or outposts.
        AllianceT.selectAll().forEach { a ->
            val id = a[AllianceT.id]
            val members = AllianceMemberT.selectAll().where { AllianceMemberT.allianceId eq id }.toList()
            assertEquals(listOf(a[AllianceT.leaderId]), members.filter { it[AllianceMemberT.rank] == AllianceRank.LEADER }.map { it[AllianceMemberT.playerId] }, "Anführer")
            assertTrue(members.size <= memberLimit(id))
            assertTrue(outpostsOf(id).size <= balance.outposts.maxPerAlliance)
        }
        assertTrue(outposts().all { it.allianceId == null || it.allianceId in alliance.values }, "Außenposten ohne Allianz")

        // Nobody builds twice on one plot or heals and researches several things at once.
        allTimers().groupBy { it.playerId }.forEach { (p, t) ->
            assertTrue(t.count { it.kind == TimerKind.HEAL } <= 1 && t.count { it.kind == TimerKind.RESEARCH } <= 1, "Schlangen von $p: $t")
            val plots = t.filter { it.kind == TimerKind.BUILD }.map { it.payload.plot }
            assertEquals(plots.toSet().size, plots.size, "zweimal am selben Bauplatz: $t")
        }

        // Every view can be opened at any time.
        if (rnd.nextInt(4) > 0) return
        val p = players.random(rnd)
        playerState(p)
        mapSnapshot(p)
        outpostsView(p)
        alliRallies(p)
    }

    private companion object {
        /** Other games: `RANDOM_PLAY_SEED=1000 RANDOM_PLAY_GAMES=5 ./gradlew :server:test --tests '*RandomPlayTest'`. */
        val FIRST_SEED = System.getenv("RANDOM_PLAY_SEED")?.toIntOrNull() ?: 1
        val GAMES = System.getenv("RANDOM_PLAY_GAMES")?.toIntOrNull() ?: 3
        const val PLAYERS = 8
        const val STEPS = 300

        val EXPECTED = setOf(
            "bauen", "abreißen", "forschen", "ausbilden", "heilen", "abbrechen", "beschleunigen", "benutzen", "Kisten öffnen",
            "marschieren", "zurückrufen", "Notfall-Rückruf", "heimschicken", "Sammelangriff", "mitmachen", "Sammelangriff absagen", "Besatzung heimschicken", "Außenposten aufgeben",
            "Allianz gründen", "beitreten", "Anfrage beantworten", "austreten", "auflösen", "Mitglied verwalten", "Hilfe anfordern", "helfen", "spenden",
            "einkaufen", "Tagesaufgabe", "Erfolg", "Geschenk",
        )
    }
}
