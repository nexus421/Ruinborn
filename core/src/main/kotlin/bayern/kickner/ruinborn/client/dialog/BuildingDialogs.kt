package bayern.kickner.ruinborn.client.dialog

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.render.SpriteMap
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.Mark
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.live
import bayern.kickner.ruinborn.client.ui.timerTitle
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.BuildRequest
import bayern.kickner.ruinborn.shared.dto.DemolishRequest
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.TimerDto
import bayern.kickner.ruinborn.shared.dto.TrainRequest
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import bayern.kickner.ruinborn.shared.rules.Rules
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.ButtonGroup
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import ktx.actors.onChange

// ---------------------------------------------------------------- Helpers

fun PlayerState.stock(): Map<Resource, Long> = resources.associate { it.resource to it.amount }

/** Research plus everything the alliance gives: progress and outposts. */
fun PlayerState.bonuses(rules: Rules): Bonuses = Bonuses.research(rules.balance, research.associate { it.tech to it.level }) + Bonuses.of(allianceBonuses) + Bonuses.of(trophyBonuses)
fun PlayerState.speedBonus(rules: Rules, kind: BonusKind): Double = bonuses(rules)[kind]
fun PlayerState.levelOf(type: BuildingType): Int = buildings.filter { it.type == type }.maxOfOrNull { it.level } ?: 0
fun PlayerState.hq(): Int = levelOf(BuildingType.HQ)
fun PlayerState.canAfford(c: Cost) = Resource.entries.all { r -> (resources.firstOrNull { it.resource == r }?.amount ?: 0) >= c[r] }

/** Reason why building is not possible, or `null` (the server checks anyway, this is only for display). */
fun buildProblem(p: PlayerState, rules: Rules, plot: Plot, type: BuildingType, level: Int): String? {
    val b = rules.building(type)
    val hq = p.hq()
    val builds = p.timers.filter { it.kind == TimerKind.BUILD }
    val hqBlocker = if (type == BuildingType.HQ) rules.hqBlocker(BuildingType.entries.associateWith { p.levelOf(it) }, level) else null
    return when {
        level > b.maxLevel -> tr("build.maxLevel")
        builds.any { it.plot == plot } -> tr("build.running")
        hqBlocker != null -> tr("build.needBuilding", hqBlocker.first.label(), hqBlocker.second)
        type != BuildingType.HQ && level > hq -> tr("build.needHq", level)
        level == 1 && hq < b.unlockHq -> tr("build.needHq", b.unlockHq)
        level == 1 && plot.isResourcePlot && hq < rules.balance.resourcePlots.getValue(plot) -> tr("build.needHq", rules.balance.resourcePlots.getValue(plot))
        builds.size >= p.limits.buildQueues -> tr("build.queuesFull", p.limits.buildQueues)
        p.canAfford(rules.buildingCost(type, level)) -> null
        // Chests may fill the stock beyond the capacity, so this is only a hint for whoever cannot pay.
        p.resources.any { rules.buildingCost(type, level)[it.resource] > it.capacity } -> tr("build.warehouseTooSmall")
        else -> tr("common.notEnough")
    }
}

/** Card of a running order: name, progress, remaining time. Tapping opens the actions. */
fun GameDialog.timerCard(t: TimerDto): Button {
    val server = game.client.api.serverTime
    val card = ui.tapRow { TimerActionDialog(game, t.id).show(stage) }
    val head = Table()
    head.add(ui.label(timerTitle(t), "bold", wrap = true)).growX()
    val left = ui.label("", "accent")
    left.live { left.setText(Fmt.countdown(t.endsAt - server.now())) }
    head.add(left).padLeft(12f)
    card.add(head).growX().row()
    card.add(ui.bar({ (server.now() - t.startedAt).toFloat() / (t.endsAt - t.startedAt).coerceAtLeast(1) }, Palette.barInfo)).growX().padTop(8f).padBottom(8f).row()
    card.add(ui.label(tr("timer.actions"), "small").apply { color = Palette.info }).left()
    return card
}

// ---------------------------------------------------------------- Buildings

