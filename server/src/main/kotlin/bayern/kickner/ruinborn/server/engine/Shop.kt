package bayern.kickner.ruinborn.server.engine

import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.db.ShopPurchaseT
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.ItemId
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert
import java.time.Instant
import java.time.temporal.IsoFields

/*
 * Shop for badges (concept section 10, E-40) and the admin gift to everyone (E-41).
 */

/** ISO week in the server time zone, e.g. `2026-W48`. A week runs from Monday 00:00 to Sunday 24:00. */
fun Ctx.weekKey(at: Long = now): String {
    val d = Instant.ofEpochMilli(at).atZone(config.zone).toLocalDate()
    return "%d-W%02d".format(d.get(IsoFields.WEEK_BASED_YEAR), d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))
}

/** Items bought this week. */
fun Ctx.shopBought(pid: Long): Map<ItemId, Int> =
    ShopPurchaseT.selectAll().where { (ShopPurchaseT.playerId eq pid) and (ShopPurchaseT.week eq weekKey()) }
        .associate { it[ShopPurchaseT.item] to it[ShopPurchaseT.count] }

/** Buys [count] of [item] for badges, within the weekly limit of the offer. */
fun Ctx.buy(pid: Long, item: ItemId, count: Int): Res<Unit> {
    val offer = balance.shop.firstOrNull { it.item == item } ?: return fail(ErrorCode.VALIDATION, "Das gibt es im Shop nicht.")
    ensure(count in 1..MAX_COUNT, ErrorCode.VALIDATION) { "Anzahl 1 bis $MAX_COUNT." }?.let { return it }
    val bought = shopBought(pid)[item] ?: 0
    offer.weeklyLimit?.let { limit ->
        ensure(bought + count <= limit, ErrorCode.VALIDATION) { "Davon kannst du diese Woche nur $limit kaufen." }?.let { return it }
    }
    val price = offer.price * count
    val badges = player(pid).badges
    ensure(badges >= price, ErrorCode.NOT_ENOUGH_RESOURCES) { "Nicht genug Ehrenabzeichen ($price nötig)." }?.let { return it }
    PlayerT.update({ PlayerT.id eq pid }) { it[PlayerT.badges] = badges - price }
    ShopPurchaseT.upsert {
        it[playerId] = pid
        it[ShopPurchaseT.item] = item
        it[week] = weekKey()
        it[ShopPurchaseT.count] = bought + count
    }
    addItem(pid, item, count)
    dirty(pid)
    return OK
}

/** Gives every account the same items with a report (E-41). Never to single players. */
fun Ctx.giftToAll(item: ItemId, count: Int, text: String?): Int {
    val ids = allPlayerIds()
    val message = text?.takeIf { it.isNotBlank() } ?: "Ein Geschenk an alle Spieler."
    ids.forEach { pid ->
        addItem(pid, item, count)
        addReport(pid, SystemReport("Geschenk für alle", "$message\n$count × $item liegen in deinem Inventar."), "Geschenk für alle")
        dirty(pid)
    }
    return ids.size
}

const val MAX_COUNT = 100
