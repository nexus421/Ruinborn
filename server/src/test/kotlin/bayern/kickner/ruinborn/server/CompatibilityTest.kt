package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.admin.adminView
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.addItem
import bayern.kickner.ruinborn.server.engine.alliRallies
import bayern.kickner.ruinborn.server.engine.allianceDetail
import bayern.kickner.ruinborn.server.engine.allianceRequests
import bayern.kickner.ruinborn.server.engine.allianceSettings
import bayern.kickner.ruinborn.server.engine.build
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.chatHistory
import bayern.kickner.ruinborn.server.engine.createAlliance
import bayern.kickner.ruinborn.server.engine.createRally
import bayern.kickner.ruinborn.server.engine.credit
import bayern.kickner.ruinborn.server.engine.ensureHeroes
import bayern.kickner.ruinborn.server.engine.giftList
import bayern.kickner.ruinborn.server.engine.giveAllianceGifts
import bayern.kickner.ruinborn.server.engine.heal
import bayern.kickner.ruinborn.server.engine.helpRequests
import bayern.kickner.ruinborn.server.engine.joinAlliance
import bayern.kickner.ruinborn.server.engine.mapSnapshot
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.openReport
import bayern.kickner.ruinborn.server.engine.outpostsView
import bayern.kickner.ruinborn.server.engine.postChat
import bayern.kickner.ruinborn.server.engine.profile
import bayern.kickner.ruinborn.server.engine.ranking
import bayern.kickner.ruinborn.server.engine.reportList
import bayern.kickner.ruinborn.server.engine.requestHelp
import bayern.kickner.ruinborn.server.engine.research
import bayern.kickner.ruinborn.server.engine.searchAlliances
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.server.engine.train
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.dto.AllianceCreateRequest
import bayern.kickner.ruinborn.shared.dto.AllianceSettingsRequest
import bayern.kickner.ruinborn.shared.dto.BuildRequest
import bayern.kickner.ruinborn.shared.dto.HealRequest
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.dto.RallyRequest
import bayern.kickner.ruinborn.shared.dto.TrainRequest
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.JoinMode
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.Plot
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.Tech
import bayern.kickner.ruinborn.shared.model.TimerKind
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import io.ktor.http.HttpMethod
import io.ktor.server.application.Application
import io.ktor.server.routing.HttpMethodRouteSelector
import io.ktor.server.routing.RoutingNode
import io.ktor.server.routing.getAllRoutes
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.serializer
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update
import java.io.File
import java.util.jar.JarFile
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/** Method and path of every endpoint, e.g. `POST /api/timers/{id}/cancel`. */
fun Application.endpoints(): List<Pair<HttpMethod, String>> = routing { }.getAllRoutes().mapNotNull { r ->
    (r.selector as? HttpMethodRouteSelector)?.let { it.method to pathOf(r) }
}

private fun pathOf(node: RoutingNode): String =
    generateSequence(node) { it.parent }.map { it.selector.toString() }.filter { it.isNotEmpty() && it.startsWith("(").not() && it != "/" }
        .toList().reversed().joinToString("/", prefix = "/")

/**
 * What a released version sends and understands. [classes]: fields of every JSON class with their type, ` =` marks a default
 * value. [choices]: values of the enums and kinds of the sealed classes. [answers]: real answers of the server.
 */
@Serializable
private data class Contract(
    val paths: List<String>,
    val classes: Map<String, Map<String, String>>,
    val choices: Map<String, List<String>>,
    val answers: List<Answer>,
)

@Serializable
private data class Answer(val type: String, val content: JsonElement)

/**
 * Released versions keep working (E-82): their apps can use this server, and their saved games and reports stay readable.
 * `compat/<version>.json` holds the state of a released version.
 *
 * A failure names everything an older version cannot handle. If the break is intended, raise `MIN_CLIENT_VERSION` in case
 * old apps are affected, and enter it in [intended].
 *
 * Raising the version number makes this test ask for the file of the new version:
 * `./gradlew :server:test --tests '*CompatibilityTest*' -Pruinborn.record` writes it. An existing file is never overwritten.
 * If something changes again before the release, delete the new file and record it once more.
 */
