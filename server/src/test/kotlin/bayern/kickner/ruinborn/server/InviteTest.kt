package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.AccountT
import bayern.kickner.ruinborn.server.db.AuditLogT
import bayern.kickner.ruinborn.server.engine.accountByName
import bayern.kickner.ruinborn.server.engine.checkInvite
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createInvite
import bayern.kickner.ruinborn.server.engine.inviteList
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.membership
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.postChat
import bayern.kickner.ruinborn.server.engine.reportChat
import bayern.kickner.ruinborn.server.engine.revokeInvite
import bayern.kickner.ruinborn.server.engine.setServerCodeActive
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.Headers
import bayern.kickner.ruinborn.shared.dto.AdminCommandResponse
import bayern.kickner.ruinborn.shared.dto.AdminDto
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.ErrorDto
import bayern.kickner.ruinborn.shared.dto.InviteCreateRequest
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.TokenResponse
import bayern.kickner.ruinborn.shared.model.AllianceRank
import bayern.kickner.ruinborn.shared.model.ErrorCode
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Role
import bayern.kickner.ruinborn.shared.rules.MS_PER_DAY
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.KSerializer
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Invite codes, the administration in the app and deleting the own account (E-70, E-71). */
class InviteTest {
    private val w = TestWorld(maxPlayers = 6)

    @AfterTest
    fun tearDown() = w.close()

    private fun api(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application { w.app.module(this) }
        block()
    }

    private suspend fun HttpClient.send(path: String, token: String? = null, json: String = "{}"): HttpResponse {
        w.clock.advance(6_000) // keeps the rate limits out of the way
        return post(path) {
            token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
            contentType(ContentType.Application.Json)
            setBody(json)
        }
    }

    private suspend fun HttpClient.load(path: String, token: String) = get(path) { header(HttpHeaders.Authorization, "Bearer $token") }
    private suspend fun HttpResponse.error() = ApiJson.decodeFromString(ErrorDto.serializer(), bodyAsText())
    private suspend fun <T> HttpResponse.read(ser: KSerializer<T>): T {
        assertEquals(HttpStatusCode.OK, status, bodyAsText())
        return ApiJson.decodeFromString(ser, bodyAsText())
    }

    private suspend fun HttpClient.tryRegister(name: String, code: String = "code") =
        send("/api/auth/register", json = """{"username":"$name","password":"geheim123","inviteCode":"$code","rulesAccepted":true}""")

    private suspend fun HttpClient.register(name: String, code: String = "code") = tryRegister(name, code).read(TokenResponse.serializer()).token
    private suspend fun HttpClient.admin(token: String) = load("/api/admin", token).read(AdminDto.serializer())
    private fun idOf(name: String) = w.exec { ok(accountByName(name)!!.id) }

    // ---------------------------------------------------------------- Codes

    @Test
    fun aCodeForOnePersonWorksOnce() = api {
        val admin = client.register("admin")
        val dto = client.send("/api/admin/invites", admin, """{"note":" Für Bert ","maxUses":1,"days":7}""").read(AdminDto.serializer())
        val code = dto.invites.single()
        assertEquals("Für Bert", code.note)
        assertTrue(Regex("[A-HJ-KM-NP-Z2-9]{4}(-[A-HJ-KM-NP-Z2-9]{4}){2}").matches(code.code), code.code)
        assertEquals(Triple(1, 0, true), Triple(code.maxUses, code.uses, code.active))
        // A refused registration does not use the code up.
        assertEquals(ErrorCode.NAME_TAKEN, client.tryRegister("ADMIN", code.code).error().code)
        assertEquals(0, client.admin(admin).invites.single().uses)
        client.register("bert", " " + code.code.lowercase() + " ")
        client.admin(admin).invites.single().let { assertEquals(Triple(1, false, listOf("bert")), Triple(it.uses, it.active, it.players)) }
        val again = client.tryRegister("carl", code.code)
        assertEquals(HttpStatusCode.BadRequest to ErrorCode.INVALID_INVITE, again.status to again.error().code)
        assertNull(w.exec { ok(accountByName("carl")) })
    }

