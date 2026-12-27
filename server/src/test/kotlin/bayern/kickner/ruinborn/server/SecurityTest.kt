package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.engine.accountByName
import bayern.kickner.ruinborn.server.engine.register as createAccount
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.ErrorDto
import bayern.kickner.ruinborn.shared.dto.TokenResponse
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.ErrorCode
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.contentType
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.ApplicationReceivePipeline
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeStringUtf8
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import kotlin.random.Random
import kotlin.system.measureNanoTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What strangers and players with bad intentions try (E-87 to E-89). */
class SecurityTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun api(app: App = w.app, block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application { app.module(this) }
        block()
    }

    /** The same world after a restart with another configuration. */
    private fun restarted(change: ServerConfig.() -> ServerConfig): App {
        runBlocking { w.app.stop() }
        return App(w.config.change(), w.balance, w.clock, Random(7)).also { it.start() }
    }

    private suspend fun HttpClient.send(path: String, json: String, token: String? = null, ip: String = "198.51.100.1"): HttpResponse = post(path) {
        header("X-Forwarded-For", ip)
        token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
        contentType(ContentType.Application.Json)
        setBody(json)
    }

    private suspend fun HttpResponse.token(): String {
        assertEquals(HttpStatusCode.OK, status, bodyAsText())
        return ApiJson.decodeFromString(TokenResponse.serializer(), bodyAsText()).token
    }

    private suspend fun HttpResponse.code(): ErrorCode = ApiJson.decodeFromString(ErrorDto.serializer(), bodyAsText()).code

    private suspend fun HttpClient.register(name: String, ip: String = "198.51.100.1") =
        send("/api/auth/register", """{"username":"$name","password":"geheim123","inviteCode":"code","rulesAccepted":true}""", ip = ip)

    private suspend fun HttpClient.login(name: String, password: String = "geheim123", ip: String = "198.51.100.1") =
        send("/api/auth/login", """{"username":"$name","password":"$password"}""", ip = ip)

    private suspend fun HttpClient.state(token: String) = get("/api/state") { header(HttpHeaders.Authorization, "Bearer $token") }.status

    // ---------------------------------------------------------------- Memory

    /** Runs [block] against a real server, because the test host does not speak HTTP. */
    private fun onTheWire(block: (port: Int) -> Unit) {
        val port = ServerSocket(0).use { it.localPort }
        val server = embeddedServer(io.ktor.server.cio.CIO, port = port, host = "127.0.0.1") { w.app.module(this) }.start(wait = false)
        try {
            block(port)
        } finally {
            server.stop(100, 1_000)
        }
    }

    private fun Socket.line(): String = buildString {
        while (true) {
            val c = getInputStream().read()
            if (c < 0 || c == '\n'.code) break
            append(c.toChar())
        }
    }.trimEnd('\r')

    /** An open WebSocket without a library in between that would keep to the rules. */
    private fun webSocket(port: Int, token: String?): Socket = Socket("127.0.0.1", port).apply {
        soTimeout = 10_000
        val auth = token?.let { "Authorization: Bearer $it\r\n" }.orEmpty()
        getOutputStream().write(
            ("GET /ws HTTP/1.1\r\nHost: localhost\r\nConnection: Upgrade\r\nUpgrade: websocket\r\nSec-WebSocket-Version: 13\r\n" +
                "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n$auth\r\n").toByteArray(),
        )
        assertEquals("HTTP/1.1 101 Switching Protocols", line())
        do { val header = line() } while (header.isNotEmpty())
    }

    /** Reads messages up to the one that closes the connection and returns its code. */
    private fun InputStream.closeCode(): Int {
        while (true) {
            val opcode = read().also { assertTrue(it >= 0, "getrennt ohne Begründung") } and 0x0f
            val length = when (val short = read()) {
                126 -> ByteBuffer.wrap(readNBytes(2)).short.toInt() and 0xffff
                127 -> ByteBuffer.wrap(readNBytes(8)).long.toInt()
                else -> short
            }
            val data = readNBytes(length)
            if (opcode == 8) return ByteBuffer.wrap(data).short.toInt()
        }
    }

    /** Ktor reserves the memory as soon as the size is announced. The client never sends anything, so nothing big is needed. */
    @Test
    fun announcingAHugeMessageEndsTheConnection() {
        val token = w.exec { createAccount("max", "v1\$x\$y") }
        onTheWire { port ->
            webSocket(port, token).use { s ->
                // Only the header: a masked binary message with 1 MB to follow.
                s.getOutputStream().write(byteArrayOf(0x82.toByte(), 0xff.toByte()) + ByteBuffer.allocate(8).putLong(1_000_000).array() + ByteArray(4))
                assertEquals(1009, s.getInputStream().closeCode(), "Nachricht zu groß")
            }
        }
    }

    /** Whoever ignores the refusal could otherwise keep sending, and the server would collect it. */
    @Test
    fun refusedWebSocketIsCutOffEvenWithoutAnAnswer() = onTheWire { port ->
        webSocket(port, token = null).use { s ->
            assertEquals(1008, s.getInputStream().closeCode(), "nicht angemeldet")
            assertEquals(-1, s.getInputStream().read(), "die Leitung ist getrennt")
        }
    }

    @Test
    fun hugeRequestsAreRefused() = api {
        val token = client.register("max").token()
        val huge = """{"username":"${"a".repeat(1_000_000)}","password":"geheim123","text":"Hallo"}"""
        listOf("/api/auth/login", "/api/auth/register", "/api/chat/world").forEach { path ->
            assertEquals(HttpStatusCode.PayloadTooLarge, client.send(path, huge, token).status, path)
            // Without an announced size it only shows while reading.
            val streamed = client.post(path) {
                header(HttpHeaders.Authorization, "Bearer $token")
                setBody(object : OutgoingContent.WriteChannelContent() {
                    override val contentType = ContentType.Application.Json
                    override suspend fun writeTo(channel: ByteWriteChannel) = channel.writeStringUtf8(huge)
                })
            }
            assertEquals(HttpStatusCode.PayloadTooLarge, streamed.status, "$path ohne Größenangabe")
        }
        assertEquals(HttpStatusCode.OK, client.send("/api/chat/world", """{"text":"${"ä".repeat(200)}"}""", token).status)
    }

    /** Ktor counts the bytes on its own thread. If that is done before the JSON is read, the refusal arrives wrapped as an invalid request. */
    @Test
    fun hugeRequestIsRefusedEvenIfTheLimitIsNoticedBeforeReading() = testApplication {
        application {
            w.app.module(this)
            // Runs after the limit: wait until it has cut off the body.
            receivePipeline.intercept(ApplicationReceivePipeline.Before) {
                val body = subject as ByteReadChannel
                withTimeout(10_000) { while (body.closedCause == null) delay(5) }
            }
        }
        val response = client.post("/api/auth/login") {
            setBody(object : OutgoingContent.WriteChannelContent() {
                override val contentType = ContentType.Application.Json
                override suspend fun writeTo(channel: ByteWriteChannel) =
                    channel.writeStringUtf8("""{"username":"${"a".repeat(1_000_000)}","password":"geheim123"}""")
            })
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, response.status)
        assertEquals("Die Anfrage ist zu groß.", ApiJson.decodeFromString(ErrorDto.serializer(), response.bodyAsText()).message)
    }

    /** Proxy and server could disagree where such a request ends, and the rest would count as a request of somebody else (CVE-2026-123318). */
    @Test
    fun requestWithTwoLengthsIsNotAnswered() = onTheWire { port ->
        Socket("127.0.0.1", port).use { s ->
            s.soTimeout = 10_000
            val body = """{"username":"max","password":"geheim123"}"""
            s.getOutputStream().write(
                ("POST /api/auth/login HTTP/1.1\r\nHost: localhost\r\nContent-Type: application/json\r\nContent-Length: 5\r\nTransfer-Encoding: chunked\r\n\r\n" +
                    "${body.length.toString(16)}\r\n$body\r\n0\r\n\r\n").toByteArray(),
            )
            val status = s.line()
            assertTrue(status.isEmpty() || Regex("HTTP/1\\.[01] 400 .*").matches(status), "nicht abgewiesen: $status")
        }
    }

    // ---------------------------------------------------------------- Guessing passwords

    /** One line has at least 2^64 IPv6 addresses. They count as one, like an IPv4 address. */
    @Test
    fun ipv6AddressesOfOneLineShareTheirLimits() = api {
        repeat(5) { assertEquals(HttpStatusCode.Unauthorized, client.login("niemand$it", ip = "2001:db8:1:2::$it").status) }
        assertEquals(HttpStatusCode.TooManyRequests, client.login("niemand", ip = "2001:db8:1:2:aaaa:bbbb:cccc:dddd").status)
        assertEquals(HttpStatusCode.Unauthorized, client.login("niemand", ip = "2001:db8:1:3::1").status, "der Nachbar")
        repeat(10) { assertEquals(ErrorCode.INVALID_INVITE, client.wrongInvite("2001:db8:1:2::$it").code()) }
        assertEquals(ErrorCode.RATE_LIMITED, client.wrongInvite("2001:db8:1:2:ffff::1").code())
        // IPv4 addresses belong to different lines, also in the notation some proxies use.
        repeat(5) { assertEquals(HttpStatusCode.Unauthorized, client.login("niemand", ip = "203.0.113.1").status) }
        assertEquals(HttpStatusCode.TooManyRequests, client.login("niemand", ip = "::ffff:203.0.113.1").status)
        assertEquals(HttpStatusCode.Unauthorized, client.login("niemand", ip = "203.0.113.2").status)
    }

    private suspend fun HttpClient.wrongInvite(ip: String) =
        send("/api/auth/register", """{"username":"neu","password":"geheim123","inviteCode":"falsch","rulesAccepted":true}""", ip = ip)

    @Test
    fun guessingFromManyAddressesIsLimitedPerAccount() = api {
        client.register("max").token()
        client.register("anna").token()
        // Playing on several devices is no guessing.
        repeat(30) { client.login("max", ip = "203.0.113.$it").token() }
        repeat(20) { assertEquals(HttpStatusCode.Unauthorized, client.login("max", "geraten$it", "198.51.100.${it + 10}").status) }
        assertEquals(ErrorCode.RATE_LIMITED, client.login("max", "geraten", "198.51.100.40").code())
        assertEquals(ErrorCode.RATE_LIMITED, client.login("MAX", ip = "198.51.100.41").code(), "auch das richtige Passwort, sonst wäre Raten weiter möglich")
        client.login("anna", ip = "198.51.100.42").token()
        w.clock.advance(60_000)
        client.login("max", ip = "198.51.100.43").token()
    }

    /** Names that do not exist must not be told apart by the limit either. */
    @Test
    fun unknownNamesHaveTheSameLimit() = api {
        repeat(20) { assertEquals(HttpStatusCode.Unauthorized, client.login("niemand", ip = "203.0.113.$it").status) }
        assertEquals(ErrorCode.RATE_LIMITED, client.login("niemand", ip = "203.0.113.99").code())
    }

    @Test
    fun loginTakesAsLongForUnknownNames() {
        val app = restarted { copy(passwordIterations = 200_000) }
        api(app) {
            client.register("max").token()
            suspend fun fastest(name: String): Long = (1..5).minOf { i -> measureNanoTime { client.login(name, "falsch123", "203.0.113.$i") } }
            fastest("max")
            val known = fastest("max")
            val unknown = fastest("niemand")
            assertTrue(unknown > known / 2, "bekannt ${known / 1_000_000} ms, unbekannt ${unknown / 1_000_000} ms")
        }
        runBlocking { app.stop() }
    }

    /** A stolen session must not be enough to find out the password. */
    @Test
    fun oldPasswordCannotBeGuessed() = api {
        val token = client.register("max").token()
        suspend fun change(old: String) = client.send("/api/auth/password", """{"oldPassword":"$old","newPassword":"geheim456"}""", token)
        val answers = (1..6).map { change("geraten$it").status }
        assertEquals(List(5) { HttpStatusCode.BadRequest } + HttpStatusCode.TooManyRequests, answers)
        val delete = client.send("/api/auth/delete", """{"password":"geraten","name":"max"}""", token)
        assertEquals(HttpStatusCode.TooManyRequests, delete.status, "kein zweiter Weg zu weiteren Versuchen")
        w.clock.advance(60_000)
        assertEquals(HttpStatusCode.OK, change("geheim123").status)
    }

    // ---------------------------------------------------------------- Rights and sessions that end

    @Test
    fun adminsRemovedFromTheConfigLoseTheirRights() {
        var token = ""
        suspend fun ApplicationTestBuilder.panel() = client.get("/api/admin") { header(HttpHeaders.Authorization, "Bearer $token") }.status
        api {
            token = client.register("admin").token()
            assertEquals(HttpStatusCode.OK, panel())
        }
        val app = restarted { copy(admins = listOf("anna")) }
        api(app) {
            assertEquals(HttpStatusCode.OK, client.state(token), "das Konto selbst bleibt")
            assertEquals(HttpStatusCode.Forbidden, panel())
            assertEquals(HttpStatusCode.Forbidden, client.send("/api/chat/world", """{"text":"/reports"}""", token).status)
        }
        runBlocking { app.stop() }
    }

    private suspend fun ApplicationTestBuilder.socket(token: String): DefaultClientWebSocketSession {
        val s = createClient { install(WebSockets) }.webSocketSession("/ws") { header(HttpHeaders.Authorization, "Bearer $token") }
        // The server registers the connection a moment after it is open. A new state shows that it has.
        withTimeout(5_000) {
            do {
                w.run { dirty(accountByName("max")!!.id) }
                delay(20)
            } while (s.incoming.tryReceive().isSuccess.not())
        }
        return s
    }

    /** Everything the server sends until it closes the connection. */
    private suspend fun DefaultClientWebSocketSession.untilClosed(): List<WsEvent> = withTimeout(5_000) {
        buildList { for (f in incoming) if (f is Frame.Text) add(ApiJson.decodeFromString(WsEvent.serializer(), f.readText())) }
    }

    private suspend fun DefaultClientWebSocketSession.awaitChat(text: String) = withTimeout(5_000) {
        while (true) {
            val e = ApiJson.decodeFromString(WsEvent.serializer(), (incoming.receive() as Frame.Text).readText())
            if (e is WsEvent.Chat && e.message.text == text) break
        }
    }

    /** Chat [text] that both connections have to receive before the test goes on. */
    private suspend fun ApplicationTestBuilder.chat(token: String, text: String, vararg to: DefaultClientWebSocketSession) {
        w.clock.advance(60_000)
        assertEquals(HttpStatusCode.OK, client.send("/api/chat/world", """{"text":"$text"}""", token).status)
        to.forEach { it.awaitChat(text) }
    }

    @Test
    fun passwordChangeCutsTheOtherConnections() = api {
        val phone = client.register("max").token()
        val stolen = client.login("max").token()
        val own = socket(phone)
        val other = socket(stolen)
        chat(phone, "Hallo", own, other)
        assertEquals(HttpStatusCode.OK, client.send("/api/auth/password", """{"oldPassword":"geheim123","newPassword":"geheim456"}""", phone).status)
        assertEquals(WsEvent.SessionEnded("Passwort geändert"), other.untilClosed().last())
        chat(phone, "Noch da", own)
    }

    @Test
    fun logoutCutsOnlyItsOwnConnection() = api {
        val phone = client.register("max").token()
        val desktop = client.login("max").token()
        val a = socket(phone)
        val b = socket(desktop)
        chat(phone, "Hallo", a, b)
        assertEquals(HttpStatusCode.OK, client.send("/api/auth/logout", "{}", phone).status)
        // No event: the app would show a reason to somebody who has just signed out.
        assertTrue(a.untilClosed().none { it is WsEvent.SessionEnded })
        chat(desktop, "Noch da", b)
    }
}
