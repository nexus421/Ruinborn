package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.MapObjectT
import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.server.engine.changeTroops
import bayern.kickner.ruinborn.server.engine.mapObjectAt
import bayern.kickner.ruinborn.server.engine.ok
import bayern.kickner.ruinborn.server.engine.onSpawn
import bayern.kickner.ruinborn.server.engine.recall
import bayern.kickner.ruinborn.server.engine.startMarch
import bayern.kickner.ruinborn.shared.dto.MarchRequest
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.MapObjectKind
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.UnitType
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

/** Remains of fields make room for new ones as soon as nobody uses them (E-119). */
class FieldRemnantTest {
    private val w = TestWorld()

    @AfterTest
    fun tearDown() = w.close()

    private fun player(name: String, x: Int, y: Int): Long {
        val id = w.register(name)
        w.placeBase(id, x, y)
        w.run {
            changeTroops(id, UnitType.INFANTRY, 1, 300, 0)
            PlayerT.update({ PlayerT.id eq id }) { it[protectionUntil] = 0 }
        }
        return id
    }

    private fun field(near: Long, dx: Int, amount: Long, res: Resource = Resource.WOOD) =
        w.placeObject(near, MapObjectKind.FIELD, 1, dx = dx, res = res, amount = amount)

    private fun at(p: Pair<Int, Int>) = w.exec { ok(mapObjectAt(p.first, p.second)) }

    private fun fields(zone: Int) = w.exec { ok(MapObjectT.selectAll().where { (MapObjectT.kind eq MapObjectKind.FIELD) and (MapObjectT.zone eq zone) }.count().toInt()) }

    private fun march(pid: Long, kind: MarchKind, to: Pair<Int, Int>) =
        w.exec { startMarch(pid, MarchRequest(kind, HeroId.RHEA, listOf(TroopCount(UnitType.INFANTRY, 1, 50)), to.first, to.second)) }

    @Test
    fun aFieldBelowThirtyPercentMakesRoomForANewOne() {
        val a = player("anna", 20, 40)
        val full = w.app.game.rules.fieldStock(1, Resource.WOOD)
        assertEquals(30_000, full)
        val rest = field(a, 2, 8_999)
        val enough = field(a, 3, 9_000)
        val steelRest = field(a, 4, 4_499, Resource.STEEL)
        val steelEnough = field(a, 5, 4_500, Resource.STEEL)
        val target = w.balance.spawn.zones.first { it.zone == 1 }.fields.count
        w.run { onSpawn() }
        assertNull(at(rest))
        assertNull(at(steelRest))
        assertEquals(9_000, at(enough)?.amount)
        assertEquals(4_500, at(steelEnough)?.amount)
        assertEquals(maxOf(target, fields(1)), fields(1), "neue Felder kommen im selben Lauf")
    }

    @Test
    fun whoeverGathersOrMarchesThereKeepsIt() {
        val a = player("anna", 20, 40)
        val b = player("bert", 20, 44)
        val f = field(a, 6, 8_000)
        val id = march(a, MarchKind.GATHER, f)
        w.run { onSpawn() }
        assertNotNull(at(f), "ein Marsch ist unterwegs")
        w.advance(w.state(a).marches.single().arriveAt - w.clock.now())
        assertEquals(MarchState.GATHERING, w.state(a).marches.single().state)
        march(b, MarchKind.ATTACK, f)
        w.run { onSpawn() }
        assertNotNull(at(f), "jemand sammelt")
        w.exec { recall(a, id) }
        w.run { onSpawn() }
        assertNotNull(at(f), "ein Angriff ist noch dorthin unterwegs")
        val attack = w.state(b).marches.single().id
        w.exec { recall(b, attack) }
        w.run { onSpawn() }
        assertNull(at(f), "niemand braucht es mehr")
    }
}
