package bayern.kickner.ruinborn.server

import bayern.kickner.klogger.KLogger
import bayern.kickner.ruinborn.server.api.ProxyGuard
import bayern.kickner.ruinborn.server.api.RateLimiter
import bayern.kickner.ruinborn.server.api.WsHub
import bayern.kickner.ruinborn.server.api.apiRoutes
import bayern.kickner.ruinborn.server.db.Db
import bayern.kickner.ruinborn.server.db.Migrations
import bayern.kickner.ruinborn.server.engine.Clock
import bayern.kickner.ruinborn.server.engine.Engine
import bayern.kickner.ruinborn.server.engine.Game
import bayern.kickner.ruinborn.server.engine.PasswordHasher
import bayern.kickner.ruinborn.server.engine.SiegeReferee
import bayern.kickner.ruinborn.server.jobs.Backup
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.Headers
import bayern.kickner.ruinborn.shared.balance.Balance
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.ErrorDto
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.siege.replay
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.PayloadTooLargeException
import io.ktor.server.plugins.bodylimit.RequestBodyLimit
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.path
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.websocket.WebSockets
import io.ktor.websocket.ChannelOverflow
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.SerializationException
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.random.Random
import kotlin.random.asKotlinRandom
import kotlin.time.Duration.Companion.seconds

/**
 * Assembles the server: database, migrations, engine, WebSocket hub and Ktor module. Used by [main]
 * and by the tests (with a controllable clock and fixed randomness).
 */
class App(
    val config: ServerConfig,
    val balance: Balance,
    val clock: Clock = Clock.SYSTEM,
    /** Seeds and days nobody may know beforehand come out of it, so it must not be possible to compute the next number from the ones before. */
    random: Random = SecureRandom().asKotlinRandom(),
) {
    val db = Db(config.dbPath)
    val game = Game(config, balance, db, clock, random)
    val engine = Engine(game)
    val hub = WsHub()
    val hasher = PasswordHasher(config.passwordIterations)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val backup = Backup(this)

    /** Replays runs of the minigame. Tests put a slower one in its place. */
    var referee = SiegeReferee(scope, clock) { config, moves, until -> replay(balance.siege, config, moves, until) }
        internal set

    /** 20 requests per second per token, 5 login attempts per minute per IP. */
    val tokenLimiter = RateLimiter(20, 1_000, clock::now)
    val loginLimiter = RateLimiter(5, 60_000, clock::now)

    /** Wrong passwords per name, from wherever they come (E-88). One address alone does not get this far, so it cannot lock anybody out. */
    val guessLimiter = RateLimiter(20, 60_000, clock::now)

    /** Registrations are limited per IP so the invite code cannot be brute-forced. */
    val registerLimiter = RateLimiter(10, 60_000, clock::now)

    val balanceJson: String = BalanceCodec.encode(balance)

    /** Server rules shown at registration and in the app (E-43). */
    val rulesText: String = ServerRules.load(config.rulesPath)
    val balanceEtag: String = "\"" + MessageDigest.getInstance("SHA-256").digest(balanceJson.toByteArray()).joinToString("") { "%02x".format(it) }.take(32) + "\""

    fun start() {
        db.enableWal()
        val version = Migrations.migrate(db)
        KLogger.info("App") { "Datenbank ${config.dbPath} auf Schemaversion $version" }
        game.notifier = hub
        game.backupTrigger = { backup.runAsync(it) }
        engine.start()
    }

    suspend fun stop() {
        engine.stop()
        scope.cancel()
    }

    fun module(app: Application) = with(app) {
        install(ContentNegotiation) { json(ApiJson) }
        install(WebSockets) {
            pingPeriod = 30.seconds
            timeout = 60.seconds
            // The client sends nothing. Ktor reserves the announced size at once, even for somebody without a login (E-87).
            maxFrameSize = MAX_FRAME_BYTES
            // Without a limit Ktor would collect everything for a client that takes nothing. This way WsHub notices it.
            channels { outgoing = bounded(8, ChannelOverflow.SUSPEND) }
        }
        install(RequestBodyLimit) { bodyLimit { MAX_BODY_BYTES } }
        install(StatusPages) {
            exception<PayloadTooLargeException> { call, _ -> call.respondTooLarge() }
            exception<BadRequestException> { call, e ->
                // Depending on the timing, Ktor wraps the refusal of a body that is too large.
                if (generateSequence<Throwable>(e) { it.cause }.any { it is PayloadTooLargeException }) call.respondTooLarge()
                else call.respondError(HttpStatusCode.BadRequest, ErrorCode.VALIDATION, "Ungültige Anfrage.")
            }
            exception<SerializationException> { call, _ -> call.respondError(HttpStatusCode.BadRequest, ErrorCode.VALIDATION, "Ungültige Anfrage.") }
            exception<Throwable> { call, e ->
                // A stopping server cancels the open connections. Nobody is left to answer, and it is not an error.
                call.ensureActive()
                KLogger.error("Http") { "Unerwarteter Fehler: ${e.stackTraceToString()}" }
                call.respondError(HttpStatusCode.InternalServerError, ErrorCode.INTERNAL, "Interner Fehler.")
            }
        }
        install(ProxyGuardPlugin(this@App))
        install(ServerTimeAndVersionPlugin(this@App))
        apiRoutes(this@App)
    }

    private suspend fun ApplicationCall.respondTooLarge() = respondError(HttpStatusCode.PayloadTooLarge, ErrorCode.VALIDATION, "Die Anfrage ist zu groß.")

    private companion object {
        /** Far above the largest request of the app, a march with all kinds of troops. */
        const val MAX_BODY_BYTES = 64 * 1024L
        const val MAX_FRAME_BYTES = 4 * 1024L
    }
}

