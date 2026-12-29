package bayern.kickner.ruinborn.server.engine

import bayern.kickner.ruinborn.server.db.PlayerT
import bayern.kickner.ruinborn.shared.combat.CombatResult
import bayern.kickner.ruinborn.shared.combat.CombatStack
import bayern.kickner.ruinborn.shared.combat.monsterStack
import bayern.kickner.ruinborn.shared.combat.simulateCombat
import bayern.kickner.ruinborn.shared.combat.splitCasualties
import bayern.kickner.ruinborn.shared.combat.troopStacks
import bayern.kickner.ruinborn.shared.dto.BattleParticipant
import bayern.kickner.ruinborn.shared.dto.StackReport
import bayern.kickner.ruinborn.shared.dto.WsEvent
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.TroopCount
import bayern.kickner.ruinborn.shared.model.normalized
import bayern.kickner.ruinborn.shared.rules.Bonuses
import bayern.kickner.ruinborn.shared.rules.MonsterStats
import bayern.kickner.ruinborn.shared.rules.floorSafe
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update

/**
 * A participant in a battle: troops of one owner from a march or from the base, or zombies.
 * Stack IDs are assigned by [BattleSetup].
 */
class Fighter(
    val playerId: Long?,
    val name: String,
    val hero: HeroId?,
    val heroLevel: Int,
    /** March the troops come from. `null` = troops at home or zombies. */
    val marchId: Long?,
    val troops: List<TroopCount>,
    val bonuses: Bonuses,
    val reinforcement: Boolean = false,
    val monster: MonsterStats? = null,
    val monsterLevel: Int = 0,
) {
    val stacks = mutableListOf<Pair<Int, TroopCount?>>()
    var heroXp: Long = 0
    /** Per stack: units for the hospital or the graveyard. Whoever is only lightly wounded stands in [light] and not here (E-126). */
    val losses = mutableMapOf<Int, Int>()
    val light = mutableMapOf<Int, Int>()
    var wounded: List<TroopCount> = emptyList()
    var dead: List<TroopCount> = emptyList()
    var survivors: List<TroopCount> = troops
}

class BattleSetup(val vsMonsters: Boolean, val wallBonus: Double) {
    private var nextId = 1
    val attackers = mutableListOf<Fighter>()
    val defenders = mutableListOf<Fighter>()

    fun stacksOf(side: List<Fighter>, ctx: Ctx, defending: Boolean): List<CombatStack> = side.flatMap { f ->
        val stacks = if (f.monster != null) listOf(monsterStack(nextId, f.monsterLevel, f.monster))
        else ctx.rules.troopStacks(f.troops, f.bonuses, vsMonsters, if (defending) wallBonus else 0.0, nextId, f.playerId ?: 0)
        nextId += stacks.size
        f.stacks += stacks.map { s -> s.id to s.unitType?.let { TroopCount(it, s.tier, s.count) } }
        stacks
    }
}

/** Result including the applied losses. [attackerLuck] and [defenderLuck]: damage factor each side rolled (E-63). */
class BattleOutcome(
    val result: CombatResult, val attackers: List<Fighter>, val defenders: List<Fighter>, val attackerLuck: Double, val defenderLuck: Double,
) {
    val attackerWon: Boolean get() = result.attackerWon
}

/**
 * Runs the battle and splits the losses per owner between hospital and death (concept section 7).
 * Troops at home are deducted directly. For march troops [Fighter.survivors] returns the new count,
 * which the caller writes into the march.
 */
fun Ctx.fight(setup: BattleSetup): BattleOutcome {
    val att = setup.stacksOf(setup.attackers, this, defending = false)
    val def = setup.stacksOf(setup.defenders, this, defending = true)
    // Without a real fight nobody needs luck.
    fun roll() = if (att.any { it.count > 0 } && def.any { it.count > 0 }) 1 + balance.combat.luck * (2 * random.nextDouble() - 1) else 1.0
    val attackerLuck = roll()
    val defenderLuck = roll()
    val result = simulateCombat(att, def, balance.combat, attackerLuck, defenderLuck)
    val all = setup.attackers + setup.defenders
    all.forEach { f -> f.stacks.forEach { (id, _) -> f.losses[id] = result.lossOf(id) } }

    // Losses per owner go to the hospital together, starting with the highest tier.
    all.filter { it.playerId != null }.groupBy { it.playerId!! }.forEach { (pid, fighters) ->
        if (setup.vsMonsters) spareLightlyWounded(fighters)
        val lossList = fighters.flatMap { f -> f.stacks.mapNotNull { (id, t) -> t?.let { TroopCount(it.type, it.tier, f.losses[id] ?: 0) } } }
        val free = (hospitalCapacityOf(pid) - woundedTotal(pid)).coerceAtLeast(0)
        val cas = splitCasualties(lossList, free, balance.combat.hospitalOrder)
        // Distribute wounded/dead back to the individual fighters (for reports and march counts).
        val woundedLeft = cas.wounded.associate { (it.type to it.tier) to it.count }.toMutableMap()
        fighters.forEach { f ->
            val w = mutableListOf<TroopCount>()
            val d = mutableListOf<TroopCount>()
            val surv = mutableListOf<TroopCount>()
            f.stacks.forEach { (id, t) ->
                t ?: return@forEach
                val lost = f.losses[id] ?: 0
                val key = t.type to t.tier
                val wn = minOf(lost, woundedLeft[key] ?: 0)
                woundedLeft[key] = (woundedLeft[key] ?: 0) - wn
                if (wn > 0) w += TroopCount(t.type, t.tier, wn)
                if (lost - wn > 0) d += TroopCount(t.type, t.tier, lost - wn)
                if (t.count - lost > 0) surv += TroopCount(t.type, t.tier, t.count - lost)
                // Troops at home: deduct losses, wounded go to the own hospital.
                if (f.marchId == null) changeTroops(pid, t.type, t.tier, -lost, wn) else if (wn > 0) changeTroops(pid, t.type, t.tier, 0, wn)
            }
            f.wounded = w
            f.dead = d
            f.survivors = surv
        }
        dirty(pid)
    }
    if (setup.vsMonsters.not()) {
        countKills(setup.attackers, setup.defenders)
        countKills(setup.defenders, setup.attackers)
    }
    return BattleOutcome(result, setup.attackers, setup.defenders, attackerLuck, defenderLuck)
}

