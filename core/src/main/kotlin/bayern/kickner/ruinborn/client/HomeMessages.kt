package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.state.GameState
import bayern.kickner.ruinborn.client.state.homecomings
import bayern.kickner.ruinborn.client.ui.tr

/** A message the phone shows on its own, [inMs] from now. */
data class HomeMessage(val inMs: Long, val title: String, val text: String)

/** Messages of the system while the app is closed (E-172). Only Android has them. */
interface HomeMessages {
    /** Whether the player allows messages and alarms at an exact time. He can change his mind in the settings of the system at any time. */
    val allowed: Boolean

    /** Asks the player for what is missing. [done] tells whether everything is allowed now, on the thread of the game. */
    fun ask(done: (Boolean) -> Unit)

    /** Replaces everything that was planned. */
    fun set(messages: List<HomeMessage>)

    /** Nothing is planned any more, and nothing is shown. */
    fun clear()
}

/** What the phone has to say about marches that come home while nobody looks. */
fun homeMessages(s: GameState, now: Long): List<HomeMessage> {
    val player = s.player ?: return emptyList()
    val rules = s.rules ?: return emptyList()
    return homecomings(player, s.map, rules, now).map { h ->
        val who = listOfNotNull(
            when (h.marches) {
                0 -> null
                1 -> tr("home.march")
                else -> tr("home.marches", h.marches)
            },
            tr("home.scout").takeIf { h.scouts > 0 },
        )
        val one = h.marches + h.scouts == 1
        HomeMessage(h.at - now, tr("home.title"), tr(if (one) "home.one" else "home.more", who.joinToString(" ${tr("home.and")} ")).replaceFirstChar { it.uppercase() })
    }
}
