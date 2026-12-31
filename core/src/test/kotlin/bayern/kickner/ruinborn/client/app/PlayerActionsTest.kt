package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.dialog.AdminDialog
import bayern.kickner.ruinborn.client.dialog.AlarmDialog
import bayern.kickner.ruinborn.client.dialog.AllianceDialog
import bayern.kickner.ruinborn.client.dialog.BuildingDialog
import bayern.kickner.ruinborn.client.dialog.ChatDialog
import bayern.kickner.ruinborn.client.dialog.GameDialog
import bayern.kickner.ruinborn.client.dialog.GuideDialog
import bayern.kickner.ruinborn.client.dialog.HeroesDialog
import bayern.kickner.ruinborn.client.dialog.HospitalDialog
import bayern.kickner.ruinborn.client.dialog.HqGiftDialog
import bayern.kickner.ruinborn.client.dialog.InventoryDialog
import bayern.kickner.ruinborn.client.dialog.MarchActionDialog
import bayern.kickner.ruinborn.client.dialog.MoreDialog
import bayern.kickner.ruinborn.client.dialog.ProfileDialog
import bayern.kickner.ruinborn.client.dialog.QueueDialog
import bayern.kickner.ruinborn.client.dialog.RankingsDialog
import bayern.kickner.ruinborn.client.dialog.ReportDetailDialog
import bayern.kickner.ruinborn.client.dialog.ReportsDialog
import bayern.kickner.ruinborn.client.dialog.ResearchDialog
import bayern.kickner.ruinborn.client.dialog.RulesDialog
import bayern.kickner.ruinborn.client.dialog.SettingsDialog
import bayern.kickner.ruinborn.client.dialog.ShieldDialog
import bayern.kickner.ruinborn.client.dialog.ShopDialog
import bayern.kickner.ruinborn.client.dialog.TasksDialog
import bayern.kickner.ruinborn.client.dialog.TileInfoDialog
import bayern.kickner.ruinborn.client.dialog.TimerActionDialog
import bayern.kickner.ruinborn.client.dialog.TrainDialog
import bayern.kickner.ruinborn.client.net.ApiClient
import bayern.kickner.ruinborn.client.screen.LoginScreen
import bayern.kickner.ruinborn.client.ui.QueueKind
import bayern.kickner.ruinborn.shared.dto.AlarmDto
import bayern.kickner.ruinborn.shared.dto.SiegeDto
import bayern.kickner.ruinborn.shared.siege.SiegeTheme
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Plot
import java.lang.reflect.Modifier
import kotlin.coroutines.Continuation
import kotlin.reflect.KClass
import kotlin.reflect.KFunction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Everything a player can do, tapped in the real dialogs. Each entry says which request has to reach the server. If a button gets lost while
 * a dialog is rebuilt, its entry fails (E-79).
 */
class PlayerActionsTest {
    private class Action(val command: KFunction<*>, val request: String, val world: World, val open: ((RuinbornGame) -> GameDialog)?, val taps: TestApp.() -> Unit)

    private val actions = mutableListOf<Action>()

    /** [request] = method, path and body. `#` stands for a number that depends on the balance values. */
    private fun can(command: KFunction<*>, request: String, open: ((RuinbornGame) -> GameDialog)?, world: World = normalWorld, taps: TestApp.() -> Unit) {
        actions += Action(command, request, world, open, taps)
    }

    private fun tile(at: Pair<Int, Int>): (RuinbornGame) -> GameDialog = { TileInfoDialog(it, at.first, at.second) }
    private fun alliance(tab: String): (RuinbornGame) -> GameDialog = { AllianceDialog(it, tab) }
    private fun admin(tab: String): (RuinbornGame) -> GameDialog = { AdminDialog(it, tab) }

    private val alone = normalWorld.with { it.copy(alliance = null) }

    /** Everybody the player has at home, 50 of each type. */
    private val troops = """"troops":[{"type":"INFANTRY","tier":1,"count":50},{"type":"VEHICLE","tier":1,"count":50},{"type":"SHOOTER","tier":1,"count":50}]"""

