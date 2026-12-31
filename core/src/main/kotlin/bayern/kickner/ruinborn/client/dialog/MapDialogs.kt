package bayern.kickner.ruinborn.client.dialog

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.render.Relation
import bayern.kickner.ruinborn.client.render.SpriteMap
import bayern.kickner.ruinborn.client.render.color
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.render.greatestLoad
import bayern.kickner.ruinborn.client.render.healthyTroops
import bayern.kickner.ruinborn.client.render.recommended
import bayern.kickner.ruinborn.client.render.recommendedLoad
import bayern.kickner.ruinborn.client.render.relationOf
import bayern.kickner.ruinborn.client.render.strongest
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.state.gatherBonus
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.HelpArticle
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.Ui
import bayern.kickner.ruinborn.client.ui.blitzAt
import bayern.kickner.ruinborn.client.ui.blitzQuestion
import bayern.kickner.ruinborn.client.ui.bossPercent
import bayern.kickner.ruinborn.client.ui.isHere
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.leftShare
import bayern.kickner.ruinborn.client.ui.live
import bayern.kickner.ruinborn.client.ui.marchIcon
import bayern.kickner.ruinborn.client.ui.marchTitle
import bayern.kickner.ruinborn.client.ui.powerLeft
import bayern.kickner.ruinborn.client.ui.protection
import bayern.kickner.ruinborn.client.ui.stats
import bayern.kickner.ruinborn.client.ui.tiles
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.combat.BossForecast
import bayern.kickner.ruinborn.shared.combat.FightForecast
import bayern.kickner.ruinborn.shared.combat.bossForecast
import bayern.kickner.ruinborn.shared.combat.guardForecast
import bayern.kickner.ruinborn.shared.combat.zombieForecast
import bayern.kickner.ruinborn.shared.dto.BossDto
import bayern.kickner.ruinborn.shared.dto.HeroDto
import bayern.kickner.ruinborn.shared.dto.ItemUseRequest
import bayern.kickner.ruinborn.shared.dto.MapObjectDto
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.OutpostsDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.ScoutReport
import bayern.kickner.ruinborn.shared.dto.TroopDto
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.FightRating
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.ReportKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import bayern.kickner.ruinborn.shared.rules.MonsterStats
import bayern.kickner.ruinborn.shared.rules.Rules
import bayern.kickner.ruinborn.shared.world.Tile
import bayern.kickner.ruinborn.shared.world.WorldPlan
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.ButtonGroup
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.Widget
import com.badlogic.gdx.utils.Align
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import ktx.actors.onChange

// ---------------------------------------------------------------- Tile info

/** Info panel of a map tile with the available actions (concept section 12). */
class TileInfoDialog(game: RuinbornGame, private val x: Int, private val y: Int) : GameDialog(game, "($x, $y)") {
    private var outposts: OutpostsDto? = null
    private var shownOutpost: MapObjectDto? = null
    private var allianceVersion = -1

    override fun onState(s: GameState) {
        val o = s.map.byTile[x to y]
        if (o?.kind == MapObjectKind.OUTPOST && (o != shownOutpost || s.allianceVersion != allianceVersion)) loadOutposts(o, s.allianceVersion)
        super.onState(s)
    }

    private fun loadOutposts(o: MapObjectDto, version: Int) {
        shownOutpost = o
        allianceVersion = version
        fetch({ outposts() }) { outposts = it; refresh() }
    }

