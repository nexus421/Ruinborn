package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.UnitSprite

/** One figure of a zombie group and where it stands around the middle of the tile. */
class GroupMember(val unit: UnitSprite, val dx: Float, val dy: Float)

/** Every five levels the groups look different: a leader in front, weaker zombies behind it (E-123). */
fun zombieGroup(level: Int): List<GroupMember> = STAGES[((level - 1) / LEVELS_PER_STAGE).coerceIn(STAGES.indices)]

/** More figures for stronger groups. */
fun hordeSize(level: Int): Int = zombieGroup(level).size

private const val LEVELS_PER_STAGE = 5

/** From back to front, the leader is the last one. */
private fun group(left: UnitSprite, right: UnitSprite, leader: UnitSprite) =
    listOf(GroupMember(left, -0.48f, 0.08f), GroupMember(right, 0.08f, -0.48f), GroupMember(leader, 0.08f, 0.08f))

private val STAGES: List<List<GroupMember>> = listOf(
    listOf(GroupMember(UnitSprite.ZOMBIE, -0.36f, -0.05f), GroupMember(UnitSprite.ZOMBIE, 0.18f, -0.02f)),
    group(UnitSprite.BITER, UnitSprite.ZOMBIE, UnitSprite.BITER),
    group(UnitSprite.BITER, UnitSprite.ARMORED, UnitSprite.ARMORED),
    group(UnitSprite.ARMORED, UnitSprite.ARMORED, UnitSprite.BASHER),
    group(UnitSprite.BASHER, UnitSprite.BASHER, UnitSprite.MUTANT),
    group(UnitSprite.MUTANT, UnitSprite.MUTANT, UnitSprite.NIGHTMARE),
)
