package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.shared.model.MapObjectKind

/** From the feet of the boss to its horns, in units. */
const val BOSS_HEIGHT = 160f

/** Height of its bar without the line around it, in units at label scale 1. */
const val BOSS_BAR = 28f
private const val BAR_EDGE = 2f

/** The badge of a battle swells a little, this is half its height with some air. */
private const val BADGE_HALF = 28f

/** Middle of the bar of the boss above its feet. [scale] is the one of the labels. */
fun bossBarY(scale: Float): Float = BOSS_HEIGHT + 20f * scale

fun bossBarTop(scale: Float): Float = bossBarY(scale) + (BOSS_BAR / 2 + BAR_EDGE) * scale

/** Middle of the badge with the sword above the ground. At the boss it is over the bar, so its face stays free. */
fun battleBadgeY(kind: MapObjectKind?, scale: Float): Float =
    if (kind == MapObjectKind.BOSS) bossBarTop(scale) + BADGE_HALF * scale else 66f + 14f * scale