    @Test
    fun codesExpireAndCanBeRevoked() {
        val week = w.exec { createInvite("admin", InviteCreateRequest("", null, 7)) }
        val open = w.exec { createInvite("admin", InviteCreateRequest("", null, null)) }
        fun check(code: String) = w.tryExec { checkInvite(code) }
        listOf(week, open).forEach { c -> assertEquals(c, w.exec { checkInvite(c) }) }
        w.clock.advance(7 * MS_PER_DAY - 1)
        assertEquals(week, w.exec { checkInvite(week) })
        w.clock.advance(1)
        assertRefused(ErrorCode.INVALID_INVITE, check(week))
        w.exec { revokeInvite(open) }
        assertRefused(ErrorCode.INVALID_INVITE, check(open))
        assertRefused(ErrorCode.NOT_FOUND, w.tryExec { revokeInvite("GIBT-ES-NICHT") })
        listOf("", " ", "CODE", "falsch").forEach { assertRefused(ErrorCode.INVALID_INVITE, check(it)) }
        assertEquals(listOf(false, false), w.exec { ok(inviteList()) }.map { it.active })
        listOf(InviteCreateRequest("x".repeat(41)), InviteCreateRequest(maxUses = 0), InviteCreateRequest(maxUses = 101), InviteCreateRequest(days = 0), InviteCreateRequest(days = 366))
            .forEach { r -> assertRefused(ErrorCode.VALIDATION, w.tryExec { createInvite("admin", r) }) }
        assertEquals(2, w.exec { ok(inviteList()) }.size)
    }

    @Test
    fun theServerCodeCanBeSwitchedOff() = api {
        val admin = client.register("admin")
        client.admin(admin).let { assertEquals(Triple("code", true, w.config.publicUrl), Triple(it.serverCode, it.serverCodeActive, it.serverUrl)) }
        assertEquals(false, client.send("/api/admin/server-code", admin, """{"active":false}""").read(AdminDto.serializer()).serverCodeActive)
        assertEquals(ErrorCode.INVALID_INVITE, client.tryRegister("bert").error().code)
        assertEquals(true, client.send("/api/admin/server-code", admin, """{"active":true}""").read(AdminDto.serializer()).serverCodeActive)
        client.register("bert")
    }

    @Test
    fun aSwitchedOffCodeStaysOffAfterRestartAndNewWorld() {
        w.register("admin")
        val code = w.exec { createInvite("admin", InviteCreateRequest("bleibt")) }
        w.run { setServerCodeActive(false) }
        w.restart()
        assertRefused(ErrorCode.INVALID_INVITE, w.tryExec { checkInvite("code") })
        runBlocking { w.app.stop() }
        NewWorld.run(w.config, { NewWorld.CONFIRMATION }, {})
        w.restart()
        assertRefused(ErrorCode.INVALID_INVITE, w.tryExec { checkInvite("code") })
        assertEquals(code, w.exec { checkInvite(code) })
        w.run { setServerCodeActive(true) }
        assertNull(w.exec { checkInvite("code") })
    }

    @Test
    fun aFullServerDoesNotUseUpCodes() = api {
        val admin = client.register("admin")
        val code = client.send("/api/admin/invites", admin, """{"note":"Alle","maxUses":10}""").read(AdminDto.serializer()).invites.single().code
        listOf("anna", "bert", "carl", "dora", "emil").forEach { client.register(it, code) }
        assertTrue(client.tryRegister("fred", code).status.value >= 400)
        client.admin(admin).let { assertEquals(5 to 6, it.invites.single().uses to it.players.size) }
    }

    // ---------------------------------------------------------------- Administration

