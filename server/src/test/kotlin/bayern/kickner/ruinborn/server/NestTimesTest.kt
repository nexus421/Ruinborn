package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.rules.MS_PER_HOUR
import java.time.Instant
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll

/** New nests come at fixed times, so alliances can plan for them and compete (E-108). The test starts at 12:00 in Berlin. */
class NestTimesTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun count(kind: MapObjectKind) = w.exec { ok(MapObjectT.selectAll().where { MapObjectT.kind eq kind }.count().toInt()) }
    private fun beat(kind: MapObjectKind) = w.run { MapObjectT.deleteWhere { MapObjectT.kind eq kind } }
    private val all = w.balance.spawn.zones.sumOf { it.nests.count }

    private fun hour() = Instant.ofEpochMilli(w.clock.now()).atZone(ZoneId.of("Europe/Berlin")).hour

    @Test
    fun aNewWorldHasNests() = assertEquals(all, count(MapObjectKind.NEST))

    @Test
    fun beatenNestsComeBackAtTheNextFixedTime() {
        assertEquals(12, hour())
        w.advance(10 * 60_000)
        beat(MapObjectKind.NEST)
        beat(MapObjectKind.ZOMBIE)
        w.advance(3 * MS_PER_HOUR + 40 * 60_000)
        assertEquals(0, count(MapObjectKind.NEST), "um 15:50 noch keine")
        assertEquals(w.balance.spawn.zones.sumOf { it.zombies.count }, count(MapObjectKind.ZOMBIE), "Zombies kommen weiter alle fünf Minuten")
        w.advance(20 * 60_000)
        assertEquals(all, count(MapObjectKind.NEST), "nach 16:00")
        beat(MapObjectKind.NEST)
        w.advance(MS_PER_HOUR)
        assertEquals(0, count(MapObjectKind.NEST), "bis 20:00 keine weiteren")
        w.advance(3 * MS_PER_HOUR)
        assertEquals(all, count(MapObjectKind.NEST))
    }

    @Test
    fun aRestartBringsNoExtraNests() {
        w.advance(10 * 60_000)
        beat(MapObjectKind.NEST)
        w.restart()
        w.advance(10 * 60_000)
        assertEquals(0, count(MapObjectKind.NEST))
    }

    @Test
    fun aMissedTimeIsMadeUpForOnce() {
        w.advance(10 * 60_000)
        beat(MapObjectKind.NEST)
        kotlinx.coroutines.runBlocking { w.app.stop() }
        w.clock.advance(9 * MS_PER_HOUR)
        w.restart()
        w.advance(10 * 60_000)
        assertEquals(all, count(MapObjectKind.NEST))
    }
}
