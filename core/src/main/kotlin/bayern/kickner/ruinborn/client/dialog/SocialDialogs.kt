package bayern.kickner.ruinborn.client.dialog

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.render.SpriteMap
import bayern.kickner.ruinborn.client.render.color
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.render.outpostRelation
import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.siege.siegeIcon
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.HelpArticle
import bayern.kickner.ruinborn.client.ui.MessageTab
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.allianceTab
import bayern.kickner.ruinborn.client.ui.bossDone
import bayern.kickner.ruinborn.client.ui.bossPercent
import bayern.kickner.ruinborn.client.ui.claimableAchievements
import bayern.kickner.ruinborn.client.ui.claimableDaily
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.tasksTab
import bayern.kickner.ruinborn.client.ui.tiles
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.balance.Reward
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.AllianceDetailDto
import bayern.kickner.ruinborn.shared.dto.AllianceRequestDto
import bayern.kickner.ruinborn.shared.dto.AllianceSettingsRequest
import bayern.kickner.ruinborn.shared.dto.AllianceSummaryDto
import bayern.kickner.ruinborn.shared.dto.BattleParticipant
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.BossResult
import bayern.kickner.ruinborn.shared.dto.ChatMessageDto
import bayern.kickner.ruinborn.shared.dto.CosmeticEquipRequest
import bayern.kickner.ruinborn.shared.dto.DonateRequest
import bayern.kickner.ruinborn.shared.dto.GatherReport
import bayern.kickner.ruinborn.shared.dto.GiftDto
import bayern.kickner.ruinborn.shared.dto.HelpRequestDto
import bayern.kickner.ruinborn.shared.dto.ItemCount
import bayern.kickner.ruinborn.shared.dto.OutpostsDto
import bayern.kickner.ruinborn.shared.dto.PlayerProfileDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.RallyDto
import bayern.kickner.ruinborn.shared.dto.RankingDto
import bayern.kickner.ruinborn.shared.dto.ReportDto
import bayern.kickner.ruinborn.shared.dto.ScoutReport
import bayern.kickner.ruinborn.shared.dto.StatDto
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.RallyState
import bayern.kickner.ruinborn.shared.model.Role
import bayern.kickner.ruinborn.shared.rules.Rules
import bayern.kickner.ruinborn.shared.rules.Validation
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Table
import kotlinx.coroutines.launch
import ktx.actors.onClick

/** [dailyAmount]: chest size of daily tasks, which grows with the HQ. */
fun rewardText(r: Reward, dailyAmount: Long? = null): String = when {
    r.item != null -> (if (r.count > 1) "${r.count}× " else "") + r.item!!.label()
    r.chest != null -> (r.chestAmount ?: dailyAmount)?.let { tr("reward.chestAmount", Fmt.num(it * r.count), r.chest!!.label()) } ?: tr("reward.chest", r.chest!!.label())
    r.cosmetic != null -> r.cosmetic!!.label()
    else -> ""
}

// ---------------------------------------------------------------- Alliance

/** Without [startTab] it opens where something waits for the player. */
class AllianceDialog(game: RuinbornGame, startTab: String? = null) : GameDialog(game, tr("alliance.title")) {
    /** `null` until the dialog knows the state of the player. */
    private var chosen: String? = startTab
    private var detail: AllianceDetailDto? = null
    private var requests: List<AllianceRequestDto> = emptyList()
    private var helps: List<HelpRequestDto> = emptyList()
    private var rallies: List<RallyDto> = emptyList()
    private var gifts: List<GiftDto> = emptyList()
    private var search: List<AllianceSummaryDto> = emptyList()
    private var outposts: OutpostsDto? = null
    private var query = ""
    private var version = -1
    private var rank: AllianceRank? = null

    /** Chosen for a new alliance. */
    private var newMode = JoinMode.OPEN

    /** Chosen in the settings but not saved yet, `null` without a change. */
    private var changedMode: JoinMode? = null

    override fun onState(s: GameState) {
        // The new rank arrives after the message about the change, and officers get to see more.
        val newRank = s.player?.alliance?.rank
        if (s.player != null && (s.allianceVersion != version || newRank != rank)) {
            version = s.allianceVersion
            rank = newRank
            reload()
        }
        super.onState(s)
    }

    private fun reload() {
        val a = state.player?.alliance
        if (a == null) {
            fetch({ alliances(query) }) { search = it; refresh() }
            return
        }
        fetch({ alliance(a.id) }) { detail = it; refresh() }
        if (a.rank != AllianceRank.MEMBER) fetch({ allianceRequests() }) { requests = it; refresh() }
        fetch({ helpList() }) { helps = it; refresh() }
        fetch({ rallies() }) { rallies = it; refresh() }
        fetch({ gifts() }) { gifts = it; refresh() }
        fetch({ outposts() }) { outposts = it; refresh() }
    }

    override fun build() {
        val p = state.player ?: return
        if (version < 0) {
            version = state.allianceVersion
            rank = p.alliance?.rank
            reload()
        }
        val a = p.alliance
        if (a == null) {
            buildNoAlliance(p); return
        }
        titleLabel.setText("[${a.tag}] ${a.name}")
        val opts = mutableListOf("overview" to tr("alliance.tab.overview"), "members" to tr("alliance.tab.members"),
            "progress" to tr("alliance.tab.progress"), "territory" to tr("alliance.tab.territory"),
            "help" to tr("alliance.tab.help") + if (helps.isNotEmpty()) " (${helps.size})" else "",
            "rallies" to tr("alliance.tab.rallies") + if (rallies.isNotEmpty()) " (${rallies.size})" else "",
            "gifts" to tr("alliance.tab.gifts") + if (gifts.isNotEmpty()) " (${gifts.size})" else "")
        if (a.rank != AllianceRank.MEMBER) opts.add(2, "requests" to tr("alliance.tab.requests") + if (requests.isNotEmpty()) " (${requests.size})" else "")
        val tab = chosen ?: p.allianceTab().also { chosen = it }
        // Only one of the tabs has something to explain.
        help(null)
        content.add(ui.segments(opts, tab) { chosen = it; refresh() }).row()
        when (tab) {
            "overview" -> overview(a.rank)
            "members" -> members(p.playerId, a.rank)
            "requests" -> requests()
            "help" -> help()
            "rallies" -> rallies(p.playerId)
            "gifts" -> gifts()
            "progress" -> progress()
            "territory" -> territory(p, a.id)
        }
    }