@OptIn(ExperimentalSerializationApi::class)
class CompatibilityTest {
    /** Intended breaks: the finding without its explanation (e.g. `0.2.0 PlayerState.power`) and the reason. */
    private val intended: Map<String, String> = listOf("0.2.0", "0.3.0").flatMap { v ->
        listOf(
            "balance.ZombiesBalance.late" to "Zombies wachsen ab Stufe 20 um einen Faktor (E-122)",
            "AchievementId.BOSS_1" to "Boss (E-124)", "AchievementKind.BOSS_WINS" to "Boss (E-124)", "Cosmetic.FRAME_COLOSSUS" to "Boss (E-124)", "MapObjectKind.BOSS" to "Boss (E-124)",
            "balance.HospitalBalance.healTimeShare" to "Heilen dauert je Einheit gleich lang (E-125)", "BonusKind.HEAL_COST" to "Feldmedizin senkt die Kosten (E-125)",
            "balance.SpawnBalance.maxAttempts" to "der Spawn-Job geht alle Felder durch (E-133)",
        ).map { (what, why) -> "$v $what" to "$why, Apps vor 0.4.0 müssen aktualisieren" }
    }.toMap()

    /** Apps skip events they do not know and show a general message for an unknown error. */
    private val mayGrow = setOf("WsEvent", "ErrorCode")

    /** Only the server itself reads and writes these, in its database and configuration. */
    private val internal = setOf("ServerConfig", "TimerPayload", "EventPayload")

    private val dir = File("src/test/resources/compat")
    private val json = Json { prettyPrint = true; prettyPrintIndent = " " }

    @Test
    fun releasedVersionsKeepWorking() {
        val now = contract()
        val current = File(dir, "${ServerBuildInfo.VERSION_NAME}.json")
        if (recording && current.exists().not()) current.writeText(json.encodeToString(Contract.serializer(), now) + "\n")
        assertTrue(current.exists(), "$current fehlt, mit -Pruinborn.record aufzeichnen, siehe CompatibilityTest")
        val findings = dir.listFiles().orEmpty().sorted().flatMap { f ->
            val old = json.decodeFromString(Contract.serializer(), f.readText())
            problems(old, now).map { (what, why) -> "${f.nameWithoutExtension} $what" to why }
        }.filter { it.first !in intended }
        if (findings.isNotEmpty()) fail("Frühere Versionen kommen damit nicht zurecht:\n" + findings.joinToString("\n") { "${it.first}: ${it.second}" })
    }

    // ---------------------------------------------------------------- Comparison

    private data class Field(val text: String) {
        val optional = text.endsWith(" =")
        val nullable = text.removeSuffix(" =").endsWith("?")
        val type = text.removeSuffix(" =").removeSuffix("?")
    }

    private fun problems(old: Contract, now: Contract): List<Pair<String, String>> = buildList {
        (old.paths - now.paths.toSet()).forEach { add(it to "gibt es nicht mehr") }
        old.classes.forEach { (name, fields) ->
            val new = now.classes[name] ?: run { add(name to "gibt es nicht mehr"); return@forEach }
            fields.forEach { (f, text) -> fieldProblem(Field(text), new[f]?.let { Field(it) }, request = name.endsWith("Request"))?.let { add("$name.$f" to it) } }
            // Balance values are always complete and have no defaults in the code, balance.json holds them (E-59).
            if (name.startsWith("balance.").not()) new.filter { (f, text) -> f !in fields && Field(text).optional.not() }.forEach { (f, _) -> add("$name.$f" to "neues Feld ohne Standardwert") }
        }
        // What only requests or the server itself use may get new values, no app has to read them.
        val sent = now.classes.filterKeys { it.endsWith("Request").not() && it !in internal }.values.flatMap { it.values }
        fun reachesApps(type: String) = type !in mayGrow && sent.any { Regex("\\b$type\\b").containsMatchIn(it) }
        old.choices.forEach { (name, values) ->
            val new = now.choices[name] ?: run { add(name to "gibt es nicht mehr"); return@forEach }
            (values - new.toSet()).forEach { add("$name.$it" to "gibt es nicht mehr") }
            if (reachesApps(name)) (new - values.toSet()).forEach { add("$name.$it" to "neuer Wert, den alte Apps nicht lesen können") }
        }
        old.answers.forEachIndexed { i, a ->
            val ser = serializers[a.type] ?: run { add("answer $i ${a.type}" to "gibt es nicht mehr"); return@forEachIndexed }
            runCatching { ApiJson.encodeToJsonElement(ser, ApiJson.decodeFromJsonElement(ser, a.content)) }
                .onSuccess { new -> lost(a.content, new, a.type).forEach { add("answer $i $it" to "geht verloren oder ändert sich") } }
                .onFailure { add("answer $i ${a.type}" to "unlesbar: ${it.message?.lines()?.first()}") }
        }
    }