    override fun build() {
        val p = state.player ?: return
        val rules = state.rules ?: return
        val o = state.map.byTile[x to y]
        help(when (o?.kind) {
            MapObjectKind.NEST -> HelpArticle.NESTS
            MapObjectKind.BOSS -> HelpArticle.BOSS
            MapObjectKind.OUTPOST -> HelpArticle.OUTPOSTS
            MapObjectKind.FIELD -> HelpArticle.GATHER
            MapObjectKind.BASE -> HelpArticle.SHIELD.takeIf { o.playerId != p.playerId }
            MapObjectKind.ZOMBIE, null -> null
        })
        val zone = rules.zoneOf(x, y)
        val dist = rules.distance(p.base.x, p.base.y, x, y)
        hint(tr("tile.zone", x, y, zone, tiles(dist)))
        val actions = Table()
        actions.defaults().growX().padBottom(12f)
        fun action(text: String, style: String = "default", onClick: () -> Unit) = actions.add(ui.button(text, style) { onClick() }).row()
        val inAlliance = p.alliance != null
        val land = state.map.outposts.firstOrNull { it.allianceId != null && rules.outpostSiteAt(x, y, mapOf(it.site to (it.x to it.y))) != null }
        val foreignLand = land != null && land.allianceId != p.alliance?.id
        val site = land?.let { rules.outpostSite(it.site) }
        if (land != null && site != null && o?.kind != MapObjectKind.OUTPOST) {
            if (foreignLand) hint(tr("tile.foreignLand", land.allianceTag ?: "?", site.name))
            else hint(tr("tile.ownLand", site.name, Fmt.percent(rules.outpostLevel(site).gatherBonus)))
        }
        val boss = p.boss
        if (boss != null && boss.isHere.not() && boss.x == x && boss.y == y) {
            content.add(ui.entry(ui.icon(IconSprite.SKULL), tr("tile.boss"), tr("tile.bossPlanned", Fmt.time(boss.startsAt)), background = ui.theme.cardBlue, textStyle = "small")).row()
        }
        val place = WorldPlan.placeAt(x, y)
        when {
            // A special place: nobody owns it, nobody fights for it, but everybody can say where it is (E-135).
            o == null && place != null -> {
                titleLabel.setText(place.title)
                content.add(ui.entry(ui.icon(IconSprite.MAP), tr("tile.place"), tr("place.${place.name}"), textStyle = "small")).row()
            }
            o == null -> {
                val road = WorldPlan.at(x, y).let { it == Tile.ROAD || it == Tile.HIDDEN_ROAD }
                titleLabel.setText(tr(if (road) "tile.road" else "tile.empty"))
                if (WorldPlan.at(x, y) == Tile.HOUSE && rules.zoneOf(x, y) == rules.balance.spawn.zones.maxOf { it.zone }) hint(tr("tile.house"))
                fun beside(o: MapObjectDto) = max(abs(o.x - x), abs(o.y - y)) <= 1
                val land = WorldPlan.baseProblem(x, y) ?: tr("tile.yard").takeIf { state.map.outposts.any(::beside) }
                    ?: tr("tile.bossClose").takeIf { state.map.objects.values.any { it.kind == MapObjectKind.BOSS && beside(it) } }
                val problem = land ?: relocateProblem(p, rules, zone, foreignLand, game.client.api.serverTime.now())
                val vouchers = p.items.firstOrNull { it.item == ItemId.RELOCATE }?.count ?: 0
                actions.add(ui.mainButton(tr("tile.relocate"), IconSprite.RELOCATE, problem == null) {
                    ConfirmDialog(game, tr("tile.relocate"), tr("tile.relocateConfirm", x, y)) {
                        game.client.command({ useItem(ItemUseRequest(ItemId.RELOCATE, 1, x = x, y = y)) }) { if (it is ApiResult.Ok) close() }
                    }.show(stage)
                }).row()
                actions.add(ui.label(problem ?: tr("tile.relocateVouchers", vouchers), if (problem != null) "bad" else "muted", wrap = true)).row()
            }
            o.kind == MapObjectKind.ZOMBIE -> {
                val z = rules.zombie(o.level)
                val r = rules.zombieReward(o.level)
                titleLabel.setText(tr("tile.zombies"))
                pill(tr("common.level", o.level))
                enemy(z, rules.zombieForecast(strongest(p.healthyTroops(), p.limits.marchSize), p.bonuses(rules), o.level))
                rewards(tr("tile.rewards"), r.value, tr("tile.rewardXp", Fmt.num(r.heroXp)))
                firstWinCard(p, rules, o.level)?.let { content.add(it).row() }
                if (o.level > p.limits.maxZombieAttackLevel) hint(tr("tile.zombieLocked", p.limits.maxZombieAttackLevel))
                else actions.add(ui.mainButton(tr("tile.attack"), IconSprite.SWORD) { MarchDialog(game, MarchMode.Normal(MarchKind.ATTACK), x, y).show(stage) }).row()
            }
            o.kind == MapObjectKind.BOSS -> boss(p, rules, boss?.takeIf { it.objectId == o.id }, actions)
            o.kind == MapObjectKind.OUTPOST -> outpost(p, rules, o) { text, style, onClick -> action(text, style, onClick) }
            o.kind == MapObjectKind.NEST -> {
                val n = rules.nest(o.level)
                titleLabel.setText(tr("tile.nestTitle"))
                pill(tr("common.level", o.level))
                content.add(ui.entry(ui.icon(IconSprite.SWORD), tr("tile.power", Fmt.num(n.power)), tr("tile.zombieCount", Fmt.num(n.count)))).row()
                rewards(tr("tile.nestPot"), rules.nestReward(o.level).value, tr("tile.nestPotText"))
                hint(tr("tile.nestHint"))
                if (inAlliance) action(tr("tile.rally")) { MarchDialog(game, MarchMode.RallyCreate, x, y).show(stage) }
                else hint(tr("tile.needAlliance"))
            }
            o.kind == MapObjectKind.FIELD -> {
                titleLabel.setText(tr("tile.field", o.resType!!.label()))
                pill(tr("common.level", o.level))
                val rate = rules.gatherRatePerHour(o.level, o.resType!!, p.bonuses(rules)[BonusKind.GATHER_SPEED] + state.map.gatherBonus(rules, o, p.alliance?.id))
                content.add(ui.entry(ui.resourceIcon(o.resType!!), tr("tile.fieldStock", Fmt.num(o.amount ?: 0)), tr("tile.fieldRate", Fmt.num(rate.toLong())))).row()
                val occupant = o.occupiedByMarchId?.let { id -> state.allMarches.firstOrNull { it.id == id } }
                // Bigger fields need better machines (E-49): the best own building of the same resource counts.
                val producer = rules.producerOf(o.resType!!)
                val need = rules.fieldNeedsProduction(o.level)
                when {
                    occupant == null && p.levelOf(producer) < need -> hint(tr("tile.fieldLocked", producer.label(), need, p.levelOf(producer)))
                    occupant == null -> action(tr("tile.gather")) { MarchDialog(game, MarchMode.Normal(MarchKind.GATHER), x, y).show(stage) }
                    occupant.playerId == p.playerId -> hint(tr("tile.ownGatherer"))
                    else -> {
                        hint(tr("tile.gatheredBy", occupant.playerName ?: "?"))
                        val rel = relationOf(occupant.playerId, occupant.allianceId, p.playerId, p.alliance?.id)
                        val hq = state.map.objects.values.firstOrNull { it.kind == MapObjectKind.BASE && it.playerId == occupant.playerId }?.hq
                        val gap = if (rel == Relation.ENEMY && hq != null) levelGapText(rules, p.hq(), hq) else null
                        if (gap != null) hint(gap)
                        else if (rel == Relation.ENEMY) {
                            // One button for one intention: a gathering march fights for the field and works on it. Only where it would turn
                            // back an attack takes its place, never at the cost of the own protection without asking (E-120, E-127).
                            val obstacle = when {
                                p.levelOf(producer) < need -> tr("tile.fieldLocked", producer.label(), need, p.levelOf(producer)) + " " + tr("tile.attackTakesCargo")
                                p.protection(game.client.api.serverTime.now()) != null -> tr("tile.gatherProtected")
                                else -> null
                            }
                            hint(obstacle ?: tr("tile.gatherFight"))
                            if (obstacle == null) action(tr("tile.attackAndGather"), "danger") { MarchDialog(game, MarchMode.Normal(MarchKind.GATHER), x, y).show(stage) }
                            else action(tr("tile.attackGatherer"), "danger") { MarchDialog(game, MarchMode.Normal(MarchKind.ATTACK), x, y).show(stage) }
                        }
                    }
                }
            }
            else -> {
                val rel = relationOf(o.playerId, o.allianceId, p.playerId, p.alliance?.id)
                titleLabel.setText((o.allianceTag?.let { "[$it] " } ?: "") + (o.playerName ?: "?"))
                pill(tr("tile.hq", o.hq))
                if (o.shielded) content.add(ui.entry(ui.icon(IconSprite.SHIELD), tr(if (o.offline) "hud.shield.OFFLINE" else "tile.shielded"), tr(if (o.offline) "tile.offline" else "tile.shielded.text"), background = ui.theme.cardBlue, textStyle = "small")).row()
                if (o.trophy) content.add(ui.entry(ui.icon(IconSprite.SKULL), tr("tile.trophy"), tr("tile.trophyText", bonusText(rules.balance.boss.trophy)), background = ui.theme.cardGold, textStyle = "small")).row()
                // Attack limit (E-36): the server checks it too, the dialog only explains it beforehand.
                val gap = levelGapText(rules, p.hq(), o.hq)
                when (rel) {
                    Relation.OWN -> action(tr("tile.enterBase")) { close(); game.showBase() }
                    Relation.ALLY -> {
                        action(tr("tile.reinforce")) { MarchDialog(game, MarchMode.Normal(MarchKind.REINFORCE), x, y).show(stage) }
                    }
                    else -> if (o.shielded.not() && gap != null) hint(gap)
                    else if (o.shielded.not()) {
                        action(tr("tile.attack"), "danger") { MarchDialog(game, MarchMode.Normal(MarchKind.ATTACK), x, y).show(stage) }
                        action(tr("tile.scout"), "secondary") { MarchDialog(game, MarchMode.Normal(MarchKind.SCOUT), x, y).show(stage) }
                        if (inAlliance) action(tr("tile.rally"), "secondary") { MarchDialog(game, MarchMode.RallyCreate, x, y).show(stage) }
                    }
                }
                o.playerId?.let { pid -> if (rel != Relation.OWN) action(tr("tile.profile"), "secondary") { ProfileDialog(game, pid).show(stage) } }
            }
        }
        if (actions.hasChildren()) content.add(actions).row()
    }

