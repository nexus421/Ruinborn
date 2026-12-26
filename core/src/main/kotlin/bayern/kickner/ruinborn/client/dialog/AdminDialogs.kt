package bayern.kickner.ruinborn.client.dialog

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.net.ApiClient
import bayern.kickner.ruinborn.client.net.ApiResult
import bayern.kickner.ruinborn.client.render.SpriteMap
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.dto.AdminDto
import bayern.kickner.ruinborn.shared.dto.AdminPlayerDto
import bayern.kickner.ruinborn.shared.dto.InviteCreateRequest
import bayern.kickner.ruinborn.shared.dto.InviteDto
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.Role
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.ButtonGroup
import com.badlogic.gdx.scenes.scene2d.ui.Table
import ktx.actors.onChange

/** Everyday administration without access to the server, only for admins (E-71). The server checks the role again. */
class AdminDialog(game: RuinbornGame, private var tab: String = "invite") : GameDialog(game, tr("admin.title")) {
    override val rebuildOnState = false
    private var data: AdminDto? = null

    // New invite code
    private var uses = 1
    private var days = 7

    // Gift for everybody
    private var category = "speed"
    private var item = ItemId.SPEED_60M
    private var count = 1

    override fun build() {
        if (data == null) fetch({ admin() }, key = "admin", onDone = ::accept)
        content.add(ui.segments(listOf("invite", "players", "gift", "announce").map { it to tr("admin.$it") }, tab) { tab = it; refresh() }).row()
        val d = data ?: return waiting()
        when (tab) {
            "invite" -> invites(d)
            "players" -> players(d)
            "gift" -> gift(d)
            else -> announce(d)
        }
    }

    fun accept(d: AdminDto) {
        data = d
        if (stage != null) refresh()
    }

    private fun change(call: suspend ApiClient.() -> ApiResult<AdminDto>) = game.client.command(call) { r -> r.valueOrNull?.let(::accept) }

    // ---------------------------------------------------------------- Invites

    private fun invites(d: AdminDto) {
        val server = ui.row()
        server.add(ui.label(tr("admin.serverCode"), "bold")).left().row()
        server.add(ui.label(d.serverCode, "large", wrap = true).apply { color = if (d.serverCodeActive) Palette.gold else Palette.muted }).growX().row()
        server.add(ui.label(tr(if (d.serverCodeActive) "admin.serverCode.on" else "admin.serverCode.off"), "muted", wrap = true)).growX().row()
        val buttons = codeButtons(d, d.serverCode, d.serverCodeActive)
        buttons.add(ui.button(tr(if (d.serverCodeActive) "admin.switchOff" else "admin.switchOn"), if (d.serverCodeActive) "danger" else "default") {
            if (d.serverCodeActive.not()) change { serverCode(true) }
            else ConfirmDialog(game, tr("admin.serverCode"), tr("admin.switchOffConfirm"), danger = true) { change { serverCode(false) } }.show(stage)
        }).colspan(2)
        server.add(buttons).growX().padTop(10f)
        content.add(server).row()

        section(tr("admin.newCode"))
        val note = ui.field(tr("admin.note"), max = NOTE_MAX)
        content.add(note).row()
        content.add(ui.label(tr("admin.uses"), "small")).padBottom(4f).row()
        content.add(ui.segments(listOf(1 to "1", 5 to "5", 10 to "10", 0 to tr("admin.unlimited")), uses) { uses = it }).row()
        content.add(ui.label(tr("admin.days"), "small")).padBottom(4f).row()
        content.add(ui.segments(listOf(1 to tr("admin.oneDay"), 7 to tr("admin.nDays", 7), 30 to tr("admin.nDays", 30), 0 to tr("admin.unlimited")), days) { days = it }).row()
        content.add(ui.mainButton(tr("admin.create")) {
            change { createInvite(InviteCreateRequest(note.text.trim(), uses.takeIf { it > 0 }, days.takeIf { it > 0 })) }
        }).row()

        section(tr("admin.codes"))
        if (d.invites.isEmpty()) hint(tr("admin.noCodes"))
        d.invites.sortedWith(compareByDescending<InviteDto> { it.active }.thenByDescending { it.createdAt }).forEach { content.add(invite(d, it)).row() }
    }

    private fun invite(d: AdminDto, i: InviteDto): Table {
        val r = ui.row()
        r.add(ui.label(i.code, "bold").apply { color = if (i.active) Palette.gold else Palette.muted }).left().expandX()
        if (i.active.not()) r.add(ui.pill(tr(if (i.revoked) "admin.revoked" else "admin.usedUp"))).right()
        r.row()
        val limit = i.maxUses?.let { tr("admin.usedOf", i.uses, it) } ?: tr("admin.used", i.uses)
        val until = i.expiresAt?.let { tr("admin.until", Fmt.date(it)) } ?: tr("admin.noEnd")
        r.add(ui.label(listOfNotNull(i.note.ifBlank { null }, limit, until).joinToString(", "), "small", wrap = true)).colspan(2).growX().row()
        if (i.players.isNotEmpty()) r.add(ui.label(tr("admin.joined", i.players.joinToString(", ")), "muted", wrap = true)).colspan(2).growX().row()
        if (i.active) {
            val buttons = codeButtons(d, i.code, true)
            buttons.add(ui.button(tr("admin.revoke"), "danger") {
                ConfirmDialog(game, tr("admin.revoke"), tr("admin.revokeConfirm", i.code), danger = true) { change { revokeInvite(i.code) } }.show(stage)
            }).colspan(2)
            r.add(buttons).colspan(2).growX().padTop(10f)
        }
        return r
    }