    /** All outposts, own ones first, then by distance (E-55). A tap shows the outpost on the map. */
    private fun territory(p: PlayerState, mine: Long) {
        val rules = state.rules ?: return
        val d = outposts ?: return hint(tr("common.loading"))
        val now = game.client.api.serverTime.now()
        hint(tr("alliance.territoryInfo", d.outposts.count { it.allianceId == mine }, rules.balance.outposts.maxPerAlliance))
        val battle = if (now in d.battleFrom until d.battleUntil) tr("outpost.battleNow", Fmt.time(d.battleUntil)) else tr("outpost.battleNext", Fmt.dateTime(d.battleFrom), Fmt.time(d.battleUntil))
        content.add(ui.label(battle + " " + tr("alliance.territoryHorde", Fmt.dateTime(d.hordeAt)), "small", wrap = true)).row()
        d.outposts.sortedWith(compareBy({ it.allianceId != mine }, { rules.distance(p.base.x, p.base.y, it.x, it.y) })).forEach { o ->
            val site = rules.outpostSite(o.site) ?: return@forEach
            val r = ui.row()
            val info = Table()
            info.add(ui.label(tr("alliance.territoryRow", site.name, site.level, tiles(rules.distance(p.base.x, p.base.y, o.x, o.y))), "bold", wrap = true)).growX().left().row()
            info.add(ui.label(bonusText(site.bonus), "small", wrap = true)).growX().left().row()
            val holder = o.allianceTag?.let { tr("alliance.territoryHeld", it, o.garrisonMarches, rules.balance.outposts.maxGarrison, o.threat) } ?: tr("outpost.zombies", o.threat)
            info.add(ui.label(holder, "small", wrap = true).apply { color = if (o.allianceId == null) Palette.muted else outpostRelation(o.allianceId, mine).color() }).growX().left()
            r.add(info).growX()
            r.touchable = Touchable.enabled
            r.onClick {
                close()
                game.showMap()
                game.mapScreen().focus(o.x, o.y)
            }
            content.add(r).row()
        }
    }

    /** Alliance progress: donate into five categories (concept section 9, E-39). */
    private fun progress() {
        val d = detail ?: return hint(tr("common.loading"))
        val p = state.player ?: return
        val rules = state.rules ?: return
        help(HelpArticle.BADGES)
        hint(tr("alliance.donationsLeft", p.donationsLeft, Fmt.num(p.badges)))
        val available = p.resources.associate { it.resource to it.amount }
        d.tech.forEach { t ->
            val max = rules.balance.allianceTech.categories[t.tech]?.maxLevel ?: 0
            val r = ui.row()
            val info = Table()
            info.add(ui.label(tr("alliance.techTitle", t.tech.label(), t.level, max), "bold", wrap = true)).growX().left().row()
            info.add(ui.label(techEffect(rules, t.tech), "small", wrap = true)).growX().left().row()
            val cost = t.nextCost
            if (cost != null) {
                info.add(ui.bar({ t.progress.toFloat() / t.needed.coerceAtLeast(1) }, Palette.barInfo)).growX().padTop(8f).row()
                info.add(ui.label(tr("alliance.techProgress", t.progress, t.needed), "small")).left().row()
                info.add(ui.cost(cost, available)).left()
            } else {
                // Donations still count for badges and "Kamerad" (E-106).
                info.add(ui.label(tr("alliance.techMax"), "small", wrap = true)).growX().left().row()
                info.add(ui.cost(rules.donationCost(t.tech, t.level), available)).left()
            }
            r.add(info).growX().row()
            val canDonate = p.donationsLeft > 0
            r.add(ui.button(tr("alliance.donate"), enabled = canDonate) {
                game.client.command({ donate(DonateRequest(t.tech)) }) { reload() }
            }).growX().padTop(10f)
            content.add(r).row()
        }
    }

    /** What one level of a category brings, with the numbers of this server. */
    private fun techEffect(rules: Rules, tech: AllianceTech): String {
        val c = rules.balance.allianceTech.categories.getValue(tech)
        return tr("alliance.techEffect.${tech.name}", c.bonusPerLevel.values.firstOrNull()?.let { Fmt.percent(it) } ?: c.membersPerLevel)
    }

