package bayern.kickner.ruinborn.client.dialog

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.dto.ShopBuyRequest
import com.badlogic.gdx.scenes.scene2d.ui.Table

/** Shop for badges (concept section 10, E-40). Shields have a weekly limit, everything else only a price. */
class ShopDialog(game: RuinbornGame) : GameDialog(game, tr("shop.title")) {
    override fun build() {
        val p = state.player ?: return
        val rules = state.rules ?: return
        content.add(ui.label(tr("shop.badges", Fmt.num(p.badges)), "bold")).row()
        hint(tr("shop.hint"))
        rules.balance.shop.forEach { o ->
            val left = o.weeklyLimit?.let { it - (p.shopBought[o.item] ?: 0) }
            val r = ui.row()
            val info = Table()
            info.add(ui.label(o.item.label(), "bold", wrap = true)).growX().left().row()
            val price = tr("shop.price", Fmt.num(o.price)) + (left?.let { " · " + tr("shop.weekLeft", it) } ?: "")
            info.add(ui.label(price, "small", wrap = true)).growX().left()
            r.add(info).growX()
            val canBuy = p.badges >= o.price && (left == null || left > 0)
            r.add(ui.button(tr("shop.buy"), enabled = canBuy) { game.client.command({ buy(ShopBuyRequest(o.item, 1)) }) }).width(160f).height(62f)
            content.add(r).row()
        }
    }
}

/** Server rules (E-43). [preloaded] is used by the login screen, otherwise the rules are loaded from the server. */
class RulesDialog(game: RuinbornGame, private val preloaded: String? = null) : GameDialog(game, tr("rules.title")) {
    override val rebuildOnState = false
    private var text: String? = preloaded

    override fun build() {
        val t = text
        if (t == null) {
            game.client.load({ rules() }) { r -> text = r.valueOrNull?.text ?: tr("rules.unavailable"); refresh() }
            hint(tr("common.loading"))
            return
        }
        content.add(ui.label(t, "small", wrap = true)).growX().left().row()
    }
}
