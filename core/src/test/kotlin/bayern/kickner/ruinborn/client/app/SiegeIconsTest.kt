package bayern.kickner.ruinborn.client.app

import bayern.kickner.ruinborn.client.siege.icon
import bayern.kickner.ruinborn.client.siege.iconName
import bayern.kickner.ruinborn.shared.siege.SiegeBoss
import bayern.kickner.ruinborn.shared.siege.SiegeFind
import bayern.kickner.ruinborn.shared.siege.SiegeTower
import bayern.kickner.ruinborn.shared.siege.SiegeZombie
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Icons of the minigame are on the page of the user interface, so that its windows work without the page of the field. */
class SiegeIconsTest {
    private val assets = TestApp.game.assets

    @Test
    fun everythingHasAnIcon() {
        val towers = SiegeTower.entries.map { it.iconName }
        val zombies = SiegeZombie.entries.filter { it != SiegeZombie.BOSS }.map { it.iconName(null) } + SiegeBoss.entries.map { SiegeZombie.BOSS.iconName(it) }
        val names = towers + zombies + SiegeFind.entries.map { it.iconName(RULES.balance.siege) } + "nav"
        val pages = names.map { assets.siegeIcon(it).texture }.toSet()
        assertEquals(setOf(assets.icon(bayern.kickner.ruinborn.client.render.gfx.IconSprite.GEAR).texture), pages, "alles auf der Seite der Fenster")
        assertEquals(names.distinct().size, names.distinct().map { assets.siegeIcon(it) }.distinct().size)
    }

    /** A find for a tower shows the tower, all others a sign in gold. */
    @Test
    fun findsShowWhatTheyAreFor() {
        assertEquals("tower_mg", SiegeFind.BURN_MG.iconName(RULES.balance.siege))
        assertEquals("find_gate", SiegeFind.GATE.iconName(RULES.balance.siege))
        val ui = TestApp.game.ui
        val tower = ui.icon(SiegeFind.BURN_MG, RULES.balance.siege, 60f)
        val sign = ui.icon(SiegeFind.GATE, RULES.balance.siege, 60f)
        assertEquals("ffffffff", tower.color.toString())
        assertNotEquals(tower.color, sign.color)
        assertTrue(tower.prefWidth > 0f)
    }
}