    init {
        base()
        items()
        marches()
        alliance()
        social()
        account()
        administration()
        minigame()
    }

    private fun base() {
        can(ApiClient::build, """POST /api/build {"plot":"KASERNE"}""", { BuildingDialog(it, Plot.KASERNE) }) { tap("Ausbauen"); yesIfAsked() }
        can(ApiClient::build, """POST /api/build {"plot":"R4","type":"SAWMILL"}""", { BuildingDialog(it, Plot.R4) }) { tap("Bauen", near = "Sägewerk"); yesIfAsked() }
        can(ApiClient::demolish, """POST /api/demolish {"plot":"R1"}""", { BuildingDialog(it, Plot.R1) }) { tap("Abreißen"); tap("Ja") }
        can(ApiClient::research, """POST /api/research {"tech":"METALLURGY"}""", ::ResearchDialog) { tapButton(near = "Metallurgie") }
        can(ApiClient::train, """POST /api/train {"building":"BARRACKS","tier":1,"count":#}""", { TrainDialog(it, BuildingType.BARRACKS) }) { tap("T1"); tap("# ausbilden"); tap("Ja") }
        can(ApiClient::upgrade, """POST /api/upgrade {"building":"BARRACKS","fromTier":1,"tier":3,"count":#}""", { TrainDialog(it, BuildingType.BARRACKS) }) { tap("Aufwerten"); tap(dialog!!.texts().map { it.shown() }.single { "auf T3 aufwerten" in it }) }
        can(ApiClient::heal, """POST /api/heal {"units":[{"type":"INFANTRY","tier":1,"count":50},{"type":"VEHICLE","tier":1,"count":50},{"type":"SHOOTER","tier":1,"count":50}]}""", ::HospitalDialog) { tap("150 heilen") }
        // An hour and a minute are left, that takes five times a quarter of an hour.
        can(ApiClient::speedup, """POST /api/timers/71/speedup {"item":"SPEED_15M","count":1}""", { TimerActionDialog(it, BUILD_TIMER) }) { tap("1×", near = "Beschleuniger 15 min") }
        can(ApiClient::speedup, """POST /api/timers/71/speedup {"item":"SPEED_15M","count":5}""", { TimerActionDialog(it, BUILD_TIMER) }) { tap("5×", near = "Beschleuniger 15 min") }
        can(ApiClient::cancelTimer, "POST /api/timers/71/cancel", { TimerActionDialog(it, BUILD_TIMER) }) { tap("Abbrechen"); tap("Ja") }
        can(ApiClient::requestHelp, "POST /api/timers/71/help", { TimerActionDialog(it, BUILD_TIMER) }) { tap("Allianzhilfe anfordern") }
        can(ApiClient::hqGiftsSeen, "POST /api/hq-gift/seen", { HqGiftDialog(it, listOf(9)) }) { tap("Super!") }
    }

    private fun items() {
        can(ApiClient::useItem, """POST /api/items/use {"item":"RES_STEEL_1M","count":1}""", ::InventoryDialog) { tap("1 öffnen", near = "Stahl") }
        can(ApiClient::useItem, """POST /api/items/use {"item":"RES_STEEL_1M","count":9}""", ::InventoryDialog) { tap("Alle", near = "Stahl") }
        can(ApiClient::openChests, """POST /api/items/open-chests {"resource":"STEEL"}""", ::InventoryDialog) { tap("Alle öffnen", near = "Stahl") }
        can(ApiClient::openChests, "POST /api/items/open-chests {}", ::InventoryDialog) { tap("Alle Kisten öffnen") }
        can(ApiClient::useItem, """POST /api/items/use {"item":"SHIELD_8H","count":1}""", ::InventoryDialog) { tap("Benutzen", near = "Friedensschild 8 h"); tap("Ja") }
        can(ApiClient::useItem, """POST /api/items/use {"item":"SHIELD_3D","count":1}""", ::ShieldDialog) { tap("Benutzen", near = "Friedensschild 3 Tage"); tap("Ja") }
        can(ApiClient::useItem, """POST /api/items/use {"item":"HERO_XP_L","count":1,"heroId":"KAYA"}""", ::HeroesDialog) { tap("1 geben", near = "Demeter") }
        can(ApiClient::useItem, """POST /api/items/use {"item":"HERO_XP_L","count":9,"heroId":"KAYA"}""", ::HeroesDialog) { tap("Alle geben", near = "Demeter") }
        can(ApiClient::useItem, """POST /api/items/use {"item":"RELOCATE","count":1,"x":5,"y":6}""", tile(FREE_TILE), normalWorld.with { it.copy(marches = emptyList()) }) { tap("Hierher umziehen"); tap("Ja") }
    }

