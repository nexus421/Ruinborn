package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.Ctx
import bayern.kickner.ruinborn.server.engine.Res
import bayern.kickner.ruinborn.server.engine.addItem
import bayern.kickner.ruinborn.server.engine.answerRequest
import bayern.kickner.ruinborn.server.engine.build
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.deleteOwnAccount
import bayern.kickner.ruinborn.server.engine.disbandAlliance
import bayern.kickner.ruinborn.server.engine.donate
import bayern.kickner.ruinborn.server.engine.emergencyRecall
import bayern.kickner.ruinborn.server.engine.formatTime
import bayern.kickner.ruinborn.server.engine.heal
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.joinRally
import bayern.kickner.ruinborn.server.engine.login
import bayern.kickner.ruinborn.server.engine.mapObject
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.outposts
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.research
import bayern.kickner.ruinborn.server.engine.saveStock
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.train
import bayern.kickner.ruinborn.server.engine.useItem
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.BuildRequest
import bayern.kickner.ruinborn.shared.dto.HealRequest
import bayern.kickner.ruinborn.shared.dto.ItemUseRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.TrainRequest
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Stock
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Refusals no other test triggers (E-82): the player reads the right reason, and nothing has changed afterwards. */
class RejectionTest {
    private var w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun inf(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 1, n))

    /** HQ 5, 200 infantry, no newcomer protection and no alliance center, base at a known place. */
    private fun player(name: String, x: Int, y: Int): Long {
        val pid = w.register(name)
        w.setLevels(pid, Plot.HQ to 5, Plot.MAUER to 5, Plot.SAMMELPUNKT to 5)
        w.run { PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = 0 } }
        w.placeBase(pid, x, y)
        return pid
    }

    private fun alliance(leader: Long, vararg members: Long, mode: JoinMode = JoinMode.OPEN): Long {
        val id = w.exec { createAlliance(leader, AllianceCreateRequest("Die Ersten", "ERS", mode)) }
        members.forEach { m -> w.exec { joinAlliance(m, id) } }
        return id
    }

    private fun <T> refused(pid: Long, code: ErrorCode, text: String, command: Ctx.() -> Res<T>) {
        val before = w.state(pid)
        assertRefused(code, w.tryExec(command), text)
        assertEquals(before, w.state(pid), "abgelehnt, aber der Spielstand hat sich geändert")
    }

    private fun refusedMarch(pid: Long, kind: MarchKind, to: Pair<Int, Int>, code: ErrorCode, text: String) =
        refused(pid, code, text) { startMarch(pid, request(kind, to)) }

    private fun send(pid: Long, kind: MarchKind, to: Pair<Int, Int>) = w.exec { startMarch(pid, request(kind, to)) }

    private fun request(kind: MarchKind, to: Pair<Int, Int>) =
        if (kind == MarchKind.SCOUT) MarchRequest(kind, x = to.first, y = to.second) else MarchRequest(kind, HeroId.RHEA, inf(50), to.first, to.second)

    private fun food(amount: Long) = Stock(amount.toDouble(), 0.0, 0.0, w.clock.now())

    private fun arrive(pid: Long) = w.advance(w.state(pid).marches.single().arriveAt - w.clock.now())

    // ---------------------------------------------------------------- Accounts

    @Test
    fun unknownAccounts() {
        assertRefused(ErrorCode.UNAUTHORIZED, w.tryExec { login(999) }, "Anmeldung fehlgeschlagen.")
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { deleteOwnAccount(999, "max") }, "Das Konto gibt es nicht mehr.")
    }

    // ---------------------------------------------------------------- Base

    @Test
    fun nothingIsFree() {
        val a = player("anna", 40, 40)
        alliance(a)
        w.setLevels(a, Plot.LABOR to 1)
        w.run { changeTroops(a, UnitType.INFANTRY, 1, 0, 10); saveStock(a, food(0)) }
        val text = "Nicht genug Ressourcen."
        refused(a, ErrorCode.NOT_ENOUGH_RESOURCES, text) { build(a, BuildRequest(Plot.LAGER)) }
        refused(a, ErrorCode.NOT_ENOUGH_RESOURCES, text) { research(a, Tech.AGRICULTURE) }
        refused(a, ErrorCode.NOT_ENOUGH_RESOURCES, text) { train(a, TrainRequest(BuildingType.BARRACKS, 1, 10)) }
        refused(a, ErrorCode.NOT_ENOUGH_RESOURCES, text) { heal(a, HealRequest(inf(10))) }
        refused(a, ErrorCode.NOT_ENOUGH_RESOURCES, text) { donate(a, AllianceTech.MEMBERS) }
    }

    @Test
    fun missingBuildings() {
        val a = player("anna", 40, 40)
        refused(a, ErrorCode.REQUIREMENT_NOT_MET, "Zuerst ein Forschungslabor bauen.") { research(a, Tech.AGRICULTURE) }
        refused(a, ErrorCode.REQUIREMENT_NOT_MET, "Das Gebäude ist noch nicht gebaut.") { train(a, TrainRequest(BuildingType.FACTORY, 1, 1)) }
    }

    @Test
    fun relocationNeedsBothCoordinates() {
        val a = player("anna", 40, 40)
        w.run { addItem(a, ItemId.RELOCATE, 1) }
        refused(a, ErrorCode.VALIDATION, "Bitte ein Zielfeld wählen.") { useItem(a, ItemUseRequest(ItemId.RELOCATE, x = 5)) }
        refused(a, ErrorCode.VALIDATION, "Bitte ein Zielfeld wählen.") { useItem(a, ItemUseRequest(ItemId.RELOCATE, y = 5)) }
    }

    // ---------------------------------------------------------------- Marches

    @Test
    fun targetsOutsideTheMap() {
        val a = player("anna", 40, 40)
        val size = w.balance.map.width
        listOf(-1 to 5, 5 to -1, size to 5, 5 to size).forEach {
            refusedMarch(a, MarchKind.ATTACK, it, ErrorCode.VALIDATION, "Das Feld liegt außerhalb der Karte.")
        }
    }

    @Test
    fun marchWithoutABase() {
        val a = player("anna", 40, 40)
        w.run { MapObjectT.deleteWhere { MapObjectT.playerId eq a } }
        assertRefused(ErrorCode.INTERNAL, w.tryExec { startMarch(a, request(MarchKind.ATTACK, 41 to 40)) }, "Basis fehlt.")
    }

    @Test
    fun targetsThatNeedAnotherKindOfMarch() {
        val a = player("anna", 40, 40)
        val nest = w.placeObject(a, MapObjectKind.NEST, 1)
        val outpost = w.exec { ok(mapObject(outposts().first().objectId)!!.let { it.x to it.y }) }
        refusedMarch(a, MarchKind.ATTACK, nest, ErrorCode.TARGET_INVALID, "Zombie-Nester sind nur per Sammelangriff angreifbar.")
        refusedMarch(a, MarchKind.ATTACK, outpost, ErrorCode.NOT_IN_ALLIANCE, "Außenposten kann nur eine Allianz einnehmen.")
        refusedMarch(a, MarchKind.RALLY, nest, ErrorCode.VALIDATION, "Sammelangriffe werden über das Allianzmenü gestartet.")
        refusedMarch(a, MarchKind.ATTACK, 40 to 40, ErrorCode.TARGET_INVALID, "Die eigene Basis kann nicht angegriffen werden.")
    }

    @Test
    fun zombiesMoreThanOneLevelAboveTheLastVictory() {
        val a = player("anna", 40, 40)
        val two = w.placeObject(a, MapObjectKind.ZOMBIE, 2)
        refusedMarch(a, MarchKind.ATTACK, two, ErrorCode.ZOMBIE_LEVEL_LOCKED, "Du kannst Zombies bis Stufe 1 angreifen.")
        w.run { PlayerT.update({ PlayerT.id eq a }) { it[maxZombieLevel] = 1 } }
        send(a, MarchKind.ATTACK, two)
    }

    @Test
    fun scoutingAProtectedBaseOrWithoutFood() {
        val a = player("anna", 40, 40)
        val b = player("bert", 44, 40)
        w.run { PlayerT.update({ PlayerT.id eq b }) { it[protectionUntil] = now + 1 } }
        refusedMarch(a, MarchKind.SCOUT, 44 to 40, ErrorCode.TARGET_SHIELDED, "Die Basis ist geschützt.")
        w.advance(1)
        val price = w.balance.scouting.foodCost
        w.run { saveStock(a, food(price - 1)) }
        refusedMarch(a, MarchKind.SCOUT, 44 to 40, ErrorCode.NOT_ENOUGH_RESOURCES, "Aufklärung kostet $price Nahrung.")
        w.run { saveStock(a, food(price)) }
        send(a, MarchKind.SCOUT, 44 to 40)
        assertEquals(0L, w.amount(a, Resource.FOOD))
    }

    @Test
    fun emergencyRecallWithoutTheLevelWithoutMarchesAndTooOften() {
        val a = player("anna", 40, 40)
        val none = "Es ist kein Marsch unterwegs, den der Notfall-Rückruf heimholen kann."
        val zombies = w.placeObject(a, MapObjectKind.ZOMBIE, 1, 5)
        send(a, MarchKind.ATTACK, zombies)
        w.advance(10_000)
        refused(a, ErrorCode.REQUIREMENT_NOT_MET, "Den Notfall-Rückruf gibt es ab HQ 10.") { emergencyRecall(a) }
        w.setLevels(a, Plot.HQ to 10)
        w.exec { emergencyRecall(a) }
        val ready = w.state(a).emergencyRecallAt!!
        val time = w.exec { ok(formatTime(ready)) }
        refused(a, ErrorCode.REQUIREMENT_NOT_MET, "Der Notfall-Rückruf ist erst ab $time wieder bereit.") { emergencyRecall(a) }
        w.run { PlayerT.update({ PlayerT.id eq a }) { it[emergencyRecallAt] = 0 } }
        refused(a, ErrorCode.TARGET_INVALID, none) { emergencyRecall(a) }
        w.advance(3_000)
        refused(a, ErrorCode.TARGET_INVALID, none) { emergencyRecall(a) }
    }

    @Test
    fun fieldsSomebodyOrNobodyGathersOn() {
        val a = player("anna", 40, 40)
        val b = player("bert", 44, 40)
        val c = player("carl", 44, 44)
        w.setLevels(a, Plot.R1 to 1)
        w.setLevels(b, Plot.R1 to 1)
        alliance(a, c)
        val field = w.placeObject(a, MapObjectKind.FIELD, 1, res = Resource.FOOD, amount = 100_000)
        val nobody = "Hier sammelt kein fremder Marsch."
        refusedMarch(b, MarchKind.ATTACK, field, ErrorCode.TARGET_INVALID, nobody)
        send(a, MarchKind.GATHER, field)
        arrive(a)
        assertEquals(MarchState.GATHERING, w.state(a).marches.single().state)
        refusedMarch(a, MarchKind.GATHER, field, ErrorCode.TARGET_INVALID, "Das Feld wird bereits besammelt.")
        refusedMarch(c, MarchKind.GATHER, field, ErrorCode.TARGET_INVALID, "Hier sammelt ein Mitglied deiner Allianz.")
        refusedMarch(a, MarchKind.ATTACK, field, ErrorCode.TARGET_INVALID, nobody)
        refusedMarch(c, MarchKind.ATTACK, field, ErrorCode.TARGET_INVALID, nobody)
        send(b, MarchKind.ATTACK, field)
    }

    @Test
    fun reinforcingABaseWithoutAllianceCenter() {
        val a = player("anna", 40, 40)
        val b = player("bert", 44, 40)
        alliance(a, b)
        refusedMarch(a, MarchKind.REINFORCE, 44 to 40, ErrorCode.REQUIREMENT_NOT_MET, "Die Basis hat kein Allianzzentrum.")
        w.setLevels(b, Plot.ALLIANZ to 1)
        send(a, MarchKind.REINFORCE, 44 to 40)
    }

    // ---------------------------------------------------------------- Alliances and rallies

    @Test
    fun foundingWithABadNameOrDescription() {
        val a = player("anna", 40, 40)
        fun found(name: String, description: String, text: String) =
            refused(a, ErrorCode.VALIDATION, text) { createAlliance(a, AllianceCreateRequest(name, "ERS", JoinMode.OPEN, description)) }
        found("AB", "", "Der Allianzname muss 3 bis 20 Zeichen lang sein.")
        found("Die_Ersten", "", "Der Allianzname darf nur Buchstaben, Ziffern und Leerzeichen enthalten.")
        found("Die Ersten", "x".repeat(501), "Die Beschreibung darf höchstens 500 Zeichen haben.")
    }

    @Test
    fun joiningBelowTheMinimumHq() {
        w.close()
        w = TestWorld(balance = BalanceCodec.default.let { it.copy(alliance = it.alliance.copy(joinMinHq = 5)) })
        val id = alliance(player("anna", 40, 40))
        val b = player("bert", 44, 40)
        w.setLevels(b, Plot.HQ to 4)
        refused(b, ErrorCode.REQUIREMENT_NOT_MET, "Beitritt ab HQ 5.") { joinAlliance(b, id) }
        w.setLevels(b, Plot.HQ to 5)
        w.exec { joinAlliance(b, id) }
    }

    @Test
    fun acceptingSomebodyIntoAFullAlliance() {
        val a = player("anna", 40, 40)
        val places = w.balance.alliance.baseMembers - 1
        val applicants = (0..places).map { player("spieler$it", 50 + it, 50) }
        alliance(a, *applicants.toLongArray(), mode = JoinMode.REQUEST)
        applicants.take(places).forEach { p -> w.exec { answerRequest(a, p, true) } }
        val last = applicants.last()
        repeat(2) { refused(last, ErrorCode.ALLIANCE_FULL, "Die Allianz ist voll.") { answerRequest(a, last, true) } }
        assertNull(w.state(last).alliance, "die Anfrage bleibt offen")
    }

    @Test
    fun disbandingWithOtherMembers() {
        val a = player("anna", 40, 40)
        alliance(a, player("bert", 44, 40))
        refused(a, ErrorCode.VALIDATION, "Auflösen geht nur als letztes Mitglied.") { disbandAlliance(a) }
    }

    @Test
    fun theStarterCanNeitherJoinNorRecallTheRally() {
        val a = player("anna", 40, 40)
        alliance(a)
        val nest = w.placeObject(a, MapObjectKind.NEST, 1, dx = 20)
        val rally = w.exec { createRally(a, RallyRequest(nest.first, nest.second, 5, HeroId.RHEA, inf(50))) }
        refused(a, ErrorCode.VALIDATION, "Du hast den Sammelangriff gestartet.") { joinRally(a, rally, RallyJoinRequest(HeroId.RHEA, inf(10))) }
        w.advance(5 * 60_000)
        val march = w.state(a).marches.single()
        assertEquals(MarchState.OUTBOUND, march.state)
        refused(a, ErrorCode.VALIDATION, "Nach dem Start eines Sammelangriffs ist kein Rückruf möglich.") { recall(a, march.id) }
    }
}
