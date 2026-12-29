package bayern.kickner.ruinborn.client.render

import bayern.kickner.ruinborn.client.render.gfx.BaseSprite
import bayern.kickner.ruinborn.client.render.gfx.BuildingSprite
import bayern.kickner.ruinborn.client.render.gfx.FortressSprite
import bayern.kickner.ruinborn.client.render.gfx.IconSprite
import bayern.kickner.ruinborn.client.render.gfx.OutpostSprite
import bayern.kickner.ruinborn.client.render.gfx.PlaceSprite
import bayern.kickner.ruinborn.client.render.gfx.SpriteDef
import bayern.kickner.ruinborn.client.render.gfx.UnitSprite
import bayern.kickner.ruinborn.shared.balance.OutpostSite
import bayern.kickner.ruinborn.shared.model.BonusKind
import bayern.kickner.ruinborn.shared.model.BuildingType
import bayern.kickner.ruinborn.shared.model.Cosmetic
import bayern.kickner.ruinborn.shared.model.HeroId
import bayern.kickner.ruinborn.shared.model.ItemId
import bayern.kickner.ruinborn.shared.model.Resource
import bayern.kickner.ruinborn.shared.model.UnitType
import bayern.kickner.ruinborn.shared.world.WorldPlace
import com.badlogic.gdx.graphics.Color

/** Mapping game object → sprite. */
object SpriteMap {
    /** Building in the base. The wall belongs to the landscape and has no sprite of its own. */
    fun building(t: BuildingType): BaseSprite = when (t) {
        BuildingType.HQ -> BaseSprite.HQ
        BuildingType.WALL -> BaseSprite.WATCHTOWER
        BuildingType.WAREHOUSE -> BaseSprite.WAREHOUSE
        BuildingType.FARM -> BaseSprite.FARM
        BuildingType.SAWMILL -> BaseSprite.SAWMILL
        BuildingType.STEEL_MILL -> BaseSprite.STEEL_MILL
        BuildingType.BARRACKS -> BaseSprite.BARRACKS
        BuildingType.FACTORY -> BaseSprite.FACTORY
        BuildingType.RANGE -> BaseSprite.RANGE
        BuildingType.HOSPITAL -> BaseSprite.HOSPITAL
        BuildingType.LAB -> BaseSprite.LAB
        BuildingType.RALLY_POINT -> BaseSprite.RALLY_POINT
        BuildingType.ALLIANCE_CENTER -> BaseSprite.ALLIANCE_CENTER
    }

    fun field(r: Resource): BuildingSprite = when (r) {
        Resource.FOOD -> BuildingSprite.FIELD_FOOD
        Resource.WOOD -> BuildingSprite.FIELD_WOOD
        Resource.STEEL -> BuildingSprite.FIELD_STEEL
    }

    /** The place that fits the bonus of an outpost (E-55, E-134). The government quarter gives several at once. */
    fun outpost(s: OutpostSite): OutpostSprite = if (s.bonus.size > 1) OutpostSprite.GOVERNMENT else when (s.bonus.keys.firstOrNull()) {
        BonusKind.PROD_FOOD -> OutpostSprite.FARM
        BonusKind.PROD_WOOD -> OutpostSprite.TIMBER_PORT
        BonusKind.PROD_STEEL -> OutpostSprite.STEEL_WORKS
        BonusKind.HEAL_SPEED -> OutpostSprite.FIELD_HOSPITAL
        BonusKind.BUILD_SPEED -> OutpostSprite.BUILDERS_YARD
        BonusKind.RESEARCH_SPEED -> OutpostSprite.UNIVERSITY
        BonusKind.TRAIN_SPEED -> OutpostSprite.BARRACKS
        else -> OutpostSprite.AIRFIELD
    }

    fun place(p: WorldPlace): PlaceSprite = PlaceSprite.valueOf(p.name)

    /** The design of a base (E-137), `null` for the standard one that grows with the HQ. The names of the skins are those of 0.2.0. */
    fun fortress(c: Cosmetic?): FortressSprite? = when (c) {
        Cosmetic.SKIN_TIN -> FortressSprite.TIN
        Cosmetic.SKIN_FORT -> FortressSprite.CASTLE
        Cosmetic.SKIN_CITADEL -> FortressSprite.CITADEL
        Cosmetic.SKIN_MINE -> FortressSprite.MINE
        Cosmetic.SKIN_EMERALD -> FortressSprite.POWER_PLANT
        Cosmetic.SKIN_FROST -> FortressSprite.ROCKET_BASE
        Cosmetic.SKIN_OBSIDIAN -> FortressSprite.RESEARCH_CENTER
        Cosmetic.SKIN_CROWN -> FortressSprite.FUSION_FORTRESS
        else -> null
    }