suspend fun io.ktor.server.application.ApplicationCall.respondError(status: HttpStatusCode, code: ErrorCode, message: String) {
    respondText(ApiJson.encodeToString(ErrorDto.serializer(), ErrorDto(code, message)), ContentType.Application.Json, status)
}

/** Answers 403 to everyone but the reverse proxy (E-30). Installed before all other handling. */
private fun ProxyGuardPlugin(app: App) = createApplicationPlugin("ProxyGuard") {
    onCall { call ->
        if (ProxyGuard.allowed(call.request.local.remoteAddress, call.request.path(), app.config.proxy).not()) {
            call.respondError(HttpStatusCode.Forbidden, ErrorCode.FORBIDDEN, "Zugriff nur über den Proxy.")
        }
    }
}

/**
 * Every response carries `X-Server-Time`. Outdated clients receive 426 (concept section 15, versioning).
 *
 * Apps before 0.2.0 only show their update dialog on the login screen. With a stored session they would stay on an
 * empty base forever, so their state request gets 401, which takes them there (E-74).
 */
private fun ServerTimeAndVersionPlugin(app: App) = createApplicationPlugin("ServerTimeAndVersion") {
    onCall { call ->
        call.response.header(Headers.SERVER_TIME, app.clock.now().toString())
        val path = call.request.local.uri
        val exempt = path.startsWith("/api/health") || path.startsWith("/api/version") || path.startsWith("/api/rules") || path.startsWith("/download")
        val version = call.request.headers[Headers.CLIENT_VERSION]?.toIntOrNull()
        if (exempt.not() && version != null && version < app.config.effectiveMinClientVersion) {
            val toLogin = version < ServerConfig.FIRST_WITH_UPDATE_DIALOG_EVERYWHERE && path.startsWith("/api/state")
            call.respondError(if (toLogin) HttpStatusCode.Unauthorized else HttpStatusCode.UpgradeRequired, ErrorCode.CLIENT_OUTDATED, "Bitte aktualisiere die App.")
        }
    }
}
