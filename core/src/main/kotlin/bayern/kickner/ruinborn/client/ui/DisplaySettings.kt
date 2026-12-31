package bayern.kickner.ruinborn.client.ui

import bayern.kickner.ruinborn.client.KeyValueStore

enum class LightMode { AUTO, DAY, NIGHT }

/** What stands at the buildings of the base. */
enum class LevelBadges { NUMBER, NAME, OFF }

/** Chat and reports share a button (E-159). */
enum class MessageTab { CHAT, REPORTS }

/** Display settings of this device, kept in the preferences (concept section 12). */
class DisplaySettings(private val store: KeyValueStore) {
    var light: LightMode = read("light", LightMode.AUTO)
        set(v) {
            field = v
            store.put("light", v.name)
        }
    var badges: LevelBadges = read("badges", LevelBadges.NUMBER)
        set(v) {
            field = v
            store.put("badges", v.name)
        }

    /** What was open last behind the button for messages. */
    var messages: MessageTab = read("messages", MessageTab.CHAT)
        set(v) {
            field = v
            store.put("messages", v.name)
        }

    /** At most 30 frames per second and no movement in the landscape. */
    var saver: Boolean = store.get("saver") == "true"
        set(v) {
            field = v
            store.put("saver", v.toString())
        }

    /** Stains and the fallen stay on the ground for a while after a fight. */
    var dead: Boolean = store.get("dead") != "false"
        set(v) {
            field = v
            store.put("dead", v.toString())
        }

    /** The help of the minigame opens by itself before the very first run. */
    var siegeHelpSeen: Boolean = store.get("siegeHelp") == "true"
        set(v) {
            field = v
            store.put("siegeHelp", v.toString())
        }

    /** A message when troops come home while the app is closed (E-172). */
    var homeMessages: Boolean = store.get("homeMessages") == "true"
        set(v) {
            field = v
            store.put("homeMessages", v.toString())
        }

    /** 0 = day, 1 = night, at [hour] of the day on this device. */
    fun night(hour: Float): Float = when (light) {
        LightMode.DAY -> 0f
        LightMode.NIGHT -> 1f
        LightMode.AUTO -> nightAt(hour)
    }

    /** An unknown value, e.g. from a newer version, counts as the default. */
    private inline fun <reified E : Enum<E>> read(key: String, default: E): E = enumValues<E>().firstOrNull { it.name == store.get(key) } ?: default

    companion object {
        const val NIGHT_FROM = 20f
        const val NIGHT_UNTIL = 8f

        /** Dusk before and dawn after the night, in hours. The night itself is never shortened (E-83). */
        const val TRANSITION = 0.5f

        fun nightAt(hour: Float): Float = when {
            hour >= NIGHT_FROM || hour < NIGHT_UNTIL -> 1f
            hour >= NIGHT_FROM - TRANSITION -> (hour - NIGHT_FROM + TRANSITION) / TRANSITION
            hour < NIGHT_UNTIL + TRANSITION -> (NIGHT_UNTIL + TRANSITION - hour) / TRANSITION
            else -> 0f
        }
    }
}