    private fun marches() {
        fun march(kind: String, at: Pair<Int, Int>, who: String = """"heroId":"RHEA",$troops""") = """POST /api/marches {"kind":"$kind",$who,"x":${at.first},"y":${at.second}}"""
        can(ApiClient::march, march("ATTACK", ZOMBIES), tile(ZOMBIES)) { tap("Angreifen"); tap("Maximum"); tap("Angreifen") }
        can(ApiClient::march, march("ATTACK", ENEMY_BASE), tile(ENEMY_BASE)) { tap("Angreifen"); tap("Maximum"); tap("Angreifen"); tap("Ja") }
        can(ApiClient::march, march("SCOUT", ENEMY_BASE, """"troops":[]"""), tile(ENEMY_BASE)) { tap("Aufklären"); tap("Aufklären"); tap("Ja") }
        can(ApiClient::march, march("GATHER", FIELD), tile(FIELD)) { tap("Sammeln"); tap("Maximum"); tap("Sammeln") }
        can(ApiClient::march, march("GATHER", FIELD), tile(FIELD), normalWorld.contested()) { tap("Angreifen und sammeln"); tap("Maximum"); tap("Sammeln") }
        can(ApiClient::march, march("ATTACK", BOSS), tile(BOSS), normalWorld.withBoss()) { tap("Angreifen"); tap("Maximum"); tap("Angreifen") }
        can(ApiClient::march, march("REINFORCE", ALLY_BASE), tile(ALLY_BASE)) { tap("Verstärken"); tap("Maximum"); tap("Verstärken") }
        can(ApiClient::march, march("GARRISON", OWN_OUTPOST), tile(OWN_OUTPOST)) { tap("Besatzung schicken"); tap("Maximum"); tap("Besatzung schicken") }
        can(ApiClient::march, march("ATTACK", HORDE_OUTPOST), tile(HORDE_OUTPOST)) { tap("Angreifen"); tap("Maximum"); tap("Angreifen") }
        // Another hero, and fewer troops after "clear".
        can(ApiClient::march, march("GATHER", FIELD, """"heroId":"NOVA","troops":[{"type":"SHOOTER","tier":1,"count":1}]"""), tile(FIELD)) {
            tap("Sammeln"); tap("Artemis"); tap("Maximum"); tap("Leeren"); tap("+", near = "Schützen T1"); tap("Sammeln")
        }
        can(ApiClient::recall, "POST /api/marches/81/recall", { MarchActionDialog(it, GATHER_MARCH) }) { tap("Zurückrufen") }
        can(ApiClient::emergencyRecall, "POST /api/marches/emergency-recall", { QueueDialog(it, QueueKind.MARCHES) }, normalWorld.with { it.copy(emergencyRecallAt = 0) }) { tap("Rückruf"); tap("Rückruf") }
        can(ApiClient::rally, """POST /api/rallies {"x":42,"y":41,"waitMinutes":10,"heroId":"RHEA",$troops}""", tile(NEST)) { tap("Sammelangriff starten"); tap("10 min"); tap("Maximum"); tap("Starten") }
        can(ApiClient::joinRally, """POST /api/rallies/32/join {"heroId":"RHEA",$troops}""", alliance("rallies")) { tap("Beitreten"); tap("Maximum"); tap("Beitreten") }
        can(ApiClient::cancelRally, "POST /api/rallies/31/cancel", alliance("rallies")) { tap("Abbrechen", near = "max") }
        can(ApiClient::giveUpOutpost, "POST /api/outposts/8/give-up", tile(OWN_OUTPOST)) { tap("Aufgeben"); tap("Ja") }
        can(ApiClient::sendGarrisonHome, "POST /api/outposts/garrison/92/send-home", tile(OWN_OUTPOST)) { tap("Heimschicken", near = "Kim") }
    }

