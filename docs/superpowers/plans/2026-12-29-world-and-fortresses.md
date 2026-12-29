# Living world, fortresses, statistics, healing and upgrades: implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Release 0.4.0 with a readable, living world map, eight real fortress designs, more rankings, fair healing and troop upgrades.

**Architecture:** One tile plan (`shared/world/tiles.txt`) written by the generator tells server, app and pictures what may stand where. Rules live in `shared`
and the server engine, all numbers in `balance.json`. Pictures come from code: Python renders sprites, Kotlin paints ground, scatter and plan.

**Tech Stack:** Kotlin Multiplatform, Ktor, SQLite/Exposed, libGDX, Python 3 with Pillow and NumPy for sprites.

**Spec:** `docs/superpowers/specs/2026-12-29-world-and-fortresses-design.md`

## Global Constraints

- Never commit or push. New files are staged with `git add` at once. Work happens on the local branch `umbau-0.4.0`, the result is a patch against 61dd62e.
- Only the 15 tests named in the spec may change, plus `numbers.txt` and `compat/`. Every other red test means the change is wrong. New tests and new entries
  in lists are always allowed.
- Test first, see it fail for the right reason, then implement. Every new refusal gets a test.
- Every game number in `shared/balance/balance.json`. New DTO fields have defaults. `commonMain` has no `java.*`.
- `runCatching`, `.not()`, `ensure(...)?.let { return it }`. KDoc and docs English, concept and game texts German.
- Pictures: no wrong order, no overlap that looks broken, no bright colors. Look at every picture in full size before it goes in.
- At most 5 MB more app, no more draw calls in the city than today.

## Review Focus

1. A server of 0.3.0 with bases, garrisons and marches exactly where roads and yards are now: everybody keeps everything and can go on playing (Task 6).
2. An upgrade that is cancelled, sped up or still running when the server restarts or the account is deleted: no unit is lost or doubled (Task 2).
3. A player changes the alliance between sending and arriving, or leaves it with statistics: no crash, no numbers for the wrong alliance (Tasks 1 and 3).
4. The map at the border, at the largest and smallest zoom, and with an outpost site moved by the admin: nothing missing, nothing tapped wrongly (Tasks 6, 7).
5. Reports from before the update, without the new fields: they open and are counted once, never twice (Task 3).

---

### Task 1: Rules for healing, light wounds, fields and the boss

**Files:** `shared/balance/balance.json`, `shared/…/balance/{Balance,BalanceValidator}.kt`, `shared/…/rules/{Rules,Bonuses}.kt`, `shared/…/combat/Forecast.kt`,
`shared/…/dto/Reports.kt`, `shared/…/model/Enums.kt`, `server/…/engine/{Battle,Fights,Marches,BaseCommands}.kt`
**Tests:** new `shared/…/HealingRulesTest.kt`, `server/…/LightWoundsTest.kt`, `server/…/BossAllianceTest.kt`, additions to `FieldFightTest.kt`; changed as named in the spec

**Produces:** `Rules.healCost(units, costBonus: Double = 0.0): Cost`, `Rules.healTimeMs(units, hospitalLevel: Int = 1, healSpeedBonus: Double = 0.0): Long`,
`Rules.hospitalShare(lost: Int, sent: Int): Double`, `BonusKind.HEAL_COST`, `StackReport.light: Int = 0`

- [x] `HealingRulesTest`: 100 T1 infantry cost 1050/700/175, with `costBonus` 0.5 half of it, never below a tenth; 100 units of any tier take 1000 s at level 1,
  1000/1.9 s at level 10, bonuses add up; `hospitalShare` is 0 without losses, 0.5 at 15 %, 1 at 30 % and more
- [x] Balance: `hospital { healCostShare 0.35, healSecPerUnit 10, healSpeedPerLevel 0.10 }`, `combat.fullWoundsFrom 0.30`, `combat.rating.superiorLossShare 0.05`,
  `FIELD_MEDICINE` also `HEAL_COST 0.05`; validator refuses shares outside 0..1 and times ≤ 0
