package bayern.kickner.ruinborn.client.siege

import bayern.kickner.ruinborn.client.ui.Fmt
import bayern.kickner.ruinborn.client.ui.Palette
import bayern.kickner.ruinborn.client.ui.Ui
import bayern.kickner.ruinborn.client.ui.label
import bayern.kickner.ruinborn.client.ui.tr
import bayern.kickner.ruinborn.shared.balance.SiegeBalance
import bayern.kickner.ruinborn.shared.siege.SiegeBoss
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeRun
import bayern.kickner.ruinborn.shared.siege.SiegeSpecial
import bayern.kickner.ruinborn.shared.siege.SiegeStep
import bayern.kickner.ruinborn.shared.siege.SiegeTask
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.SiegeWave
import bayern.kickner.ruinborn.shared.siege.SiegeZombie
import bayern.kickner.ruinborn.shared.siege.WaveKind
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Scaling

// Names, texts and icons of the minigame. All numbers in them come from the balance.

// ---------------------------------------------------------------- Icons

val SiegeTower.iconName: String get() = "tower_$key"
fun SiegeZombie.iconName(boss: SiegeBoss?): String = "zombie_${name.lowercase()}" + if (this == SiegeZombie.BOSS) "_${(boss ?: SiegeBoss.CALLER).name.lowercase()}" else ""

/** A find for a tower shows the tower, all others have a sign. */
fun SiegeFind.iconName(b: SiegeBalance): String = b.finds.getValue(this).tower?.iconName ?: "find_${name.lowercase()}"

fun Ui.siegeIcon(name: String, size: Float): Image = Image(TextureRegionDrawable(assets.siegeIcon(name))).apply {
    setScaling(Scaling.fit)
    setSize(size, size)
}

fun Ui.icon(t: SiegeTower, size: Float): Image = siegeIcon(t.iconName, size)
fun Ui.icon(z: SiegeZombie, size: Float, boss: SiegeBoss? = null): Image = siegeIcon(z.iconName(boss), size)
fun Ui.icon(f: SiegeFind, b: SiegeBalance, size: Float): Image = siegeIcon(f.iconName(b), size).apply { if (b.finds.getValue(f).tower == null) color = Palette.gold }

// ---------------------------------------------------------------- Waves

fun SiegeWave.title(): String = boss?.label() ?: special?.label() ?: tr("siege.waveKind.$kind")

fun SiegeWave.hint(b: SiegeBalance): String {
    boss?.let { return tr("siege.boss.$it.text") }
    special?.let { s ->
        val n = b.waves.specials.getValue(s)
        return when (s) {
            SiegeSpecial.FOG -> tr("siege.special.$s.text", Fmt.percent(1 - n.sight))
            SiegeSpecial.RUSH -> tr("siege.special.$s.text", Fmt.percent(n.speed - 1))
            else -> tr("siege.special.$s.text")
        }
    }
    val (first, second) = units.map { it.zombie.label() }.let { it.first() to it.getOrNull(1) }
    return if (kind == WaveKind.MIXED) second?.let { tr("siege.waveKind.MIXED.text", first, it) } ?: first else tr("siege.waveKind.$kind.text")
}

/** Whoever endures most in this wave. */
fun SiegeWave.mainFoe(b: SiegeBalance): SiegeZombie = if (boss != null) SiegeZombie.BOSS else units.maxBy { it.count * b.zombies.getValue(it.zombie).hp }.zombie

/** Towers the player has that are strong against [mainFoe]. */
fun SiegeWave.helpers(run: SiegeRun): List<SiegeTower> = mainFoe(run.b).let { foe -> run.maxLevel.keys.filter { foe in it.strongAgainst(run.b) } }

// ---------------------------------------------------------------- Towers

fun SiegeTower.strongAgainst(b: SiegeBalance): List<SiegeZombie> = SiegeZombie.entries.filter { (b.towers.getValue(this).against[it] ?: 1.0) >= b.strongFrom }
fun SiegeTower.weakAgainst(b: SiegeBalance): List<SiegeZombie> = SiegeZombie.entries.filter { (b.towers.getValue(this).against[it] ?: 1.0) < b.weakBelow }

/** What cannot be said with a list of zombies, `null` for most of them. */
fun SiegeTower.about(b: SiegeBalance): String? = when (this) {
    SiegeTower.WIRE, SiegeTower.RADIO -> tr("siege.tower.$this.text")
    SiegeTower.FLAME -> tr("siege.tower.$this.text", Fmt.num(b.towers.getValue(this).burnSec.toInt()))
    else -> null
}

/** Whether the damage counts for everybody who is hit. */
val SiegeTower.hitsSeveral: Boolean get() = this == SiegeTower.MORTAR || this == SiegeTower.ROCKET || this == SiegeTower.TESLA

/** What an HQ level adds. */
fun SiegeStep.text(): String = when (this) {
    SiegeStep.Start -> ""
    is SiegeStep.NewTower -> tr("siege.step.tower", tower.label())
    is SiegeStep.HigherLevel -> tr("siege.step.level", tower.label(), level)
    SiegeStep.MorePlots -> tr("siege.step.plot")
}

// ---------------------------------------------------------------- Finds

fun SiegeFind.text(b: SiegeBalance): String {
    val n = b.finds.getValue(this)
    // Shares are shown in percent, everything else as it is.
    val (value, second) = when (this) {
        SiegeFind.BARBS -> Fmt.num(n.value + 1) to ""
        SiegeFind.SCOPE, SiegeFind.OVERLOAD, SiegeFind.BELT, SiegeFind.PLOTS, SiegeFind.GATE, SiegeFind.BOUNTY -> Fmt.num(n.value) to Fmt.num(n.second)
        else -> Fmt.percent(n.value) to Fmt.percent(n.second)
    }
    return tr("siege.find.$this.text", value, second)
}

/** What has to happen before it turns up, `null` if it is there from the beginning. */
fun SiegeFind.task(b: SiegeBalance): String? {
    val n = b.finds.getValue(this)
    return when (val t = n.task ?: return null) {
        SiegeTask.CLEAN_BOSS, SiegeTask.ALARM -> tr("siege.task.$t")
        SiegeTask.FEW_TOWERS -> tr("siege.task.$t", n.target, b.finds.getValue(SiegeFind.CHAIN).target)
        else -> tr("siege.task.$t", Fmt.num(n.target))
    }
}

/** All finds of a run in one line, "Napalm ×2, Zinsen". */
fun List<SiegeFind>.names(): String = distinct().joinToString(", ") { f -> f.label() + count { it == f }.let { if (it > 1) " ×$it" else "" } }
