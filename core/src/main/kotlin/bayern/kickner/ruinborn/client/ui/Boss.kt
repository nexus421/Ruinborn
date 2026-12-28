package bayern.kickner.ruinborn.client.ui

import bayern.kickner.ruinborn.shared.dto.BossDto
import bayern.kickner.ruinborn.shared.rules.MonsterStats
import kotlin.math.ceil
import kotlin.math.floor

/** Whether the boss stands on the map already (E-124). */
val BossDto.isHere: Boolean get() = objectId != null

/** How much is left of the boss, 0 to 1. */
val BossDto.leftShare: Double get() = if (unitsAtStart == 0) 1.0 else unitsLeft.toDouble() / unitsAtStart

/** What is left of it, for the forecast. */
val BossDto.stats: MonsterStats get() = MonsterStats(unitsLeft, atk, def, hp)

val BossDto.powerLeft: Long get() = (power * leftShare).toLong()

/** What is left, e.g. "64 %". Rounded up, so the boss never shows 0 % while it stands. */
fun bossPercent(share: Double): String = Fmt.percent(ceil(share * 100 - 1e-9).coerceAtLeast(1.0) / 100)

/** What a battle has done to it. Rounded down, so both numbers together are 100 %. */
fun bossDone(share: Double): String = Fmt.percent(floor(share * 100 + 1e-9) / 100)