    private fun buildNoAlliance(p: bayern.kickner.ruinborn.shared.dto.PlayerState) {
        val rules = state.rules ?: return
        hint(tr("alliance.none"))
        if (p.allianceBlockUntil > game.client.api.serverTime.now()) hint(tr("alliance.blocked", Fmt.dateTime(p.allianceBlockUntil)))
        val input = field("search", tr("alliance.search"), query)
        val row = Table()
        row.add(input).growX().padRight(8f)
        row.add(ui.button(tr("alliance.searchButton"), "secondary") {
            query = input.text.trim()
            fetch({ alliances(query) }) { search = it; refresh() }
        })
        content.add(row).row()
        if (search.isEmpty()) empty(tr("alliance.noneFound"))
        search.forEach { s ->
            val r = ui.row()
            val info = Table()
            info.add(ui.label("[${s.tag}] ${s.name}", "bold", wrap = true)).growX().left().row()
            info.add(ui.label(tr("alliance.summary", s.members, s.memberLimit, Fmt.num(s.power), s.leaderName, s.joinMode.label()), "small", wrap = true)).growX().left()
            r.add(info).growX()
            val text = if (s.requested) tr("alliance.requested") else if (s.joinMode == JoinMode.OPEN) tr("alliance.join") else tr("alliance.request")
            r.add(ui.button(text, enabled = s.requested.not()) { game.client.command({ joinAlliance(s.id) }) { reload() } }).minWidth(170f)
            content.add(r).row()
        }
        section(tr("alliance.create"))
        if (p.hq() < rules.balance.alliance.foundMinHq) {
            hint(tr("alliance.createNeedHq", rules.balance.alliance.foundMinHq)); return
        }
        val name = field("name", tr("alliance.name"), max = rules.balance.alliance.nameMaxLength)
        val tag = field("tag", tr("alliance.tag"), max = rules.balance.alliance.tagLength)
        val desc = field("newDescription", tr("alliance.description"), max = rules.balance.alliance.descriptionMaxLength)
        content.add(name).row()
        content.add(tag).row()
        content.add(desc).row()
        content.add(ui.segments(JoinMode.entries.map { it to it.label() }, newMode) { newMode = it }).row()
        content.add(ui.button(tr("alliance.createButton")) {
            val n = name.text.trim()
            val t = tag.text.trim().uppercase()
            val err = Validation.allianceName(rules.balance, n) ?: Validation.allianceTag(rules.balance, t)
            if (err != null) game.client.onToast(err)
            else game.client.command({ createAlliance(AllianceCreateRequest(n, t, newMode, desc.text.trim())) })
        }).row()
    }

    private fun overview(rank: AllianceRank) {
        val d = detail ?: return hint(tr("common.loading"))
        content.add(ui.label(d.description.ifBlank { tr("alliance.noDescription") }, wrap = true)).row()
        hint(tr("alliance.info", d.summary.members, Fmt.num(d.summary.power), d.summary.joinMode.label(), d.summary.leaderName))
        if (rank != AllianceRank.MEMBER) {
            section(tr("alliance.settings"))
            val desc = field("description", tr("alliance.description"), d.description, state.rules?.balance?.alliance?.descriptionMaxLength ?: 0)
            val saved = d.summary.joinMode
            if (changedMode == saved) changedMode = null
            content.add(desc).row()
            content.add(ui.segments(JoinMode.entries.map { it to it.label() }, changedMode ?: saved) { changedMode = it }).row()
            content.add(ui.button(tr("common.save"), "secondary") { game.client.command({ allianceSettings(AllianceSettingsRequest(changedMode ?: saved, desc.text)) }) }).row()
        }
        val alone = d.members.size <= 1
        val blockHours = Fmt.num(state.rules?.balance?.alliance?.joinBlockHours ?: 0.0)
        if (rank == AllianceRank.LEADER && alone) {
            content.add(ui.button(tr("alliance.disband"), "danger") {
                ConfirmDialog(game, tr("alliance.disband"), tr("alliance.disbandConfirm", blockHours), danger = true) { game.client.command({ disband() }) }.show(stage)
            }).padTop(20f).row()
        } else if (rank != AllianceRank.LEADER || alone) {
            content.add(ui.button(tr("alliance.leave"), "danger") {
                ConfirmDialog(game, tr("alliance.leave"), tr("alliance.leaveConfirm", blockHours), danger = true) { game.client.command({ leaveAlliance() }) }.show(stage)
            }).padTop(20f).row()
        } else hint(tr("alliance.leaderLeave"))
    }

    private fun members(me: Long, rank: AllianceRank) {
        val d = detail ?: return hint(tr("common.loading"))
        d.members.forEach { m ->
            val r = ui.row()
            r.add(ui.label(m.name, "bold", wrap = true).apply { color = SpriteMap.frameColor(m.frame) }).growX().left().row()
            r.add(ui.label(tr("alliance.member", m.rank.label(), m.hqLevel, Fmt.num(m.power)), "small", wrap = true)).growX().left().row()
            if (m.playerId != me) {
                val actions = mutableListOf<Pair<String, String>>()
                if (rank == AllianceRank.LEADER) {
                    if (m.rank == AllianceRank.MEMBER) actions += "promote" to tr("alliance.promote")
                    if (m.rank == AllianceRank.OFFICER) actions += "demote" to tr("alliance.demote")
                }
                if (rank == AllianceRank.LEADER || (rank == AllianceRank.OFFICER && m.rank == AllianceRank.MEMBER)) actions += "kick" to tr("alliance.kick")
                // Needs a row of its own, two of these texts are wider than the display.
                if (rank == AllianceRank.LEADER) actions += "make-leader" to tr("alliance.makeLeader")
                val buttons = Table()
                actions.forEachIndexed { i, (a, text) ->
                    buttons.add(ui.button(text, if (a == "kick") "danger" else "secondary") {
                        ConfirmDialog(game, text, tr("alliance.memberConfirm", text, m.name), danger = a == "kick") { game.client.command({ manageMember(m.playerId, a) }) { reload() } }.show(stage)
                    }).growX().uniformX().pad(4f).colspan(if (a == "make-leader") 2 else 1)
                    if (i % 2 == 1) buttons.row()
                }
                if (actions.isNotEmpty()) r.add(buttons).growX().padTop(8f)
            }
            content.add(r).row()
        }
    }