    private fun fieldProblem(old: Field, new: Field?, request: Boolean): String? = when {
        new == null -> "gibt es nicht mehr"
        new.type != old.type -> "ist jetzt ${new.type} statt ${old.type}"
        old.nullable && new.nullable.not() -> "darf nicht mehr fehlen"
        // A server may accept less than before, but an old app relies on everything it was promised.
        new.nullable && old.nullable.not() && request.not() -> "kann jetzt fehlen"
        old.optional && new.optional.not() -> "hat keinen Standardwert mehr"
        else -> null
    }

    /** Paths of everything in [old] that is missing or different in [new]. */
    private fun lost(old: JsonElement, new: JsonElement?, path: String): List<String> = when {
        old is JsonObject && new is JsonObject -> old.flatMap { (k, v) -> lost(v, new[k], "$path.$k") }
        old is JsonArray && new is JsonArray && old.size == new.size -> old.indices.flatMap { lost(old[it], new[it], "$path[$it]") }
        else -> if (old == new) emptyList() else listOf(path)
    }

    // ---------------------------------------------------------------- State of this version

    private fun contract(): Contract {
        val classes = sortedMapOf<String, Map<String, String>>()
        val choices = sortedMapOf<String, List<String>>()
        fun collect(d: SerialDescriptor, name: String = d.shortName()) {
            when (d.kind) {
                StructureKind.LIST, StructureKind.MAP -> (0 until d.elementsCount).forEach { collect(d.getElementDescriptor(it)) }
                SerialKind.ENUM -> choices[name] = d.elementNames.toList()
                PolymorphicKind.SEALED -> if (name !in choices) d.getElementDescriptor(1).let { kinds ->
                    choices[name] = kinds.elementNames.toList()
                    (0 until kinds.elementsCount).forEach { collect(kinds.getElementDescriptor(it), "$name/${kinds.getElementName(it)}") }
                }
                StructureKind.CLASS, StructureKind.OBJECT -> if (name !in classes) {
                    classes[name] = (0 until d.elementsCount).associate { d.getElementName(it) to d.getElementDescriptor(it).typeName() + if (d.isElementOptional(it)) " =" else "" }
                    (0 until d.elementsCount).forEach { collect(d.getElementDescriptor(it)) }
                }
                else -> Unit
            }
        }
        serializers.values.forEach { collect(it.descriptor) }
        return TestWorld().use { w -> Contract(paths(w), classes, choices, answers(w)) }
    }

    /** Classes of the balance values get a prefix, some share their name with a class of the answers. */
    private fun SerialDescriptor.shortName(): String {
        val name = serialName.removeSuffix("?")
        return (if (".shared.balance." in name) "balance." else "") + name.substringAfterLast('.')
    }

    private fun SerialDescriptor.typeName(): String = when (kind) {
        StructureKind.LIST -> "List<${getElementDescriptor(0).typeName()}>"
        StructureKind.MAP -> "Map<${getElementDescriptor(0).typeName()}, ${getElementDescriptor(1).typeName()}>"
        else -> shortName()
    } + if (isNullable) "?" else ""

    /** Serializers of all JSON classes of shared and server. The kinds of a sealed class belong to that class. */
    private val serializers: Map<String, KSerializer<Any>> by lazy {
        listOf(PlayerState::class.java, App::class.java).flatMap { classesNextTo(it) }
            .filter { it.isAnnotationPresent(Serializable::class.java) && it.superclass?.isAnnotationPresent(Serializable::class.java) != true }
            .map { serializer(it) }.groupBy { it.descriptor.shortName() }.mapValues { (name, same) -> same.singleOrNull() ?: error("$name gibt es mehrfach") }
    }

    private fun classesNextTo(c: Class<*>): List<Class<*>> {
        val place = File(c.protectionDomain.codeSource.location.toURI())
        val files = if (place.isDirectory) place.walk().map { it.relativeTo(place).invariantSeparatorsPath }.toList()
        else JarFile(place).use { jar -> jar.entries().toList().map { it.name } }
        return files.filter { it.startsWith("bayern/") && it.endsWith(".class") }.sorted().map { Class.forName(it.removeSuffix(".class").replace('/', '.'), false, c.classLoader) }
    }

    private fun paths(w: TestWorld): List<String> {
        var paths = emptyList<String>()
        testApplication {
            application {
                w.app.module(this)
                paths = endpoints().map { (method, path) -> "${method.value} $path" }.sorted()
            }
            startApplication()
        }
        return paths
    }