- [x] `LightWoundsTest`: a zombie fight with less than 30 % losses puts only the share into the hospital, the rest is in the march and in `light`; two marches of
  one player count together; a lost fight and a fight between players send everybody to the hospital; garrison against a horde follows the rule as well
- [x] `FieldFightTest` additions: the winner of an attack gathers on; goes home when full or without the machines; an attack on a field that became free gathers;
  a gatherer with a shield can be attacked and keeps the shield
- [x] `BossAllianceTest`: refused without an alliance (`NOT_IN_ALLIANCE`), allowed alone in one; whoever left on the way turns back unharmed
- [x] Change the tests named in the spec for these rules, run `:shared:jvmTest :server:test`

### Task 2: Upgrading troops

**Files:** `shared/…/dto/Dtos.kt`, `shared/…/rules/Rules.kt`, `server/…/engine/{BaseCommands,Settle,StateBuilder,Boss,Fights,Repo}.kt`, `server/…/api/Routes.kt`,
`client/…/ApiClient.kt`
**Tests:** new `server/…/UpgradeTest.kt`, entry in `RejectionTest`, `PlayerActionsTest`

**Produces:** `UpgradeRequest(building, from: Int, to: Int, count: Int)`, `POST /api/upgrade`, `Rules.upgradeCost/upgradeTimeMs(type, from, to, count, …)`,
`TimerPayload.fromTier: Int? = null`, `TimerDto.fromTier: Int? = null`, `Ctx.upgrading(pid): List<TroopCount>` in the old tier

- [x] Tests: price and time are the difference; units are away, count for power and the boss; done, cancelled, sped up, helped, after a restart; not counted as
  trained; every refusal (tier not lower, locked, too many, not at home, queue busy, wrong building)
- [x] Implement, run `:server:test --tests '*UpgradeTest*'`

### Task 3: Statistics and rankings

**Files:** new `server/…/engine/Stats.kt`, `db/V006__statistics.sql`, `db/{Tables.kt,index.txt}`, `engine/{Battle,Fights,Boss,AllianceTech,Alliances,Queries}.kt`,
`shared/…/{model/Enums,dto/Dtos}.kt`
**Tests:** new `server/…/StatsTest.kt`, `server/…/OldReportsTest.kt`

**Produces:** `enum class Stat { KILLS, PLUNDER, BOSSES, ZOMBIES, SUPPORT }`, `Ctx.addStat(pid, stat, n)`, `StatDto(stat, total, week)`,
`PlayerProfileDto.stats: List<StatDto> = emptyList()`, ranking kinds `kills`, `plunder`, `bosses`, `zombies`, `support`, `alliance-kills`, `alliance-bosses`, each
also with `-week`

- [x] Tests as listed in the spec, plus: sums over shares equal the losses; week starts over; leaving clears `SUPPORT` only; deleted players and alliances vanish;
  `support` shows members of the own alliance only and is refused without one; old reports count once
- [x] Implement, run

### Task 4: Pictures of city, outposts, places and fortresses

**Files:** new `tools/sprites/{parts,city,outposts,places,fortresses}.py`, `tools/sprites/{generate,world}.py`, generated `SpriteCatalog.kt`, `assets/world/*.png`,
`tools/…/PackTextures.kt`
**Tests:** `AssetsTest` additions: every new picture exists with the size of the catalog

**Produces:** `CitySprite` (city buildings, cars, trees; in `game.atlas`), `FortressSprite` (map look per skin), `OutpostPicture(site) { RUIN, HELD }`, `PlacePicture`

- [x] Move the approved drafts over, render, look at every picture, pack `game` on one page of at most 4096 × 2048

### Task 5: City plan, ground, scatter and tile plan