    private fun requests() {
        if (requests.isEmpty()) return empty(tr("alliance.noRequests"))
        requests.forEach { q ->
            val r = ui.row()
            r.add(ui.label(tr("alliance.requestRow", q.name, q.hqLevel, Fmt.num(q.power)), "small", wrap = true)).growX().left()
            r.add(ui.button(tr("alliance.accept")) { game.client.command({ answerRequest(q.playerId, true) }) { reload() } }).padRight(6f)
            r.add(ui.button(tr("alliance.reject"), "secondary") { game.client.command({ answerRequest(q.playerId, false) }) { reload() } })
            content.add(r).row()
        }
    }

    private fun help() {
        if (helps.isEmpty()) empty(tr("alliance.noHelp"))
        else content.add(ui.button(tr("alliance.helpAll", helps.size)) { game.client.command({ helpAll() }) { reload() } }).row()
        helps.forEach { h ->
            val r = ui.row()
            r.add(ui.label(tr("alliance.helpRow", h.playerName, h.kind.label(), h.helpCount, h.helpMax), "small", wrap = true)).growX().left()
            content.add(r).row()
        }
    }

    private fun rallies(me: Long) {
        if (rallies.isEmpty()) return empty(tr("alliance.noRallies"))
        rallies.forEach { r ->
            val row = ui.row()
            val info = Table()
            val target = if (r.targetKind == MapObjectKind.NEST) tr("tile.nest", r.targetLevel) else r.targetName
            info.add(ui.label(tr("rally.row", r.leaderName, target, r.x, r.y), "bold", wrap = true)).growX().left().row()
            val time = if (r.state == RallyState.WAITING) tr("rally.launchAt", Fmt.time(r.launchAt)) else tr("rally.arriveAt", Fmt.time(r.arriveAt ?: 0))
            info.add(ui.label(time + " · " + tr("rally.participants", r.participants.size, 1 + (state.rules?.balance?.rally?.maxJoiners ?: 4), Fmt.num(r.participants.sumOf { it.units })), "small", wrap = true)).growX().left().row()
            row.add(info).growX()
            val mine = r.participants.any { it.playerId == me }
            when {
                r.leaderId == me && r.state == RallyState.WAITING ->
                    row.add(ui.button(tr("rally.cancel"), "danger") { game.client.command({ cancelRally(r.id) }) { reload() } })
                mine.not() && r.state == RallyState.WAITING -> {
                    row.add(ui.button(tr("rally.join")) {
                        game.client.load({ profile(r.leaderId) }) { pr ->
                            val base = (pr as? ApiResult.Ok)?.value?.base ?: return@load
                            MarchDialog(game, MarchMode.RallyJoin(r.id, base.x, base.y), r.x, r.y).show(stage)
                        }
                    })
                }
                else -> {}
            }
            content.add(row).row()
        }
    }

    private fun gifts() {
        if (gifts.isEmpty()) return empty(tr("alliance.noGifts"))
        gifts.forEach { g ->
            val r = ui.row()
            r.add(ui.icon(IconSprite.GIFT, 60f)).size(60f).padRight(10f)
            r.add(ui.label(tr("alliance.gift", g.level, Fmt.dateTime(g.expiresAt)), "small", wrap = true)).growX().left()
            r.add(ui.button(tr("common.claim")) { game.client.command({ claimGift(g.id) }) { reload() } })
            content.add(r).row()
        }
    }
}

// ---------------------------------------------------------------- Chat

/** Chat or reports, whatever was open last (E-159). */
fun messagesDialog(game: RuinbornGame): GameDialog = if (game.settings.messages == MessageTab.REPORTS) ReportsDialog(game) else ChatDialog(game)

/** One half of the window for messages, with the switch to the other one. */
abstract class MessagesDialog(game: RuinbornGame, private val tab: MessageTab) : GameDialog(game, tr("messages.title")) {
    protected fun switch() {
        game.settings.messages = tab
        val unread = state.player?.unreadReports ?: 0
        val reports = if (unread > 0) tr("messages.reportsNew", unread) else tr("messages.reports")
        head.add(ui.segments(listOf(MessageTab.CHAT to tr("messages.chat"), MessageTab.REPORTS to reports), tab) { replaceBy(if (it == MessageTab.CHAT) ChatDialog(game) else ReportsDialog(game), atOnce = true) }).row()
    }
}

class ChatDialog(game: RuinbornGame) : MessagesDialog(game, MessageTab.CHAT) {
    private var channel = "world"
    private val input = ui.field(tr("chat.placeholder"), max = 300)
    private val systemLines = mutableListOf<String>()
    private var newest: Long? = null

    override fun build() {
        switch()
        val p = state.player ?: return
        if (channel == "alliance" && p.alliance == null) channel = "world"
        if (p.alliance != null) content.add(ui.segments(listOf("world" to tr("chat.world"), "alliance" to tr("chat.alliance")), channel) { channel = it; newest = null; refresh() }).row()
        val messages = state.chat[channel].orEmpty()
        if (messages.isEmpty()) empty(tr("chat.empty"))
        else content.add(ui.button(tr("chat.older"), "link") { game.io.launch { game.client.loadOlderChat(channel) } }).row()
        messages.forEach { m -> content.add(message(m, p)).padBottom(8f).row() }
        systemLines.forEach { content.add(ui.entry(ui.icon(IconSprite.GEAR), "", it, background = ui.theme.cardBlue, textStyle = "small")).row() }
        // The input line stays visible while the messages scroll.
        val row = Table()
        row.add(input).growX().padRight(10f)
        row.add(ui.button(tr("chat.send")) { send() })
        footer.add(row)
        input.setTextFieldListener { _, c -> if (c == '\r' || c == '\n') send() }
        val last = messages.lastOrNull()?.id ?: 0
        if (last != newest) {
            newest = last
            com.badlogic.gdx.Gdx.app.postRunnable { scrollToEnd() }
        }
        stage?.keyboardFocus = input
    }

