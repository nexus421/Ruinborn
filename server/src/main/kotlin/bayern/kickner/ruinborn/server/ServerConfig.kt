package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.api.ProxyGuard
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalTime
import java.time.ZoneId

/** Server configuration from `config.json` (concept section 16). */
@Serializable
data class ServerConfig(
    val bindHost: String = "127.0.0.1",
    val port: Int = 8080,
    val publicUrl: String = "http://localhost:8080",
    /**
     * IP of the reverse proxy (E-30). Only it gets in, and only its `X-Forwarded-For` counts. `null` turns the
     * check off and is meant for local development only.
     */
    val proxy: String? = "127.0.0.1",
    val dbPath: String,
    val balancePath: String,
    val backupDir: String,
    val backupKeep: Int = 14,
    val apkPath: String,
    val inviteCode: String,
    val admins: List<String> = emptyList(),
    val maxPlayers: Int = 50,
    val gameSpeed: Double = 1.0,
    val timezone: String = "Europe/Berlin",
    val dailyResetTime: String = "04:00",
    val backupTime: String = "03:30",
    val cleanupTime: String = "03:45",
    val minClientVersion: Int = 1,
    /** Absent means the versionCode of this server build, see [effectiveLatestClientVersion] (E-31). */
    val latestClientVersion: Int? = null,
    val logLevel: String = "INFO",
    val devMode: Boolean = false,
    /**
     * Iterations of password hashing. Must not be changed after the first start, otherwise stored hashes
     * no longer match. Tests use a small value to keep run times short.
     */
    val passwordIterations: Int = 100_000,
    /** File with the server rules (E-43). Without it the built-in default text applies. */
    val rulesPath: String? = null,
) {
    val zone: ZoneId get() = ZoneId.of(timezone)
    val resetTime: LocalTime get() = LocalTime.parse(dailyResetTime)
    val apkUrl: String get() = publicUrl.trimEnd('/') + "/download/ruinborn.apk"

    /** Newest client version. Server and apps are always released together (E-31). */
    val effectiveLatestClientVersion: Int get() = latestClientVersion ?: ServerBuildInfo.VERSION_CODE

    /** Oldest client version that may connect: the config can only raise the built-in limit (E-74). */
    val effectiveMinClientVersion: Int get() = maxOf(minClientVersion, MIN_CLIENT_VERSION)

    /** Validates the configuration and returns all problems. */
    fun problems(): List<String> = buildList {
        if (port !in 1..65535) add("port ungültig")
        if (inviteCode.isBlank()) add("inviteCode darf nicht leer sein")
        if (maxPlayers <= 0) add("maxPlayers muss > 0 sein")
        if (gameSpeed <= 0.0) add("gameSpeed muss > 0 sein")
        if (backupKeep <= 0) add("backupKeep muss > 0 sein")
        if (passwordIterations <= 0) add("passwordIterations muss > 0 sein")
        if (minClientVersion > effectiveLatestClientVersion) add("minClientVersion darf nicht größer als latestClientVersion ($effectiveLatestClientVersion) sein")
        if (proxy != null && ProxyGuard.parseIp(proxy) == null) add("proxy muss eine IP-Adresse sein: $proxy")
        runCatching { ZoneId.of(timezone) }.onFailure { add("timezone ungültig: $timezone") }
        listOf("dailyResetTime" to dailyResetTime, "backupTime" to backupTime, "cleanupTime" to cleanupTime).forEach { (k, v) ->
            runCatching { LocalTime.parse(v) }.onFailure { add("$k ungültig: $v") }
        }
        if (logLevel.uppercase() !in setOf("DEBUG", "INFO", "WARN", "ERROR")) add("logLevel ungültig: $logLevel")
    }

    fun isAdmin(username: String): Boolean = admins.any { it.equals(username, ignoreCase = true) }

    companion object {
        /** Version 0.5.0 (versionCode 500): older apps can neither read the boss nor the balance values of the zombies (E-122, E-124). */
        const val MIN_CLIENT_VERSION = 500

        /** Older apps show the update dialog on the login screen only. Stays at this value for good. */
        const val FIRST_WITH_UPDATE_DIALOG_EVERYWHERE = 200

        private val json = Json { ignoreUnknownKeys = false; prettyPrint = true }

        fun load(file: File): ServerConfig = json.decodeFromString(serializer(), file.readText())
        fun encode(c: ServerConfig): String = json.encodeToString(serializer(), c)
    }
}