    /** The boss: what is left of it, what the damage is worth and what only the last hit brings (E-124). */
    private fun boss(p: PlayerState, rules: Rules, b: BossDto?, actions: Table) {
        titleLabel.setText(tr("tile.boss"))
        b ?: return hint(tr("common.loading"))
        val left = ui.label("", "bold")
        left.live { left.setText(tr("boss.leaves", Fmt.countdown(b.endsAt - game.client.api.serverTime.now()))) }
        content.add(left).row()
        content.add(ui.bar({ b.leftShare.toFloat() }, Palette.barBad, 24f)).height(34f).row()
        hint(tr("boss.units", Fmt.num(b.unitsLeft), Fmt.num(b.unitsAtStart), bossPercent(b.leftShare)))
        val best = bestAgainstBoss(p, rules, b)?.let { (hero, f) -> if (f.falls) tr("tile.bossBestFalls", hero.label()) else tr("tile.bossBest", hero.label(), f.share()) }
        content.add(ui.entry(ui.icon(IconSprite.SWORD), tr("tile.power", Fmt.num(b.powerLeft)), best ?: tr("tile.noTroops"))).row()
        val loot = rules.bossLoot(b.rewardLevel, 1.0)
        rewards(tr("boss.loot"), loot.value, tr("boss.lootText", Fmt.duration(loot.speedupMinutes * 60_000), Fmt.num(loot.heroXp)))
        val bonus = rules.balance.boss.lastHit.joinToString(", ") { tr("item.count", it.item.label(), it.count) }
        content.add(ui.entry(ui.icon(IconSprite.SKULL), tr("boss.lastHit"), tr("boss.lastHitText", bonus, bonusText(rules.balance.boss.trophy)), background = ui.theme.cardGold, titleStyle = "accent", textStyle = "small")).row()
        // The boss is a matter for alliances (E-128). Together is the main way, but one member alone is enough.
        if (p.alliance == null) return hint(tr("tile.bossNeedsAlliance"))
        actions.add(ui.mainButton(tr("tile.rally"), IconSprite.SWORD) { MarchDialog(game, MarchMode.RallyCreate, x, y).show(stage) }).row()
        actions.add(ui.button(tr("tile.attack"), "secondary") { MarchDialog(game, MarchMode.Normal(MarchKind.ATTACK), x, y).show(stage) }).row()
    }

    /** Outpost of the alliance territory: holder, bonus, garrison, times and what the player can do (E-55). */
    private fun outpost(p: PlayerState, rules: Rules, o: MapObjectDto, action: (String, String, () -> Unit) -> Unit) {
        if (outposts == null && shownOutpost == null) loadOutposts(o, state.allianceVersion)
        val site = rules.outpostSite(o.site) ?: return
        val level = rules.outpostLevel(site)
        val limits = rules.balance.outposts
        titleLabel.setText(site.name)
        pill(tr("common.level", site.level))
        content.add(ui.label(tr("outpost.bonus", bonusText(site.bonus)), wrap = true)).row()
        content.add(ui.label(tr("outpost.land", Fmt.num(level.radius.toLong()), Fmt.percent(level.gatherBonus)), "small", wrap = true)).row()
        val all = outposts ?: return hint(tr("common.loading"))
        val d = all.outposts.firstOrNull { it.site == o.site } ?: return
        val now = game.client.api.serverTime.now()
        val mine = p.alliance?.id
        val own = mine != null && d.allianceId == mine
        val officer = p.alliance?.rank.let { it == AllianceRank.LEADER || it == AllianceRank.OFFICER }
        val held = all.outposts.count { mine != null && it.allianceId == mine }
        val battle = now in all.battleFrom until all.battleUntil
        if (d.allianceId == null) {
            section(tr("outpost.zombies", d.threat))
            enemy(rules.nest(d.threat), rules.guardForecast(strongest(p.healthyTroops(), p.limits.marchSize), p.bonuses(rules), d.threat))
        } else {
            section(tr("outpost.holder", d.allianceTag ?: "?", d.allianceName ?: "?"))
            content.add(ui.label(tr("outpost.garrison", d.garrisonMarches, limits.maxGarrison, Fmt.num(d.garrisonUnits), Fmt.percent(level.defenseBonus)), "small", wrap = true)).row()
            content.add(ui.label(tr("outpost.horde", Fmt.dateTime(all.hordeAt), d.threat), "small", wrap = true)).row()
            content.add(ui.label(if (battle) tr("outpost.battleNow", Fmt.time(all.battleUntil)) else tr("outpost.battleNext", Fmt.dateTime(all.battleFrom), Fmt.time(all.battleUntil)), "small", wrap = true)).row()
        }
        val rally = { MarchDialog(game, MarchMode.RallyCreate, x, y).show(stage); Unit }
        when {
            p.alliance == null -> hint(tr("outpost.needAlliance"))
            own -> {
                d.garrison.forEach { g ->
                    val row = ui.row(10f)
                    row.add(ui.label(tr("outpost.garrisonRow", g.name, Fmt.num(g.units)), "small", wrap = true)).growX().left()
                    if (officer && g.playerId != p.playerId) row.add(ui.button(tr("outpost.sendHome"), "secondary") {
                        game.client.command({ sendGarrisonHome(g.marchId) })
                    })
                    content.add(row).row()
                }
                val sent = p.marches.any { it.kind == MarchKind.GARRISON && it.toX == x && it.toY == y && it.state != MarchState.RETURNING }
                if (sent) hint(tr("outpost.garrisonSent"))
                else if (d.garrisonMarches >= limits.maxGarrison) hint(tr("outpost.garrisonFull"))
                else action(tr("outpost.sendGarrison"), "default") { MarchDialog(game, MarchMode.Normal(MarchKind.GARRISON), x, y).show(stage) }
                if (officer) action(tr("outpost.giveUp"), "danger") {
                    ConfirmDialog(game, tr("outpost.giveUp"), tr("outpost.giveUpConfirm", site.name, Fmt.num(limits.retakeHours)), danger = true) {
                        game.client.command({ giveUpOutpost(o.site) })
                    }.show(stage)
                }
            }
            held >= limits.maxPerAlliance -> hint(tr("outpost.limit", limits.maxPerAlliance))
            d.lockedUntil > now -> hint(tr("outpost.locked", Fmt.dateTime(d.lockedUntil)))
            d.allianceId == null -> {
                hint(tr("outpost.takeHint"))
                action(tr("tile.attack"), "default") { MarchDialog(game, MarchMode.Normal(MarchKind.ATTACK), x, y).show(stage) }
                action(tr("tile.rally"), "secondary", rally)
            }
            d.attacked -> hint(tr("outpost.attacked"))
            officer.not() -> hint(tr("outpost.officersOnly"))
            battle.not() -> hint(tr("outpost.onlyBattleTime"))
            else -> action(tr("tile.rally"), "danger", rally)
        }
    }