    private fun message(m: ChatMessageDto, p: PlayerState): Table {
        val own = m.senderId == p.playerId
        val t = ui.row(12f)
        if (own) t.background = ui.theme.cardBlue
        val head = Table()
        head.add(ui.label(m.senderName, "small").apply { color = if (m.system) Palette.accent else SpriteMap.frameColor(m.frame) }).left()
        head.add(ui.label(Fmt.time(m.createdAt), "muted")).expandX().right()
        t.add(head).growX().row()
        t.add(ui.label(m.text, if (m.deleted) "muted" else "default", wrap = true)).growX().left()
        if (m.system.not() && m.deleted.not()) {
            t.touchable = Touchable.enabled
            t.onClick { ChatMessageMenu(game, m, p.role).show(stage) }
        }
        return t
    }

    private fun send() {
        val text = input.text.trim()
        if (text.isEmpty()) return
        input.text = ""
        game.client.command({ postChat(channel, text) }) { r ->
            (r as? ApiResult.Ok)?.value?.system?.let { systemLines += it; refresh(); scrollToEnd() }
            // Nobody wants to type it again, unless there is already something new in the field.
            if (r is ApiResult.Fail && input.text.isEmpty()) {
                input.text = text
                input.cursorPosition = text.length
            }
        }
    }
}

/** Long press or tap on a message: report, for admins also delete. */
class ChatMessageMenu(game: RuinbornGame, private val m: ChatMessageDto, private val role: Role) : GameDialog(game, m.senderName) {
    override val rebuildOnState = false
    override fun build() {
        content.add(ui.label(m.text, wrap = true)).row()
        content.add(ui.button(tr("chat.report"), "secondary") {
            game.client.command({ reportMessage(m.id) }) { if (it is ApiResult.Ok) { close(); game.client.onToast(tr("chat.reported")) } }
        }).row()
        if (role == Role.ADMIN) content.add(ui.button(tr("chat.delete"), "danger") { game.client.command({ deleteMessage(m.id) }) { close() } }).row()
        m.senderId?.let { id -> content.add(ui.button(tr("tile.profile"), "secondary") { replaceBy(ProfileDialog(game, id)) }).row() }
    }
}

// ---------------------------------------------------------------- Reports

class ReportsDialog(game: RuinbornGame) : MessagesDialog(game, MessageTab.REPORTS) {
    private var list: List<ReportDto>? = null
    private var version = -1

    override fun onState(s: GameState) {
        if (s.reportVersion != version) {
            version = s.reportVersion
            load()
        }
        super.onState(s)
    }

    private fun load() = fetch({ reports() }) { list = it; refresh() }

    override fun build() {
        if (version < 0) {
            version = state.reportVersion
            load()
        }
        switch()
        val l = list ?: return hint(tr("common.loading"))
        if (l.isEmpty()) return empty(tr("reports.empty"))
        if (l.any { it.read.not() }) content.add(ui.button(tr("reports.readAll"), "secondary") {
            game.client.command({ readAllReports() }) { load() }
        }).row()
        l.forEach { r ->
            val row = ui.row()
            row.add(ui.icon(reportIcon(r), 56f)).size(56f).padRight(16f)
            val info = Table()
            info.add(ui.label(r.title, if (r.read) "small" else "bold", wrap = true)).growX().left().row()
            info.add(ui.label(Fmt.dateTime(r.createdAt), "muted")).left()
            row.add(info).growX()
            row.touchable = Touchable.enabled
            row.onClick { ReportDetailDialog(game, r.id) { load() }.show(stage) }
            content.add(row).row()
        }
        content.add(ui.button(tr("reports.more"), "link") {
            val oldest = l.lastOrNull()?.id ?: return@button
            game.client.load({ reports(oldest) }) { res -> list = l + (res.valueOrNull ?: emptyList()); refresh() }
        }).row()
    }

    private fun reportIcon(r: ReportDto): IconSprite = when (r.kind) {
        bayern.kickner.ruinborn.shared.model.ReportKind.BATTLE -> IconSprite.SWORD
        bayern.kickner.ruinborn.shared.model.ReportKind.SCOUT -> IconSprite.SCOUT
        bayern.kickner.ruinborn.shared.model.ReportKind.GATHER -> IconSprite.CRATE
        bayern.kickner.ruinborn.shared.model.ReportKind.SYSTEM -> IconSprite.REPORT
    }
}

class ReportDetailDialog(game: RuinbornGame, private val id: Long, private val onChanged: () -> Unit) : GameDialog(game, tr("report.title")) {
    override val rebuildOnState = false
    private var report: ReportDto? = null

    override fun build() {
        if (report == null) {
            fetch({ report(id) }, key = id) { report = it; refresh(); onChanged() }
            return waiting()
        }
        val r = report!!
        // The title can be longer than the line beside the close button.
        // Weakening the boss is no defeat.
        val outcome = (r.payload as? BattleReport)?.let { if (it.won) Palette.good else if (it.boss != null) Palette.gold else Palette.bad }
        content.add(ui.label(r.title, "title", wrap = true).apply { if (outcome != null) color = outcome }).row()
        hint(Fmt.dateTime(r.createdAt))
        when (val pl = r.payload) {
            is BattleReport -> battle(pl)
            is ScoutReport -> scout(pl)
            is GatherReport -> content.add(ui.label(tr("report.gather", Fmt.num(pl.amount), pl.resource.label(), pl.x, pl.y), wrap = true)).row()
            is SystemReport -> content.add(ui.label(pl.text, wrap = true)).row()
            null -> {}
        }
        val buttons = Table()
        val coords = when (val pl = r.payload) {
            is BattleReport -> pl.x to pl.y
            is ScoutReport -> pl.x to pl.y
            is GatherReport -> pl.x to pl.y
            else -> null
        }
        if (coords != null) buttons.add(ui.button(tr("march.showOnMap"), "secondary") {
            game.openDialogs.toList().forEach { it.close() }
            game.showMap()
            game.mapScreen().focus(coords.first, coords.second)
        }).growX().padRight(8f)
        buttons.add(ui.button(tr("reports.delete"), "danger") { game.client.command({ deleteReport(id) }) { close(); onChanged() } }).growX()
        footer.add(buttons)
    }

