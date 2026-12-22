# Alliance Territory Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Nine outposts on the map that alliances take by rally, garrison, use and lose again.

**Architecture:** A new map object kind `OUTPOST` plus a table `outpost` (site, owner, truce, hordes beaten off). Rules live in a new
engine file `Outposts.kt`; rallies, marches, jobs and leaving call into it at one place each. Bonuses of a player come from one
function (`playerBonuses`) so research, alliance progress and outposts can never drift apart.

**Tech Stack:** Kotlin Multiplatform, Exposed/SQLite, Ktor, libGDX.

**Spec:** docs/superpowers/specs/2026-12-22-alliance-territory-design.md

## Global Constraints

- Every number in `shared/balance/balance.json`, identical copy in `dev/balance.json`.
- Concept (German) first, then code. Decisions E-55 ff. in `docs/DECISIONS.md` and concept section 20.
- `runCatching`, `.not()`, `ResultOf2` helpers, `Clock` and injected `Random` only, no `java.*` in `commonMain`.
- New DTO fields have defaults. Client texts in `assets/i18n/strings.properties`.
- Table directly in `V001__init.sql`. No commits: `git add` only.

## Review Focus

- An alliance is dissolved while its rally is on the way: no foreign key error, the march comes home.
- Two rallies of the same alliance arrive while it holds two outposts: the second one that would exceed the limit turns back.
- A rally is on its way when the outpost changes hands or the own alliance gets it: turn back, nobody attacks friends.
- A garrison march is on its way when the outpost is lost or the sender leaves the alliance: it returns home, no crash.
- Server is down over Sunday noon: exactly one horde afterwards.
- Production bonus starts and ends at the right moment for members that are offline.

---

### Task 1: Balance, rules and data types

**Files:** Modify `shared/.../balance/Balance.kt`, `BalanceValidator.kt`, `rules/Rules.kt`, `model/Enums.kt`, `dto/Dtos.kt`,
`dto/Reports.kt`, `shared/balance/balance.json`, `dev/balance.json`. Test: `shared/src/commonTest/.../OutpostRulesTest.kt`.

**Interfaces (produces):**
- `OutpostsBalance(sites: List<OutpostSite>, levels: Map<Int, OutpostLevel>, maxPerAlliance: Int, maxGarrison: Int, maxThreat: Int, retakeHours: Double, battleStartHour: Int, battleHours: Int, hordeDay: Int, hordeHour: Int)`; `hordeDay` 1 = Monday to 7 = Sunday.
- `OutpostSite(id: Int, name: String, x: Int, y: Int, level: Int, bonus: Map<BonusKind, Double>)`
- `OutpostLevel(radius: Double, gatherBonus: Double, defenseBonus: Double, threat: Int)`
- `Rules.outpostSite(id: Int): OutpostSite`, `Rules.outpostSiteAt(x: Int, y: Int, positions: Map<Int, Pair<Int, Int>>): OutpostSite?` (site whose circle covers the tile), `Rules.outpostThreat(site: OutpostSite, hordes: Int): Int` (capped at `maxThreat`), `Bonuses.of(map: Map<BonusKind, Double>)`.
- `MapObjectKind.OUTPOST`, `MarchKind.GARRISON`, `AchievementKind.OUTPOST_TAKEN`, `AchievementId.OUTPOST`.
- `MapObjectDto.site: Int = 0`, `IncomingDto.target: String? = null`, `BattleReport.targetName: String? = null`, `PlayerState.allianceBonuses: Map<BonusKind, Double> = emptyMap()`, `OutpostDto`, `OutpostsDto(battleFrom, battleUntil, hordeAt, outposts)`.

- [x] Tests: `sitesDoNotOverlap`, `tileBelongsToTheOutpostWithinRadius`, `threatRisesWithHordesUpToTheLimit`, `validatorFindsOverlapUnknownLevelAndBadHours`.
- [x] RED, implement, GREEN (`./gradlew :shared:jvmTest`).

### Task 2: Outposts on the map, one source of bonuses

**Files:** Create `server/.../engine/Outposts.kt`, `server/src/test/.../OutpostTest.kt`. Modify `V001__init.sql`, `db/Tables.kt`, `Jobs.kt`
(spawn, nightly move), `Economy.kt`, `BaseCommands.kt`, `Battle.kt`, `Marches.kt`, `StateBuilder.kt`, `MapView.kt`.

**Interfaces (produces):**
- `OutpostRow(site: Int, objectId: Long, allianceId: Long?, heldSince: Long, hordes: Int, lockedAlliance: Long?, lockedUntil: Long)`
- `outposts(): List<OutpostRow>`, `outpostOf(objectId: Long): OutpostRow?`, `outpostsOf(allianceId: Long): List<OutpostRow>`
- `Ctx.placeOutposts()`, `Ctx.playerBonuses(pid: Long): Bonuses`, `Ctx.setOutpostOwner(o: OutpostRow, newOwner: Long?, hordes: Int = o.hordes)` (to the zombies: retake lock), `Ctx.territoryAt(x: Int, y: Int): OutpostRow?`