/** Building: info, upgrade, demolish, or the build menu for empty slots (concept section 12). */
class BuildingDialog(game: RuinbornGame, private val plot: Plot) : GameDialog(game, plot.label()) {
    override fun build() {
        val p = state.player ?: return
        val rules = state.rules ?: return
        val existing = p.buildings.firstOrNull { it.plot == plot }
        val timer = p.timers.firstOrNull { it.kind == TimerKind.BUILD && it.plot == plot }
        val bonuses = p.bonuses(rules).toMap()
        titleLabel.setText(existing?.type?.label() ?: plot.label())
        pill(existing?.let { tr("common.level", it.level) })

        if (existing == null) {
            if (timer != null) {
                content.add(timerCard(timer)).row(); return
            }
            // The matching building of the neighbourhood comes first. Any other one is just as possible.
            val fits = game.assets.layout.plots.firstOrNull { it.plot == plot }?.type
            val types = if (plot.isResourcePlot) BuildingType.RESOURCE_TYPES.sortedByDescending { it == fits } else listOf(plot.fixedType!!)
            types.forEach { t -> buildCard(p, rules, t, 1, bonuses) }
            return
        }
        content.add(ui.label(tr("desc.${existing.type.name}"), "muted", wrap = true)).row()
        if (existing.type == BuildingType.ALLIANCE_CENTER) {
            hint(tr("build.reinforcements", Fmt.num(p.limits.reinforcementsStationed), Fmt.num(p.limits.reinforceCapacity)))
        }
        val function: Pair<String, () -> GameDialog>? = when (existing.type) {
            BuildingType.BARRACKS, BuildingType.FACTORY, BuildingType.RANGE -> tr("building.train") to { TrainDialog(game, existing.type) }
            BuildingType.HOSPITAL -> tr("building.heal") to { HospitalDialog(game) }
            BuildingType.LAB -> tr("building.research") to { ResearchDialog(game) }
            BuildingType.ALLIANCE_CENTER -> tr("nav.alliance") to { AllianceDialog(game) }
            BuildingType.RALLY_POINT -> tr("nav.heroes") to { HeroesDialog(game) }
            BuildingType.WAREHOUSE -> tr("inventory.title") to { InventoryDialog(game) }
            else -> null
        }
        function?.let { (text, open) -> content.add(ui.mainButton(text) { replaceBy(open()) }).row() }
        if (timer != null) content.add(timerCard(timer)).row()
        if (existing.level < rules.building(existing.type).maxLevel) buildCard(p, rules, existing.type, existing.level + 1, bonuses)
        else {
            content.add(ui.label(effectText(rules, existing.type, existing.level, bonuses), wrap = true)).row()
            hint(tr("build.maxLevel"))
        }
        if (plot.isResourcePlot && timer == null) {
            content.add(ui.button(tr("build.demolish"), "danger") {
                ConfirmDialog(game, tr("build.demolish"), tr("build.demolishConfirm", existing.type.label(), existing.level), danger = true) {
                    game.client.command({ demolish(DemolishRequest(plot)) }) { close() }
                }.show(stage)
            }).padTop(12f).row()
        }
    }

