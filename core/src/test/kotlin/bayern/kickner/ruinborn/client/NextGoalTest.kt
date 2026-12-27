package bayern.kickner.ruinborn.client

import bayern.kickner.ruinborn.client.ui.nextGoal
import bayern.kickner.ruinborn.shared.dto.AchievementDto
import bayern.kickner.ruinborn.shared.model.AchievementId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The next goal is always something a player can reach alone, as long as there is anything (E-95). */
class NextGoalTest {
    private fun goal(done: Set<AchievementId>) =
        testPlayer(hq = 10).copy(achievements = AchievementId.entries.map { AchievementDto(it, 0, 1, completed = it in done, claimed = false) }).nextGoal()?.id

    private val beforeScouting = AchievementId.entries.takeWhile { it != AchievementId.SCOUT_PLAYER }.toSet()

    @Test
    fun goalsComeInOrder() {
        assertEquals(AchievementId.HQ_2, goal(emptySet()))
        assertEquals(beforeScouting.last(), goal(beforeScouting - beforeScouting.last()))
    }

    @Test
    fun scoutingAPlayerDoesNotHoldUpTheRest() = assertEquals(AchievementId.RALLY_FIGHT, goal(beforeScouting))

    @Test
    fun scoutingIsTheVeryLastGoal() {
        assertEquals(AchievementId.SCOUT_PLAYER, goal(AchievementId.entries.toSet() - AchievementId.SCOUT_PLAYER))
        assertNull(goal(AchievementId.entries.toSet()))
    }
}
