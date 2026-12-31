# Weekly Alarm Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Once a week, on a day nobody knows, a horde stands before the own gate. Whoever holds ten waves within 24 hours gets a gift, whoever does not has a fifth of
the troops wounded.

**Architecture:** The alarm is a run of the minigame in the mode `ALARM`. Seed and strength come from the 24 rehearsed plans in the balance, the outcome from the same replay
as any other run. The server only knows that an alarm waits. It begins with a call the app makes at the first tap, and ends with a scheduled event like a shield.

**Tech Stack:** as in `2026-12-30-siege.md`, which must be finished.

**Spec:** `docs/superpowers/specs/2026-12-30-siege-design.md`, section 5 and the parts of 6, 8 and 9 about the alarm.

## Global Constraints

- All constraints of `2026-12-30-siege.md` stay in force, above all: no commit, no push, concept first, numbers only in the balance (`siege.alarm`, already there).
- Nobody dies. Shields, beginner's protection and `gameSpeed` do not change the alarm.
- An alarm never begins on its own: not by loading the state, not by the reload every 60 seconds, not for old apps and not for the neighbors of `tools/player`.
- Nobody loses anything because the server was off or because they were not in the app during the whole week.
- All or nothing: held waves do not reduce the loss. No help by allies, the owner has explicitly refused it.

## Review Focus

- The server is off while an alarm runs, for hours or for the 45 minutes around its end: the end moves by the same time, for everybody, before overdue events are processed (Task 3).
- A win without a connection, then a new attempt or the end of the time: the win arrives first and counts (Task 4, Task 5).
- The win arrives twice, from two devices, or in the same second in which the time runs out: exactly one outcome, exactly one gift (Task 4).
- No hospital, a full one, or every unit away: fewer or no wounded, a report that fits, no negative numbers (Task 2, Task 4).
- HQ or wall get finished while an attempt runs: the attempt keeps its values, the next one gets the new ones (Task 4).
- An alarm that began on Sunday evening still runs when the next week begins: it keeps its 24 hours and its horde, and the next one waits until it is over (Task 3).

---

### Task 1: Concept and decisions

**Files:** `Ruinborn – Spielkonzept v1.md`, `docs/DECISIONS.md`

- [ ] Section 5 of the spec becomes a subsection „Alarm“ in section 8 (it touches troops and wall), the gift goes to 10, banner and window to 12, event and call to 13 and 15, tables to 14, tuning to 17
- [ ] Decisions: begins with the first tap, not with loading; day without a boss, the same for all; 24 rehearsed hordes in random order; loss limited by march, beds and who is at home; 30 minutes to finish an attempt; no alarm in the week the server learns about it.
      `git add`

### Task 2: Loss and gift

**Files:** `shared/.../rules/Rules.kt`, test create `shared/src/commonTest/.../AlarmRulesTest.kt`

**Interfaces, produces:**
- `fun Rules.alarmWounded(healthy: Long, atHome: Long, marchSize: Long, freeBeds: Long): Long`
- `fun Rules.alarmGift(level: Int): List<Reward>`

- [ ] Write the tests:
  - `aFifthButNeverTooMany`: `(1000, 1000, 9999, 9999)` → 200, `(1000, 150, …)` → 150, march 120 → 120, beds 40 → 40, beds 0 → 0, `(4, 4, …)` → 0, negative beds → 0
  - `theGiftIsThatOfTheHqWithoutExtras`: `alarmGift(l) == hqGift(l)` for every level without a milestone, for level 50 and 100 the same chests but no cosmetics
- [ ] Implement, run `:shared:jvmTest --tests '*AlarmRulesTest*'`, expected PASS. `git add`

### Task 3: Week, beginning and end

**Files:**
- Create: `server/.../engine/Alarm.kt`
- Modify: `Boss.kt` (`bossDays` becomes `internal`), `Events.kt` (`ALARM_END`), `Jobs.kt`, `Deletion.kt` (`skipDowntime`), `SiegeDtos.kt`, `Siege.kt`, `Routes.kt`
- Test: create `server/src/test/kotlin/.../AlarmPlanTest.kt`