    /** A small world in which a lot is going on, seen by one player. */
    private fun answers(w: TestWorld): List<Answer> {
        fun player(name: String, x: Int): Long {
            val pid = w.register(name)
            w.setFixedLevels(pid, 10)
            w.setLevels(pid, Plot.LAGER to 9, Plot.R1 to 5, Plot.R2 to 5, Plot.R3 to 5)
            w.run {
                ensureHeroes(pid, 10)
                changeTroops(pid, UnitType.INFANTRY, 3, 1_000, 50)
                credit(pid, Cost(50_000, 50_000, 50_000))
                addItem(pid, ItemId.SPEED_5M, 3)
                PlayerT.update({ PlayerT.id eq pid }) { it[protectionUntil] = 0 }
            }
            w.placeBase(pid, x, 40)
            return pid
        }
        fun army(n: Int) = listOf(TroopCount(UnitType.INFANTRY, 3, n))
        val (a, b, c, d) = listOf("anna" to 30, "bert" to 34, "carl" to 38, "dora" to 42).map { (name, x) -> player(name, x) }
        val alliance = w.exec { createAlliance(a, AllianceCreateRequest("Die Ersten", "ERS", JoinMode.OPEN, "Hallo")) }
        w.exec { joinAlliance(b, alliance) }
        w.exec { allianceSettings(a, AllianceSettingsRequest(JoinMode.REQUEST, "Hallo")) }
        w.exec { joinAlliance(d, alliance) }
        fun send(kind: MarchKind, to: Pair<Int, Int>, hero: HeroId?, n: Int) =
            w.exec { startMarch(a, MarchRequest(kind, hero, if (n > 0) army(n) else emptyList(), to.first, to.second)) }
        // Over: a victory over zombies, a scouting, an attack on a player and a full field.
        send(MarchKind.ATTACK, w.placeObject(a, MapObjectKind.ZOMBIE, 1, dy = 1), HeroId.RHEA, 100)
        send(MarchKind.GATHER, w.placeObject(a, MapObjectKind.FIELD, 1, dy = 2, res = Resource.WOOD, amount = 500), HeroId.VIKTOR, 100)
        send(MarchKind.SCOUT, 38 to 40, null, 0)
        w.advance(3_600_000)
        send(MarchKind.ATTACK, 38 to 40, HeroId.RHEA, 600)
        repeat(3) { w.advance(3_600_000) }
        // Still running: timers, marches and a rally.
        w.exec { build(a, BuildRequest(Plot.LAGER)) }
        w.exec { research(a, Tech.AGRICULTURE) }
        w.exec { train(a, TrainRequest(BuildingType.BARRACKS, 1, 10)) }
        w.exec { heal(a, HealRequest(army(10))) }
        val timer = w.state(a).timers.first { it.kind == TimerKind.RESEARCH }.id
        w.exec { requestHelp(a, timer) }
        send(MarchKind.GATHER, w.placeObject(a, MapObjectKind.FIELD, 1, dy = 3, res = Resource.FOOD, amount = 50_000), HeroId.VIKTOR, 50)
        val nest = w.placeObject(a, MapObjectKind.NEST, 1, dy = 4)
        w.exec { createRally(a, RallyRequest(nest.first, nest.second, 30, HeroId.RHEA, army(50))) }
        w.run { giveAllianceGifts(alliance, 5) }
        w.exec { postChat(a, "world", "Hallo zusammen") }
        w.advance(60_000)
        return buildList {
            fun keep(value: Any) {
                val name = generateSequence<Class<*>>(value.javaClass) { it.superclass }.last { it.isAnnotationPresent(Serializable::class.java) }.simpleName
                add(Answer(name, ApiJson.encodeToJsonElement(serializers.getValue(name), value)))
            }
            keep(w.state(a))
            keep(w.exec { ok(mapSnapshot(a)) }.let { m -> m.copy(objects = m.objects.groupBy { it.kind }.values.flatMap { it.take(2) }) })
            w.exec { ok(reportList(a, null, 50)) }.map { r -> w.exec { openReport(a, r.id) } }.distinctBy { it.kind to it.title }.forEach { keep(it) }
            keep(w.exec { allianceDetail(b, alliance) })
            w.exec { allianceRequests(a) }.forEach { keep(it) }
            w.exec { helpRequests(b) }.forEach { keep(it) }
            w.exec { ok(giftList(a)) }.forEach { keep(it) }
            w.exec { ok(alliRallies(b)) }.forEach { keep(it) }
            w.exec { ok(searchAlliances(c, null)) }.forEach { keep(it) }
            keep(w.exec { ranking(a, "player-power") })
            keep(w.exec { profile(a) })
            keep(w.exec { ok(outpostsView(a)) })
            w.exec { chatHistory(a, "world", null, 10) }.forEach { keep(it) }
            keep(w.exec { ok(adminView()) })
            keep(WsEvent.StateChanged)
            keep(WsEvent.Incoming(1, "carl", MarchKind.ATTACK, w.clock.now()))
        }
    }
}