    @Test
    fun thePanelShowsPlayersAndReportsAndRunsCommands() = api {
        val admin = client.register("admin")
        val max = client.register("max")
        val msg = w.exec { postChat(idOfInCtx("max"), "world", "Schimpfwort") }.id
        w.exec { reportChat(idOfInCtx("admin"), msg) }
        assertEquals(1, client.load("/api/state", admin).read(PlayerState.serializer()).openChatReports)
        assertEquals(0, client.load("/api/state", max).read(PlayerState.serializer()).openChatReports, "nur Admins erfahren davon")
        val dto = client.admin(admin)
        assertEquals(setOf("admin" to Role.ADMIN, "max" to Role.PLAYER), dto.players.map { it.name to it.role }.toSet())
        assertEquals(1, dto.players.single { it.name == "max" }.hqLevel)
        val report = dto.reports.single()
        assertEquals(listOf("Schimpfwort", "max", "admin"), listOf(report.text, report.senderName, report.reporterName))

        suspend fun command(text: String) = client.send("/api/admin/command", admin, """{"text":"$text"}""")
        command("/resolve ${report.id}").read(AdminCommandResponse.serializer()).let { assertEquals(0, it.admin.reports.size) }
        assertTrue(command("/ban max 1d Test").read(AdminCommandResponse.serializer()).admin.players.single { it.name == "max" }.bannedUntil > w.clock.now())
        assertEquals(HttpStatusCode.Unauthorized, client.load("/api/state", max).status)
        command("/unban max").read(AdminCommandResponse.serializer())
        command("/password max ganz-neu-1").read(AdminCommandResponse.serializer())
        assertEquals(HttpStatusCode.OK, client.send("/api/auth/login", json = """{"username":"max","password":"ganz-neu-1"}""").status)
        listOf("/password max kurz", "Hallo", "/unsinn", "/ban admin 1d", "/rename admin chef").forEach { assertEquals(ErrorCode.VALIDATION, command(it).error().code, it) }
        assertEquals("admin", w.exec { ok(accountByName("admin")!!.username) })
        val log = w.exec { ok(AuditLogT.selectAll().map { it[AuditLogT.action] to it[AuditLogT.details] }) }
        assertEquals(listOf("resolve", "ban", "unban", "password"), log.map { it.first })
        assertTrue(log.none { "ganz-neu-1" in it.second.orEmpty() })
    }

    private fun idOfInCtx(name: String) = accountByName(name)!!.id

    @Test
    fun playersCannotUseTheAdministration() = api {
        client.register("admin")
        val max = client.register("max")
        val answers = listOf(
            client.load("/api/admin", max), client.send("/api/admin/invites", max, """{"note":"x"}"""), client.send("/api/admin/invites/ABC/revoke", max),
            client.send("/api/admin/server-code", max, """{"active":false}"""), client.send("/api/admin/command", max, """{"text":"/gift SPEED_8H 99"}"""),
            client.send("/api/admin/command", max, "kein json"),
        )
        answers.forEach { assertEquals(HttpStatusCode.Forbidden, it.status) }
        assertTrue(answers.none { "\"code\":\"code\"" in it.bodyAsText() })
        assertEquals(0L, w.exec { ok(AuditLogT.selectAll().count()) })
        assertNull(w.exec { checkInvite("code") }, "der Servercode gilt noch")
    }

    @Test
    fun accountsNamedInTheConfigBecomeAdminsAtTheNextStart() {
        val pid = w.register("admin")
        val max = w.register("max")
        w.run { AccountT.update({ AccountT.id eq pid }) { it[role] = Role.PLAYER } }
        repeat(2) { w.restart() }
        fun role(id: Long) = w.exec { ok(AccountT.selectAll().where { AccountT.id eq id }.single()[AccountT.role]) }
        assertEquals(Role.ADMIN to Role.PLAYER, role(pid) to role(max))
        assertEquals(1L, w.exec { ok(AuditLogT.selectAll().where { AuditLogT.action eq "admin" }.count()) })
    }

    // ---------------------------------------------------------------- Deleting the own account