    private fun battle(b: BattleReport) {
        b.targetName?.let { content.add(ui.label(it, "bold", wrap = true)).row() }
        hint(tr("report.battleInfo", b.x, b.y, if (b.fought) tr("report.rounds", b.rounds) else tr("report.noFight")))
        // Luck decides little, but whoever loses narrowly wants to know (E-64).
        if (b.fought) hint(tr("report.luck", luck(b.attackerLuck), luck(b.defenderLuck)))
        b.boss?.let { boss(it) }
        section(tr("report.attackers"))
        b.attackers.forEach { participant(it) }
        section(tr("report.defenders"))
        b.defenders.forEach { participant(it, if (b.boss != null) tr("tile.boss") else null) }
        if (b.loot.total > 0) {
            section(tr("report.loot")); content.add(ui.cost(b.loot)).left().row()
        }
        if (b.rewards.total > 0) {
            section(tr("report.rewards")); content.add(ui.cost(b.rewards)).left().row()
            if (b.lucky) content.add(ui.label(tr("report.lucky"), "accent", wrap = true)).row()
            hint(tr("report.chests"))
        }
        if (b.firstWin.isNotEmpty()) content.add(ui.entry(ui.icon(IconSprite.GIFT), tr("report.firstWin", b.targetLevel), itemList(b.firstWin), background = ui.theme.cardGold, titleStyle = "accent", textStyle = "small")).row()
        if (b.drops.isNotEmpty()) hint(tr("report.drops", itemList(b.drops)))
    }

    /** The own part of the boss, and the trophy for the last hit (E-124). */
    private fun boss(r: BossResult) {
        val text = if (r.lastHit) tr("report.bossRest", bossPercent(r.share)) else tr("report.bossDamage", bossDone(r.share), bossPercent(r.unitsLeft.toDouble() / r.unitsAtStart))
        content.add(ui.label(text, "bold", wrap = true)).row()
        if (r.lastHit.not()) return
        val trophy = if (r.trophy) tr("report.bossTrophy", state.rules?.let { bonusText(it.balance.boss.trophy) } ?: "") else tr("report.bossNoTrophy")
        content.add(ui.entry(ui.icon(IconSprite.SKULL), tr("report.bossLastHit"), trophy, background = ui.theme.cardGold, titleStyle = "accent", textStyle = "small")).row()
    }

    private fun itemList(items: List<ItemCount>) = items.joinToString(", ") { tr("item.count", it.item.label(), it.count) }

    private fun luck(factor: Double): String = (if (factor >= 1) "+" else "–") + Fmt.percent(kotlin.math.abs(factor - 1))

    private fun participant(p: BattleParticipant, monster: String? = null) {
        val t = ui.row(14f)
        t.add(ui.label(p.name + (p.hero?.let { " · ${it.label()} ${p.heroLevel}" } ?: "") + if (p.reinforcement) " (${tr("report.reinforcement")})" else "", "bold", wrap = true)).colspan(5).growX().left().row()
        if (p.stacks.isEmpty()) t.add(ui.label(tr("report.noTroops"), "muted")).colspan(5).left().row()
        else {
            listOf(tr("report.col.unit"), tr("report.col.before"), tr("report.col.wounded"), tr("report.col.dead"), tr("report.col.survived")).forEach {
                t.add(ui.label(it, "muted")).left().padRight(8f)
            }
            t.row()
            p.stacks.forEach { s ->
                t.add(ui.label(s.type?.let { "${it.label()} T${s.tier}" } ?: monster ?: tr("report.zombieStack", s.tier), "small")).left().padRight(8f)
                t.add(ui.label(Fmt.num(s.before), "small")).left()
                t.add(ui.label(Fmt.num(s.wounded), "small")).left()
                t.add(ui.label(Fmt.num(s.dead), "bad")).left()
                t.add(ui.label(Fmt.num(s.survived), "good")).left().row()
            }
        }
        // They are part of the survivors, only their number shows how close it was (E-126).
        val light = p.stacks.sumOf { it.light }
        if (light > 0) t.add(ui.label(tr("report.light", Fmt.num(light)), "small", wrap = true)).colspan(5).growX().left().row()
        if (p.heroXp > 0) t.add(ui.label(tr("report.heroXp", Fmt.num(p.heroXp)), "accent")).colspan(5).left().row()
        content.add(t).row()
    }

    private fun scout(s: ScoutReport) {
        content.add(ui.label(tr("report.scoutOf", s.targetName, s.x, s.y), "bold", wrap = true)).row()
        s.resources.forEach { r ->
            val row = Table()
            row.add(ui.resourceIcon(r.resource, 40f)).size(40f).padRight(8f)
            row.add(ui.label(tr("report.scoutResource", Fmt.num(r.amount), Fmt.num(r.plunderable)), "small")).left()
            content.add(row).left().row()
        }
        section(tr("report.troopsHome"))
        if (s.troopsHome.isNotEmpty()) state.rules?.let { content.add(ui.label(tr("tile.power", Fmt.num(it.power(s.troopsHome))), "bold")).row() }
        if (s.troopsHome.isEmpty()) hint(tr("report.noTroops"))
        s.troopsHome.forEach { t -> content.add(ui.label("${Fmt.num(t.count)} ${t.type.label()} T${t.tier}", "small")).left().row() }
        hint(tr("report.scoutMisc", s.wallLevel, Fmt.num(s.reinforcementsTotal), s.defenseHero?.let { "${it.label()} ${s.defenseHeroLevel}" } ?: "–"))
    }
}