**Interfaces, produces:**
- `AlarmDto(waiting: Boolean = false, theme: SiegeTheme? = null, endsAt: Long = 0, lives: Int = 0, attempts: Int = 0, outcome: SiegeEnd? = null, wounded: Long = 0)`, `SiegeDto.alarm: AlarmDto? = null` (null = nothing this week)
- `fun Ctx.alarmWeek(): AlarmWeek?` with `day: Int` (1 = Monday) and `plan: Int` (index into `siege.alarm.list`), kept in `server_meta` as `alarm_week` = `monday:day:plan`. The plans still to come stand in `alarm_order`, when it is empty all are shuffled again. A running alarm takes its horde from the column `plan` of `siege_alarm`, never
  from the week
- `fun Ctx.openAlarm(pid: Long): Res<Unit>`, `POST /api/siege/alarm` → `PlayerState`
- `fun Ctx.onAlarmEnd(pid: Long)`

- [ ] Write `AlarmPlanTest`:
  - `neverOnADayOfTheBoss`: 30 weeks, always a day without boss; 24 weeks bring 24 different plans; seven days of boss in an own balance → any day
  - `onlyTheFirstTapStartsIt`: on the day, `state(pid)` ten times → `alarm.waiting`, no event, no row; `openAlarm` → `endsAt == now + 24 h`, theme and lives set, second call changes nothing
  - `aNewDayBeginsAtFour`: not waiting at 3:59 of the day, waiting at 4:00, still waiting on Sunday, gone on Monday at 4:00 without any loss or report
  - `whoGetsOne`: HQ 4 never, HQ 5 yes; not in the week in which `alarm_week` is written for the first time
  - `aDowntimeDoesNotCount`: alarm with 3 h left, server off for 10 h → 3 h left, give or take the 5 minutes by which the server knows when it went off; off for 45 minutes, from 20 minutes before the end → nobody is wounded, 20 minutes left. So the end moves
    before the check for `MIN_DOWNTIME_MS` in `skipDowntime`, together with its event
  - `overTheEndOfTheWeek`: began on Sunday at 20:00, next alarm on Monday: `waiting` only after the first one is over
- [ ] Implement. `openAlarm` outside of an alarm answers with the state and changes nothing, no error: the app may be a moment late. Run, expected PASS
- [ ] Roll the week in `onDailyReset`, right after `planBoss()`. Tried out: two more shuffles there disturb none of the existing 500 server tests, although they run with fixed random numbers. Run them all once more here (`:server:test`) before you go on. `git add`

### Task 4: Attempts and outcome

**Files:** `Alarm.kt`, `Siege.kt`, `SiegeDtos.kt`, `Admin.kt`, test create `server/src/test/kotlin/.../AlarmOutcomeTest.kt`, entry in `RejectionTest`

**Interfaces:** `startSiege` with `mode = ALARM` builds `SiegeConfig(seed, hq, ALARM, theme = …, found = …, strength = plan.strengths()[hq − fromHq], wall = level of the wall)` from the plan and the player's HQ and wall of now, and counts `attempts`. `seeds` stays `null`: an alarm has one seed, its horde is the same every time on purpose, and `given` holds one time (`SiegeCheatTest.aRunWithOneSeedGetsNoSections`). The check of the time in `reportSiege` holds for it as well. `SiegeResultDto.alarm: SiegeEnd? = null` tells the app how the alarm ended, it never decides that itself

- [ ] Write the tests (outcomes with real replays: `playSiege` for a win, no moves but `Call` for a loss):
  - `aWinBringsTheGiftOnce`: items and chests of `alarmGift(hq)`, a report „Alarm überstanden“, `outcome == WON`, no event left; the same report again, or a second attempt of another device → no second gift
  - `anAttemptCanBeReportedInTheMiddle`: `startSiege(ALARM)`, a report after five waves, one after eight → both answered, the attempt is still open, `seeds` empty
  - `aLostAttemptCostsNothing`: before the end any number of attempts, always the same seed
  - `ignoringItWoundsAFifth`: 700 at home in three kinds, 300 on a march, one alarm later exactly 200 wounded, taken from home by share, the rest one by one from the largest group; units in training do not count, those being upgraded do (`upgrading(pid)`, they exist already); `woundedTotal` never above the capacity; report „Die Horde war in deiner Basis“
  - `nobodyThere`: everything on marches, or no hospital → nobody wounded, the report says so
  - `finishingInTime`: attempt begun one minute before the end, won 20 minutes after → counts; lost 5 minutes after → the loss is settled at once; no report until 30 minutes after → loss; a new attempt after the end, and a win that arrives after the 30 minutes → `assertRefused(REQUIREMENT_NOT_MET, …, "Der Alarm ist schon vorbei.")`, no gift
  - `anUpgradeMeanwhile`: HQ gets finished during an attempt → the attempt is replayed with its own config, the gift follows the HQ of now
  - `protectionChangesNothing`: shield and beginner's protection stay untouched and do not prevent the loss