    private fun codeButtons(d: AdminDto, code: String, active: Boolean): Table = Table().apply {
        defaults().growX().uniformX().pad(4f)
        add(ui.button(tr("admin.copy"), "secondary", active) { game.copy(code) })
        add(ui.button(tr("admin.share"), "secondary", active) { game.share(inviteText(d.serverUrl, code, state.version?.apkUrl)) }).row()
    }

    // ---------------------------------------------------------------- Players

    private fun players(d: AdminDto) {
        if (d.reports.isNotEmpty()) {
            section(tr("admin.reports", d.reports.size))
            d.reports.forEach { c ->
                val r = ui.row()
                r.add(ui.label(c.senderName, "bold")).left().row()
                r.add(ui.label(c.text, wrap = true)).growX().row()
                r.add(ui.label(tr("admin.reportedBy", c.reporterName, Fmt.dateTime(c.createdAt)), "muted", wrap = true)).growX().row()
                val buttons = Table()
                buttons.defaults().growX().uniformX().pad(4f)
                buttons.add(ui.button(tr("admin.deleteMessage"), "danger") {
                    // Deleting settles the report as well.
                    game.client.command({ adminCommand("/del ${c.messageId}") }) { x -> if (x is ApiResult.Ok) run("/resolve ${c.id}") }
                })
                buttons.add(ui.button(tr("admin.keepMessage"), "secondary") { run("/resolve ${c.id}") })
                r.add(buttons).growX().padTop(8f)
                content.add(r).row()
            }
        }
        section(tr("admin.playerCount", d.players.size, d.maxPlayers))
        val now = game.client.api.serverTime.now()
        d.players.sortedByDescending { it.lastActiveAt }.forEach { p ->
            val card = ui.tapRow { AdminPlayerDialog(game, p, this@AdminDialog).show(stage) }
            val col = Table()
            col.add(ui.label((p.allianceTag?.let { "[$it] " } ?: "") + p.name, "bold", wrap = true)).growX().row()
            col.add(ui.label(tr("admin.playerInfo", p.hqLevel, Fmt.short(p.power), lastSeen(p, now)), "muted", wrap = true)).growX()
            card.add(col).growX()
            playerState(p, now)?.let { card.add(ui.pill(it)).padLeft(10f) }
            content.add(card).padBottom(8f).row()
        }
    }

    // ---------------------------------------------------------------- Gift and announcement

    private fun gift(d: AdminDto) {
        hint(tr("admin.gift.text", d.players.size))
        val categories = mapOf<String, (ItemId) -> Boolean>("speed" to { it.isSpeedup }, "chest" to { it.isChest }, "shield" to { it.isShield }, "other" to { i -> i.isSpeedup.not() && i.isChest.not() && i.isShield.not() })
        content.add(ui.segments(categories.keys.map { it to tr("admin.gift.$it") }, category) { c ->
            category = c
            item = ItemId.entries.first(categories.getValue(c))
            refresh()
        }).row()
        val grid = Table()
        val group = ButtonGroup<Button>().apply { setMaxCheckCount(1); setMinCheckCount(1) }
        ItemId.entries.filter(categories.getValue(category)).forEachIndexed { i, id ->
            val b = Button(ui.skin, "choice").apply { pad(8f, 12f, 8f, 12f) }
            b.add(ui.icon(SpriteMap.item(id), 44f)).size(44f).padRight(10f)
            b.add(ui.label(id.label(), "small", wrap = true)).growX()
            group.add(b)
            b.isChecked = id == item
            b.onChange { if (isChecked) item = id }
            grid.add(b).growX().uniformX().minHeight(84f).pad(4f)
            if (i % 2 == 1) grid.row()
        }
        content.add(grid).row()
        val amount = ui.label("", "bold")
        fun show() = amount.setText(tr("admin.gift.count", count))
        show()
        content.add(amount).row()
        content.add(ui.Stepper(1, GIFT_MAX, count) { count = it; show() }).row()
        val text = ui.field(tr("admin.gift.note"), max = TEXT_MAX)
        content.add(text).row()
        content.add(ui.mainButton(tr("admin.gift.send"), IconSprite.GIFT) {
            val note = text.text.trim()
            ConfirmDialog(game, tr("admin.gift"), tr("admin.gift.confirm", tr("item.count", item.label(), count), d.players.size)) { run("/gift $item $count $note".trim()) }.show(stage)
        }).row()
    }

