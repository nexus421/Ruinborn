package bayern.kickner.ruinborn.server.log

import bayern.kickner.klogger.KLogger
import bayern.kickner.ruinborn.shared.Log

/** Sets up Klogger (console → journald) and connects the commonMain facade [Log] to it. */
object Logging {
    @Volatile
    private var configured = false

    /** Exposed formats every SQL statement while debug is on, even if nobody sees the output. */
    @Volatile
    var debugEnabled = true
        private set

    fun setup(level: String) {
        if (configured) return
        configured = true
        val min = runCatching { KLogger.Level.valueOf(level.uppercase()) }.getOrDefault(KLogger.Level.INFO)
        debugEnabled = min <= KLogger.Level.DEBUG
        KLogger.configure {
            logToConsole()
            minLevel = min
        }
        Log.sink = { l, tag, msg ->
            when (l) {
                Log.Level.DEBUG -> KLogger.debug(tag) { msg }
                Log.Level.INFO -> KLogger.info(tag) { msg }
                Log.Level.WARN -> KLogger.warn(tag) { msg }
                Log.Level.ERROR -> KLogger.error(tag) { msg }
            }
        }
    }
}
