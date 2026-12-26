package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.AccountT
import bayern.kickner.ruinborn.server.db.SessionT
import bayern.kickner.ruinborn.server.engine.accountByName
import bayern.kickner.ruinborn.server.engine.addItem
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.postChat
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.AllianceDetailDto
import bayern.kickner.ruinborn.shared.dto.AllianceRequestDto
import bayern.kickner.ruinborn.shared.dto.AllianceSummaryDto
import bayern.kickner.ruinborn.shared.dto.ChatMessageDto
import bayern.kickner.ruinborn.shared.dto.ErrorDto
import bayern.kickner.ruinborn.shared.dto.HelpRequestDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.TokenResponse
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.routing.HttpMethodRouteSelector
import io.ktor.server.routing.RoutingNode
import io.ktor.server.routing.getAllRoutes
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Access to the endpoints: who may call what, sessions, limits, and that every endpoint reaches the right command. */
class ApiAccessTest {
    private val w = TestWorld(maxPlayers = 5)
    private val routes = mutableListOf<Pair<HttpMethod, String>>()

    @AfterTest
    fun tearDown() = w.close()

    /** Endpoints without login. Everything else has to ask for a session. */
    private val public = setOf("/api/health", "/api/rules", "/api/version", "/download/ruinborn.apk", "/api/auth/register", "/api/auth/login")

    /** One body that satisfies every request type, the server ignores the fields it does not know. */
    private val body = """{"username":"neu","password":"geheim123","inviteCode":"code","rulesAccepted":true,"oldPassword":"geheim123",
        "newPassword":"geheim456","plot":"HQ","tech":"CONSTRUCTION","building":"BARRACKS","tier":1,"count":1,"units":[],"item":"SPEED_1M",
        "resource":"FOOD","kind":"SCOUT","x":1,"y":1,"troops":[],"waitMinutes":5,"heroId":"RHEA","name":"Name","tag":"TAG",
        "joinMode":"OPEN","description":"","text":"Hallo"}"""

    private fun bodyFor(path: String) = if (path == "/api/alliance/donate") """{"tech":"GATHER"}""" else body

    /** Path of a route with its parameters, e.g. `/api/timers/{id}/cancel`. */
    private fun pathOf(node: RoutingNode): String =
        generateSequence(node) { it.parent }.map { it.selector.toString() }.filter { it.isNotEmpty() && it.startsWith("(").not() && it != "/" }
            .toList().reversed().joinToString("/", prefix = "/")

    private fun api(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application {
            w.app.module(this)
            routes += routing { }.getAllRoutes().mapNotNull { r ->
                (r.selector as? HttpMethodRouteSelector)?.let { it.method to pathOf(r) }
            }
        }
        startApplication()
        block()
    }

    private suspend fun HttpClient.call(method: HttpMethod, path: String, token: String? = null, json: String = bodyFor(path)): HttpResponse = request(path) {
        this.method = method
        token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
        if (method == HttpMethod.Post) {
            contentType(ContentType.Application.Json)
            setBody(json)
        }
    }

    private suspend fun HttpClient.post(path: String, token: String? = null, json: String = "{}") = call(HttpMethod.Post, path, token, json)
    private suspend fun HttpClient.get(path: String, token: String? = null) = call(HttpMethod.Get, path, token)

    private suspend fun HttpResponse.error(): ErrorDto = ApiJson.decodeFromString(ErrorDto.serializer(), bodyAsText())
    private suspend fun HttpResponse.state(): PlayerState = read(PlayerState.serializer())
    private suspend fun <T> HttpResponse.read(ser: KSerializer<T>): T {
        assertEquals(HttpStatusCode.OK, status, bodyAsText())
        return ApiJson.decodeFromString(ser, bodyAsText())
    }

    private suspend fun HttpClient.register(name: String): String =
        post("/api/auth/register", json = """{"username":"$name","password":"geheim123","inviteCode":"code","rulesAccepted":true}""").read(TokenResponse.serializer()).token

    private suspend fun HttpClient.login(name: String, password: String) = post("/api/auth/login", json = """{"username":"$name","password":"$password"}""")

    private fun idOf(name: String): Long = w.exec { ok(accountByName(name)!!.id) }

