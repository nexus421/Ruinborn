package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.dialog.ProfileDialog
import bayern.kickner.ruinborn.client.dialog.RankingGroup
import bayern.kickner.ruinborn.client.dialog.RankingsDialog
import bayern.kickner.ruinborn.shared.ApiJson
import bayern.kickner.ruinborn.shared.dto.RankingDto
import bayern.kickner.ruinborn.shared.dto.RankingEntryDto
import bayern.kickner.ruinborn.shared.model.Stat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The rankings with their groups and the running week (E-130). */
class RankingsTest {
    private val asked = mutableListOf<String>()
    private val lena = RankingEntryDto(1, ENEMY, "Lena", 5_210, "RAT")
    private val me = RankingEntryDto(2, ME, "max", 3_480, "FLK")

    private fun open(world: World = normalWorld, entries: List<RankingEntryDto> = listOf(lena, me), own: RankingEntryDto? = me) {
        asked.clear()
        TestApp.start(world.state) { s ->
            val kind = s.path.substringAfter("/api/rankings/", "")
            if (kind.isEmpty()) return@start world.answer(s)
            asked += kind
            ApiJson.encodeToString(RankingDto.serializer(), RankingDto(kind, entries, own))
        }
        TestApp.open { RankingsDialog(it) }
    }

    private fun texts() = TestApp.dialog!!.texts().map { it.shown() }

    @Test
    fun everyListOfTheServerCanBeReached() {
        open()
        assertEquals(listOf("player-power"), asked)
        assertFalse("Diese Woche" in texts(), "Macht wird nicht je Woche gezählt")
        listOf("Kills", "Beute", "Zombies", "Bosse").forEach { TestApp.tap(it) }
        TestApp.tap("Insgesamt")
        TestApp.tap("Allianzen")
        listOf("Kills", "Bosse").forEach { TestApp.tap(it) }
        TestApp.tap("Diese Woche")
        TestApp.tap("Meine Allianz")
        assertEquals(
            listOf(
                "player-power", "kills-week", "plunder-week", "zombies-week", "bosses-week", "bosses", "alliance-power", "alliance-kills", "alliance-bosses", "alliance-bosses-week",
                "support-week",
            ),
            asked,
        )
        // Nothing the server counts is missing.
        assertEquals(Stat.entries.map { it.name.lowercase() }.toSet(), RankingGroup.entries.flatMap { it.lists }.map { it.removePrefix("alliance-") }.toSet() - setOf("player-power", "power", "siege"))
    }

    @Test
    fun aTapShowsThePlayer() {
        open()
        TestApp.tap("Kills")
        assertTrue("Dein Platz: 2 (3.480)" in texts() && "[RAT] Lena" in texts() && "5.210" in texts(), "${texts()}")
        TestApp.tap("[RAT] Lena")
        assertIs<ProfileDialog>(TestApp.dialog)
    }

    @Test
    fun allianceListsAreAboutTheAlliance() {
        open(entries = listOf(RankingEntryDto(1, 5, "Falken", 9_000, "FLK")), own = RankingEntryDto(1, 5, "Falken", 9_000, "FLK"))
        TestApp.tap("Allianzen")
        assertTrue("Platz deiner Allianz: 1 (9.000)" in texts() && "[FLK] Falken" in texts(), "${texts()}")
        TestApp.tap("[FLK] Falken")
        assertIs<RankingsDialog>(TestApp.dialog, "eine Allianz ist kein Spieler")
    }

    @Test
    fun anEmptyListSaysSo() {
        open(entries = emptyList(), own = null)
        TestApp.tap("Bosse")
        assertTrue("Diese Woche steht hier noch niemand." in texts(), "${texts()}")
        TestApp.tap("Insgesamt")
        assertTrue("Hier steht noch niemand." in texts(), "${texts()}")
        assertFalse(texts().any { it.startsWith("Dein Platz") })
    }

    @Test
    fun whoeverIsNotOnTheListIsTold() {
        open(entries = listOf(lena), own = null)
        TestApp.tap("Beute")
        assertTrue("Du stehst noch nicht auf dieser Liste." in texts(), "${texts()}")
        TestApp.tap("Allianzen")
        assertTrue("Deine Allianz steht noch nicht auf dieser Liste." in texts(), "${texts()}")
        open(normalWorld.with { it.copy(alliance = null) }, listOf(lena), own = null)
        TestApp.tap("Allianzen")
        assertFalse(texts().any { "steht noch nicht" in it }, "ohne Allianz fehlt keine: ${texts()}")
    }

    /** On a slow line the answer for the first list comes when the player looks at another one already. */
    @Test
    fun aLateAnswerLeavesTheShownListAlone() {
        asked.clear()
        val powerIsAsked = CountDownLatch(1)
        val killsAreThere = CountDownLatch(1)
        TestApp.start(normalWorld.state) { s ->
            val kind = s.path.substringAfter("/api/rankings/", "")
            synchronized(asked) { asked += kind }
            if (kind == "player-power") {
                powerIsAsked.countDown()
                killsAreThere.await(5, TimeUnit.SECONDS)
            }
            if (kind == "kills-week") Thread { Thread.sleep(200); killsAreThere.countDown() }.start()
            ApiJson.encodeToString(RankingDto.serializer(), RankingDto(kind, listOf(lena.copy(value = if (kind == "player-power") 777 else 555)), me))
        }
        RankingsDialog(TestApp.game).show(TestApp.stage)
        // Requests run in parallel. Without waiting the second one is sometimes the first to arrive.
        assertTrue(powerIsAsked.await(5, TimeUnit.SECONDS), "die erste Liste wird geholt")
        TestApp.tap("Kills")
        assertTrue("555" in texts() && "777" !in texts(), "${texts()}")
        assertEquals(listOf("player-power", "kills-week"), asked, "nichts wird doppelt geholt")
        TestApp.tap("Macht")
        assertTrue("777" in texts(), "${texts()}")
        assertEquals(2, asked.size, "beide Listen sind schon da")
    }

    @Test
    fun withoutAnAllianceThereAreNoHelpersToCompare() {
        open(normalWorld.with { it.copy(alliance = null) })
        TestApp.tap("Meine Allianz")
        assertTrue(texts().any { "nur in einer Allianz" in it }, "${texts()}")
        assertEquals(listOf("player-power"), asked, "danach wird der Server nicht gefragt")
    }
}
