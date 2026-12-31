package bayern.kickner.ruinborn.client.dialog

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.balance.Balance
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import bayern.kickner.ruinborn.shared.rules.Rules
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Table
import kotlinx.coroutines.launch

/** Question with two answers. [danger] = something is lost for good. */
class ConfirmDialog(
    game: RuinbornGame, title: String, private val text: String, private val yes: String = tr("common.yes"), private val danger: Boolean = false,
    private val no: String = tr("common.no"), private val onYes: () -> Unit,
) : GameDialog(game, title) {
    override val rebuildOnState = false
    override val popup = true
    override fun build() {
        content.add(ui.label(text, wrap = true)).row()
        val buttons = Table()
        buttons.defaults().growX().uniformX()
        buttons.add(ui.button(no, "secondary") { close() }).padRight(12f)
        buttons.add(ui.button(yes, if (danger) "danger" else "default") { close(); onYes() })
        content.add(buttons).padTop(8f).row()
    }
}

/** Orders of more than an hour ask first (concept section 12): a mistaken tap would block the queue and cancelling costs half. */
fun RuinbornGame.confirmLong(stage: Stage, durationMs: Long, action: () -> Unit) =
    confirmIf(stage, durationMs > MS_PER_HOUR, tr("confirm.long", Fmt.duration(durationMs)), action)

/**
 * Actions that take longer than 1 h or end the own protection require confirmation (concept section 12).
 */
fun RuinbornGame.confirmIf(stage: Stage, needed: Boolean, text: String, action: () -> Unit) {
    if (needed) ConfirmDialog(this, tr("confirm.title"), text, onYes = action).show(stage) else action()
}

/**
 * Blocks the game while app and server do not fit together. App too old (HTTP 426): download link.
 * Server too old: try again, the admin has to update it.
 */
class UpdateDialog(game: RuinbornGame) : GameDialog(game, tr("update.title")) {
    override val rebuildOnState = false
    override val popup = true
    override val closable = false
    override fun build() {
        val outdated = game.client.state.outdated
        content.add(ui.label(tr(if (outdated) "update.text" else "update.server"), wrap = true)).row()
        val url = game.updateUrl
        // The session stays on this device, so without a way out the next start would end here again, whatever other servers there are.
        content.add(ui.button(tr("settings.logout"), "secondary") { game.client.leaveServer() }).row()
        if (outdated.not()) content.add(ui.mainButton(tr("update.retry")) { game.io.launch { game.client.reloadAll() } }).row()
        else if (url != null) content.add(ui.mainButton(tr("update.download")) { Gdx.net.openURI(url) }).row()
    }

    override fun onState(s: GameState) {
        if (needed(s).not()) super.close()
    }

    override fun close() {
        // Only [onState] closes it, not a tap beside it or the back key.
    }

    companion object {
        fun needed(s: GameState) = s.outdated || s.serverOutdated
    }
}

/** Opens a dialog via launch option (visual check via screenshot). */
fun openStartDialog(game: RuinbornGame, stage: Stage, name: String?) {
    val parts = name?.split(":").orEmpty()
    if (parts.size >= 3 && parts[0] == "tile") {
        TileInfoDialog(game, parts[1].toInt(), parts[2].toInt()).show(stage); return
    }
    if (parts.size >= 4 && parts[0] == "march") {
        MarchDialog(game, MarchMode.Normal(bayern.kickner.ruinborn.shared.model.MarchKind.valueOf(parts[3])), parts[1].toInt(), parts[2].toInt()).show(stage); return
    }
    // "gift:10" shows the window of a level, "queue:BUILD", "rankings:ALLIANCES", "admin:players" and "guide:fight" a certain tab.
    if (parts.size == 2) {
        when (parts[0]) {
            "gift" -> HqGiftDialog(game, listOf(parts[1].toInt()), preview = true)
            "queue" -> QueueDialog(game, bayern.kickner.ruinborn.client.ui.QueueKind.valueOf(parts[1]))
            "rankings" -> RankingsDialog(game, RankingGroup.valueOf(parts[1]))
            "admin" -> AdminDialog(game, parts[1])
            "guide" -> GuideDialog(game, parts[1])
            "alliance" -> AllianceDialog(game, parts[1])
            "train" -> TrainDialog(game, BuildingType.valueOf(parts[1]))
            "plot" -> BuildingDialog(game, bayern.kickner.ruinborn.shared.model.Plot.valueOf(parts[1]))
            "tasks" -> TasksDialog(game, parts[1])
            "report" -> ReportDetailDialog(game, parts[1].toLong()) {}
            "timer" -> TimerActionDialog(game, parts[1].toLong())
            else -> null
        }?.show(stage)
        return
    }
    if (name == "lastreport") {
        game.client.load({ reports() }) { r -> r.valueOrNull?.firstOrNull()?.let { ReportDetailDialog(game, it.id) {}.show(stage) } }
        return
    }
    val d: GameDialog = when (name) {
        "research" -> ResearchDialog(game)
        "heroes" -> HeroesDialog(game)
        "inventory" -> InventoryDialog(game)
        "alliance" -> AllianceDialog(game)
        "chat" -> ChatDialog(game)
        "reports" -> ReportsDialog(game)
        "tasks" -> TasksDialog(game)
        "rankings" -> RankingsDialog(game)
        "profile" -> ProfileDialog(game, null)
        "settings" -> SettingsDialog(game)
        "more" -> MoreDialog(game)
        "shop" -> ShopDialog(game)
        "shield" -> ShieldDialog(game)
        "delete" -> DeleteAccountDialog(game)
        "confirm" -> ConfirmDialog(game, tr("build.demolish"), tr("build.demolishConfirm", "Farm", 3), danger = true) {}
        "update" -> UpdateDialog(game)
        "rules" -> RulesDialog(game)
        "alliance-progress" -> AllianceDialog(game, "progress")
        "alliance-territory" -> AllianceDialog(game, "territory")
        "train" -> TrainDialog(game, BuildingType.BARRACKS)
        "upgrade" -> TrainDialog(game, BuildingType.BARRACKS, upgrading = true)
        "hospital" -> HospitalDialog(game)
        "building" -> BuildingDialog(game, bayern.kickner.ruinborn.shared.model.Plot.HQ)
        "build-r4" -> BuildingDialog(game, bayern.kickner.ruinborn.shared.model.Plot.R4)
        else -> return
    }
    d.show(stage)
}

