package bayern.kickner.ruinborn.shared

import bayern.kickner.ruinborn.shared.balance.Balance
import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.DefaultBalance
import bayern.kickner.ruinborn.shared.balance.validate
import bayern.kickner.ruinborn.shared.dto.BattleReport
import bayern.kickner.ruinborn.shared.dto.ReportDto
import bayern.kickner.ruinborn.shared.dto.ReportPayload
import bayern.kickner.ruinborn.shared.dto.SystemReport
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.ReportKind
import bayern.kickner.ruinborn.shared.rules.Validation
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BalanceAndDtoTest {
    private val b = BalanceCodec.default

    @Test
    fun defaultBalanceIsValid() {
        assertEquals(emptyList(), b.validate())
        assertEquals(32, b.achievements.size)
        assertEquals(15, b.research.techs.size)
    }

    private fun loaded(text: String): Balance = BalanceCodec.load(text).let { (balance, problems) -> assertNotNull(balance, problems.toString()) }
    private fun problems(text: String): List<String> = BalanceCodec.load(text).let { (balance, problems) -> assertNull(balance); problems }

    @Test
    fun withoutOwnValuesTheDefaultCounts() {
        assertEquals(b, loaded("{}"))
        assertEquals(b, loaded(" \n"))
        assertEquals(b, loaded(DefaultBalance.JSON))
    }

    @Test
    fun ownValuesChangeOnlyWhatTheyName() {
        val own = loaded("""{ "hqMaxGap": 8, "buildings": { "FARM": { "prodPerHour": 150 } } }""")
        val farm = b.buildings.getValue(BuildingType.FARM)
        assertEquals(b.copy(hqMaxGap = 8, buildings = b.buildings + (BuildingType.FARM to farm.copy(prodPerHour = 150.0))), own)
    }

    @Test
    fun ownListsReplaceTheDefault() {
        assertEquals(b.copy(rally = b.rally.copy(waitMinutes = listOf(2, 60))), loaded("""{ "rally": { "waitMinutes": [2, 60] } }"""))
        assertEquals(b.copy(shop = emptyList()), loaded("""{ "shop": [] }"""))
    }

    @Test
    fun nullRemovesAnEntry() {
        val item = b.start.items.keys.first()
        assertEquals(b.copy(start = b.start.copy(items = b.start.items - item)), loaded("""{ "start": { "items": { "${item.name}": null } } }"""))
    }

    @Test
    fun typoInOwnValuesIsNamed() {
        val p = problems("""{ "rally": { "waitMinuten": [5] } }""").single()
        assertTrue(p.startsWith("balance.json unlesbar") && "waitMinuten" in p && p.length < 300, p)
    }

    @Test
    fun unreadableOwnValuesAreRejected() {
        listOf("[]", "5", "{", """{ "hqMaxGap": "viel" }""", """{ "hqMaxGap": null }""", """{ "rally": 5 }""").forEach {
            assertTrue(problems(it).single().startsWith("balance.json unlesbar"), it)
        }
    }

    @Test
    fun negativeValueIsRejected() {
        assertTrue(problems("""{ "combat": { "maxRounds": -1 } }""").any { "combat.maxRounds" in it })
    }

    /** Calls [change] for every value inside [e] that is a number or, with [entries], for every entry of an object. */
    private fun variants(e: JsonElement, path: String, entries: Boolean): List<Pair<String, JsonElement>> = when (e) {
        is JsonObject -> e.flatMap { (k, v) ->
            (if (entries) listOf("$path.$k" to JsonObject(e - k)) else emptyList()) +
                variants(v, "$path.$k", entries).map { (p, new) -> p to JsonObject(e + (k to new)) }
        }
        is JsonArray -> e.flatMapIndexed { i, v -> variants(v, "$path[$i]", entries).map { (p, new) -> p to JsonArray(e.toMutableList().also { it[i] = new }) } }
        is JsonPrimitive -> if (entries.not() && e.isString.not() && e.doubleOrNull != null) listOf(path to JsonPrimitive(-1)) else emptyList()
    }

    @Test
    fun everyNumberIsChecked() {
        val accepted = variants(Json.parseToJsonElement(DefaultBalance.JSON), "", false)
            .also { assertTrue(it.size > 600) }
            .filter { (_, own) -> BalanceCodec.load(own.toString()).second.isEmpty() }.map { it.first }
        // −1 is the default of the laboratory. There are no nests in the outer zone, so their levels do not matter.
        assertEquals(listOf(".buildings.LAB.labOffset", ".spawn.zones[0].nests.minLevel", ".spawn.zones[0].nests.maxLevel"), accepted, "−1 wird angenommen")
    }

    @Test
    fun missingEntryIsNamedAndNeverCrashes() {
        val all = variants(Json.parseToJsonElement(DefaultBalance.JSON), "", true)
        val crashed = all.filter { (_, own) -> runCatching { BalanceCodec.decode(own.toString()).validate() }.exceptionOrNull().let { it != null && it !is SerializationException } }
        assertEquals(emptyList(), crashed.map { it.first }, "Absturz statt Fehlermeldung")
        assertTrue(problems("""{ "start": { "buildings": { "HQ": null } } }""").any { "start.buildings.HQ" in it })
        // Lists of everything the game knows must stay complete.
        val required = listOf("buildings", "resourcePlots", "units", "research.techs", "heroes.heroes", "relocation.minHqByZone", "combat.counters", "items.speedups",
            "items.chests", "items.shields", "items.heroBooks", "daily.tasks", "allianceTech.categories").map { Regex("\\." + it.replace(".", "\\.") + "\\.[A-Z0-9_]+") }
        val entries = all.filter { (path, _) -> required.any { it.matches(path) } }
        assertTrue(entries.size > 80, "${entries.size}")
        assertEquals(emptyList(), entries.filter { (_, own) -> BalanceCodec.decode(own.toString()).validate().isEmpty() }.map { it.first }, "fehlt unbemerkt")
    }

    @Test
    fun missingEffectIsRejected() {
        assertTrue(problems("""{ "buildings": { "WALL": { "defensePerLevel": null } } }""").any { "defensePerLevel" in it })
    }

    @Test
    fun balanceRoundTrip() {
        assertEquals(b, BalanceCodec.decode(BalanceCodec.encode(b)))
        assertEquals(b, BalanceCodec.decodeLenient(DefaultBalance.JSON.replace("\"version\": 1,", "\"version\": 1, \"neu\": 5,")))
    }

    @Test
    fun wsEventHasConceptFormat() {
        val text = ApiJson.encodeToString(WsEvent.serializer(), WsEvent.Incoming(12, "Max", MarchKind.ATTACK, 1_790_000_000_000))
        assertEquals("""{"type":"incoming","marchId":12,"attacker":"Max","kind":"ATTACK","arriveAt":1790000000000}""", text)
        assertEquals("""{"type":"state_changed"}""", ApiJson.encodeToString(WsEvent.serializer(), WsEvent.StateChanged))
        assertIs<WsEvent.AllianceChanged>(ApiJson.decodeFromString(WsEvent.serializer(), """{"type":"alliance_changed","extra":1}"""))
    }

    @Test
    fun reportPayloadIsPolymorphic() {
        val dto = ReportDto(1, ReportKind.SYSTEM, 5, false, "Hallo", SystemReport("Titel", "Text"))
        val text = ApiJson.encodeToString(ReportDto.serializer(), dto)
        assertEquals(dto, ApiJson.decodeFromString(ReportDto.serializer(), text))
        val battle: ReportPayload = BattleReport(
            at = 1, x = 2, y = 3, marchKind = MarchKind.ATTACK, targetKind = MapObjectKind.ZOMBIE, isAttacker = true,
            won = true, attackerWon = true, fought = true, rounds = 3, attackers = emptyList(), defenders = emptyList(),
        )
        val bt = ApiJson.encodeToString(ReportPayload.serializer(), battle)
        assertTrue(bt.startsWith("""{"type":"battle""""))
        assertEquals(battle, ApiJson.decodeFromString(ReportPayload.serializer(), bt))
    }

    @Test
    fun validationRules() {
        assertNull(Validation.username("Max_01"))
        assertNotNull(Validation.username("ab"))
        assertNotNull(Validation.username("x".repeat(17)))
        assertNotNull(Validation.username("Mäx"))
        assertNull(Validation.password("12345678"))
        assertNotNull(Validation.password("1234567"))
        assertNull(Validation.allianceName(b, "Die Überlebenden 7"))
        assertNotNull(Validation.allianceName(b, "Ab"))
        assertNotNull(Validation.allianceName(b, " Abc"))
        assertNotNull(Validation.allianceName(b, "Abc!"))
        assertNull(Validation.allianceTag(b, "R2D"))
        assertNotNull(Validation.allianceTag(b, "r2d"))
        assertNotNull(Validation.allianceTag(b, "ABCD"))
        assertNull(Validation.chatText(b, "Hallo"))
        assertNotNull(Validation.chatText(b, "   "))
        assertNotNull(Validation.chatText(b, "x".repeat(301)))
    }
}