    private fun alliance() {
        can(ApiClient::createAlliance, """POST /api/alliances {"name":"Neue Falken","tag":"NEU","joinMode":"REQUEST","description":"Hallo"}""", alliance("overview"), alone) {
            type("Name (3–20 Zeichen)", "Neue Falken"); type("Kürzel (3 Zeichen, A–Z und 0–9)", "neu"); type("Beschreibung (optional)", "Hallo"); tap("auf Anfrage"); tap("Gründen")
        }
        can(ApiClient::joinAlliance, "POST /api/alliances/7/join", alliance("overview"), alone) { tap("Beitreten", near = "Offene") }
        can(ApiClient::joinAlliance, "POST /api/alliances/5/join", alliance("overview"), alone) { tap("Anfragen", near = "Falken") }
        can(ApiClient::leaveAlliance, "POST /api/alliance/leave", alliance("overview"), normalWorld.with { it.copy(alliance = it.alliance!!.copy(rank = AllianceRank.MEMBER)) }) { tap("Austreten"); tap("Ja") }
        can(ApiClient::allianceSettings, """POST /api/alliance/settings {"joinMode":"OPEN","description":"Neu hier"}""", alliance("overview")) { type("Beschreibung (optional)", "Neu hier"); tap("offen"); tap("Speichern") }
        can(ApiClient::disband, "POST /api/alliance/disband", alliance("overview"), lonelyLeader) { tap("Allianz auflösen"); tap("Ja") }
        can(ApiClient::answerRequest, "POST /api/alliance/requests/9/accept", alliance("requests")) { tap("Annehmen") }
        can(ApiClient::answerRequest, "POST /api/alliance/requests/9/reject", alliance("requests")) { tap("Ablehnen") }
        can(ApiClient::manageMember, "POST /api/alliance/members/2/promote", alliance("members")) { tap("Befördern", near = "Kim"); tap("Ja") }
        can(ApiClient::manageMember, "POST /api/alliance/members/4/demote", alliance("members")) { tap("Degradieren", near = "offi"); tap("Ja") }
        can(ApiClient::manageMember, "POST /api/alliance/members/4/make-leader", alliance("members")) { tap("Anführung übergeben", near = "offi"); tap("Ja") }
        can(ApiClient::manageMember, "POST /api/alliance/members/2/kick", alliance("members")) { tap("Entfernen", near = "Kim"); tap("Ja") }
        can(ApiClient::helpAll, "POST /api/alliance/help-all", alliance("help")) { tap("Allen helfen (1)") }
        can(ApiClient::donate, """POST /api/alliance/donate {"tech":"PRODUCTION"}""", alliance("progress")) { tap("Spenden", near = "Produktion") }
        can(ApiClient::claimGift, "POST /api/alliance/gifts/21/claim", alliance("gifts")) { tap("Abholen") }
        can(ApiClient::buy, """POST /api/shop/buy {"item":"RELOCATE","count":1}""", ::ShopDialog) { tap("Kaufen", near = "Umzugsgutschein") }
    }

