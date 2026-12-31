package bayern.kickner.ruinborn.client.net

import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.Headers
import bayern.kickner.ruinborn.shared.balance.Balance
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.dto.AdminCommandRequest
import bayern.kickner.ruinborn.shared.dto.AdminCommandResponse
import bayern.kickner.ruinborn.shared.dto.AdminDto
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.AllianceDetailDto
import bayern.kickner.ruinborn.shared.dto.AllianceRequestDto
import bayern.kickner.ruinborn.shared.dto.AllianceSettingsRequest
import bayern.kickner.ruinborn.shared.dto.AllianceSummaryDto
import bayern.kickner.ruinborn.shared.dto.BuildRequest
import bayern.kickner.ruinborn.shared.dto.ChatMessageDto
import bayern.kickner.ruinborn.shared.dto.ChatPostRequest
import bayern.kickner.ruinborn.shared.dto.ChatPostResponse
import bayern.kickner.ruinborn.shared.dto.CosmeticEquipRequest
import bayern.kickner.ruinborn.shared.dto.DeleteAccountRequest
import bayern.kickner.ruinborn.shared.dto.DemolishRequest
import bayern.kickner.ruinborn.shared.dto.DonateRequest
import bayern.kickner.ruinborn.shared.dto.ErrorDto
import bayern.kickner.ruinborn.shared.dto.GiftDto
import bayern.kickner.ruinborn.shared.dto.HealRequest
import bayern.kickner.ruinborn.shared.dto.HelpRequestDto
import bayern.kickner.ruinborn.shared.dto.InviteCreateRequest
import bayern.kickner.ruinborn.shared.dto.ItemUseRequest
import bayern.kickner.ruinborn.shared.dto.LoginRequest
import bayern.kickner.ruinborn.shared.dto.MapSnapshot
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.OkResponse
import bayern.kickner.ruinborn.shared.dto.OpenChestsRequest
import bayern.kickner.ruinborn.shared.dto.OutpostsDto
import bayern.kickner.ruinborn.shared.dto.PasswordChangeRequest
import bayern.kickner.ruinborn.shared.dto.PlayerProfileDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.RallyDto
import bayern.kickner.ruinborn.shared.dto.RallyJoinRequest
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.RankingDto
import bayern.kickner.ruinborn.shared.dto.RegisterRequest
import bayern.kickner.ruinborn.shared.dto.ReportDto
import bayern.kickner.ruinborn.shared.dto.ResearchRequest
import bayern.kickner.ruinborn.shared.dto.RulesDto
import bayern.kickner.ruinborn.shared.dto.ServerCodeRequest
import bayern.kickner.ruinborn.shared.dto.ShopBuyRequest
import bayern.kickner.ruinborn.shared.dto.SiegeReportRequest
import bayern.kickner.ruinborn.shared.dto.SiegeResultDto
import bayern.kickner.ruinborn.shared.dto.SiegeRunDto
import bayern.kickner.ruinborn.shared.dto.SiegeStartRequest
import bayern.kickner.ruinborn.shared.dto.SpeedupRequest
import bayern.kickner.ruinborn.shared.dto.TokenResponse
import bayern.kickner.ruinborn.shared.dto.TrainRequest
import bayern.kickner.ruinborn.shared.dto.UpgradeRequest
import bayern.kickner.ruinborn.shared.dto.VersionInfo
import bayern.kickner.ruinborn.shared.model.AchievementId
import bayern.kickner.ruinborn.shared.model.DailyTask
import bayern.kickner.ruinborn.shared.model.ErrorCode
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer

/** Result of an API call. [Fail.code] is `null` and [Fail.status] 0 for network errors. */
sealed class ApiResult<out T> {
    data class Ok<out T>(val value: T) : ApiResult<T>()
    data class Fail(val code: ErrorCode?, val message: String, val status: Int = 0) : ApiResult<Nothing>()

    val valueOrNull: T? get() = (this as? Ok)?.value

    /** There was no answer, or the server asks to wait: the same request can work a moment later. */
    val worthRetrying: Boolean get() = this is Fail && (status == 0 || status == 429)
}

/** Responses the app reacts to (concept section 12, error handling). */
interface ApiListener {
    /** 401: back to login. */
    fun onUnauthorized() {}

    /** 426: blocking update dialog. */
    fun onOutdated() {}

    /** Network error (timeout, no connection). */
    fun onNetworkError(message: String) {}
}

const val NETWORK_ERROR_TEXT = "Keine Verbindung zum Server."

/** Pause before the second attempt, for example until the phone has changed from Wi-Fi to mobile. */
private const val RETRY_PAUSE_MS = 500L

/** Answers of a reverse proxy that cannot reach the server. */
private val PROXY_ERRORS = 502..504
private const val CHAT = "POST /api/chat"

