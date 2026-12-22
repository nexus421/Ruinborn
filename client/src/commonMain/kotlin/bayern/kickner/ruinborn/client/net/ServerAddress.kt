package bayern.kickner.ruinborn.client.net

/** Server address typed on the login screen (concept section 12, E-29). */
sealed interface ServerAddress {
    /** Normalized address: lower-case scheme and host, no trailing `/`. */
    data class Ok(val url: String) : ServerAddress

    enum class Error : ServerAddress { EMPTY, NOT_HTTPS, INVALID }
}

/** Hosts that may use plain `http://` for local testing (desktop, emulator). */
private val LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")
private val HOST = Regex("""^[a-z0-9]([a-z0-9.-]*[a-z0-9])?$""")

/**
 * Parses what the player typed. Without a scheme `https://` is assumed. Only `https` is accepted, plain `http`
 * only for [LOCAL_HOSTS]. User info, spaces and invalid ports are rejected.
 */
fun parseServerAddress(input: String): ServerAddress {
    val text = input.trim()
    if (text.isEmpty()) return ServerAddress.Error.EMPTY
    if (text.any { it.isWhitespace() }) return ServerAddress.Error.INVALID
    val schemeEnd = text.indexOf("://")
    val scheme = if (schemeEnd >= 0) text.substring(0, schemeEnd).lowercase() else "https"
    if (scheme != "https" && scheme != "http") return ServerAddress.Error.INVALID
    val rest = if (schemeEnd >= 0) text.substring(schemeEnd + 3) else text
    val authority = rest.substringBefore('/')
    val path = rest.substring(authority.length).trimEnd('/')
    if (authority.isEmpty() || '@' in authority) return ServerAddress.Error.INVALID
    val host = authority.substringBefore(':').lowercase()
    val port = if (':' in authority) authority.substringAfter(':') else null
    if (HOST.matches(host).not()) return ServerAddress.Error.INVALID
    if (port != null && (port.toIntOrNull() ?: 0) !in 1..65535) return ServerAddress.Error.INVALID
    if (scheme == "http" && host !in LOCAL_HOSTS) return ServerAddress.Error.NOT_HTTPS
    return ServerAddress.Ok("$scheme://$host" + (port?.let { ":$it" } ?: "") + path)
}