- [x] Tests: `nineOutpostsExistAndSurviveTheNight`, `outpostTakesTheNearestFreeTile`, `membersGetTheProductionBonusFromTheMomentOfTaking`, `gatheringIsFasterOnlyInOwnTerritory`, `onlyMembersMayMoveIntoTheTerritory`.

### Task 3: Taking and garrison

**Files:** Modify `Rallies.kt`, `Marches.kt`, `Outposts.kt`, `Alliances.kt`. Test: `OutpostTest.kt`.

**Interfaces (produces):** `Ctx.battleTime(at: Long): LongRange` (current window or the next one), `Ctx.outpostRallyProblem(pid, target): ResultFailure?`,
`Ctx.battleOutpost(r: RallyRow, marches: List<MarchRow>, target: MapObjectRow)`, `Ctx.garrisonOf(objectId: Long): List<MarchRow>`,
`Ctx.giveUpOutpost(pid: Long, site: Int): Res<Unit>`, `Ctx.sendGarrisonHome(pid: Long, marchId: Long): Res<Unit>`.

- [x] Tests: `rallyTakesAnOutpostFromTheZombiesWithoutLoot`, `heldOutpostOnlyInBattleTimeByOfficers`, `joiningAfterBattleTimeIsAllowed`, `oneAttackPerEvening`, `victoriousMarchesStayAsGarrison`,
  `formerHolderIsLockedForADay`, `rallyFightsTheNewHolderButNotTheZombies`, `rallyOfADissolvedAllianceTurnsBack`, `garrisonDoesNotBlockMoving`, `limitOfThreeOutposts`,
  `limitIsCheckedAgainOnArrival`, `garrisonDefendsWithBonusAndGoesToTheHospital`, `emptyOutpostFallsWithoutAFight`,
  `atMostFiveGarrisonMarchesOnePerPlayer`, `defendersSeeTheRallyFromTheStart`, `attackEndsTheOwnShield`,
  `givingUpNeedsLeaderOrOfficer`, `leavingTakesTheGarrisonHome`, `dissolvedAllianceLosesItsOutposts`,
  `garrisonOnTheWayTurnsBackWhenTheOutpostIsLost`, `battleTimeFollowsTheTimeZone`.

### Task 4: Horde

**Files:** Modify `Events.kt`, `Jobs.kt`, `Outposts.kt`, `Rallies.kt` (shared loot function `shareNestLoot`). Test: `OutpostTest.kt`.

**Interfaces (produces):** `EventType.HORDE(recurring)`, `Ctx.onHorde()`, `Ctx.nextHorde(at: Long): Long`.

- [x] Tests: `hordeBeatenOffRaisesTheThreatAndPaysTheGarrison`, `hordeTakesAnUndefendedOutpost`, `zombieOutpostsFallBackToTheBaseThreatOnSunday`,
  `hordeRunsOnceAfterDowntime`, `hordeOnlyOnItsDay`.

### Task 5: Vouchers, achievements, API

**Files:** Modify `balance.json`, `Routes.kt`, `ApiClient.kt`, `Queries.kt`. Test: `OutpostTest.kt`, `ApiTest.kt`.

**Interfaces (produces):** `GET /api/outposts` → `OutpostsDto`, `POST /api/outposts/{site}/give-up`, `POST /api/outposts/garrison/{marchId}/send-home`;
`ApiClient.outposts()`, `giveUpOutpost(site)`, `sendGarrisonHome(marchId)`.

- [x] Tests: `hq10AndHq15GiveARelocationVoucher`, `takingAnOutpostGivesAVoucherOnce`, `shopSellsOneVoucherPerWeek`, `outpostListShowsOwnerGarrisonAndTimes`.

### Task 6: Client

**Files:** Modify `MapRenderer.kt`, `MapDialogs.kt`, `SocialDialogs.kt`, `BaseDialogs.kt`, `Common.kt`, `Labels`, `strings.properties`.
Test: `core` `AssetsTest`, `client` logic test for the territory lookup, screenshots with the desktop client and `ruinborn` start dialogs.

- [x] Tint of held land, sprite and label per outpost, tile dialog with actions, tab "Gebiet", incoming and report texts, all displayed times use `allianceBonuses`.
- [x] Screenshots: map with own and foreign territory, tile dialog in all three states (zombies, own, foreign), alliance tab.

### Task 7: Documents and proof

- [x] Concept sections 6, 7, 8, 9, 10, 14, 15, 20; `DECISIONS.md` E-55 ff.; `DEVLOG.md` section 17; `RELEASE_NOTES.md`; README.
- [x] End-to-end run on a local server with two alliances over the API: take, garrison, attack in battle time, horde.
- [x] 60-day simulation: pace of the early game unchanged. Full `./gradlew build`, fresh reviewer, fixes, combined ZIP.
