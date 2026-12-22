package bayern.kickner.ruinborn.server

import java.io.File

/** Server rules (concept section 11, E-43): the file from `rulesPath`, otherwise the built-in German default. */
object ServerRules {
    private val default: String by lazy {
        ServerRules::class.java.getResourceAsStream("/rules-default.txt")?.use { it.readBytes().decodeToString() }?.trim()
            ?: error("rules-default.txt fehlt")
    }

    fun load(path: String?): String =
        path?.let { File(it) }?.takeIf { it.isFile }?.let { f -> runCatching { f.readText().trim() }.getOrNull() }?.takeIf { it.isNotBlank() }
            ?: default
}