// ---------------------------------------------------------------- Tasks and achievements

/** Without [startTab] it opens where a reward waits. */
class TasksDialog(game: RuinbornGame, startTab: String? = null) : GameDialog(game, tr("tasks.title")) {
    /** `null` until the dialog knows the state of the player. */
    private var chosen: String? = startTab

    override fun build() {
        val p = state.player ?: return
        val rules = state.rules ?: return
        fun name(key: String, open: Int) = tr("tasks.$key") + if (open > 0) " ($open)" else ""
        val tabs = listOf(
            "daily" to name("daily", p.claimableDaily()),
            "achievements" to name("achievements", p.claimableAchievements()),
        )
        val tab = chosen ?: p.tasksTab().also { chosen = it }
        content.add(ui.segments(tabs, tab) { chosen = it; refresh() }).row()
        if (tab == "daily") {
            hint(tr("tasks.reset", Fmt.dateTime(p.nextDailyResetAt)))
            p.daily.forEach { d ->
                val rewards = rules.balance.daily.tasks.getValue(d.task).rewards.joinToString { rewardText(it, rules.dailyChestAmount(p.hq())) }
                task(tr("daily.${d.task.name}"), tr("daily.desc.${d.task.name}", Fmt.num(d.target)), rewards, d.progress, d.target, d.claimed) { game.client.command({ claimDaily(d.task) }) }
            }
            return
        }
        // Rewards to pick up first, then what is still open. Everything done moves to the end.
        p.achievements.sortedBy { if (it.completed && it.claimed.not()) 0 else if (it.completed.not()) 1 else 2 }.forEach { a ->
            val cfg = rules.balance.achievements.first { it.id == a.id }
            val rewards = if (cfg.rewards.isEmpty()) tr("tasks.hqGift") else cfg.rewards.joinToString { rewardText(it) }
            task(tr("achievement.${a.id.name}"), null, rewards, a.progress, a.target, a.claimed || (a.completed && cfg.rewards.isEmpty())) { game.client.command({ claimAchievement(a.id) }) }
        }
    }

    private fun task(title: String, text: String?, rewards: String, progress: Long, target: Long, done: Boolean, claim: () -> Unit) {
        val row = ui.row()
        val info = Table()
        info.add(ui.label(title, "bold", wrap = true)).growX().left().row()
        if (text != null) info.add(ui.label(text, "small", wrap = true)).growX().left().row()
        info.add(ui.label(rewards, "muted", wrap = true)).growX().left().row()
        val ready = done.not() && progress >= target
        if (progress < target) {
            info.add(ui.bar({ progress.toFloat() / target.coerceAtLeast(1) }, Palette.barInfo)).growX().padTop(6f).row()
            info.add(ui.label(tr("march.count", Fmt.num(progress), Fmt.num(target)), "muted")).left()
        }
        row.add(info).growX()
        if (ready) row.add(ui.button(tr("common.claim")) { claim() }).padLeft(12f)
        else if (done) row.add(ui.label(tr("common.claimed"), "good")).padLeft(12f)
        content.add(row).row()
    }
}

// ---------------------------------------------------------------- Rankings

/** Who is compared with whom, and by what: the kinds of the server. Everything but power also exists for the running week (E-130). */
enum class RankingGroup(val lists: List<String>) {
    PLAYERS(listOf("player-power", "kills", "plunder", "zombies", "bosses", "siege")),
    ALLIANCES(listOf("alliance-power", "alliance-kills", "alliance-bosses")),
    OWN_ALLIANCE(listOf("support")),
}

class RankingsDialog(game: RuinbornGame, private var group: RankingGroup = RankingGroup.PLAYERS) : GameDialog(game, tr("rankings.title")) {
    override val rebuildOnState = false
    private var list = group.lists.first()
    private var week = true

    /** Every list that has arrived, by its kind. */
    private val lists = HashMap<String, RankingDto>()

    override fun build() {
        content.add(ui.segments(RankingGroup.entries.map { it to tr("rankings.group.${it.name}") }, group) { group = it; list = it.lists.first(); refresh() }).row()
        val inAlliance = state.player?.alliance != null
        if (group == RankingGroup.OWN_ALLIANCE && inAlliance.not()) return hint(tr("rankings.noAlliance"))
        if (group.lists.size > 1) content.add(ui.segments(group.lists.map { it to tr("rankings.list.${it.substringAfter('-')}") }, list) { list = it; refresh() }).row()
        val weekly = list.endsWith("power").not() && list != "siege"
        if (weekly) content.add(ui.segments(listOf(true to tr("rankings.week"), false to tr("rankings.total")), week) { week = it; refresh() }).row()
        hint(tr("rankings.about.$list"))
        val wanted = if (weekly && week) "$list-week" else list
        val d = lists[wanted]
        if (d == null) {
            fetch({ ranking(wanted) }, key = wanted) { lists[wanted] = it; refresh() }
            return waiting()
        }
        val alliances = group == RankingGroup.ALLIANCES
        val own = d.own
        when {
            own != null -> content.add(ui.label(tr(if (alliances) "rankings.ownAlliance" else "rankings.own", own.rank, Fmt.num(own.value)), "accent", wrap = true)).row()
            d.entries.isEmpty() -> hint(tr(if (weekly && week) "rankings.emptyWeek" else "rankings.empty"))
            alliances.not() || inAlliance -> hint(tr(if (alliances) "rankings.notYetAlliance" else "rankings.notYet"))
        }
        d.entries.forEach { e ->
            val row = ui.row(14f)
            row.add(ui.label("${e.rank}.", "bold")).width(70f).left()
            val who = Table()
            who.add(ui.label((e.allianceTag?.let { "[$it] " } ?: "") + e.name, wrap = true).apply {
                e.frame?.let { color = SpriteMap.frameColor(it) }
            }).growX().left().row()
            e.hq?.let { who.add(ui.label(tr("rankings.hq", it), "muted")).left() }
            row.add(who).growX().left()
            row.add(ui.label(Fmt.num(e.value), "bold")).right()
            if (alliances.not()) {
                row.touchable = Touchable.enabled
                row.onClick { ProfileDialog(game, e.id).show(stage) }
            }
            content.add(row).row()
        }
    }
}