    private fun buildCard(p: PlayerState, rules: Rules, type: BuildingType, level: Int, bonuses: Map<BonusKind, Double>) {
        val card = ui.row(22f)
        val head = Table()
        head.add(ui.icon(SpriteMap.buildingIcon(type), 68f)).size(68f).padRight(16f)
        val info = Table()
        info.add(ui.label(if (level == 1) type.label() else tr("build.upgradeTo", level), "bold", wrap = true)).growX().row()
        if (level > 1) info.add(ui.label(tr("build.now", effectText(rules, type, level - 1, bonuses)), "muted", wrap = true)).growX().row()
        info.add(ui.label(if (level > 1) tr("build.then", effectText(rules, type, level, bonuses)) else effectText(rules, type, level, bonuses), "small", wrap = true)).growX().row()
        val look = if (type == BuildingType.WALL) null else SpriteMap.building(type).looks.firstOrNull { it.level >= level && it.level > 1 }?.level
        if (look != null) info.add(ui.label(if (look == level) tr("build.newLook") else tr("build.nextLook", look), "muted", wrap = true)).growX().row()
        head.add(info).growX()
        card.add(head).growX().row()
        card.add(ui.cost(rules.buildingCost(type, level), p.stock())).left().padTop(12f).row()
        val problem = buildProblem(p, rules, plot, type, level)
        if (problem != null) card.add(ui.label(problem, "bad", wrap = true)).growX().padTop(6f).row()
        val duration = rules.buildingTimeMs(type, level, p.speedBonus(rules, BonusKind.BUILD_SPEED))
        val text = tr("common.withTime", if (level == 1) tr("build.build") else tr("build.upgrade"), Fmt.duration(duration))
        card.add(ui.mainButton(text, enabled = problem == null) {
            val req = BuildRequest(plot, if (plot.isResourcePlot && level == 1) type else null)
            game.confirmLong(stage, duration) {
                game.client.command({ build(req) }) { if (it is ApiResult.Ok) close() }
            }
        }).growX().padTop(12f)
        content.add(card).row()
    }
}

// ---------------------------------------------------------------- Training

fun UnitType.color(): Color = when (this) {
    UnitType.INFANTRY -> Palette.accent
    UnitType.SHOOTER -> Palette.info
    UnitType.VEHICLE -> UNIT_RED
}

private val UNIT_RED = Color.valueOf("ff8a73ff")

/** The type this one is strong against, and the type that is strong against this one. */
fun Rules.counterOf(type: UnitType): Pair<UnitType, UnitType> = with(balance.combat.counters) { getValue(type) to entries.first { it.value == type }.key }

/** Values of a troop type as bars. The marks show the other two types on the same tier (concept section 12). */
fun GameDialog.unitBars(rules: Rules, type: UnitType, tier: Int): Table {
    val t = Table()
    val stats = UnitType.entries.associateWith { rules.unitStats(it, tier) }
    fun row(name: String, value: String, share: (UnitType) -> Float) {
        t.add(ui.label(name, "small")).width(170f).left()
        t.add(ui.bar({ share(type) }, type.color(), 22f, UnitType.entries.filter { it != type }.map { Mark(share(it), it.color()) })).growX().height(40f)
        t.add(ui.label(value, "bold", align = Align.right)).width(110f).right().row()
    }
    fun value(name: String, get: (UnitType) -> Double) {
        val top = UnitType.entries.maxOf(get) * 1.12
        row(tr(name), Fmt.num(get(type).toLong())) { (get(it) / top).toFloat() }
    }
    value("unit.attack") { stats.getValue(it).atk }
    value("unit.defense") { stats.getValue(it).def }
    value("unit.life") { stats.getValue(it).hp }
    value("unit.load") { stats.getValue(it).load }
    // Fewer seconds per tile are better, so the bar turns the value around.
    val sec = { u: UnitType -> rules.balance.units.getValue(u).secPerTile }
    row(tr("unit.speed"), tr("unit.perTile", Fmt.num(sec(type)))) { (UnitType.entries.minOf(sec) / sec(it) * 0.92).toFloat() }
    val legend = Table()
    UnitType.entries.forEach { u ->
        legend.add(ui.bar({ 1f }, u.color(), 16f)).width(24f).padRight(8f)
        legend.add(ui.label(u.label(), "muted")).padRight(24f)
    }
    t.add(legend).colspan(3).left().padTop(6f)
    return t
}

/** "Strong against" and "weak against" side by side. */
fun GameDialog.counterCards(rules: Rules, type: UnitType): Table {
    val (strong, weak) = rules.counterOf(type)
    val percent = Fmt.percent(rules.balance.combat.counterMultiplier - 1)
    val t = Table()
    fun card(title: String, style: String, other: UnitType) = Table().apply {
        background = ui.theme.card
        pad(12f, 18f, 14f, 18f)
        add(ui.label(title, style)).left().row()
        add(ui.label(tr("unit.counter", other.label(), percent), "small", wrap = true)).growX()
    }
    t.defaults().growX().uniformX()
    t.add(card(tr("unit.strong"), "good", strong)).padRight(12f)
    t.add(card(tr("unit.weak"), "bad", weak))
    return t
}