    /** Strength of zombies and how the strongest own march would do. */
    private fun enemy(zombies: MonsterStats, forecast: FightForecast?) {
        val rating = ui.label(forecast?.rating?.label() ?: tr("tile.noTroops"), "bold").apply { color = forecast?.rating.color() }
        content.add(ui.entry(ui.icon(IconSprite.SWORD), tr("tile.power", Fmt.num(zombies.power)), tr("tile.zombieCount", Fmt.num(zombies.count)), rating)).row()
    }

    /** Supply chests and whatever comes on top. */
    private fun rewards(title: String, value: bayern.kickner.ruinborn.shared.balance.Cost, text: String) {
        val r = ui.row()
        r.add(ui.label(title, "bold")).left().row()
        r.add(ui.cost(value)).left().padTop(8f).padBottom(8f).row()
        r.add(ui.label(text, "muted", wrap = true)).growX()
        content.add(r).row()
    }
}

/** What a march would do to the boss, e.g. "Schwächt den Boss um etwa 30 %". */
fun bossDamage(f: BossForecast): String = if (f.falls) tr("march.bossFalls") else tr("march.bossDamage", f.share())

private val BossForecast.falls: Boolean get() = fight.rating == FightRating.SUPERIOR || fight.rating == FightRating.GOOD

private fun BossForecast.share(): String = bossPercent(((damageMin + damageMax) / 2 * 100).roundToInt() / 100.0)

/** The own march that weakens the boss the most, and who leads it. Everybody counts, also who is on the way right now. `null` without troops. */
private fun bestAgainstBoss(p: PlayerState, rules: Rules, b: BossDto): Pair<HeroId, BossForecast>? = p.heroes.filter { it.unlocked }.mapNotNull { h ->
    val bonuses = p.bonuses(rules) + Bonuses.hero(rules.balance, h.hero, h.level)
    val army = strongest(p.healthyTroops(), rules.marchSize(p.levelOf(BuildingType.RALLY_POINT), bonuses[BonusKind.MARCH_SIZE]))
    rules.bossForecast(army, bonuses, b.stats, b.unitsAtStart)?.let { h.hero to it }
}.maxWithOrNull(compareBy({ (_, f) -> f.damageMin + f.damageMax }, { (_, f) -> -f.fight.lossMax }))

/** Why the base cannot move to a free tile, or `null` (the server checks anyway, this is only for display). */
fun relocateProblem(p: PlayerState, rules: Rules, zone: Int, foreignLand: Boolean, now: Long): String? {
    val need = rules.balance.relocation.minHqByZone.getValue(zone)
    return when {
        foreignLand -> tr("tile.relocateForeign")
        p.hq() < need -> tr("tile.relocateNeedHq", need)
        p.items.none { it.item == ItemId.RELOCATE && it.count > 0 } -> tr("tile.relocateNoVoucher")
        now < p.relocationLockedUntil -> tr("tile.relocateLocked", Fmt.countdown(p.relocationLockedUntil - now))
        p.marches.any { it.kind != MarchKind.GARRISON || it.state != MarchState.STATIONED } -> tr("tile.relocateMarches")
        else -> null
    }
}

/** Announces the extra reward for the first win over a zombie level (E-65), `null` if there is none any more. */
fun GameDialog.firstWinCard(p: PlayerState, rules: Rules, level: Int): Table? {
    val items = rules.firstWinReward(level)
    if (level <= p.maxZombieLevel || items.isEmpty()) return null
    return ui.entry(ui.icon(IconSprite.GIFT), tr("tile.firstWin", level), items.joinToString(", ") { tr("item.count", it.item.label(), it.count) }, background = ui.theme.cardGold, titleStyle = "accent", textStyle = "small")
}

// ---------------------------------------------------------------- March

sealed class MarchMode {
    data class Normal(val kind: MarchKind) : MarchMode()
    data object RallyCreate : MarchMode()
    data class RallyJoin(val rallyId: Long, val leaderX: Int, val leaderY: Int) : MarchMode()
}

/** Why the attack limit protects a player of [targetHq] (E-36, E-104), `null` if it does not. */
fun levelGapText(rules: Rules, ownHq: Int, targetHq: Int): String? {
    return when {
        rules.targetTooWeak(ownHq, targetHq) -> tr("tile.levelGap", targetHq)
        rules.targetTooStrong(ownHq, targetHq) -> tr("tile.levelGapStrong", targetHq)
        else -> null
    }
}

/** Two rows of heroes fit above the troops, more of them scroll on their own. */
private const val HEROES_IN_VIEW = 4
private const val HEROES_HEIGHT = 224f

/**
 * March dialog: hero, one slider per type and tier, "maximum" (highest tier first), combat power of both sides, load and
 * travel time (concept section 12). Against zombies it also rates the fight, against players it shows the last scout report.
 */