**Files:** new `tools/…/scenery/{CityPlan,Roads,WorldPlaces}.kt`, `tools/…/scenery/{WorldScenery,PaintScenery}.kt`, new `shared/world/tiles.txt`,
`shared/build.gradle.kts`, new `shared/…/world/WorldPlan.kt`
**Tests:** new `shared/…/WorldPlanTest.kt`, `core/…/WorldPictureTest.kt` (overlaps), `tools/src/test` if the module gets tests

**Produces:** `enum class Tile(sign, base, monsters, fields)`, `enum class WorldPlace(title, x, y)`, `object WorldPlan { at(x, y): Tile; placeAt(x, y): WorldPlace? }`

- [x] Tests: 100 × 100 signs; outposts of `balance.json` are the middles of 3 × 3 `O`; every place is `P`; zone 3 has room for 54 + 8 + 30; no tree or wreck on
  roads, yards and places; trees of a tile come from back to front with distance
- [x] Paint ground with roads, access roads, car parks, fields, tracks, city with boulevards; fine tiles for the city; write scatter and plan

### Task 6: Placing and moving into the new world

**Files:** new `server/…/engine/Placement.kt`, `engine/{Jobs,Outposts,Accounts,Marches,Boss}.kt`, `shared/balance/balance.json`
**Tests:** new `server/…/PlacementTest.kt`, `server/…/ArrangeWorldTest.kt`

**Produces:** `Ctx.fittingTiles(kind, zone): List<Pair<Int, Int>>`, `Ctx.baseProblem(x, y): ResultFailure?`, `Ctx.arrangeWorld()`

- [x] Tests: everything stands on allowed tiles with distance; zones are full; relocation refused on road, place and yard with its text, allowed on houses and in
  the forest; an old world with bases, garrison, reinforcement, gatherers and marches at the wrong places is sorted out once and nobody loses anything
- [x] Implement, run `:server:test`

### Task 7: The map in the app

**Files:** `core/…/render/{MapRenderer,MapTaps,Labels,Sprites,Pictures}.kt`, `core/…/dialog/MapDialogs.kt`, `assets/i18n/strings.properties`
**Tests:** new `core/…/app/WorldMapTest.kt`, entries in `DialogWidthTest`, `PlayerActionsTest`

- [x] Tests: a tap anywhere on a yard finds the outpost, on a place the place; houses vanish under a base; ruin or intact by the owner; plate, ring and colors;
  dialogs for road, place and contested field; button for the boss without an alliance
- [x] Implement, screenshots of city, outposts, places and border in day and night

### Task 8: Fortresses and the base

**Files:** `basis-mauer-tuerme-tank.patch`, `tools/…/scenery/{BaseShapes,BaseStageData,Stages}.kt`, `core/…/render/{BaseRenderer,BaseStage,Sprites}.kt`
**Tests:** new `core/…/BasePictureTest.kt` (order and overlaps of all stages and fortresses)

- [x] Apply the approved base draft, draw the seven missing interiors, show them to the owner, build them in, screenshots of all eight

### Task 9: Dialogs

**Files:** `core/…/dialog/{SocialDialogs,BuildingDialogs,BaseDialogs,MoreDialogs}.kt`, strings
**Tests:** new `core/…/app/{RankingsTest,UpgradeDialogTest}.kt`, entries in `DialogWidthTest`, `PlayerActionsTest`

- [x] Rankings with groups and week, upgrade tab, healing costs and time, light wounds in the report, fortress picture in the profile

### Task 10: Version and documents

- [x] Concept (sections 5 to 12, 14, 15, 20), `DECISIONS.md` E-125 ff., release notes merged into 0.4.0, `OPERATIONS.md`, `versionName`, `MIN_CLIENT_VERSION`,
  `numbers.txt`, `compat/0.4.0.json`

### Task 11: Verification

- [x] `./gradlew build`, simulation of 16 days, `longrun.py`, old database of 0.3.0 migrated, screenshots, draw calls and size measured, fresh reviewer

### Task 12: Handover

- [x] ZIP with patch, changed files and handover document, tried on a fresh clone of 61dd62e