class TrainDialog(game: RuinbornGame, private val building: BuildingType) : GameDialog(game, building.label()) {
    private var tier = 0
    private var count = 0

    override fun build() {
        val p = state.player ?: return
        val rules = state.rules ?: return
        val unit = building.trains ?: return
        val level = p.levelOf(building)
        titleLabel.setText(building.label())
        pill(tr("common.level", level))
        if (level == 0) {
            hint(tr("train.notBuilt")); return
        }
        val maxTier = rules.maxTierFor(level)
        // The best tier is the usual choice.
        if (tier == 0) tier = maxTier
        tier = tier.coerceIn(1, maxTier)
        val running = p.timers.firstOrNull { it.kind == TimerKind.TRAIN && it.target == building.name }
        if (running != null) content.add(timerCard(running)).row()

        val tiers = Table()
        val group = ButtonGroup<Button>().apply { setMaxCheckCount(1); setMinCheckCount(1) }
        val all = rules.balance.tiers.maxTier
        for (t in 1..all) {
            val open = t <= maxTier
            val b = Button(ui.skin, "choice")
            b.pad(6f, 4f, 8f, 4f)
            b.add(ui.label("T$t", "bold").apply { if (open.not()) color = Palette.muted }).row()
            if (open.not()) b.add(ui.label(tr("train.from", rules.tierUnlockLevel(t)), "muted")).padTop(-6f)
            b.isDisabled = open.not()
            group.add(b)
            b.isChecked = t == tier
            b.onChange { if (isChecked && t != tier) { tier = t; count = 0; refresh() } }
            tiers.add(b).growX().uniformX().height(88f).pad(4f)
            if (t % TIERS_PER_ROW == 0) tiers.row()
        }
        content.add(tiers).row()
        content.add(unitBars(rules, unit, tier)).row()
        content.add(counterCards(rules, unit)).row()

        val orderSize = rules.orderSize(building, level)
        val price = rules.unitStats(unit, tier).cost
        val affordable = Resource.entries.minOf { r -> if (price[r] <= 0) Long.MAX_VALUE else (p.stock()[r] ?: 0) / price[r] }.coerceAtMost(orderSize.toLong()).toInt()
        if (count == 0) count = affordable
        count = count.coerceIn(1, orderSize)
        val home = p.troops.filter { it.type == unit && it.tier == tier }.sumOf { it.home }
        val head = Table()
        val countLabel = ui.label("", "bold")
        head.add(countLabel).growX()
        head.add(ui.label(tr("train.home", Fmt.num(home)), "muted"))
        val costs = Table()
        val send = ui.mainButton("") {
            game.confirmLong(stage, rules.trainTimeMs(unit, tier, count, p.speedBonus(rules, BonusKind.TRAIN_SPEED))) {
                game.client.command({ train(TrainRequest(building, tier, count)) }) { if (it is ApiResult.Ok) { count = 0; refresh() } }
            }
        }
        fun update() {
            countLabel.setText(tr("train.count", Fmt.num(count), Fmt.num(orderSize)))
            costs.clearChildren()
            costs.add(ui.cost(rules.trainCost(unit, tier, count), p.stock())).left().expandX()
            send.setText(tr("common.withTime", tr("train.start", Fmt.num(count)), Fmt.duration(rules.trainTimeMs(unit, tier, count, p.speedBonus(rules, BonusKind.TRAIN_SPEED)))))
        }
        val stepper = ui.Stepper(1, orderSize, count) { count = it; update() }
        content.add(head).row()
        content.add(stepper).row()
        content.add(costs).row()
        update()
        if (running != null) hint(tr("train.busy"))
        send.isDisabled = running != null
        val buttons = Table()
        buttons.add(ui.button(tr("train.max"), "secondary") { stepper.value = affordable.coerceAtLeast(1) }).growY().padRight(12f)
        buttons.add(send).growX()
        content.add(buttons).row()
    }

    private companion object {
        /** Eight tiers do not fit into one row on a phone. */
        const val TIERS_PER_ROW = 4
    }
}