// ---------------------------------------------------------------- Profile and cosmetics

class ProfileDialog(game: RuinbornGame, private val playerId: Long?) : GameDialog(game, tr("profile.title")) {
    private var profile: PlayerProfileDto? = null

    override fun build() {
        val p = state.player ?: return
        val id = playerId ?: p.playerId
        if (profile?.id != id) {
            fetch({ profile(id) }, key = id) { profile = it; refresh() }
        }
        // What the player wears is part of the own game state, it changes while the dialog is open.
        val pr = profile?.let { if (id == p.playerId) it.copy(skin = p.cosmetics.skin, frame = p.cosmetics.frame) else it }
        if (pr != null) {
            val head = ui.row()
            head.add(ui.picture(SpriteMap.base(pr.skin, pr.hqLevel))).size(210f, 160f).padRight(16f)
            val info = Table()
            info.add(ui.label(pr.name, "large", wrap = true).apply { color = SpriteMap.frameColor(pr.frame) }).growX().left().row()
            info.add(ui.label(tr("profile.info", pr.allianceTag?.let { "[$it] ${pr.allianceName}" } ?: tr("profile.noAlliance"), pr.hqLevel, Fmt.num(pr.power)), "small", wrap = true)).growX().left().row()
            // The standard base says nothing about its owner, a fortress does.
            if (pr.skin != Cosmetic.SKIN_DEFAULT) info.add(ui.label(pr.skin.label(), "accent", wrap = true)).growX().left()
            head.add(info).growX()
            content.add(head).row()
            if (pr.stats.isNotEmpty()) content.add(stats(pr.stats)).row()
            if (pr.siegeRecord > 0) content.add(ui.entry(ui.siegeIcon("nav", 48f), "", tr("profile.siege", pr.siegeRecord, pr.siegeHq), textStyle = "small")).row()
            pr.base?.let { b ->
                content.add(ui.button(tr("march.showOnMap"), "secondary") {
                    game.openDialogs.toList().forEach { it.close() }
                    game.showMap(); game.mapScreen().focus(b.x, b.y)
                }).row()
            }
        } else waiting()
        if (id != p.playerId) return
        val unlocked = p.cosmetics.unlocked.toSet()
        section(tr("profile.skins"))
        cosmeticList(Cosmetic.entries.filter { it.isSkin }, unlocked, p.cosmetics.skin, { ui.picture(SpriteMap.base(it, p.hq())) }) { CosmeticEquipRequest(skin = it) }
        section(tr("profile.frames"))
        cosmeticList(Cosmetic.entries.filter { it.isSkin.not() }, unlocked, p.cosmetics.frame, { null }) { CosmeticEquipRequest(frame = it) }
    }

    private fun stats(list: List<StatDto>): Table {
        val table = ui.row(14f)
        table.add().growX()
        listOf("rankings.week", "rankings.total").forEach { table.add(ui.label(tr(it), "muted")).right().padLeft(20f) }
        table.row()
        list.forEach { s ->
            table.add(ui.label(tr("stat.${s.stat.name}"), "small", wrap = true)).growX().left()
            listOf(s.week, s.total).forEach { table.add(ui.label(Fmt.num(it), "bold")).right().padLeft(20f) }
            table.row()
        }
        return table
    }

    /** A [picture] for designs, the color for frames. */
    private fun cosmeticList(list: List<Cosmetic>, unlocked: Set<Cosmetic>, current: Cosmetic, picture: (Cosmetic) -> Actor?, req: (Cosmetic) -> CosmeticEquipRequest) {
        val rules = state.rules ?: return
        list.forEach { c ->
            val row = ui.row(14f)
            val shown = picture(c)
            if (shown != null) row.add(shown).size(150f, 104f).padRight(14f) else row.add(ui.swatch(SpriteMap.frameColor(c))).size(36f).padRight(14f)
            row.add(ui.label(c.label(), "bold")).width(if (shown != null) 300f else 250f).left()
            when {
                c == current -> row.add(ui.label(tr("profile.equipped"), "good")).expandX().right()
                c in unlocked -> row.add(ui.button(tr("profile.equip"), "secondary") { game.client.command({ equip(req(c)) }) }).expandX().right()
                else -> {
                    val source = rules.balance.achievements.firstOrNull { a -> a.rewards.any { it.cosmetic == c } }
                    val level = rules.balance.hqGifts.milestones.entries.firstOrNull { (_, gifts) -> gifts.any { it.cosmetic == c } }?.key
                    row.add(ui.label(level?.let { tr("profile.unlockAt", it) } ?: source?.let { tr("profile.unlockBy", tr("achievement.${it.id.name}")) } ?: tr("profile.locked"), "muted", wrap = true)).growX()
                }
            }
            content.add(row).row()
        }
    }
}