/**
 * HTTP access to all endpoints (concept section 15). Every response updates the server time offset.
 * Write commands carry an `X-Request-Id`. If no complete answer arrives, the request is retried once with the same ID, and the server
 * does not execute the command twice (E-76).
 *
 * The HTTP engine is passed in by the app (CIO on desktop, OkHttp on Android).
 */
class ApiClient(
    engine: HttpClientEngine,
    var baseUrl: String,
    private val versionCode: Int,
    var listener: ApiListener = object : ApiListener {},
    val timeoutMs: Long = 10_000,
    pingMs: Long = 30_000,
    private val clock: () -> Long,
) {
    val http = HttpClient(engine) {
        expectSuccess = false
        install(HttpTimeout) {
            requestTimeoutMillis = timeoutMs
            connectTimeoutMillis = timeoutMs
        }
        install(ContentNegotiation) { json(ApiJson) }
        install(WebSockets) { pingIntervalMillis = pingMs }
    }

    @kotlin.concurrent.Volatile
    var token: String? = null

    val serverTime = ServerTime(clock)
    private val random = Random.Default
    private val unanswered = Unanswered()

    fun newRequestId(): String = buildString { repeat(32) { append("0123456789abcdef"[random.nextInt(16)]) } }

    private fun HttpRequestBuilder.common(requestId: String?) {
        header(Headers.CLIENT_VERSION, versionCode.toString())
        token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
        requestId?.let { header(Headers.REQUEST_ID, it) }
    }

    private suspend fun <T> call(
        method: HttpMethod,
        path: String,
        ser: KSerializer<T>?,
        body: Any? = null,
        idempotent: Boolean = method != HttpMethod.Get,
        extra: HttpRequestBuilder.() -> Unit = {},
    ): ApiResult<T> {
        val key = "${method.value} $path $body"
        val requestId = if (idempotent) unanswered.idFor(key, ::newRequestId) else null
        // Repeat only when it is safe: reads or commands with X-Request-Id (not login/registration).
        val attempts = if (method == HttpMethod.Get || requestId != null) 2 else 1
        for (attempt in 1..attempts) {
            if (attempt > 1) delay(RETRY_PAUSE_MS)
            val (response, text) = send {
                url(baseUrl.trimEnd('/') + path)
                this.method = method
                common(requestId)
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
                extra()
            } ?: continue
            if (requestId != null) unanswered.answered(key)
            response.headers[Headers.SERVER_TIME]?.toLongOrNull()?.let { serverTime.update(it) }
            val status = response.status.value
            if (status in 200..299) {
                if (ser == null) @Suppress("UNCHECKED_CAST") return ApiResult.Ok(text as T)
                return runCatching { ApiResult.Ok(ApiJson.decodeFromString(ser, text)) }
                    .getOrElse { ApiResult.Fail(ErrorCode.INTERNAL, "Unerwartete Antwort vom Server.", status) }
            }
            if (status == 304) return ApiResult.Fail(null, "", 304)
            val err = runCatching { ApiJson.decodeFromString(ErrorDto.serializer(), text) }.getOrNull()
            when (status) {
                401 -> listener.onUnauthorized()
                426 -> listener.onOutdated()
            }
            return ApiResult.Fail(err?.code ?: ErrorCode.INTERNAL, err?.message?.ifBlank { null } ?: "Serverfehler ($status).", status)
        }
        if (requestId != null) unanswered.keep(key, requestId)
        return noAnswer()
    }

    /**
     * Sends one request and reads the whole answer, `null` without one. Half an answer counts as none, and so does the error page of the
     * reverse proxy while the server restarts.
     */
    private suspend fun send(build: HttpRequestBuilder.() -> Unit): Pair<HttpResponse, String>? = try {
        val response = http.request(build)
        (response to response.bodyAsText()).takeUnless { response.status.value in PROXY_ERRORS }
    } catch (e: CancellationException) {
        // A timeout inside Ktor may also come as a cancellation. Only a real one ends the caller.
        currentCoroutineContext().ensureActive()
        null
    } catch (_: Throwable) {
        null
    }

    private fun noAnswer(): ApiResult.Fail {
        listener.onNetworkError(NETWORK_ERROR_TEXT)
        return ApiResult.Fail(null, NETWORK_ERROR_TEXT)
    }

    private suspend fun <T> get(path: String, ser: KSerializer<T>) = call(HttpMethod.Get, path, ser)
    private suspend fun <T> post(path: String, ser: KSerializer<T>, body: Any? = null) = call(HttpMethod.Post, path, ser, body)
    private suspend fun state(path: String, body: Any? = null) = post(path, PlayerState.serializer(), body)

    // ---------------------------------------------------------------- Without login
    suspend fun version() = get("/api/version", VersionInfo.serializer())
    suspend fun rules() = get("/api/rules", RulesDto.serializer())
    suspend fun health() = call(HttpMethod.Get, "/api/health", null as KSerializer<String>?)
    suspend fun register(r: RegisterRequest) = call(HttpMethod.Post, "/api/auth/register", TokenResponse.serializer(), r, idempotent = false)
    suspend fun login(r: LoginRequest) = call(HttpMethod.Post, "/api/auth/login", TokenResponse.serializer(), r, idempotent = false)

    // ---------------------------------------------------------------- Account and state
    suspend fun logout() = post("/api/auth/logout", OkResponse.serializer())
    suspend fun deleteAccount(r: DeleteAccountRequest) = post("/api/auth/delete", OkResponse.serializer(), r)
    suspend fun changePassword(r: PasswordChangeRequest) = post("/api/auth/password", OkResponse.serializer(), r)

    /** Balance with ETag: `Ok(null)` if unchanged, otherwise the balance and the new ETag. */
    suspend fun balance(etag: String?): ApiResult<Pair<Balance, String?>?> {
        val (response, text) = send {
            url(baseUrl.trimEnd('/') + "/api/balance")
            method = HttpMethod.Get
            common(null)
            etag?.let { header(HttpHeaders.IfNoneMatch, it) }
        } ?: return noAnswer()
        response.headers[Headers.SERVER_TIME]?.toLongOrNull()?.let { serverTime.update(it) }
        return when (val status = response.status.value) {
            304 -> ApiResult.Ok(null)
            200 -> runCatching { ApiResult.Ok(BalanceCodec.decodeLenient(text) to response.headers[HttpHeaders.ETag]) }
                .getOrElse { ApiResult.Fail(ErrorCode.INTERNAL, "Balance-Daten unlesbar.", status) }
            else -> {
                if (status == 401) listener.onUnauthorized()
                if (status == 426) listener.onOutdated()
                ApiResult.Fail(ErrorCode.INTERNAL, "Balance-Daten nicht verfügbar ($status).", status)
            }
        }
    }

    suspend fun state() = showing({ it.startsWith(CHAT).not() }) { get("/api/state", PlayerState.serializer()) }

    /** The answer of [load] shows the player what became of the [Unanswered] commands that [which] selects. */
    private suspend fun <T> showing(which: (String) -> Boolean, load: suspend () -> ApiResult<T>): ApiResult<T> {
        val before = unanswered.open().filter(which).toSet()
        return load().also { if (it is ApiResult.Ok) unanswered.seen(before) }
    }

    suspend fun build(r: BuildRequest) = state("/api/build", r)
    suspend fun demolish(r: DemolishRequest) = state("/api/demolish", r)
    suspend fun research(r: ResearchRequest) = state("/api/research", r)
    suspend fun train(r: TrainRequest) = state("/api/train", r)
    suspend fun upgrade(r: UpgradeRequest) = state("/api/upgrade", r)
    suspend fun heal(r: HealRequest) = state("/api/heal", r)
    suspend fun speedup(timerId: Long, r: SpeedupRequest) = state("/api/timers/$timerId/speedup", r)
    suspend fun cancelTimer(timerId: Long) = state("/api/timers/$timerId/cancel")
    suspend fun requestHelp(timerId: Long) = state("/api/timers/$timerId/help")
    suspend fun openChests(r: OpenChestsRequest) = state("/api/items/open-chests", r)
    suspend fun hqGiftsSeen() = state("/api/hq-gift/seen")
    suspend fun useItem(r: ItemUseRequest) = state("/api/items/use", r)

    // ---------------------------------------------------------------- Map
    suspend fun map() = get("/api/map", MapSnapshot.serializer())
    suspend fun march(r: MarchRequest) = state("/api/marches", r)
    suspend fun recall(marchId: Long) = state("/api/marches/$marchId/recall")
    suspend fun emergencyRecall() = state("/api/marches/emergency-recall")
    suspend fun sendHome(marchId: Long) = state("/api/marches/$marchId/send-home")
    suspend fun outposts() = get("/api/outposts", OutpostsDto.serializer())
    suspend fun giveUpOutpost(site: Int) = state("/api/outposts/$site/give-up")
    suspend fun sendGarrisonHome(marchId: Long) = state("/api/outposts/garrison/$marchId/send-home")
    suspend fun rally(r: RallyRequest) = state("/api/rallies", r)
    suspend fun joinRally(rallyId: Long, r: RallyJoinRequest) = state("/api/rallies/$rallyId/join", r)
    suspend fun cancelRally(rallyId: Long) = state("/api/rallies/$rallyId/cancel")

    // ---------------------------------------------------------------- Alliance
    suspend fun alliances(query: String) = get("/api/alliances?query=" + encode(query), ListSerializer(AllianceSummaryDto.serializer()))
    suspend fun alliance(id: Long) = get("/api/alliances/$id", AllianceDetailDto.serializer())
    suspend fun createAlliance(r: AllianceCreateRequest) = state("/api/alliances", r)
    suspend fun joinAlliance(id: Long) = state("/api/alliances/$id/join")
    suspend fun leaveAlliance() = state("/api/alliance/leave")
    suspend fun allianceSettings(r: AllianceSettingsRequest) = state("/api/alliance/settings", r)
    suspend fun allianceRequests() = get("/api/alliance/requests", ListSerializer(AllianceRequestDto.serializer()))
    suspend fun answerRequest(playerId: Long, accept: Boolean) = state("/api/alliance/requests/$playerId/${if (accept) "accept" else "reject"}")
    suspend fun manageMember(playerId: Long, action: String) = state("/api/alliance/members/$playerId/$action")
    suspend fun disband() = state("/api/alliance/disband")
    suspend fun helpList() = get("/api/alliance/help", ListSerializer(HelpRequestDto.serializer()))
    suspend fun helpAll() = state("/api/alliance/help-all")
    suspend fun donate(r: DonateRequest) = state("/api/alliance/donate", r)
    suspend fun buy(r: ShopBuyRequest) = state("/api/shop/buy", r)
    suspend fun rallies() = get("/api/alliance/rallies", ListSerializer(RallyDto.serializer()))
    suspend fun gifts() = get("/api/alliance/gifts", ListSerializer(GiftDto.serializer()))
    suspend fun claimGift(id: Long) = state("/api/alliance/gifts/$id/claim")

    // ---------------------------------------------------------------- Chat
    suspend fun chat(channel: String, before: Long? = null) =
        showing({ it.startsWith("$CHAT/$channel ") }) { get("/api/chat/$channel?limit=50" + (before?.let { "&before=$it" } ?: ""), ListSerializer(ChatMessageDto.serializer())) }
    suspend fun postChat(channel: String, text: String) = post("/api/chat/$channel", ChatPostResponse.serializer(), ChatPostRequest(text))
    suspend fun reportMessage(id: Long) = post("/api/chat/messages/$id/report", OkResponse.serializer())
    suspend fun deleteMessage(id: Long) = call(HttpMethod.Delete, "/api/chat/messages/$id", OkResponse.serializer())

    // ---------------------------------------------------------------- Reports, tasks, rankings, profile
    suspend fun reports(before: Long? = null) = get("/api/reports?limit=50" + (before?.let { "&before=$it" } ?: ""), ListSerializer(ReportDto.serializer()))
    suspend fun report(id: Long) = get("/api/reports/$id", ReportDto.serializer())
    suspend fun deleteReport(id: Long) = call(HttpMethod.Delete, "/api/reports/$id", OkResponse.serializer())
    suspend fun readAllReports() = post("/api/reports/read-all", OkResponse.serializer())
    suspend fun claimDaily(task: DailyTask) = state("/api/daily/${task.name}/claim")
    suspend fun claimAchievement(id: AchievementId) = state("/api/achievements/${id.name}/claim")
    suspend fun ranking(kind: String) = get("/api/rankings/$kind", RankingDto.serializer())
    suspend fun profile(id: Long) = get("/api/players/$id", PlayerProfileDto.serializer())
    suspend fun equip(r: CosmeticEquipRequest) = state("/api/cosmetics/equip", r)

    // ---------------------------------------------------------------- Minigame (E-151)
    suspend fun openAlarm() = state("/api/siege/alarm")
    suspend fun startSiege(r: SiegeStartRequest) = post("/api/siege/runs", SiegeRunDto.serializer(), r)
    suspend fun reportSiege(run: Long, r: SiegeReportRequest) = post("/api/siege/runs/$run/report", SiegeResultDto.serializer(), r)

    // ---------------------------------------------------------------- Administration (E-71)
    suspend fun admin() = get("/api/admin", AdminDto.serializer())
    suspend fun createInvite(r: InviteCreateRequest) = post("/api/admin/invites", AdminDto.serializer(), r)
    suspend fun revokeInvite(code: String) = post("/api/admin/invites/${encode(code)}/revoke", AdminDto.serializer())
    suspend fun serverCode(active: Boolean) = post("/api/admin/server-code", AdminDto.serializer(), ServerCodeRequest(active))
    suspend fun adminCommand(text: String) = post("/api/admin/command", AdminCommandResponse.serializer(), AdminCommandRequest(text))

    fun close() = http.close()

    companion object {
        /** Simple URL encoding for search terms (letters and digits stay, everything else becomes %XX in UTF-8). */
        fun encode(s: String): String = buildString {
            s.encodeToByteArray().forEach { b ->
                val c = b.toInt() and 0xFF
                if (c.toChar().isLetterOrDigit() && c < 128) append(c.toChar())
                else append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
            }
        }
    }
}