/** Description of a building's effect at a given level. */
fun effectText(rules: Rules, type: BuildingType, level: Int, bonuses: Map<BonusKind, Double> = emptyMap()): String {
    if (level <= 0) return ""
    val b: Balance = rules.balance
    return when (type) {
        BuildingType.HQ -> tr("effect.HQ", level)
        BuildingType.WALL -> tr("effect.WALL", Fmt.percent(rules.wallDefenseBonus(level)))
        BuildingType.WAREHOUSE -> {
            val cap = rules.storageCapacity(level, bonuses[BonusKind.STORAGE] ?: 0.0)
            tr("effect.WAREHOUSE", Fmt.num(cap), Fmt.num(rules.protectedAmount(cap)))
        }
        BuildingType.FARM, BuildingType.SAWMILL, BuildingType.STEEL_MILL -> {
            val res = rules.producedResource(type)!!
            val bonus = bonuses[BonusKind.prod(res)] ?: 0.0
            tr("effect.PRODUCTION", Fmt.num((rules.productionPerHour(type, level, bonus) * rules.gameSpeed).toLong()), res.label())
        }
        BuildingType.BARRACKS, BuildingType.FACTORY, BuildingType.RANGE ->
            tr("effect.TRAINING", Fmt.num(rules.orderSize(type, level)), rules.maxTierFor(level), type.trains!!.label())
        BuildingType.HOSPITAL -> {
            val room = Fmt.num(rules.hospitalCapacity(level, bonuses[BonusKind.HOSPITAL_CAP] ?: 0.0))
            val speed = rules.hospitalSpeed(level)
            if (speed > 0) tr("effect.HOSPITAL_SPEED", room, Fmt.percent(speed)) else tr("effect.HOSPITAL", room)
        }
        BuildingType.LAB -> tr("effect.LAB", ((level + 1) / 2).coerceAtMost(b.research.maxLevel))
        BuildingType.RALLY_POINT -> tr("effect.RALLY_POINT", Fmt.num(rules.marchSize(level, bonuses[BonusKind.MARCH_SIZE] ?: 0.0)))
        BuildingType.ALLIANCE_CENTER -> tr("effect.ALLIANCE_CENTER", rules.helpMax(level), Fmt.num(rules.reinforceCapacity(level)))
    }
}

/** What a hero is good at, attack and defense of the same troops in one go: "+20 % Angriff und Verteidigung Infanterie". */
fun heroStrengths(rules: Rules, hero: HeroId, level: Int): String {
    val bonuses = Bonuses.hero(rules.balance, hero, level).toMap()
    val both = UnitType.entries.filter { u -> bonuses[BonusKind.atk(u)].let { it != null && it == bonuses[BonusKind.def(u)] } }
    fun text(who: String, u: UnitType) = tr("hero.fights", Fmt.percent(bonuses.getValue(BonusKind.atk(u))), who)
    val fights = if (both.size == UnitType.entries.size) listOf(text(tr("hero.allTroops"), both.first())) else both.map { text(it.label(), it) }
    val rest = bonuses.filterKeys { k -> both.none { k == BonusKind.atk(it) || k == BonusKind.def(it) } }
    return (fights + listOfNotNull(rest.takeIf { it.isNotEmpty() }?.let { bonusText(it) })).joinToString(", ")
}

/** Bonus description, e.g. "+5 % Nahrungsproduktion". */
fun bonusText(effects: Map<BonusKind, Double>, factor: Double = 1.0): String =
    effects.entries.joinToString(", ") { (k, v) -> "+" + Fmt.percent(v * factor) + " " + k.label() }
