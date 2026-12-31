package bayern.kickner.ruinborn.client.ui

import bayern.kickner.ruinborn.shared.dto.MapObjectDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.rules.Rules

/** When a lightning attack of this [kind] on [target] is ready (E-165), `null` if there is none: too early in the game, an older server or the wrong target. */
fun PlayerState.blitzAt(rules: Rules, kind: MarchKind, target: MapObjectDto): Long? =
    blitzAt?.takeIf { rules.blitzFits(kind, target.kind, target.occupiedByMarchId != null) }

/** What the player should know before using it. [protected]: the own protection ends with it. */
fun blitzQuestion(rules: Rules, protected: Boolean): String = listOfNotNull(
    tr("blitz.ask", Fmt.num(rules.balance.marches.blitz.arriveSec), Fmt.num(rules.balance.marches.blitz.cooldownHours)),
    tr("blitz.protection").takeIf { protected },
).joinToString("\n\n")