    private fun social() {
        can(ApiClient::postChat, """POST /api/chat/world {"text":"Hallo Welt"}""", ::ChatDialog) { type("Nachricht (max. 300 Zeichen)", "Hallo Welt"); tap("Senden") }
        can(ApiClient::postChat, """POST /api/chat/alliance {"text":"Hallo Falken"}""", ::ChatDialog) { tap("Allianz"); type("Nachricht (max. 300 Zeichen)", "Hallo Falken"); tap("Senden") }
        can(ApiClient::reportMessage, "POST /api/chat/messages/501/report", ::ChatDialog) { tap("Hallo zusammen"); tap("Melden") }
        can(ApiClient::deleteMessage, "DELETE /api/chat/messages/501", ::ChatDialog) { tap("Hallo zusammen"); tap("Löschen") }
        can(ApiClient::readAllReports, "POST /api/reports/read-all", ::ReportsDialog) { tap("Alle als gelesen markieren") }
        can(ApiClient::deleteReport, "DELETE /api/reports/102", ::ReportsDialog) { tap("Aufklärung: Kim"); tap("Löschen") }
        can(ApiClient::claimDaily, "POST /api/daily/COMRADE/claim", { TasksDialog(it) }) { tap("Abholen", near = "Kamerad") }
        can(ApiClient::claimAchievement, "POST /api/achievements/FIRST_GATHER/claim", { TasksDialog(it) }) { tap("Erfolge (#)"); tap("Abholen", near = "Ressourcen von einem Feld holen") }
        can(ApiClient::equip, """POST /api/cosmetics/equip {"skin":"SKIN_FORT"}""", { ProfileDialog(it, null) }) { tap("Anlegen", near = "Alte Burg") }
        can(ApiClient::equip, """POST /api/cosmetics/equip {"frame":"FRAME_NEST"}""", { ProfileDialog(it, null) }) { tap("Anlegen", near = "Nestjäger") }
    }

    private fun account() {
        fun login(taps: TestApp.() -> Unit): TestApp.() -> Unit = {
            game.setScreen<LoginScreen>()
            settle()
            type("Server-Adresse (https://…)", "http://localhost")
            type("Benutzername", "max")
            type("Passwort", "geheim123")
            taps()
        }
        can(ApiClient::login, """POST /api/auth/login {"username":"max","password":"geheim123"}""", null, taps = login { tapLast("Anmelden") })
        can(ApiClient::register, """POST /api/auth/register {"username":"max","password":"geheim123","inviteCode":"RUIN-1","rulesAccepted":true}""", null) {
            game.setScreen<LoginScreen>()
            settle()
            tap("Registrieren")
            login { type("Einladungscode", "RUIN-1"); tap("Regeln akzeptieren"); tap("Konto erstellen") }()
        }
        can(ApiClient::logout, "POST /api/auth/logout", ::SettingsDialog) { tap("Abmelden"); tap("Ja") }
        can(ApiClient::changePassword, """POST /api/auth/password {"oldPassword":"geheim123","newPassword":"geheim456"}""", ::SettingsDialog) {
            type("Altes Passwort", "geheim123"); type("Neues Passwort (8–128 Zeichen)", "geheim456"); tapLast("Passwort ändern")
        }
        can(ApiClient::deleteAccount, """POST /api/auth/delete {"password":"geheim123","name":"max"}""", ::SettingsDialog) {
            tap("Konto löschen"); type("Passwort", "geheim123"); tap("Weiter"); type("max", "max"); tap("Endgültig löschen")
        }
    }

    private fun administration() {
        fun command(text: String) = """POST /api/admin/command {"text":"$text"}"""
        can(ApiClient::createInvite, """POST /api/admin/invites {"note":"für Kim","maxUses":5,"days":30}""", admin("invite")) { type("Notiz, z. B. für wen (optional)", "für Kim"); tap("5"); tap("30 Tage"); tap("Code erstellen") }
        can(ApiClient::revokeInvite, "POST /api/admin/invites/RUIN%2DWWWW%2DWWWW/revoke", admin("invite")) { tap("Sperren"); tap("Ja") }
        can(ApiClient::serverCode, """POST /api/admin/server-code {"active":false}""", admin("invite")) { tap("Ausschalten"); tap("Ja") }
        can(ApiClient::adminCommand, command("/gift SPEED_60M 1"), admin("gift")) { tap("Verschenken"); tap("Ja") }
        can(ApiClient::adminCommand, command("/announce Wartung"), admin("announce")) { type("Text der Durchsage", "Wartung"); tap("Durchsage senden"); tap("Ja") }
        can(ApiClient::adminCommand, command("/resolve 61"), admin("players")) { tap("In Ordnung") }
        can(ApiClient::adminCommand, command("/del 501"), admin("players")) { tap("Löschen") }
        can(ApiClient::adminCommand, command("/mute Kim 1h"), admin("players")) { tap("[FLK] Kim"); tap("1 Stunde"); tapLast("Stummschalten") }
        can(ApiClient::adminCommand, command("/ban Kim 30d Spam"), admin("players")) { tap("[FLK] Kim"); tap("30 Tage"); type("Grund (optional)", "Spam"); tapLast("Sperren"); tap("Ja") }
        can(ApiClient::adminCommand, command("/rename Kim Kai"), admin("players")) { tap("[FLK] Kim"); type("Neuer Name", "Kai"); tapLast("Umbenennen") }
        can(ApiClient::adminCommand, command("/password Kim geheim789"), admin("players")) { tap("[FLK] Kim"); type("Neues Passwort (8–128 Zeichen)", "geheim789"); tapLast("Neues Passwort setzen") }
    }

