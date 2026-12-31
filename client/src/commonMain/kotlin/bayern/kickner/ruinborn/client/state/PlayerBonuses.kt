package bayern.kickner.ruinborn.client.state

import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.Rules

/** Research plus everything the alliance gives: progress and outposts. */
fun PlayerState.allBonuses(rules: Rules): Bonuses = Bonuses.research(rules.balance, research.associate { it.tech to it.level }) + Bonuses.of(allianceBonuses) + Bonuses.of(trophyBonuses)