class MarchDialog(game: RuinbornGame, private val mode: MarchMode, private val x: Int, private val y: Int) :
    GameDialog(game, when (mode) {
        is MarchMode.Normal -> mode.kind.label()
        MarchMode.RallyCreate -> tr("rally.create")
        is MarchMode.RallyJoin -> tr("rally.join")
    }) {
    /** What the dialog was built for, so everything but the numbers. It keeps its sliders until something of this changes. */
    private data class Aim(val id: Long, val level: Int, val allianceId: Long?, val gatheredBy: Long?)

    private var shown: Aim? = null

    /** The target the player has chosen. Something else may stand on its tile later. */
    private var chosen: MapObjectDto? = null
    private val gone: Boolean get() = chosen != null && target?.id != chosen?.id
    override val rebuildOnState: Boolean get() = target?.aim() != shown
    private var summary: Summary? = null
    private val counts = mutableMapOf<Pair<UnitType, Int>, Int>()
    private var hero: HeroId? = null
    private var waitMinutes = 0

    /** Last own scout report about the target. */
    private var scout: ScoutReport? = null
    private var scoutAsked = false

    private val kind: MarchKind get() = (mode as? MarchMode.Normal)?.kind ?: MarchKind.RALLY
    private val target: MapObjectDto? get() = state.map.byTile[x to y]

    /** Somebody else gathers at the target, so a gathering march has to fight for it (E-120). */
    private val rival: MarchDto? get() = target?.takeIf { kind == MarchKind.GATHER }?.occupiedByMarchId?.let { id -> state.allMarches.firstOrNull { it.id == id && it.playerId != state.player?.playerId } }

    /** Level of the zombies that hold the outpost, `null` for every other target. */
    private fun guardLevel(rules: Rules): Int? =
        target?.takeIf { it.kind == MapObjectKind.OUTPOST && it.allianceId == null }?.let { o -> rules.outpostSite(o.site)?.let { rules.outpostThreat(it, o.hordes) } }

    private fun MapObjectDto.aim() = Aim(id, level, allianceId, occupiedByMarchId)

    /** Somebody else may weaken the boss while the player still chooses, so the forecast has to follow. */
    override fun onState(s: GameState) {
        super.onState(s)
        summary?.show()
    }

    override fun build() {
        summary = null
        val p = state.player ?: return
        val rules = state.rules ?: return
        help(if (kind == MarchKind.RALLY) HelpArticle.RALLIES else HelpArticle.GATHER.takeIf { kind == MarchKind.GATHER })
        chosen = chosen ?: target
        shown = target?.aim()
        if (gone) {
            pill(null)
            return hint(tr(if (chosen?.kind == MapObjectKind.BOSS) "march.bossGone" else "march.targetGone"))
        }
        val join = mode as? MarchMode.RallyJoin
        val dist = rules.distance(p.base.x, p.base.y, join?.leaderX ?: x, join?.leaderY ?: y)
        header(rules)
        hint(tr("march.target", x, y, tiles(dist)))
        rival?.let { hint(tr("tile.gatheredBy", it.playerName ?: "?") + " " + tr("tile.gatherFight")) }
        if (kind == MarchKind.SCOUT) return buildScout(p, rules, dist)
        val free = p.heroes.filter { it.unlocked && it.marchId == null }
        if (free.isEmpty()) return hint(tr("march.noHero"))
        if (free.none { it.hero == hero }) hero = free.maxBy { it.level }.hero
        val update = Summary(p, rules, dist)
        summary = update
        val strengths = ui.label("", "small", wrap = true)
        fun showStrengths() {
            val h = free.first { it.hero == hero }
            strengths.setText(tr("march.hero", h.hero.label(), heroStrengths(rules, h.hero, h.level)))
        }
        heroCards(free) {
            showStrengths()
            update.show()
            // The text can need another line.
            stage?.let { layoutIn(it) }
        }
        showStrengths()
        head.add(strengths).row()
        if (mode == MarchMode.RallyCreate) {
            if (waitMinutes !in rules.balance.rally.waitMinutes) waitMinutes = rules.balance.rally.waitMinutes.first()
            content.add(ui.label(tr("rally.wait"), "bold")).row()
            content.add(ui.segments(rules.balance.rally.waitMinutes.map { it to tr("rally.minutes", it) }, waitMinutes) { waitMinutes = it }).row()
        }
        val home = p.troops.filter { it.home > 0 }.sortedWith(compareByDescending<TroopDto> { it.tier }.thenBy { it.type.ordinal })
        if (home.isEmpty()) return hint(tr("march.noTroops"))
        val steppers = mutableMapOf<Pair<UnitType, Int>, Ui.Stepper>()
        home.forEach { t ->
            val key = t.type to t.tier
            counts.putIfAbsent(key, 0)
            content.add(troopStepper("${t.type.label()} T${t.tier}", t.home, counts.getValue(key), { steppers[key] = it }) { counts[key] = it; update.show() }).row()
        }
        val available = home.map { TroopCount(it.type, it.tier, it.home) }
        fun choose(army: List<TroopCount>) {
            val chosen = army.associate { (it.type to it.tier) to it.count }
            steppers.forEach { (k, s) -> s.value = chosen[k] ?: 0 }
        }
        // Above the troops and always in view: with many kinds of troops nobody wants to scroll for them (E-115).
        val buttons = Table()
        buttons.defaults().growX().uniformX().minWidth(0f).prefWidth(0f).space(10f)
        if (update.rated) buttons.add(ui.button(tr("march.recommend"), "secondary") {
            val size = update.marchSize()
            val army = recommended(available, size) { update.forecast(it)?.rating == FightRating.SUPERIOR }
            choose(army ?: strongest(available, size))
            if (army == null) game.client.onToast(tr("march.recommendMax"))
        })
        // Nobody has to fight there, so only what lies on the field counts (E-166).
        else if (kind == MarchKind.GATHER && rival == null) buttons.add(ui.button(tr("march.recommend"), "secondary") {
            val size = update.marchSize()
            val each = { t: TroopCount -> rules.unitStats(t.type, t.tier).load }
            val army = recommendedLoad(available, size, each, update::carriesAll)
            choose(army ?: greatestLoad(available, size, each))
            if (army == null) game.client.onToast(tr("march.recommendLoad"))
        })
        buttons.add(ui.button(tr("march.max"), "secondary") { choose(strongest(available, update.marchSize())) })
        buttons.add(ui.button(tr("march.clear"), "secondary") { choose(emptyList()) })
        head.add(buttons).row()
        content.add(update.more).row()
        footer.add(update.box).row()
        footer.add(update.send)
        update.blitz?.let { footer.row(); footer.add(it).padTop(10f) }
        update.show()
        if (isPvp() && target?.kind == MapObjectKind.BASE) loadScout()
    }

    private fun header(rules: Rules) {
        val o = target ?: return
        when (o.kind) {
            MapObjectKind.ZOMBIE -> titleLabel.setText(tr("tile.zombies"))
            MapObjectKind.NEST -> titleLabel.setText(tr("tile.nestTitle"))
            MapObjectKind.BOSS -> titleLabel.setText(tr("tile.boss"))
            MapObjectKind.BASE -> titleLabel.setText(o.playerName ?: "?")
            MapObjectKind.OUTPOST -> titleLabel.setText(rules.outpostSite(o.site)?.name ?: "?")
            MapObjectKind.FIELD -> titleLabel.setText(tr("tile.field", o.resType!!.label()))
        }
        when (o.kind) {
            MapObjectKind.BASE -> pill(tr("tile.hq", o.hq))
            MapObjectKind.OUTPOST -> pill(null)
            MapObjectKind.BOSS -> livePill { state.player?.boss?.let { tr("boss.leaves", Fmt.countdown(it.endsAt - game.client.api.serverTime.now())) } }
            else -> pill(tr("common.level", o.level))
        }
    }

    private fun buildScout(p: PlayerState, rules: Rules, dist: Double) {
        val time = rules.marchTimeMs(dist, rules.balance.scouting.secPerTile, p.bonuses(rules)[BonusKind.MARCH_SPEED])
        content.add(ui.entry(ui.icon(IconSprite.SCOUT), tr("march.scout"), tr("march.scoutInfo", Fmt.num(rules.balance.scouting.foodCost)))).row()
        footer.add(ui.mainButton(tr("common.withTime", tr("tile.scout"), Fmt.duration(time)), IconSprite.SCOUT) { send() })
    }

    private fun heroCards(free: List<HeroDto>, onChange: () -> Unit) {
        val heroes = Table()
        val group = ButtonGroup<Button>().apply { setMaxCheckCount(1); setMinCheckCount(1) }
        // The strongest first, with many heroes the others are only a swipe away.
        free.sortedByDescending { it.level }.forEachIndexed { i, h ->
            val b = Button(ui.skin, "choice").apply { pad(8f, 12f, 8f, 12f) }
            b.add(ui.icon(SpriteMap.hero(h.hero), 64f)).size(64f).padRight(10f)
            val col = Table()
            col.add(ui.line(h.hero.label(), "bold")).minWidth(0f).growX().row()
            val line = Table()
            line.add(ui.label(tr("common.level", h.level), "muted")).left().padRight(10f)
            line.add(ui.line(tr("hero.short.${h.hero.name}"), "small")).minWidth(0f).growX()
            col.add(line).growX()
            b.add(col).growX()
            group.add(b)
            b.isChecked = h.hero == hero
            b.onChange { if (isChecked) { hero = h.hero; onChange() } }
            heroes.add(b).growX().uniformX().minWidth(0f).prefWidth(0f).pad(4f)
            if (i % 2 == 1) heroes.row()
        }
        // A single hero does not need half a row of nothing beside it.
        if (free.size > 1 && free.size % 2 == 1) heroes.add().growX().uniformX()
        if (free.size <= HEROES_IN_VIEW) head.add(heroes).row()
        else head.add(ScrollPane(heroes, ui.skin).apply { setScrollingDisabled(true, false); setOverscroll(false, true) }).height(HEROES_HEIGHT).row()
    }

    private fun troops(): List<TroopCount> = counts.filterValues { it > 0 }.map { (k, v) -> TroopCount(k.first, k.second, v) }

    /** What the chosen troops can do. Changes with every movement of a finger, so it only sets values instead of building anew. */
    private inner class Summary(private val p: PlayerState, private val rules: Rules, private val dist: Double) {
        /** Always in view above the button. */
        val box = Table()

        /** Background information, scrolls with the troops. */
        val more = Table()
        private val units = ui.label("", "bold")

        /** With the stock of the field the text is longer than one line. */
        private val load = ui.label("", "muted", wrap = kind == MarchKind.GATHER)
        private var own = 0L
        private val guards = guardLevel(rules)
        private var enemy: Long? = enemyPower()
        private val enemyPower = ui.label("", "bold", align = Align.right)
        private val ownPower = ui.label("0", "bold", align = Align.right)
        private val gauge = Array(FightRating.entries.size) { false }
        private val rating = ui.label("", "bold")
        private val losses = ui.label("", "muted", wrap = true)

        /** Damage to the boss stays, so it matters even without a victory (E-124). */
        private val damage = if (target?.kind == MapObjectKind.BOSS) ui.label("", "accent", wrap = true) else null
        private val hospital = if (kind == MarchKind.ATTACK || kind == MarchKind.RALLY || rival != null) HospitalCard(ui, p) else null
        val send = ui.mainButton("", if (kind == MarchKind.GATHER) IconSprite.CRATE else IconSprite.SWORD) { send() }

        private val blitzAt = target?.let { p.blitzAt(rules, kind, it) }?.takeIf { mode is MarchMode.Normal }

        /** The lightning attack (E-165), only where there is one. Until it is ready it says how long that takes. */
        val blitz = blitzAt?.let { ui.button("", "secondary") { sendBlitz(rules) }.apply { live { showBlitz() } } }
        private var sendable = false

        private fun showBlitz() {
            val b = blitz ?: return
            val left = (blitzAt ?: return) - game.client.api.serverTime.now()
            b.setText(if (left > 0) tr("blitz.readyIn", Fmt.countdown(left)) else tr("blitz.go", Fmt.num(rules.balance.marches.blitz.arriveSec)))
            b.isDisabled = sendable.not() || left > 0
            b.touchable = if (b.isDisabled) Touchable.disabled else Touchable.enabled
        }

        /** Whether these troops bring home everything that lies on the field. */
        fun carriesAll(t: List<TroopCount>): Boolean = rules.load(t, bonuses()[BonusKind.LOAD]) >= (target?.amount ?: 0)

        private fun bonuses(): Bonuses = p.bonuses(rules) + (p.heroes.firstOrNull { it.hero == hero }?.let { Bonuses.hero(rules.balance, it.hero, it.level) } ?: Bonuses.NONE)

        /** The hero may bring a bigger march. */
        fun marchSize(): Long = rules.marchSize(p.levelOf(BuildingType.RALLY_POINT), bonuses()[BonusKind.MARCH_SIZE])

        private fun enemyPower(): Long? {
            val o = target ?: return null
            return when {
                o.kind == MapObjectKind.ZOMBIE -> rules.zombie(o.level).power
                o.kind == MapObjectKind.NEST -> rules.nest(o.level).power
                o.kind == MapObjectKind.BOSS -> state.player?.boss?.powerLeft
                guards != null -> rules.nest(guards).power
                o.kind == MapObjectKind.BASE -> scout?.takeIf { it.targetId == o.playerId }?.let { rules.power(it.troopsHome) }
                else -> null
            }
        }

        init {
            box.defaults().growX().padBottom(4f)
            more.defaults().growX().padBottom(8f)
            if (kind == MarchKind.GATHER) {
                box.add(units).row()
                box.add(load).row()
            } else {
                val size = Table()
                size.add(units).growX()
                size.add(load).right()
                box.add(size).row()
            }
            if (kind == MarchKind.ATTACK || kind == MarchKind.RALLY) {
                val vs = Table()
                fun row(name: String, share: () -> Float, color: Color, value: Label) {
                    vs.add(ui.label(name, "small")).width(130f).left()
                    vs.add(ui.bar(share, color, 22f)).growX().height(38f)
                    vs.add(value).minWidth(170f).right().row()
                }
                fun share(v: Long) = v.toFloat() / maxOf(own, enemy ?: 0, 1) * 0.94f
                row(tr("march.you"), { share(own) }, Palette.barInfo, ownPower)
                row(tr("march.enemy"), { share(enemy ?: 0) }, Palette.barBad, enemyPower)
                box.add(vs).row()
            }
            if (rated) {
                val g = Table()
                FightRating.entries.forEach { r -> g.add(GaugeStep(r) { gauge[r.ordinal] }).growX().uniformX().height(24f).pad(3f) }
                box.add(g).row()
                box.add(rating).row()
                damage?.let { box.add(it).row() }
                box.add(losses).minHeight(losses.style.font.lineHeight).row()
                if (target?.kind == MapObjectKind.ZOMBIE) firstWinCard(p, rules, target!!.level)?.let { more.add(it).row() }
            } else if (target?.kind == MapObjectKind.BASE && (kind == MarchKind.ATTACK || kind == MarchKind.RALLY)) scoutInfo()
            hospital?.let { box.add(it).row() }
        }

        /**
         * Zombies have fixed values, so the outcome can be estimated. For a rally the starter sees what the own troops can do, everybody
         * who joins only makes it better.
         */
        val rated: Boolean get() = when (target?.kind) {
            MapObjectKind.ZOMBIE -> kind == MarchKind.ATTACK
            MapObjectKind.NEST -> mode == MarchMode.RallyCreate
            MapObjectKind.BOSS -> mode !is MarchMode.RallyJoin
            else -> guards != null && (kind == MarchKind.ATTACK || mode == MarchMode.RallyCreate)
        }

        fun forecast(t: List<TroopCount>): FightForecast? = target?.let { o ->
            when {
                guards != null -> rules.guardForecast(t, bonuses(), guards)
                o.kind == MapObjectKind.NEST -> rules.guardForecast(t, bonuses(), o.level)
                o.kind == MapObjectKind.BOSS -> bossForecast(t)?.fight
                else -> rules.zombieForecast(t, bonuses(), o.level)
            }
        }

        /** `null` also when the boss has gone in the meantime. */
        private fun bossForecast(t: List<TroopCount>): BossForecast? = state.player?.boss?.takeIf { it.isHere }?.let { rules.bossForecast(t, bonuses(), it.stats, it.unitsAtStart) }

        /** How long gathering takes with the chosen troops, `null` without any. */
        private fun gatherTime(carried: Long): String? {
            val o = target?.takeIf { it.kind == MapObjectKind.FIELD } ?: return null
            val rate = rules.gatherRatePerHour(o.level, o.resType!!, bonuses()[BonusKind.GATHER_SPEED] + state.map.gatherBonus(rules, o, p.alliance?.id))
            val amount = minOf(carried, o.amount ?: 0)
            return if (amount <= 0 || rate <= 0) null else Fmt.duration((amount / rate * MS_PER_HOUR).toLong())
        }

        /** Nobody knows the outcome against a player. The scout report is all there is, and it gets old (E-64). */
        private fun scoutInfo() {
            val s = scout
            if (s == null) {
                more.add(ui.label(tr("march.notScouted"), "muted", wrap = true)).row()
                if (state.allMarches.none { it.playerId == p.playerId && it.kind == MarchKind.SCOUT }) {
                    more.add(ui.button(tr("march.sendScout"), "secondary") { MarchDialog(game, MarchMode.Normal(MarchKind.SCOUT), x, y).show(stage) }).row()
                }
                return
            }
            more.add(ui.label(tr("march.scouted", Fmt.age(game.client.api.serverTime.now() - s.at)), "bold", wrap = true)).row()
            val byType = s.troopsHome.groupBy { it.type }.mapValues { (_, l) -> rules.power(l) }
            val main = byType.maxByOrNull { it.value }?.key
            if (main != null) more.add(ui.label(tr("march.mainType", main.label(), rules.counterOf(main).second.label()), "small", wrap = true)).row()
            else more.add(ui.label(tr("march.nobodyHome"), "small", wrap = true)).row()
            more.add(ui.label(tr("march.scoutMore", s.wallLevel, Fmt.num(s.reinforcementsTotal)), "muted", wrap = true)).row()
        }

        fun show() {
            val t = troops()
            val n = t.sumOf { it.count }
            val size = marchSize()
            val bon = bonuses()
            own = rules.power(t)
            enemy = enemyPower()
            enemyPower.setText(enemy?.let { Fmt.num(it) } ?: "?")
            units.setText(tr("march.units", Fmt.num(n), Fmt.num(size)))
            units.color = if (n > size) Palette.bad else Palette.text
            val capacity = rules.load(t, bon[BonusKind.LOAD])
            val carried = Fmt.num(capacity)
            val stock = Fmt.num(target?.amount ?: 0)
            load.setText(if (kind != MarchKind.GATHER) tr("march.load", carried) else gatherTime(capacity)?.let { tr("march.loadOfTime", carried, stock, it) } ?: tr("march.loadOf", carried, stock))
            ownPower.setText(Fmt.num(own))
            val f = if (rated) forecast(t) else null
            hospital?.show(f?.lossMax ?: n)
            if (rated) {
                gauge.indices.forEach { gauge[it] = it == f?.rating?.ordinal }
                val tooStrong = damage != null && (f?.rating == FightRating.HOPELESS || f?.rating == FightRating.BAD)
                rating.setText(if (tooStrong) tr("march.bossTooStrong") else f?.rating?.label() ?: tr("march.choose"))
                damage?.setText(bossForecast(t)?.let { bossDamage(it) } ?: "")
                rating.color = f?.rating.color().takeIf { f != null } ?: Palette.muted
                losses.setText(when {
                    f == null -> ""
                    f.lossMin == f.lossMax -> tr("march.lossesFixed", Fmt.num(f.lossMin), Fmt.percent(rules.balance.combat.luck))
                    else -> tr("march.losses", Fmt.num(f.lossMin), Fmt.num(f.lossMax), Fmt.percent(rules.balance.combat.luck))
                })
            }
            val name = if (mode == MarchMode.RallyCreate) tr("rally.start") else if (mode is MarchMode.RallyJoin) tr("rally.join") else tr("march.go.${kind.name}")
            send.isDisabled = n == 0 || n > size
            send.touchable = if (send.isDisabled) Touchable.disabled else Touchable.enabled
            sendable = send.isDisabled.not()
            showBlitz()
            send.setText(if (t.isEmpty()) name else tr("common.withTime", name, Fmt.duration(rules.marchTimeMs(dist, rules.slowestSecPerTile(t), bon[BonusKind.MARCH_SPEED]))))
        }
    }

    /** One of five steps from hopeless to superior. */
    private inner class GaugeStep(private val rating: FightRating, private val on: () -> Boolean) : Widget() {
        override fun draw(batch: Batch, parentAlpha: Float) {
            val c = rating.gaugeColor()
            if (on()) {
                batch.setColor(1f, 1f, 1f, parentAlpha)
                ui.theme.track.draw(batch, x - 3f, y - 3f, width + 6f, height + 6f)
            }
            batch.setColor(c.r, c.g, c.b, (if (on()) 1f else 0.32f) * parentAlpha)
            ui.theme.track.draw(batch, x, y, width, height)
            batch.color = Color.WHITE
        }
    }

    /** Looks for the last own scout report about this base. */
    private fun loadScout() {
        if (scoutAsked) return
        scoutAsked = true
        val o = target ?: return
        fetch({ reports() }) { list ->
            // The list has no contents, but the title names the player.
            val hit = list.firstOrNull { it.kind == ReportKind.SCOUT && it.title.endsWith(": ${o.playerName}") } ?: return@fetch
            fetch({ report(hit.id) }) { r ->
                scout = (r.payload as? ScoutReport)?.takeIf { it.targetId == o.playerId }
                if (scout != null && stage != null) refresh()
            }
        }
    }

    /** Ends the own protection. */
    private fun isPvp(): Boolean {
        val o = target
        val zombies = o?.kind == MapObjectKind.ZOMBIE || o?.kind == MapObjectKind.BOSS || o?.kind == MapObjectKind.OUTPOST && o.allianceId == null
        return kind == MarchKind.SCOUT || (kind == MarchKind.ATTACK && zombies.not()) ||
            (kind == MarchKind.RALLY && zombies.not() && (o?.kind == MapObjectKind.BASE || o?.kind == MapObjectKind.OUTPOST))
    }

    private val protected: Boolean get() = state.player?.protection(game.client.api.serverTime.now()) != null

    private fun sendBlitz(rules: Rules) {
        ConfirmDialog(game, tr("blitz.title"), blitzQuestion(rules, isPvp() && protected), yes = tr("march.go.ATTACK"), no = tr("common.cancel")) { go(blitz = true) }.show(stage)
    }

    /** Whoever attacks knows whom. The app only asks if the own protection ends with it (E-168). */
    private fun send() = game.confirmIf(stage, isPvp() && protected, tr("confirm.protection")) { go(blitz = false) }

    private fun go(blitz: Boolean) {
        val t = troops()
        val onDone: (ApiResult<PlayerState>) -> Unit = { if (it is ApiResult.Ok) closeAll() }
        when (val m = mode) {
            is MarchMode.Normal -> game.client.command({ march(MarchRequest(m.kind, hero, t, x, y, blitz)) }, onDone)
            MarchMode.RallyCreate -> game.client.command({ rally(RallyRequest(x, y, waitMinutes, hero!!, t)) }, onDone)
            is MarchMode.RallyJoin -> game.client.command({ joinRally(m.rallyId, RallyJoinRequest(hero!!, t)) }, onDone)
        }
    }

    private fun closeAll() {
        // A scout sent from the attack dialog leaves that dialog open.
        if (kind == MarchKind.SCOUT && game.openDialogs.count { it is MarchDialog } > 1) return close()
        game.openDialogs.filter { it is TileInfoDialog || it is MarchDialog || it is AllianceDialog }.forEach { it.close() }
    }
}