    private fun minigame() {
        val world = normalWorld.withSiege()
        can(ApiClient::startSiege, """POST /api/siege/runs {"mode":"ENDLESS","later":false}""", open = null, world) { world.startSiegeWorld(); tap("Säuberung"); tap("Neuer Lauf") }
        can(ApiClient::startSiege, """POST /api/siege/runs {"mode":"ENDLESS","later":true}""", open = null, world) { world.startSiegeWorld(); tap("Säuberung"); tap("Ab Welle 11, halber Rekord"); tap("Neuer Lauf") }
        val alarm = AlarmDto(theme = SiegeTheme.PACK, seed = 1, endsAt = System.currentTimeMillis() + 3_600_000, lives = 20)
        can(ApiClient::startSiege, """POST /api/siege/runs {"mode":"ALARM","later":false}""", open = null, normalWorld.withSiege(SiegeDto(rules = SIEGE_TEST_RULES, alarm = alarm))) {
            normalWorld.withSiege(SiegeDto(rules = SIEGE_TEST_RULES, alarm = alarm)).startSiegeWorld()
            tap("Zombieangriff: Hungriges Rudel, noch #:#"); open(::AlarmDialog); tap("Verteidigen")
        }
        can(ApiClient::openAlarm, "POST /api/siege/alarm", open = null, normalWorld.withSiege(SiegeDto(alarm = AlarmDto(waiting = true)))) { tap("Mehr") }
        can(ApiClient::reportSiege, """POST /api/siege/runs/5/report {"moves":"","until":0,"held":0,"over":true}""", open = null, world) {
            world.startSiegeWorld()
            SiegeField.of(server = null).run { press("Pause"); press("Lauf beenden"); press("Ja") }
            settle()
        }
    }

    /** Orders over an hour ask first, and how long something takes depends on the balance values. */
    private fun TestApp.yesIfAsked() {
        if (dialog?.texts().orEmpty().any { it.shown() == "Ja" }) tap("Ja")
    }

    @Test
    fun everyActionReachesTheServer() {
        val lost = actions.mapNotNull { a ->
            runCatching {
                TestApp.start(a.world.state, a.world::answer)
                a.open?.let { TestApp.open(it) }
                a.taps(TestApp)
                val sent = TestApp.sent.map { it.toString() }
                if (sent.size == 1 && pattern(a.request).matches(sent.single())) null else "gesendet: $sent, Meldungen: ${TestApp.toasts}"
            }.getOrElse { it.message ?: it.toString() }?.let { "${a.command.name}, erwartet ${a.request}\n    $it" }
        }
        assertTrue(lost.isEmpty(), lost.joinToString("\n", "${lost.size} von ${actions.size} Aktionen gehen nicht:\n"))
    }

    /** A new command needs an entry above, so that its button cannot get lost either. */
    @Test
    fun everyCommandHasAnAction() {
        val all = ApiClient::class.java.declaredMethods.filter { it.isSynthetic.not() && Modifier.isPublic(it.modifiers) && it.parameterTypes.lastOrNull() == Continuation::class.java }.map { it.name }.toSet()
        assertEquals(emptySet(), all - READS - WITHOUT_BUTTON - actions.map { it.command.name }.toSet(), "Befehle ohne Eintrag")
        assertEquals(emptySet(), WITHOUT_BUTTON.intersect(actions.map { it.command.name }.toSet()), "Hat inzwischen einen Knopf")
    }

