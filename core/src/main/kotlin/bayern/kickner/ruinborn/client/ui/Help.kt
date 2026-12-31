package bayern.kickner.ruinborn.client.ui

import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.shared.rules.Rules

/** Chapters of the help (E-170). */
enum class HelpCategory { BASE, TROOPS, MAP, PLAYERS, ALLIANCE, MORE }

/**
 * An article of the help. Its texts are `guide.<key>` (title), `.line` (what it is about, for the list), `.text` and `.words` (what else somebody
 * might search for).
 */
enum class HelpArticle(val category: HelpCategory, val icon: IconSprite, val key: String) {
    BUILD(HelpCategory.BASE, IconSprite.BASE, "build"),
    RESOURCES(HelpCategory.BASE, IconSprite.FOOD, "resources"),
    RESEARCH(HelpCategory.BASE, IconSprite.RESEARCH, "research"),
    RELOCATE(HelpCategory.BASE, IconSprite.RELOCATE, "relocate"),
    TROOPS(HelpCategory.TROOPS, IconSprite.TROOPS, "troops"),
    HEROES(HelpCategory.TROOPS, IconSprite.HERO_RHEA, "heroes"),
    WOUNDED(HelpCategory.TROOPS, IconSprite.HOSPITAL, "wounded"),
    ZOMBIES(HelpCategory.MAP, IconSprite.SWORD, "zombies"),
    GATHER(HelpCategory.MAP, IconSprite.CRATE, "gather"),
    MARCHES(HelpCategory.MAP, IconSprite.CLOCK, "marches"),
    NESTS(HelpCategory.MAP, IconSprite.SKULL, "nests"),
    BOSS(HelpCategory.MAP, IconSprite.TROPHY, "boss"),
    SHIELD(HelpCategory.PLAYERS, IconSprite.SHIELD, "shield"),
    ATTACK(HelpCategory.PLAYERS, IconSprite.SCOUT, "attack"),
    BLITZ(HelpCategory.PLAYERS, IconSprite.SWORD, "blitz"),
    ALLIANCE(HelpCategory.ALLIANCE, IconSprite.ALLIANCE, "alliance"),
    RALLIES(HelpCategory.ALLIANCE, IconSprite.SWORD, "rallies"),
    OUTPOSTS(HelpCategory.ALLIANCE, IconSprite.STAR, "outposts"),
    BADGES(HelpCategory.ALLIANCE, IconSprite.GIFT, "badges"),
    SIEGE(HelpCategory.MORE, IconSprite.SKULL, "siege"),
    ALARM(HelpCategory.MORE, IconSprite.SIREN, "alarm"),
    MESSAGES(HelpCategory.MORE, IconSprite.CLOCK, "home"),
    DISPLAY(HelpCategory.MORE, IconSprite.GEAR, "display"),
}

/** The numbers in the text of this article, from the balance of the server. */
fun HelpArticle.numbers(rules: Rules): Array<Any> {
    val b = rules.balance
    return when (this) {
        HelpArticle.MARCHES -> b.marches.emergencyRecall.let { arrayOf(it.unlockHq, Fmt.num(it.returnSec), Fmt.num(it.cooldownHours)) }
        HelpArticle.NESTS -> arrayOf(b.spawn.nestEveryHours, b.nests.potMaxShares)
        HelpArticle.SHIELD -> b.protection.levelGap.let { arrayOf(it.openFromHq, it.maxAbove) }
        HelpArticle.BLITZ -> b.marches.blitz.let { arrayOf(it.unlockHq, Fmt.num(it.cooldownHours), Fmt.num(it.arriveSec)) }
        HelpArticle.BADGES -> arrayOf(b.badges.helpPerDay)
        HelpArticle.ALARM -> b.siege.alarm.let { arrayOf(it.fromHq, it.hours.toInt()) }
        else -> emptyArray()
    }
}

private fun String.folded() = lowercase().replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")

/**
 * The articles in which every word of [query] occurs, in the title, among the search words or in the [text]. Hits in the title come first, then the search
 * words. An empty query finds everything.
 */
fun searchHelp(query: String, text: (HelpArticle) -> String): List<HelpArticle> {
    val words = query.folded().split(' ').filter { it.isNotBlank() }
    return HelpArticle.entries.mapNotNull { a ->
        val places = listOf(tr("guide.${a.key}"), tr("guide.${a.key}.words"), tr("guide.${a.key}.line") + " " + text(a)).map { it.folded() }
        // The best place of every word. The word that is hidden deepest decides.
        val ranks = words.map { w -> places.indexOfFirst { w in it } }
        if (ranks.any { it < 0 }) null else a to (ranks.maxOrNull() ?: 0)
    }.sortedBy { it.second }.map { it.first }
}