fun FightRating.gaugeColor(): Color = GAUGE[ordinal]

private val GAUGE = listOf("e2604fff", "e8904aff", "e8c74aff", "9ccc5aff", "58c06aff").map { Color.valueOf(it) }

/** Compares the worst losses of a march with the free places in the hospital. It warns, but never keeps anybody from fighting (E-121). */
private class HospitalCard(private val ui: Ui, p: PlayerState) : Table() {
    private val free = (p.limits.hospitalCapacity - p.troops.sumOf { it.wounded.toLong() }).coerceAtLeast(0)
    private val title = ui.label("", "bold", wrap = true)
    private val text = ui.label("", "small", wrap = true)

    init {
        pad(10f, 18f, 10f, 18f)
        add(ui.icon(IconSprite.HOSPITAL)).size(56f).padRight(16f)
        val col = Table()
        col.add(title).growX().row()
        col.add(text).growX()
        add(col).growX()
    }

    fun show(worstLoss: Int) {
        val dying = worstLoss - free
        background = if (dying > 0) ui.theme.cardRed else ui.theme.card
        title.color = if (dying > 0) Palette.bad else Palette.good
        title.setText(
            when {
                dying <= 0 -> tr("march.hospitalEnough")
                free == 0L -> tr("march.hospitalNone")
                free == 1L -> tr("march.hospitalOne")
                else -> tr("march.hospitalFew", Fmt.num(free))
            },
        )
        text.setText(if (dying <= 0) tr("march.hospitalSafe", Fmt.num(free)) else if (dying == 1L) tr("march.dyingOne") else tr("march.dying", Fmt.num(dying)))
    }
}