    private fun fill(path: String, value: String) = when (value) {
        "1" -> path.replace("{action}", "accept").replace("{task}", "ZOMBIE_HUNT").replace("achievements/{id}", "achievements/JOIN_ALLIANCE")
        else -> path
    }.replace(Regex("\\{\\w+}"), value)

    /** Calls every endpoint, "1" stands for valid parameters. The clock moves on so that the rate limit does not interfere. */
    private suspend fun HttpClient.everyEndpoint(value: String, token: String?, check: suspend (String, HttpResponse) -> Unit) {
        val list = routes.filter { it.second !in public && it.second != "/ws" }.sortedBy { it.second == "/api/auth/logout" }
        assertTrue(list.size > 45, "nur ${list.size} Endpunkte gefunden")
        list.forEach { (method, path) ->
            w.clock.advance(3_000)
            check("${method.value} $path", call(method, fill(path, value), token, bodyFor(path)))
        }
    }

    @Test
    fun everyEndpointNeedsALogin() = api {
        listOf(null, "erfunden").forEach { token ->
            client.everyEndpoint("1", token) { name, r -> assertEquals(HttpStatusCode.Unauthorized, r.status, "$name mit Token $token") }
        }
    }

    @Test
    fun unknownIdsNeverCauseAServerError() = api {
        val max = client.register("max")
        client.everyEndpoint("999999", max) { name, r -> assertTrue(r.status.value < 500, "$name: ${r.status} ${r.bodyAsText()}") }
        val anna = client.register("anna")
        client.everyEndpoint("kaputt", anna) { name, r ->
            // The administration does not even tell strangers which codes exist.
            if ("/api/admin" in name) assertEquals(HttpStatusCode.Forbidden, r.status, name)
            else if ('{' in name) assertEquals(HttpStatusCode.NotFound, r.status, name) else assertTrue(r.status.value < 500, name)
        }
        val admin = client.register("admin")
        client.everyEndpoint("kaputt", admin) { name, r -> if ('{' in name) assertEquals(HttpStatusCode.NotFound, r.status, name) else assertTrue(r.status.value < 500, name) }
    }

    @Test
    fun bannedPlayerIsLockedOutEverywhere() = api {
        val token = client.register("max")
        w.run {
            AccountT.update({ AccountT.username eq "max" }) {
                it[bannedUntil] = w.clock.now() + MS_PER_DAY
                it[banReason] = "Beleidigung"
            }
        }
        val r = client.get("/api/state", token)
        assertEquals(HttpStatusCode.Forbidden, r.status)
        assertEquals(ErrorCode.BANNED, r.error().code)
        val login = client.login("max", "geheim123")
        assertEquals(ErrorCode.BANNED, login.error().code)
        assertEquals("Dein Konto ist gesperrt: Beleidigung", login.error().message)
        w.clock.advance(MS_PER_DAY)
        assertEquals(HttpStatusCode.OK, client.login("max", "geheim123").status, "nach Ablauf der Sperre")
    }

