package bayern.kickner.ruinborn.client.ui

import bayern.kickner.ruinborn.client.RuinbornGame
import bayern.kickner.ruinborn.client.dialog.ConfirmDialog
import bayern.kickner.ruinborn.shared.dto.IncomingDto
import bayern.kickner.ruinborn.shared.dto.MarchDto
import bayern.kickner.ruinborn.shared.dto.PlayerState
import bayern.kickner.ruinborn.shared.model.MarchKind
import bayern.kickner.ruinborn.shared.model.MarchState
import bayern.kickner.ruinborn.shared.rules.Rules
import com.badlogic.gdx.scenes.scene2d.Stage

/** The marches an emergency recall would bring home at [now] (E-98). */
fun PlayerState.emergencyMarches(rules: Rules, now: Long): List<MarchDto> = marches.filter { rules.emergencyRecallable(it.kind, it.state, it.arriveAt, now) }

/** The emergency recall is unlocked and ready, and somebody would come. */
fun PlayerState.canRecallAll(rules: Rules, now: Long): Boolean = emergencyRecallAt?.let { it <= now } == true && emergencyMarches(rules, now).isNotEmpty()

/** The first attack that troops at home help against. A scout does no harm, and outposts have their own garrison. */
fun PlayerState.attackOnMe(): IncomingDto? = incoming.firstOrNull { it.kind != MarchKind.SCOUT && it.target == null }

/** Asks before the recall, it can be used only every few hours. Says who comes home and who stays. */
fun askEmergencyRecall(game: RuinbornGame, stage: Stage?) {
    val p = game.client.state.player ?: return
    val rules = game.client.state.rules ?: return
    val coming = p.emergencyMarches(rules, game.client.api.serverTime.now())
    // Whoever is on the way back is home in a moment without the recall, too.
    val staying = (p.marches - coming.toSet()).filter { it.state != MarchState.RETURNING }.map { it.kind }.distinct().sorted()
    val units = Fmt.num(coming.sumOf { it.troopCount })
    val text = listOfNotNull(
        if (coming.size == 1) tr("recall.comesOne", units) else tr("recall.comes", coming.size, units),
        staying.takeIf { it.isNotEmpty() }?.let { s -> tr("recall.stays", s.joinToString(", ") { it.label() }) },
        tr("recall.cooldown", Fmt.num(rules.balance.marches.emergencyRecall.cooldownHours)),
    ).joinToString("\n\n")
    ConfirmDialog(game, tr("recall.title"), text, yes = tr("recall.go"), no = tr("common.cancel")) { game.client.command({ emergencyRecall() }) }.show(stage)
}