    @Test
    fun deletingTheOwnAccountNeedsPasswordAndName() = api {
        client.register("admin")
        val anna = client.register("anna")
        val bert = client.register("bert")
        listOf("anna", "bert").forEach { w.setLevels(idOf(it), Plot.HQ to 5, Plot.MAUER to 4, Plot.ALLIANZ to 1) }
        val aid = w.exec { createAlliance(idOfInCtx("anna"), AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN)) }
        w.exec { joinAlliance(idOfInCtx("bert"), aid) }
        suspend fun delete(token: String, password: String, name: String) = client.send("/api/auth/delete", token, """{"password":"$password","name":"$name"}""")
        listOf(delete(anna, "falsch123", "anna"), delete(anna, "geheim123", "bert"), delete(anna, "geheim123", ""), delete(anna, "", "anna")).forEach {
            assertEquals(HttpStatusCode.BadRequest to ErrorCode.VALIDATION, it.status to it.error().code)
        }
        assertEquals(HttpStatusCode.OK, client.load("/api/state", anna).status, "nichts davon löscht oder meldet ab")
        assertEquals(HttpStatusCode.OK, delete(anna, "geheim123", " Anna ").status)
        assertEquals(HttpStatusCode.Unauthorized, client.load("/api/state", anna).status)
        assertNull(w.exec { ok(accountByName("anna")) })
        assertEquals(AllianceRank.LEADER, w.exec { ok(membership(idOfInCtx("bert"))!!.rank) }, "die Allianz lebt weiter")
        assertEquals(HttpStatusCode.OK, client.load("/api/state", bert).status)
        client.register("anna") // the name is free again
    }

    @Test
    fun adminsCannotDeleteThemselvesAndPasswordsCannotBeGuessed() = api {
        val admin = client.register("admin")
        val max = client.register("max")
        assertEquals(HttpStatusCode.Forbidden, client.send("/api/auth/delete", admin, """{"password":"geheim123","name":"admin"}""").status)
        assertNotNull(w.exec { ok(accountByName("admin")) })
        val codes = (1..15).map {
            client.post("/api/auth/delete") {
                header(HttpHeaders.Authorization, "Bearer $max")
                contentType(ContentType.Application.Json)
                setBody("""{"password":"geraten$it","name":"max"}""")
            }.status
        }
        assertEquals(HttpStatusCode.TooManyRequests, codes.last())
        assertNotNull(w.exec { ok(accountByName("max")) })
    }

    // ---------------------------------------------------------------- Version

    /** Installed servers have `minClientVersion: 1` in their config, old apps must update all the same (E-74, since 0.4.0 because of the boss, E-124). */
    @Test
    fun appsBeforeTheNewHeroesHaveToUpdate() = api {
        val max = client.register("max")
        suspend fun status(path: String, version: Int) = client.get(path) {
            header(HttpHeaders.Authorization, "Bearer $max")
            header(Headers.CLIENT_VERSION, "$version")
        }.status
        assertEquals(1, w.config.minClientVersion)
        assertEquals(listOf(HttpStatusCode.UpgradeRequired, HttpStatusCode.UpgradeRequired, HttpStatusCode.OK), listOf(101, 399, 400).map { status("/api/map", it) })
        // 0.1.x shows its update dialog on the login screen only, 401 takes it there.
        assertEquals(listOf(HttpStatusCode.Unauthorized, HttpStatusCode.Unauthorized, HttpStatusCode.UpgradeRequired, HttpStatusCode.OK), listOf(101, 199, 200, 400).map { status("/api/state", it) })
        val login = client.post("/api/auth/login") {
            header(Headers.CLIENT_VERSION, "101")
            contentType(ContentType.Application.Json)
            setBody("""{"username":"max","password":"geheim123"}""")
        }
        assertEquals(HttpStatusCode.UpgradeRequired, login.status, "die Anmeldung löst den Update-Dialog aus")
        assertEquals(HttpStatusCode.OK, status("/api/state", 400), "die Sitzung gilt nach dem Update weiter")
        assertTrue("\"minClientVersion\":400" in client.get("/api/version") { header(Headers.CLIENT_VERSION, "101") }.bodyAsText())
    }
}
