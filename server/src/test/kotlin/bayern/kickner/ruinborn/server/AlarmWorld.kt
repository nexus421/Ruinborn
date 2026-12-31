package bayern.kickner.ruinborn.server

import bayern.kickner.ruinborn.server.db.ServerMetaT
import bayern.kickner.ruinborn.server.engine.ALARM_WEEK_KEY
import bayern.kickner.ruinborn.server.engine.dayKey
import bayern.kickner.ruinborn.server.engine.openAlarm
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import org.jetbrains.exposed.v1.jdbc.upsert

/** The alarm of this week comes on [day], 1 = Monday, with the horde number [plan]. */
fun TestWorld.alarmOn(day: Int, plan: Int = 1) = run {
    val monday = LocalDate.parse(dayKey()).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    ServerMetaT.upsert {
        it[key] = ALARM_WEEK_KEY
        it[value] = "$monday:$day:$plan"
    }
}

/** Day of the week after the last daily reset. */
val TestWorld.today: Int get() = exec { bayern.kickner.ruinborn.server.engine.ok(LocalDate.parse(dayKey()).dayOfWeek.value) }

/** An alarm for [pid] that begins right now. */
fun TestWorld.beginAlarm(pid: Long, plan: Int = 1) {
    alarmOn(today, plan)
    exec { openAlarm(pid) }
}

const val MIN = 60_000L
const val HOURS = 60 * MIN