    @Test
    fun passwordChangeEndsTheOtherSessions() = api {
        val phone = client.register("max")
        val desktop = client.login("max", "geheim123").read(TokenResponse.serializer()).token
        suspend fun change(old: String, new: String) = client.post("/api/auth/password", phone, """{"oldPassword":"$old","newPassword":"$new"}""")
        // Not 401: that would sign the app out.
        assertEquals(ErrorCode.VALIDATION, change("falsch123", "geheim456").error().code)
        assertEquals(ErrorCode.VALIDATION, change("geheim123", "kurz").error().code)
        assertEquals(HttpStatusCode.OK, client.get("/api/state", desktop).status, "abgelehnte Änderung lässt alles beim Alten")
        assertEquals(HttpStatusCode.OK, change("geheim123", "geheim456").status)
        assertEquals(HttpStatusCode.OK, client.get("/api/state", phone).status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/state", desktop).status)
        assertEquals(HttpStatusCode.Unauthorized, client.login("max", "geheim123").status)
        assertEquals(HttpStatusCode.OK, client.login("max", "geheim456").status)
    }

    @Test
    fun logoutEndsOnlyThisSession() = api {
        val a = client.register("max")
        val b = client.login("max", "geheim123").read(TokenResponse.serializer()).token
        client.post("/api/auth/logout", a)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/state", a).status)
        assertEquals(HttpStatusCode.OK, client.get("/api/state", b).status)
    }

    @Test
    fun sessionLastsThirtyDaysAfterTheLastUse() = api {
        val token = client.register("max")
        fun expires() = w.exec { ok(SessionT.selectAll().single()[SessionT.expiresAt]) }
        w.clock.advance(29 * MS_PER_DAY)
        assertEquals(HttpStatusCode.OK, client.get("/api/version", token).status)
        val before = expires()
        assertEquals(HttpStatusCode.OK, client.get("/api/map", token).status)
        // The extension runs in the background.
        withTimeout(5_000) { while (expires() == before) delay(10) }
        w.clock.advance(29 * MS_PER_DAY)
        assertEquals(HttpStatusCode.OK, client.get("/api/map", token).status)
        withTimeout(5_000) { while (expires() < w.clock.now() + 30 * MS_PER_DAY) delay(10) }
        w.clock.advance(30 * MS_PER_DAY)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/map", token).status)
    }

    @Test
    fun tooManyRequestsAreSlowedDown() = api {
        val token = client.register("max")
        repeat(20) { assertEquals(HttpStatusCode.OK, client.get("/api/balance", token).status) }
        assertEquals(HttpStatusCode.TooManyRequests, client.get("/api/balance", token).status)
        w.clock.advance(1_000)
        assertEquals(HttpStatusCode.OK, client.get("/api/balance", token).status)
    }

    @Test
    fun registrationIsLimitedPerAddress() = api {
        suspend fun attempt(code: String) = client.post("/api/auth/register", json = """{"username":"max","password":"geheim123","inviteCode":"$code","rulesAccepted":true}""")
        repeat(10) { assertEquals(ErrorCode.INVALID_INVITE, attempt("code$it").error().code) }
        assertEquals(ErrorCode.RATE_LIMITED, attempt("code").error().code, "auch der richtige Code hilft dann nicht")
    }

    @Test
    fun appDownload() = api {
        File(w.config.apkPath).apply { parentFile?.mkdirs() }.writeText("apk")
        val r = client.get("/download/ruinborn.apk")
        assertEquals("apk", r.bodyAsText())
        assertEquals("attachment; filename=\"ruinborn.apk\"", r.headers[HttpHeaders.ContentDisposition])
    }

    @Test
    fun webSocketNeedsALoginAndEndsWithTheSession() = api {
        val ws = createClient { install(WebSockets) }
        ws.webSocket("/ws") {
            assertEquals(CloseReason.Codes.VIOLATED_POLICY.code, withTimeout(5_000) { closeReason.await() }?.code)
        }
        val admin = client.register("admin")
        val token = client.register("max")
        ws.webSocket("/ws", request = { header(HttpHeaders.Authorization, "Bearer $token") }) {
            withTimeout(5_000) { while (idOf("max") !in w.app.hub.connectedPlayers) delay(10) }
            assertEquals(HttpStatusCode.OK, client.post("/api/chat/world", admin, """{"text":"/ban max 1h"}""").status)
            val events = withTimeout(5_000) {
                buildList { for (f in incoming) if (f is Frame.Text) add(ApiJson.decodeFromString(WsEvent.serializer(), f.readText())) }
            }
            assertEquals(WsEvent.SessionEnded("Sperre"), events.last { it is WsEvent.SessionEnded })
            assertNotNull(closeReason.await(), "der Server trennt die Verbindung")
        }
    }

    // ---------------------------------------------------------------- Every endpoint reaches its command

    @Test
    fun timersOverTheApi() = api {
        val token = client.register("max")
        val timer = client.post("/api/build", token, """{"plot":"HQ"}""").state().timers.single()
        val pid = idOf("max")
        w.run { addItem(pid, ItemId.SPEED_1M, 1) }
        val faster = client.post("/api/timers/${timer.id}/speedup", token, """{"item":"SPEED_1M","count":1}""").state().timers.single()
        assertEquals(timer.endsAt - 60_000, faster.endsAt)
        assertEquals(ErrorCode.NOT_IN_ALLIANCE, client.post("/api/timers/${timer.id}/help", token).error().code)
        assertEquals(0, client.post("/api/timers/${timer.id}/cancel", token).state().timers.size)
    }

    @Test
    fun allianceOverTheApi() = api {
        val anna = client.register("anna")
        val bert = client.register("bert")
        val bertId = idOf("bert")
        listOf("anna", "bert").forEach { w.setLevels(idOf(it), Plot.HQ to 5, Plot.MAUER to 4, Plot.ALLIANZ to 1) }
        val aid = client.post("/api/alliances", anna, """{"name":"Die Ersten","tag":"ERS","joinMode":"OPEN","description":"Hallo"}""").state().alliance!!.id
        client.post("/api/alliance/settings", anna, """{"joinMode":"REQUEST","description":"Neu"}""").state()
        assertNull(client.post("/api/alliances/$aid/join", bert).state().alliance, "erst nach Zustimmung")
        assertEquals(ErrorCode.NOT_IN_ALLIANCE, client.get("/api/alliance/requests", bert).error().code)
        assertEquals(listOf("bert"), client.get("/api/alliance/requests", anna).read(ListSerializer(AllianceRequestDto.serializer())).map { it.name })
        client.post("/api/alliance/requests/$bertId/reject", anna).state()
        assertNull(client.get("/api/state", bert).state().alliance)
        client.post("/api/alliances/$aid/join", bert).state()
        client.post("/api/alliance/requests/$bertId/accept", anna).state()
        client.post("/api/alliance/members/$bertId/promote", anna).state()
        w.clock.advance(1_000)
        val detail = client.get("/api/alliances/$aid", bert).read(AllianceDetailDto.serializer())
        assertEquals("Neu", detail.description)
        assertEquals(listOf("anna" to AllianceRank.LEADER, "bert" to AllianceRank.OFFICER), detail.members.map { it.name to it.rank })
        val found = client.get("/api/alliances?query=ers", bert).read(ListSerializer(AllianceSummaryDto.serializer()))
        assertEquals(listOf(aid), found.map { it.id })
        assertEquals(0, client.get("/api/alliances?query=xyz", bert).read(ListSerializer(AllianceSummaryDto.serializer())).size)

        val timer = client.post("/api/build", anna, """{"plot":"LAGER"}""").state().timers.single()
        client.post("/api/timers/${timer.id}/help", anna).state()
        val help = client.get("/api/alliance/help", bert).read(ListSerializer(HelpRequestDto.serializer()))
        assertEquals(listOf("anna" to timer.id), help.map { it.playerName to it.timerId })
        client.post("/api/alliance/help-all", bert).state()
        assertEquals(0, client.get("/api/alliance/help", bert).read(ListSerializer(HelpRequestDto.serializer())).size)

        assertEquals(ErrorCode.VALIDATION, client.post("/api/alliance/disband", anna).error().code, "nur als letztes Mitglied")
        assertNull(client.post("/api/alliance/leave", bert).state().alliance)
        assertNull(client.post("/api/alliance/disband", anna).state().alliance)
        assertEquals(HttpStatusCode.NotFound, client.get("/api/alliances/$aid", bert).status)
    }

    @Test
    fun onlyAdminsDeleteChatMessages() = api {
        val admin = client.register("admin")
        val max = client.register("max")
        val anna = client.register("anna")
        val id = w.exec { postChat(accountByName("max")!!.id, "world", "Schimpfwort") }.id
        assertEquals(HttpStatusCode.OK, client.post("/api/chat/messages/$id/report", anna).status)
        listOf(max, anna).forEach { assertEquals(HttpStatusCode.Forbidden, client.call(HttpMethod.Delete, "/api/chat/messages/$id", it).status) }
        suspend fun text() = client.get("/api/chat/world", max).read(ListSerializer(ChatMessageDto.serializer())).single().text
        assertEquals("Schimpfwort", text())
        assertEquals(HttpStatusCode.OK, client.call(HttpMethod.Delete, "/api/chat/messages/$id", admin).status)
        assertEquals("Nachricht entfernt", text())
        assertEquals(HttpStatusCode.NotFound, client.call(HttpMethod.Delete, "/api/chat/messages/999", admin).status)
    }
}