    /** Picture of a base on the map. */
    fun base(c: Cosmetic?, hq: Int): SpriteDef = fortress(c)?.def ?: BuildingSprite.MAPBASE.at(hq)

    fun unit(t: UnitType): UnitSprite = when (t) {
        UnitType.INFANTRY -> UnitSprite.SOLDIER
        UnitType.VEHICLE -> UnitSprite.JEEP
        UnitType.SHOOTER -> UnitSprite.SHOOTER
    }

    fun hero(h: HeroId): IconSprite = when (h) {
        HeroId.RHEA -> IconSprite.HERO_RHEA
        HeroId.VIKTOR -> IconSprite.HERO_VIKTOR
        HeroId.KAYA -> IconSprite.HERO_KAYA
        HeroId.BROCK -> IconSprite.HERO_BROCK
        HeroId.NOVA -> IconSprite.HERO_NOVA
        HeroId.HERMES -> IconSprite.HERO_HERMES
        HeroId.ZEUS -> IconSprite.HERO_ZEUS
    }

    fun resource(r: Resource): IconSprite = when (r) {
        Resource.FOOD -> IconSprite.FOOD
        Resource.WOOD -> IconSprite.WOOD
        Resource.STEEL -> IconSprite.STEEL
    }

    fun item(i: ItemId): IconSprite = when {
        i.isSpeedup -> IconSprite.SPEEDUP
        i.isChest -> when {
            i.name.startsWith("RES_FOOD") -> IconSprite.FOOD
            i.name.startsWith("RES_WOOD") -> IconSprite.WOOD
            else -> IconSprite.STEEL
        }
        i.isShield -> IconSprite.SHIELD
        i.isHeroBook -> IconSprite.BOOK
        else -> IconSprite.RELOCATE
    }

    fun buildingIcon(t: BuildingType): IconSprite = when (t) {
        BuildingType.HQ -> IconSprite.BASE
        BuildingType.WALL -> IconSprite.SHIELD
        BuildingType.WAREHOUSE -> IconSprite.CRATE
        BuildingType.FARM -> IconSprite.FOOD
        BuildingType.SAWMILL -> IconSprite.WOOD
        BuildingType.STEEL_MILL -> IconSprite.STEEL
        BuildingType.BARRACKS, BuildingType.FACTORY, BuildingType.RANGE -> IconSprite.TROOPS
        BuildingType.HOSPITAL -> IconSprite.HOSPITAL
        BuildingType.LAB -> IconSprite.RESEARCH
        BuildingType.RALLY_POINT -> IconSprite.SWORD
        BuildingType.ALLIANCE_CENTER -> IconSprite.ALLIANCE
    }

    /** Color of a profile frame. */
    fun frameColor(c: Cosmetic?): Color = when (c) {
        Cosmetic.FRAME_BULWARK -> Color(0.55f, 0.66f, 0.80f, 1f)
        Cosmetic.FRAME_NEST -> Color(0.40f, 0.78f, 0.36f, 1f)
        Cosmetic.FRAME_PLAGUE -> Color(0.70f, 0.40f, 0.85f, 1f)
        Cosmetic.FRAME_LEGEND -> Color(1.0f, 0.80f, 0.25f, 1f)
        Cosmetic.FRAME_STEEL -> Color(0.82f, 0.88f, 0.94f, 1f)
        Cosmetic.FRAME_EMBER -> Color(1.0f, 0.45f, 0.15f, 1f)
        Cosmetic.FRAME_STORM -> Color(0.25f, 0.55f, 1.0f, 1f)
        Cosmetic.FRAME_SLAYER -> Color(0.80f, 0.15f, 0.15f, 1f)
        Cosmetic.FRAME_WARLORD -> Color(0.95f, 0.35f, 0.75f, 1f)
        Cosmetic.FRAME_DOOM -> Color(0.15f, 0.95f, 0.85f, 1f)
        Cosmetic.FRAME_COLOSSUS -> Color(0.55f, 0.62f, 0.25f, 1f)
        else -> Color(0.93f, 0.95f, 0.97f, 1f)
    }
}