- [ ] Implement. One function `settleAlarm(pid, won)` that returns at once if `outcome` is already set
- [ ] Development command `/alarm <name> [fog|pack|tank|twins]` next to `/give <name> …`, only with `devMode`: an alarm for this player right now, with the first plan of that kind. Run, expected PASS. `git add`

### Task 5: The app

**Files:**
- Create: `core/.../client/dialog/AlarmDialog.kt`
- Modify: `ApiClient.kt` (`suspend fun openAlarm()` → `PlayerState`), `UiScreen.kt` or `RuinbornGame.kt` (first tap), `Hud.kt` (banner), `SiegeDialog.kt`, `SiegeFieldDialogs.kt` (end), `BuildingDialogs.kt` (wall), `MoreDialogs.kt` (guide), `strings.properties`
- Test: create `core/src/test/.../app/AlarmDialogTest.kt`, entries in `PlayerActionsTest`, `DialogWidthTest`

- [ ] Write the tests:
  - `theFirstTapOpensIt`: state with `waiting`, 5 minutes without a touch → nothing sent; one tap anywhere on base, map or in the minigame → exactly one `POST /api/siege/alarm`; the tap itself still works; further taps send nothing; without a connection the next tap
    tries again. Use a capture listener on the stage in `UiScreen` that returns false: `TestApp` taps the stage and never the input processor, and a click listener on its root breaks `DialogWidthTest`
  - `theBannerLeadsToTheHorde`: red banner „Alarm: {0}, noch {1}“ on base and map while an alarm runs, countdown, gone after the outcome. A tap shows the base with the camera at the gate
  - `theHordeStandsBeforeTheGate` (added on 31.12.2026): while an alarm runs the base shows a crowd with a red exclamation mark, a tap on any of them opens `AlarmDialog`, a tap on the wall beside it still opens the wall. Places are a pure function of the seed of the alarm: no grid, clumps, nobody inside the wall or
    in somebody else, nobody hidden completely, everybody looks roughly at the gate, whoever stands at it hammers. The own guards outside of the gate are gone meanwhile
  - `theWindowSaysEverything`: horde with its text, „{0} Lebenspunkte“ with the reason if the wall lags behind, what one gets (`alarmGift`), what one loses (`alarm.lose.text`, calculated like the server, `alarm.lose.none` if that is nobody), „Verteidigen“, after an attempt „Noch einmal versuchen“, with a
    saved attempt „Weiterspielen“
  - after a win the end window shows the gift, after a loss the time that is left, both from `SiegeResultDto.alarm`; while the report still waits for a connection it says so and promises nothing
  - `aWinIsNotLostByTheNextAttempt`: won without a connection, then „Noch einmal versuchen“ → first the report (`SiegeReporter.settle`), then the window with the gift, no new attempt
  - „Lauf beenden“ asks with `alarm.quit.ask`, not with the text about waves that count
- [ ] The run of an alarm: map „Vor deinem Tor“, „Welle {0} von 10“, own wall. The window of the wall gets the line „Beim Alarm hat dein Tor {0} Lebenspunkte.“ The guide gets a paragraph „Alarm“ under „Kampf“
- [ ] Run `:core:test`, expected PASS. `git add`

### Task 6: Finish

- [ ] `SiegeAlarmTest` still passes; if numbers changed, `rehearseAlarms` first. Teach `tools/balance/longrun.py` a weekly gift (it has no option for it): HQ 100 should come two to three percent earlier, write the number into section 17 of the concept
- [ ] `CompatibilityTest`: the last released app plays on a server with a running alarm and never starts one. `tools/player` neighbors neither
- [ ] `./gradlew --no-daemon build`, expected PASS
- [ ] Play it on the desktop: `/alarm pack`, lose once, win once, let one run out (set the clock of the test server). Pictures of banner, window, field and both outcomes in full size for the owner
- [ ] Release notes (German players read: what happens, when, what it costs, that nobody dies), `DEVLOG`, `OPERATIONS`. `git add`
