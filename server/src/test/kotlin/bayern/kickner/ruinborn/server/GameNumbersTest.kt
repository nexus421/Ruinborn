package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.shared.balance.BalanceCodec
import bayern.kickner.ruinborn.shared.balance.Cost
import bayern.kickner.ruinborn.shared.balance.DefaultBalance
import bayern.kickner.ruinborn.shared.combat.zombieForecast
import bayern.kickner.ruinborn.shared.model.AllianceTech
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import bayern.kickner.ruinborn.shared.rules.Rules
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.math.BigDecimal
import java.math.MathContext
import kotlin.test.Test
import kotlin.test.fail

/** `true` with `-Pruinborn.record`: the stored files are renewed instead of compared. */
val recording: Boolean get() = System.getProperty("ruinborn.record") != null

/**
 * No number of the game changes unnoticed (E-82). `numbers.txt` holds every value of `balance.json` and what the rules make
 * of them: costs, times, strengths and rewards at chosen levels.
 *
 * If a change is intended, `./gradlew :server:test --tests '*GameNumbersTest*' -Pruinborn.record` renews the file. The diff
 * then shows everything the change does to the game.
 */
class GameNumbersTest {
    private val file = File("src/test/resources/numbers.txt")
    private val rules = Rules(BalanceCodec.default)
    private val levels = listOf(1, 2, 3, 5, 10, 15, 20, 25, 30, 40, 50, 75, 100)

    @Test
    fun onlyConfirmedNumbersChange() {
        val now = balanceValues() + computed()
        if (recording) return file.writeText(now.entries.joinToString("\n", postfix = "\n") { "${it.key} = ${it.value}" })
        val stored = file.readLines().filter { it.isNotBlank() }.associate { it.substringBefore(" = ") to it.substringAfter(" = ") }
        val changes = (stored.keys + now.keys).filter { stored[it] != now[it] }.map { "$it: ${stored[it] ?: "neu"} → ${now[it] ?: "entfernt"}" }
        if (changes.isNotEmpty()) fail(
            "${changes.size} Zahlen haben sich geändert:\n" + changes.take(40).joinToString("\n") +
                "\nGewollt? Dann mit -Pruinborn.record bestätigen, siehe GameNumbersTest.",
        )
    }

    private fun balanceValues(): Map<String, String> = buildMap {
        fun add(path: String, e: JsonElement) {
            when (e) {
                is JsonObject -> e.forEach { (k, v) -> add("$path.$k", v) }
                is JsonArray -> {
                    val names = e.map { it.name() }
                    e.forEachIndexed { i, v -> add("$path[${names[i].takeIf { n -> n != null && names.count { it == n } == 1 } ?: i}]", v) }
                }
                is JsonPrimitive -> put(path, e.content)
            }
        }
        add("balance", Json.parseToJsonElement(DefaultBalance.JSON))
    }

    private fun JsonElement.name(): String? = (this as? JsonObject)?.let { o -> listOf("id", "item").firstNotNullOfOrNull { (o[it] as? JsonPrimitive)?.content } }