    private fun announce(d: AdminDto) {
        hint(tr("admin.announce.text"))
        val text = ui.field(tr("admin.announce.hint"), max = TEXT_MAX)
        content.add(text).row()
        content.add(ui.mainButton(tr("admin.announce.send")) {
            val t = text.text.trim()
            if (t.isEmpty()) game.client.onToast(tr("admin.announce.empty"))
            else ConfirmDialog(game, tr("admin.announce"), tr("admin.announce.confirm", d.players.size, t)) { run("/announce $t") }.show(stage)
        }).row()
    }

    /** Sends one of the chat commands and shows its answer. */
    fun run(command: String, onDone: () -> Unit = {}) = game.client.command({ adminCommand(command) }) { r ->
        val v = r.valueOrNull ?: return@command
        game.client.onToast(v.text)
        accept(v.admin)
        onDone()
    }

    private companion object {
        const val NOTE_MAX = 40
        const val TEXT_MAX = 300

        /** The server allows no more in one gift. */
        const val GIFT_MAX = 100
    }
}

private fun lastSeen(p: AdminPlayerDto, now: Long) = if (p.lastActiveAt <= 0) tr("admin.never") else Fmt.age(now - p.lastActiveAt)

private fun playerState(p: AdminPlayerDto, now: Long): String? = when {
    p.bannedUntil > now -> tr("admin.banned")
    p.mutedUntil > now -> tr("admin.muted")
    p.role == Role.ADMIN -> tr("admin.isAdmin")
    else -> null
}

/** Message for a new player: everything needed for the registration. */
fun inviteText(server: String, code: String, apk: String?): String = tr("admin.shareText", server, code) + (apk?.let { "\n" + tr("admin.shareApp", it) } ?: "")

/** Everything an admin can do with one account. */
class AdminPlayerDialog(game: RuinbornGame, private val p: AdminPlayerDto, private val parent: AdminDialog) : GameDialog(game, p.name) {
    override val rebuildOnState = false
    private var ban = "7d"
    private var mute = "1d"

    override fun build() {
        val now = game.client.api.serverTime.now()
        pill(playerState(p, now))
        hint(tr("admin.playerInfo", p.hqLevel, Fmt.num(p.power), lastSeen(p, now)))
        hint(tr("admin.since", Fmt.date(p.createdAt)))
        val self = p.id == state.player?.playerId
        content.add(ui.button(tr("tile.profile"), "secondary") { ProfileDialog(game, p.id).show(stage) }).row()

        section(tr("admin.mute"))
        if (p.mutedUntil > now) {
            hint(tr("admin.mutedUntil", Fmt.dateTime(p.mutedUntil)))
            content.add(ui.button(tr("admin.unmute")) { run("/unmute ${p.name}") }).row()
        } else {
            content.add(ui.segments(listOf("1h" to tr("admin.oneHour"), "1d" to tr("admin.oneDay"), "7d" to tr("admin.nDays", 7)), mute) { mute = it }).row()
            content.add(ui.button(tr("admin.mute"), "secondary") { run("/mute ${p.name} $mute") }).row()
        }

        if (self.not()) {
            section(tr("admin.ban"))
            if (p.bannedUntil > now) {
                hint(tr("admin.bannedUntil", Fmt.dateTime(p.bannedUntil), p.banReason ?: tr("admin.noReason")))
                content.add(ui.button(tr("admin.unban")) { run("/unban ${p.name}") }).row()
            } else {
                content.add(ui.segments(listOf("1d" to tr("admin.oneDay"), "7d" to tr("admin.nDays", 7), "30d" to tr("admin.nDays", 30), "perm" to tr("admin.forever")), ban) { ban = it }).row()
                val reason = ui.field(tr("admin.reason"), max = REASON_MAX)
                content.add(reason).row()
                content.add(ui.button(tr("admin.ban"), "danger") {
                    val why = reason.text.trim()
                    ConfirmDialog(game, tr("admin.ban"), tr("admin.banConfirm", p.name), danger = true) { run("/ban ${p.name} $ban $why".trim()) }.show(stage)
                }).row()
            }
        }

        section(tr("admin.rename"))
        val name = ui.field(tr("admin.newName"), p.name)
        content.add(name).row()
        content.add(ui.button(tr("admin.rename"), "secondary") { run("/rename ${p.name} ${name.text.trim()}") }).row()

        section(tr("admin.password"))
        hint(tr("admin.password.text"))
        val password = ui.field(tr("settings.newPassword"))
        content.add(password).row()
        content.add(ui.button(tr("admin.password"), "secondary") {
            val pw = password.text
            // Commands are split at spaces, so a password with one would be cut off without a word.
            if (pw.isBlank() || pw.any { it.isWhitespace() }) game.client.onToast(tr("admin.password.spaces")) else run("/password ${p.name} $pw")
        }).row()
    }

    private fun run(command: String) = parent.run(command) { close() }

    private companion object {
        const val REASON_MAX = 100
    }
}