// ---------------------------------------------------------------- March actions

class MarchActionDialog(game: RuinbornGame, private val marchId: Long) : GameDialog(game, tr("march.title")) {
    override fun build() {
        val p = state.player ?: return
        val m = p.marches.firstOrNull { it.id == marchId }
        if (m == null) {
            hint(tr("march.gone")); return
        }
        titleLabel.setText(m.kind.label())
        content.add(ui.entry(ui.icon(marchIcon(m, state.map)), marchTitle(m, state.map), tr("march.details", Fmt.num(m.troopCount), m.heroId?.label() ?: "–"))).row()
        val until = if (m.state == MarchState.GATHERING) m.gatherEndAt else if (m.state == MarchState.OUTBOUND || m.state == MarchState.RETURNING) m.arriveAt else null
        if (until != null) {
            val left = ui.label("", "large")
            left.live { left.setText(tr("timer.left", Fmt.countdown(until - game.client.api.serverTime.now()))) }
            content.add(left).row()
        }
        m.troops?.let { list -> content.add(ui.label(list.joinToString(", ") { "${Fmt.num(it.count)} ${it.type.label()} T${it.tier}" }, "muted", wrap = true)).row() }
        m.cargo?.takeIf { it.total > 0 }?.let { content.add(ui.cost(it)).left().row() }
        if (m.state == MarchState.GATHERING) {
            content.add(ui.label(tr("march.gathering", Fmt.num(m.load ?: 0), Fmt.num((m.gatherRatePerHour ?: 0.0).toLong())), "small", wrap = true)).row()
        }
        val canRecall = when (m.state) {
            MarchState.RETURNING -> false
            MarchState.OUTBOUND -> m.kind != MarchKind.RALLY || m.hostId != null
            else -> true
        }
        val buttons = Table()
        buttons.defaults().growX().padBottom(12f)
        buttons.add(ui.button(tr("march.showOnMap"), "secondary") {
            game.openDialogs.toList().forEach { it.close() }
            game.showMap()
            game.mapScreen().focus(m.toX, m.toY)
        }).row()
        if (canRecall) buttons.add(ui.button(tr("march.recall")) { game.client.command({ recall(m.id) }) { close() } }).row()
        else hint(tr("march.noSpeedup"))
        content.add(buttons).row()
    }
}
