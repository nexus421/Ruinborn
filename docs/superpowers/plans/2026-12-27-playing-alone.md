# Playing Alone Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Nothing important in the game needs a second player.

**Architecture:** `MarchKind.ATTACK` gets the outpost as a target and shares the battle with the rally. The limit of a horde is one new
number per outpost level. The rest are single places in progress, HUD and texts.

**Tech Stack:** Kotlin Multiplatform, Exposed/SQLite, Ktor, libGDX.

**Spec:** docs/superpowers/specs/2026-12-27-playing-alone-design.md

## Global Constraints

- Numbers only in `shared/balance/balance.json`. `outposts.maxThreat` stays, apps up to 0.2.0 need it.
- No change of paths or DTOs, no migration.
- Existing tests are only changed after the owner has approved each of them. `numbers.txt` is recorded after reading its diff.
- Test first. No commit, the owner signs commits.

## Review Focus

- The outpost changes hands while a direct attack is on its way: the march turns back and says why, without a battle.
- The player leaves the alliance while the march is on its way: it turns back.
- Two direct attacks on the same outpost: the first winner stays, the second turns back.
- Three outposts are claimed by marches on their way: a fourth attack is refused.
- A direct attack does not end the own shield, and the app does not claim it would.

### Task 1: Limit for hordes

**Files:** `shared/balance/balance.json`, `Balance.kt` (`OutpostLevel.maxThreat: Int`), `BalanceValidator.kt`, `Rules.outpostThreat`,
test `shared/.../HordeLimitTest.kt`

- [x] Test: threat after 0, 1, 2, 3, 50 hordes is 1, 2, 3, 3, 3 on level 1, 3, 4, 5, 5, 5 on level 2, 5, 6, 7, 8, 8 on level 3.
      The overall `maxThreat` still wins if it is lower. The validator refuses a limit below the first threat.
- [x] Implement `min(threat + hordes, min(level.maxThreat, outposts.maxThreat))`

### Task 2: Direct attack on the server

**Files:** `Marches.kt` (`startMarch`, `onMarchArrive`), `Outposts.kt` (`outpostProblem`, `claimedOutposts`, `outpostAttackObsolete`,
`battleOutpost`), `Rallies.kt`, test `server/.../OutpostAttackTest.kt`

**Interfaces:** `battleOutpost(allianceId: Long, kind: MarchKind, marches: List<MarchRow>, target: MapObjectRow)`,
`outpostAttackObsolete(allianceId: Long?, versusAlliance: Boolean, o: OutpostRow): String?`

- [x] Tests: a single member takes the outpost and stays as garrison without waiting, a lost attack heals the zombies, every line of the
      review focus, refusals (no alliance, own outpost, outpost of another alliance, lock, limit), no badges, achievement
- [x] Implement

### Task 3: Direct attack in the app

**Files:** `Forecast.kt` (`Rules.guardForecast(troops, bonuses, level)`), `MapDialogs.kt`, `strings.properties`, `PlayerActionsTest` (new entry),
test `core/.../app/OutpostAttackDialogTest.kt`

- [x] Tests: "Angreifen" sends `POST /api/marches` with `ATTACK`, the rating is visible, no question about the shield, without an alliance the
      dialog says that one can be founded alone, no button at outposts of others
- [x] Implement

### Task 4: Goals

**Files:** `AllianceTech.kt` (`donate`), `Outposts.kt` (`hordeAttack`), `Hud.kt`, `strings.properties`, tests `server/.../SoloGoalsTest.kt`,
`core/.../NextGoalTest.kt`

- [x] Tests: two donations and one help give 3, a refused donation counts nothing, a horde beaten off completes `DEFENSE_WIN` for the garrison
      only, a lost one does not, the next goal skips scouting and falls back to it at the very end
- [x] Implement

### Task 5: Finish

- [x] Ask the owner about existing tests that contradict the new rules, then change exactly those
- [x] Record `numbers.txt`, read the diff
- [x] `./gradlew --no-daemon build`, look at the new dialog on screen
- [ ] Release notes and devlog are done, the commit waits for the owner