    /** The result of the rules without any bonus and with gameSpeed 1. */
    private fun computed(): Map<String, String> = buildMap {
        fun add(what: String, level: Any, value: Any?) = put("$what $level", rounded(value.toString()))
        BuildingType.entries.forEach { b ->
            levels.forEach { l ->
                add("build $b", l, "${rules.buildingCost(b, l).text()}, ${rules.buildingTimeMs(b, l) / 1000} s")
                if (b.isResource) add("production $b", l, rules.productionPerHour(b, l))
                if (b.trains != null) add("order $b", l, rules.orderSize(b, l))
            }
        }
        levels.forEach { l ->
            add("storage", l, rules.storageCapacity(l).let { "$it, protected ${rules.protectedAmount(it)}" })
            add("hospital", l, rules.hospitalCapacity(l))
            add("march size", l, rules.marchSize(l))
            add("alliance center", l, "helps ${rules.helpMax(l)}, reinforcements ${rules.reinforceCapacity(l)}")
            add("wall defense", l, rules.wallDefenseBonus(l))
            add("build queues", l, rules.buildQueues(l))
            add("hq blocker", l, rules.hqBlocker(emptyMap(), l))
            add("daily chest", l, rules.dailyChestAmount(l))
            add("level gap", l, "attacks down to HQ ${(1..100).first { rules.levelGapBlocks(l, it).not() }}")
            add("hero xp", l, rules.heroXpForNext(l))
        }
        (1..100).forEach { l -> add("hq gift", l, rules.hqGift(l).joinToString { listOfNotNull(it.item, it.count, it.chest, it.chestAmount).joinToString(" ") }) }
        levels.filter { it <= rules.balance.research.maxLevel }.forEach { l ->
            add("research", l, "${rules.researchCost(l).text()}, ${rules.researchTimeMs(l) / 1000} s, lab ${rules.labRequiredFor(l)}")
        }
        UnitType.entries.forEach { u ->
            (1..rules.balance.tiers.maxTier).forEach { t ->
                val some = listOf(TroopCount(u, t, 100))
                add("troops $u", "T$t", rules.unitStats(u, t).let { "atk ${it.atk}, def ${it.def}, hp ${it.hp}, load ${it.load}, power ${it.power}, ${it.secPerTile} s per tile" })
                add("100 troops $u", "T$t", "train ${rules.trainCost(u, t, 100).text()}, ${rules.trainTimeMs(u, t, 100) / 1000} s, heal ${rules.healCost(some).text()}, ${rules.healTimeMs(some) / 1000} s")
            }
        }
        val army = listOf(TroopCount(UnitType.INFANTRY, 1, 500), TroopCount(UnitType.SHOOTER, 3, 500), TroopCount(UnitType.VEHICLE, 5, 500))
        add("army", "of 1500", "power ${rules.power(army)}, load ${rules.load(army)}, player power ${rules.playerPower(army, 10, 10, 10)}")
        (1..rules.balance.zombies.maxLevel).forEach { l ->
            add("zombie", l, "${rules.zombie(l)}, power ${rules.zombie(l).power}, ${rules.zombieReward(l).let { "${it.value.text()}, xp ${it.heroXp}" }}, first win ${rules.firstWinReward(l).joinToString { "${it.item} ${it.count}" }}")
            add("fight army against zombie", l, rules.zombieForecast(army, Bonuses.NONE, l))
        }
        (1..rules.balance.nests.maxLevel).forEach { l ->
            val r = rules.nestReward(l)
            add("nest", l, "${rules.nest(l)}, ${r.value.text()}, ${r.speedups} ${r.speedupItem}, xp ${r.heroXp}, pot for three ${rules.nestPot(l, listOf(500, 1_500, 1)).text()}")
        }
        (rules.balance.fields.minLevel..rules.balance.fields.maxLevel).forEach { l ->
            Resource.entries.forEach { r -> add("field $r", l, "stock ${rules.fieldStock(l, r)}, ${rules.gatherRatePerHour(l, r)} per h, needs production ${rules.fieldNeedsProduction(l)}") }
        }
        AllianceTech.entries.forEach { t -> (0..5).forEach { l -> add("donation $t", l, rules.donationCost(t, l).text()) } }
        (0..5).forEach { l -> add("alliance places", l, rules.allianceMemberLimit(l)) }
        listOf(1L, 10, 100, 1_000).forEach { h -> add("alliance help for hours", h, "${rules.helpReductionMs(h * MS_PER_HOUR) / 1000} s") }
        ItemId.entries.filter { it.isSpeedup }.forEach { add("speedup", it, "${rules.speedupMs(it) / 1000} s") }
        (0..100 step 10).forEach { x -> add("zone at y 50, x", x, rules.zoneOf(x, 50)) }
        HeroId.entries.forEach { add("hero", it, "from HQ ${rules.heroUnlockHq(it)}") }
        rules.balance.outposts.sites.forEach { s -> add("outpost threat ${s.id}", "after 0, 3, 99 hordes", listOf(0, 3, 99).map { rules.outpostThreat(s, it) }) }
    }

    private fun Cost.text() = "$food/$wood/$steel"

    /** Eight digits are enough, the last ones of a power may depend on the processor. */
    private fun rounded(text: String) = Regex("-?\\d+\\.\\d+(E-?\\d+)?").replace(text) {
        BigDecimal(it.value).round(MathContext(8)).stripTrailingZeros().toPlainString()
    }
}