    /** The way to everything that has no place on the base or the map. */
    @Test
    fun everyDialogCanBeReached() {
        fun way(goal: KClass<out GameDialog>, vararg taps: String) = goal to taps.toList()
        val ways = listOf(
            way(HeroesDialog::class, "Mehr", "Helden"), way(AllianceDialog::class, "Allianz"), way(ChatDialog::class, "Nachrichten", "Chat"), way(ReportsDialog::class, "Nachrichten", "Berichte (#)"), way(MoreDialog::class, "Mehr"),
            way(QueueDialog::class, "Bau #/#"), way(QueueDialog::class, "Truppen #/#"), way(QueueDialog::class, "Forschung"), way(GuideDialog::class, "Macht"),
            way(ShieldDialog::class, "Schild aktivieren"), way(TasksDialog::class, "Nächstes Ziel"), way(ReportDetailDialog::class, "Nachrichten", "Berichte (#)", "Nachricht"),
            way(TasksDialog::class, "Mehr", "Aufgaben und Erfolge"), way(InventoryDialog::class, "Mehr", "Inventar"), way(ResearchDialog::class, "Mehr", "Forschung"),
            way(RankingsDialog::class, "Mehr", "Ranglisten"), way(ShopDialog::class, "Mehr", "Shop"), way(GuideDialog::class, "Mehr", "Spielhilfe"),
            way(ProfileDialog::class, "Mehr", "Profil und Kosmetik"), way(RulesDialog::class, "Mehr", "Serverregeln"), way(SettingsDialog::class, "Mehr", "Einstellungen"),
            way(AdminDialog::class, "Mehr", "Verwaltung"), way(ShopDialog::class, "Schild aktivieren", "Zum Shop"),
        )
        val lost = ways.mapNotNull { (goal, taps) ->
            runCatching {
                TestApp.start(normalWorld.state, normalWorld::answer)
                taps.forEach { TestApp.tap(it) }
                assertEquals(goal, TestApp.dialog?.let { it::class })
            }.exceptionOrNull()?.let { "${taps.joinToString(" → ")}: ${it.message}" }
        }
        assertTrue(lost.isEmpty(), lost.joinToString("\n", "${lost.size} Wege fehlen:\n"))
    }

    /** The buildings lead to what they are for. */
    @Test
    fun everyBuildingOpensItsFunction() {
        val functions = mapOf(
            (Plot.KASERNE to "Ausbilden") to TrainDialog::class, (Plot.FABRIK to "Ausbilden") to TrainDialog::class, (Plot.SCHIESSSTAND to "Ausbilden") to TrainDialog::class,
            (Plot.LAZARETT to "Verwundete heilen") to HospitalDialog::class, (Plot.LABOR to "Forschen") to ResearchDialog::class, (Plot.ALLIANZ to "Allianz") to AllianceDialog::class,
            (Plot.SAMMELPUNKT to "Helden") to HeroesDialog::class, (Plot.LAGER to "Inventar") to InventoryDialog::class,
        )
        functions.forEach { (way, goal) ->
            TestApp.start(normalWorld.state, normalWorld::answer)
            TestApp.open { BuildingDialog(it, way.first) }
            TestApp.tap(way.second)
            assertEquals<KClass<*>?>(goal, TestApp.dialog?.let { it::class }, "${way.first}")
        }
    }

    private companion object {
        /** They only load something that a dialog or a screen shows. */
        val READS = setOf(
            "version", "rules", "health", "balance", "state", "map", "outposts", "alliances", "alliance", "allianceRequests", "helpList", "rallies", "gifts",
            "chat", "reports", "report", "ranking", "profile", "admin",
        )

        /** The server can do it, but the app has never had a button for it: the host sends a reinforcement home (concept section 8). */
        val WITHOUT_BUTTON = setOf("sendHome")
    }
}