/** Against zombies a clearly superior player keeps most of the fallen: all fighters of one owner count together (E-126). */
private fun Ctx.spareLightlyWounded(fighters: List<Fighter>) {
    val share = rules.hospitalShare(fighters.sumOf { it.losses.values.sum() }, fighters.sumOf { f -> f.troops.sumOf { it.count } })
    fighters.forEach { f ->
        f.losses.entries.forEach { e ->
            val hospital = floorSafe(e.value * share).toInt()
            f.light[e.key] = e.value - hospital
            e.setValue(hospital)
        }
    }
}

/**
 * Whether a battle is worth badges: the attackers won or were at least a serious threat (`badges.minPowerShare`). Otherwise single
 * soldiers sent to their death would be enough (E-105).
 */
fun Ctx.realFight(out: BattleOutcome): Boolean {
    fun power(side: List<Fighter>) = side.sumOf { it.monster?.power ?: rules.power(it.troops) }
    return out.result.fought && (out.attackerWon || power(out.attackers) >= power(out.defenders) * balance.badges.minPowerShare)
}

/** Tells every open map about a battle so it can show it for a moment (E-73). [marches] is empty for a horde. */
fun Ctx.announceBattle(marches: List<MarchRow>, target: MapObjectRow, out: BattleOutcome, defender: Long? = null) {
    broadcast(
        WsEvent.Battle(
            x = target.x, y = target.y, targetKind = target.kind, targetLevel = target.level, attackerId = marches.firstOrNull()?.playerId,
            defenderId = defender, marchIds = marches.map { it.id }, attackerWon = out.attackerWon,
        ),
    )
}

/** Remembers an attack on a player: no relocation for a few minutes (E-65). */
fun Ctx.lockRelocation(attackers: List<MarchRow>) = attackers.map { it.playerId }.distinct().forEach { pid ->
    PlayerT.update({ PlayerT.id eq pid }) { it[lastAttackAt] = now }
    dirty(pid)
}

/** Report participant from a fighter. */
fun Fighter.toReport(): BattleParticipant = BattleParticipant(
    playerId = playerId,
    name = name,
    hero = hero,
    heroLevel = heroLevel,
    heroXp = heroXp,
    reinforcement = reinforcement,
    stacks = stacks.map { (id, t) ->
        val lost = losses[id] ?: 0
        if (t == null) {
            StackReport(null, monsterLevel, monster!!.count, 0, lost, monster.count - lost)
        } else {
            val w = wounded.firstOrNull { it.type == t.type && it.tier == t.tier }?.count ?: 0
            StackReport(t.type, t.tier, t.count, w, lost - w, t.count - lost, light[id] ?: 0)
        }
    },
)

/** Fighter for a march with its owner's research and hero. */
fun Ctx.marchFighter(m: MarchRow, reinforcement: Boolean = false): Fighter {
    val h = m.hero?.let { hero(m.playerId, it) }
    return Fighter(
        m.playerId, accountName(m.playerId), m.hero, h?.level ?: 0, m.id, m.troops,
        playerBonuses(m.playerId) + heroBonus(m.playerId, m.hero), reinforcement,
    )
}

/**
 * Defense hero: whoever at home helps the troops at home most, then the highest level, then the unlock order. By level alone the hero
 * against zombies would push out the one who really defends (E-107).
 */
fun Ctx.defenseHero(pid: Long): HeroRow? {
    val home = homeTroops(pid)
    fun help(h: HeroRow): Double {
        val b = Bonuses.hero(balance, h.hero, h.level)
        return home.sumOf { rules.power(listOf(it)) * (b[BonusKind.atk(it.type)] + b[BonusKind.def(it.type)]) }
    }
    return heroes(pid).filter { it.marchId == null }
        .sortedWith(compareByDescending<HeroRow> { help(it) }.thenByDescending { it.level }.thenBy { it.hero.ordinal }).firstOrNull()
}

/** The troops at home of a base with research and defense hero. */
fun Ctx.homeFighter(pid: Long): Fighter {
    val h = defenseHero(pid)
    return Fighter(
        pid, accountName(pid), h?.hero, h?.level ?: 0, null, homeTroops(pid),
        playerBonuses(pid) + (h?.let { Bonuses.hero(balance, it.hero, it.level) } ?: Bonuses.NONE),
    )
}

fun Ctx.wallBonusOf(pid: Long): Double = rules.wallDefenseBonus(buildings(pid).levelOf(BuildingType.WALL))

/** Experience from PvP battles: factor × Σ (enemy losses × tier). */
fun Ctx.pvpXp(losers: List<Fighter>): Long {
    val sum = losers.sumOf { f -> f.stacks.sumOf { (id, t) -> (f.losses[id] ?: 0).toLong() * (t?.tier ?: 0) } }
    return (sum * balance.heroes.pvpXpFactor).toLong()
}

/** Credits hero experience to a fighter (only with a hero). */
fun Ctx.awardXp(f: Fighter, xp: Long) {
    val pid = f.playerId ?: return
    val h = f.hero ?: return
    if (xp <= 0) return
    f.heroXp = xp
    giveHeroXp(pid, h, xp)
}
