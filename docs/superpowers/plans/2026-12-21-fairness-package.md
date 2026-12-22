# Fairness package: implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Attack limit, offline shield with account deletion, new shields, alliance progress with donations, badges
and shop, admin gift to everyone and server rules, as specified.

**Architecture:** New rules and numbers live in `shared` (balance data classes, `Rules`, `Bonuses`), server logic as
`Ctx` extension functions in `server/engine`, schema changes directly in `V001__init.sql` (no migration before 1.0),
client UI in `core`. Alliance bonuses join the existing `Bonuses` sum. Every test runs on the real engine with
`TestWorld`.

**Tech Stack:** Kotlin 2.4.20, Ktor 3.6, Exposed 1.5 / SQLite, libGDX 1.14.2, kotlin-test, Bash (install script).

**Spec:** `docs/superpowers/specs/2026-12-21-fairness-package-design.md`

## Global Constraints

- **Never `git commit` or `git push`.** Stage new and changed files with `git add -- <paths>`.
- Concept first (Task 1). Decisions E-36 onwards in `docs/DECISIONS.md` and concept section 20.
- Every game number in `shared/balance/balance.json`, validated in `BalanceValidator`. No numbers in code.
- New DTO fields with defaults. Client texts in `assets/i18n/strings.properties` (German), `AssetsTest` must pass.
- `V001__init.sql` is changed in place (no `V002`). `docs/RELEASE_NOTES.md` says pre-release databases are
  incompatible.
- Style from `CLAUDE.md` (`runCatching`, `.not()`, `ResultOf2`, `ensure(...)?.let { return it }`, `Clock`, injected
  `Random`).
- Values from the spec: level gap `openFromHq` 15, `maxAbove` 5; `inactivityDays` 7, `offlineShieldDays` 60,
  `deleteAfterDays` 120; shield hours 1, 8, 24, 72, 168; zombie rare drops `SHIELD_1H` 0.02, `SHIELD_8H` 0.005, nest
  rare drop `SHIELD_8H` 0.1; `yearStart` 2 × `SHIELD_7D`; `donationsPerDay` 10, `donationsPerLevel`
  `[40, 70, 110, 150, 190]`, `costGrowth` 1.5, `maxLevel` 5, costs and effects per category as in spec §4;
  `baseMembers` 5; badges 1 / 10 / 10 / 2; shop list as in spec §5; `newbieHours` 168, `newbieEndsAtHq` 10,
  `TRAIN_SPEED` 0.5.

## Review Focus

1. An attacker reaches HQ 15+ while a march to a HQ-9 target is already outbound, or the target levels from 14 to 15
   on the way → the rule is checked again on arrival with the then-current levels (test in Task 4).
2. A player donates exactly at the level threshold, or two members donate the last needed donation one after another
   → exactly one level up, progress never exceeds the threshold, no donation into a maxed category (Task 7).
3. An account due for deletion still has an outbound march, a rally it leads, an alliance it leads alone, or a
   reinforcement in someone else's base → everything is cleaned, the server keeps running, no event points at missing
   rows (Task 5).
4. A shop purchase at Sunday 23:59 and Monday 00:01 server time → counted in different weeks (Task 8).
5. The year gift runs at the first daily reset of a year after a server restart or downtime over New Year → exactly
   once per year (Task 6).

---

### Task 1: Concept, decisions, release notes

**Files:** Modify `Ruinborn – Spielkonzept v1.md` (sections 1, 2, 7, 8, 9, 10, 11, 14, 15, 16, 20),
`docs/DECISIONS.md`; Create `docs/RELEASE_NOTES.md`.

- [ ] **Step 1:** Concept: fairness charter (no items, resources or shields for single players, gift to all as the
  only exception); start values (newbie 7 days / HQ 10, catch-up incl. training); section 8 table: offline shield
  (7 days, falls after 60), ban shield stays, `/shield` row removed, attack limit; section 9: base 5 places, alliance
  progress with five categories; section 10: shield items, rare drops, year gift, badges, shop; section 11: `/gift`,
  `/shield` removed, account deletion; section 14/15: new columns, tables, endpoints, `rulesAccepted`; section 16:
  rules file. German.
- [ ] **Step 2:** `docs/DECISIONS.md` E-36 attack limit (reinforcements not limited, owner's decision); E-37 offline
  shield and deletion incl. bans counting from ban end; E-38 shields and sources; E-39 alliance progress; E-40 badges
  and shop; E-41 admin gift, `/shield` removed; E-42 start values; E-43 server rules; E-44 schema changed in `V001`
  before 1.0. Section 20 lines for each.
- [ ] **Step 3:** `docs/RELEASE_NOTES.md` section "1.0.0": release and install (E-29 to E-35), this package, and
  "Datenbanken aus Vorabversionen sind nicht kompatibel: Server neu aufsetzen (Datenbank löschen)." Stage.

### Task 2: Shared rules and balance

**Files:** Modify `shared/.../model/Enums.kt`, `shared/.../balance/Balance.kt`, `shared/.../balance/BalanceValidator.kt`,
`shared/.../rules/Rules.kt`, `shared/.../rules/Bonuses.kt`, `shared/balance/balance.json`, `dev/balance.json` (copy);
Test `shared/src/commonTest/.../FairnessRulesTest.kt`.

**Interfaces (Produces):**
- `ItemId.SHIELD_1H`, `SHIELD_3D`, `SHIELD_7D`; `ErrorCode.LEVEL_GAP(409)`;
  `enum class AllianceTech { MEMBERS, GATHER, PRODUCTION, ATTACK, DEFENSE }`.
- Balance: `ProtectionBalance.levelGap: LevelGapBalance(openFromHq, maxAbove)`, `offlineShieldDays`,
  `deleteAfterDays`; `ZombiesBalance.rareDrops` and `NestsBalance.rareDrops: List<RareDrop(item, chance)>`;
  `Balance.yearStart: List<ItemCount(item, count)>`; `Balance.allianceTech: AllianceTechBalance(donationsPerDay,
  categories: Map<AllianceTech, AllianceTechCategory(maxLevel, donationsPerLevel: List<Int>, cost: Cost,
  costGrowth, bonusPerLevel: Map<BonusKind, Double>, membersPerLevel: Int = 0)>)`; `AllianceBalance.baseMembers`
  (replaces `maxMembers`); `Balance.badges: BadgesBalance(perHelp, perRally, perReinforcement, perDonation)`;
  `Balance.shop: List<ShopOffer(item, price, weeklyLimit: Int? = null)>`.
- `Rules.levelGapBlocks(actorHq: Int, targetHq: Int): Boolean`, `Rules.donationCost(tech: AllianceTech, level: Int):
  Cost`, `Rules.allianceMemberLimit(membersLevel: Int): Int`, `Bonuses.alliance(balance, levels: Map<AllianceTech,
  Int>): Bonuses`.

- [ ] **Step 1: Write the failing tests** in `FairnessRulesTest`:

```kotlin
@Test fun levelGapOnlyBelowHq15() {
    assertFalse(rules.levelGapBlocks(actorHq = 14, targetHq = 9))
    assertTrue(rules.levelGapBlocks(actorHq = 15, targetHq = 9))
    assertFalse(rules.levelGapBlocks(actorHq = 30, targetHq = 15))
    assertFalse(rules.levelGapBlocks(actorHq = 3, targetHq = 9))
}
@Test fun donationCostGrowsWithLevel() {
    assertEquals(Cost(food = 3000), rules.donationCost(AllianceTech.GATHER, 0))
    assertEquals(Cost(food = 4500), rules.donationCost(AllianceTech.GATHER, 1))
    assertEquals(Cost(steel = 1500, wood = 1500), rules.donationCost(AllianceTech.DEFENSE, 0))
}
@Test fun allianceBonusesAndMembers() {
    val b = Bonuses.alliance(balance, mapOf(AllianceTech.GATHER to 5, AllianceTech.ATTACK to 2, AllianceTech.PRODUCTION to 1))
    assertEquals(0.15, b[BonusKind.GATHER_SPEED], 1e-9)
    assertEquals(0.02, b[BonusKind.VEHICLE_ATK], 1e-9)
    assertEquals(0.02, b[BonusKind.PROD_STEEL], 1e-9)
    assertEquals(0.0, b[BonusKind.INFANTRY_DEF], 1e-9)
    assertEquals(5, rules.allianceMemberLimit(0)); assertEquals(10, rules.allianceMemberLimit(5))
}
@Test fun maxingEverythingTakesAboutTwoMonthsForFiveMembers() {
    val total = balance.allianceTech.categories.values.sumOf { it.donationsPerLevel.sum() }
    val days = total / (5.0 * balance.allianceTech.donationsPerDay)
    assertTrue(days in 50.0..70.0, "days=$days")
}
@Test fun validatorRejectsBrokenFairnessValues() {
    // donationsPerLevel must have maxLevel entries, chances in 0..1, shop prices > 0
    assertTrue(BalanceValidator.problems(balance.copy(shop = listOf(ShopOffer(ItemId.SHIELD_3D, 0)))).isNotEmpty())
}
```

- [ ] **Step 2: Run** `./gradlew :shared:jvmTest` → compile failure (missing types).
- [ ] **Step 3: Implement** types, JSON values (spec numbers), validator rules (lists sized `maxLevel`, chances in
  `0..1`, prices > 0, limits > 0, `baseMembers` > 0, `levelGap` values > 0, shield hours for every `SHIELD_*` item),
  `Rules` functions and `Bonuses.alliance`. Achievement rewards: `HQ_15`, `HQ_20`, `ZOMBIES_200` get
  `{ "item": "SHIELD_7D" }`. Copy the JSON to `dev/balance.json`.
- [ ] **Step 4: Run** `./gradlew :shared:jvmTest` → pass. Stage.

### Task 3: Schema and repository

**Files:** Modify `server/src/main/resources/db/V001__init.sql`, `server/.../db/Tables.kt`, `server/.../engine/Repo.kt`.

**Interfaces (Produces):** columns `player.offline_until INTEGER NOT NULL DEFAULT 0`, `player.badges INTEGER NOT NULL
DEFAULT 0`, `player.donation_day TEXT NOT NULL DEFAULT ''`, `player.donations INTEGER NOT NULL DEFAULT 0`,
`account.banned_at INTEGER NOT NULL DEFAULT 0`; tables `alliance_tech (alliance_id REFERENCES alliance ON DELETE
CASCADE, category TEXT, level INTEGER, progress INTEGER, PRIMARY KEY (alliance_id, category))`, `shop_purchase
(player_id REFERENCES player ON DELETE CASCADE, item TEXT, week TEXT, count INTEGER, PRIMARY KEY (player_id, item,
week))`. `PlayerRow.offlineUntil`, `PlayerRow.badges`; `PlayerRow.protectedAt(now)` includes `offlineUntil`.
`const val PERMANENT_UNTIL` replaces `INACTIVITY_SHIELD_UNTIL` (same value, used for permanent bans only).

- [ ] **Step 1:** Change schema, tables, row mapping. `./gradlew :server:test` → all existing tests pass (migration
  test included). Stage.

### Task 4: Attack limit

**Files:** Modify `server/.../engine/Marches.kt` (`startMarch`, `validPlayerTarget`, `onMarchArrive` for gathering
targets), `server/.../engine/Rallies.kt` (`rallyTargetProblem`, `createRally`, `joinRally`, `onRallyLaunch`); Test
`server/src/test/.../FairnessFlowTest.kt`.

**Interfaces (Produces):** `fun Ctx.levelGapProblem(actors: Collection<Long>, targetPid: Long): ResultFailure?`
(uses the highest HQ of `actors`; `null` if allowed).

- [ ] **Step 1: Write the failing tests** (two players near each other, HQ set with `setLevels`):
  `attackOnWeakBaseBlockedByLevelGap` (HQ 15 vs HQ 9 → `LEVEL_GAP` for ATTACK and SCOUT; HQ 14 vs 9 allowed),
  `openFromHq15` (HQ 30 vs 15 allowed), `gatheringMarchUsesOwnerHq` (attack on a field gathered by HQ 9 from HQ 15 →
  `LEVEL_GAP`), `rallyUsesStrongestParticipant` (starter HQ 10 vs target 9 allowed, joiner HQ 16 → join fails;
  levels changed before launch → rally cancelled with report), `arrivalChecksAgain` (HQ 14 sends to HQ 9, then set
  HQ 15 before arrival → march turns back with report, no battle).
- [ ] **Step 2: Run** `./gradlew :server:test --tests '*FairnessFlowTest*'` → fail.
- [ ] **Step 3: Implement** `levelGapProblem` with `rules.levelGapBlocks` and HQ levels from `buildings`; call it at
  the places named above; on arrival and launch treat a failing check like a protected target (existing
  `targetUnavailable` / rally cancel path), report text "Dieses Ziel ist zu schwach für dich (HQ-Abstand)."
  Reinforcements unchanged.
- [ ] **Step 4: Run** the test class and `./gradlew :server:test` → pass. Stage.

### Task 5: Offline shield, deletion, bans, `/shield` removed

**Files:** Modify `server/.../engine/Jobs.kt` (`onDailyReset`, `onCleanup`), `server/.../engine/Accounts.kt`
(`markActive`), `server/.../admin/Admin.kt` (ban stores `banned_at`, `/shield` removed, help text),
`server/.../engine/StateBuilder.kt`, `server/.../engine/MapView.kt`, `shared/.../dto/Dtos.kt`; Create
`server/.../engine/Deletion.kt`; Test `FairnessFlowTest`.

**Interfaces (Produces):** `PlayerState.offlineUntil: Long = 0`, `MapObjectDto.offline: Boolean = false`;
`fun Ctx.deleteAccount(pid: Long, reason: String)`; `fun Ctx.deletionReference(pid: Long): Long` (last login, or ban
end for temporary bans, or `banned_at` for permanent bans).

- [ ] **Step 1: Write the failing tests:** `offlineShieldAfterSevenDaysAndFallsAfterSixty` (advance 7 days + reset →
  protected, map `offline` true; advance to day 60 + 1 → not protected), `loginEndsOfflineShield`,
  `accountDeletedAfter120Days`
  (base gone from map, name free: `register` with same name works), `adminsAreNotDeleted`,
  `deletionCleansMarchesRalliesAndAlliances` (deleted player has an outbound march, leads a rally and an alliance with
  one other member, has a reinforcement stationed elsewhere → after cleanup: no rows of the player, the other member
  leads, the host has no stationed march, `restart()` processes events without errors),
  `temporaryBanCountsFromBanEnd` (ban 200 days at day 0 → not deleted at day 130, deleted 120 days after ban end),
  `permanentBanDeletedAfter120DaysFromBan`, `shieldCommandRemoved` (`/shield` answers "Unbekannter Befehl").
- [ ] **Step 2: Run** → fail.
- [ ] **Step 3: Implement.** Daily reset sets `offline_until = last_active_at + offlineShieldDays` for players inactive
  ≥ `inactivityDays` with `offline_until = 0`; `markActive` sets 0. Cleanup deletes due accounts (not admins) via
  `deleteAccount`: recall own marches and remove stationed ones, cancel rallies led, leave or dissolve the alliance
  (existing leave path), delete scheduled events whose payload points at the player or their marches or timers,
  audit log entry, then delete the account row (cascade). Ban: store `banned_at = now`; permanent bans use
  `PERMANENT_UNTIL`. Remove `INACTIVITY_SHIELD_UNTIL` usage.
- [ ] **Step 4: Run** → pass; `./gradlew :server:test` → pass. Stage.

### Task 6: Shield items, rare drops, year gift

**Files:** Modify `server/.../engine/Fights.kt` (zombie drops), `server/.../engine/Rallies.kt` (nest rewards),
`server/.../engine/Jobs.kt` (year gift in `onDailyReset`); Test `FairnessFlowTest`.

**Interfaces (Produces):** `fun Ctx.rollRareDrops(pid: Long, drops: List<RareDrop>): List<ItemId>` (adds the items,
returns them for the report); `fun Ctx.giveYearGift()`.

- [ ] **Step 1: Write the failing tests:** `rareDropFromZombie` (TestWorld with a balance copy where the
  `SHIELD_1H` chance is 1.0 → item in inventory and in the battle report), `newShieldsWork` (use `SHIELD_7D` →
  shield until now + 168 h; `SHIELD_3D` later does not shorten it), `yearGiftOncePerYear` (clock 31.12. → reset on
  1.1. gives 2 × `SHIELD_7D` and a report; second reset same year and `restart()` give nothing; next year again),
  `hq15AchievementGivesSevenDayShield`.
- [ ] **Step 2: Run** → fail.
- [ ] **Step 3: Implement** with the injected `Random`; year gift keyed by `server_meta` `year_gift` = year in the
  configured zone.
- [ ] **Step 4: Run** → pass. Stage.

### Task 7: Alliance progress

**Files:** Create `server/.../engine/AllianceTech.kt`; Modify `server/.../engine/Alliances.kt` (member limit, settle
on join/leave/kick/disband), `server/.../engine/Economy.kt` (`economyBonuses` gets alliance levels),
`server/.../engine/Marches.kt` (gather rate), `server/.../engine/Battle.kt` (`marchFighter`, `homeFighter`),
`server/.../api/Routes.kt`, `shared/.../dto/Dtos.kt`, `client/.../net/ApiClient.kt`; Test
`server/src/test/.../AllianceTechTest.kt`.

**Interfaces (Produces):** `POST /api/alliance/donate` body `DonateRequest(tech: AllianceTech)` → `PlayerState`;
`AllianceDetailDto.tech: List<AllianceTechDto(tech, level, progress, needed, nextCost: Cost?)> = emptyList()`,
`AllianceDetailDto.memberLimit: Int = 0`; `PlayerState.donationsLeft: Int = 0`; `fun Ctx.donate(pid: Long, tech:
AllianceTech): Res<Unit>`; `fun Ctx.allianceLevels(pid: Long): Map<AllianceTech, Int>` (empty without alliance);
`ApiClient.donate(r: DonateRequest)`.

- [ ] **Step 1: Write the failing tests:** `donatePaysCostAndCounts` (3,000 food paid for GATHER level 0, progress 1,
  donations left 9, badges +2), `tenDonationsPerDay` (11th → `VALIDATION`, next day allowed again),
  `levelUpAtThresholdExactlyOnce` (39 donations then one more → level 1, progress 0, report to all members),
  `maxedCategoryRejects` (level 5 → `MAX_LEVEL`), `memberLimitGrowsWithMembersLevel` (6th member → `ALLIANCE_FULL`; at
  MEMBERS 1 allowed), `productionBonusSettledBeforeChange` (member's production up to the level up uses the old bonus:
  compare resources after 1 h with and without the change), `combatBonusApplies` (fighter bonuses include
  `INFANTRY_ATK` 0.01 per ATTACK level), `leaverKeepsBadgesAllianceKeepsLevels`.
- [ ] **Step 2: Run** → fail.
- [ ] **Step 3: Implement.** Donation counter: `player.donation_day` = `dayKey()`, reset when the day changed. Level
  up: settle all members first if the category affects production.
- [ ] **Step 4: Run** → pass; `./gradlew :server:test :client:jvmTest` → pass. Stage.

### Task 8: Badges, shop, admin gift

**Files:** Create `server/.../engine/Shop.kt`; Modify `server/.../engine/Alliances.kt` (`helpAll`),
`server/.../engine/Rallies.kt` (rally fight), `server/.../engine/Fights.kt` (reinforcement in defense),
`server/.../admin/Admin.kt` (`/gift`), `server/.../api/Routes.kt`, `shared/.../dto/Dtos.kt`,
`client/.../net/ApiClient.kt`, `server/.../engine/Progress.kt` (`GameTime.weekKey` if placed there); Test
`server/src/test/.../ShopTest.kt`.

**Interfaces (Produces):** `PlayerState.badges: Long = 0`, `PlayerState.shopBought: Map<ItemId, Int> = emptyMap()`
(this week); `POST /api/shop/buy` `ShopBuyRequest(item: ItemId, count: Int)` → `PlayerState`; `fun Ctx.buy(pid: Long,
item: ItemId, count: Int): Res<Unit>`; `fun Ctx.addBadges(pid: Long, amount: Long)`; `fun Ctx.weekKey(at: Long = now):
String` (ISO week, Monday 00:00 in the configured zone); `/gift <item-id> <count> [text]`.

- [ ] **Step 1: Write the failing tests:** `badgesForHelpRallyReinforcementDonation` (1 per help, 10 per rally
  participant in a fight, 10 per reinforcing player in a defense, 2 per donation), `buyPaysBadgesAndGivesItem`,
  `weeklyLimitAndWeekChange` (second `SHIELD_3D` same week → `VALIDATION`; Sunday 23:59 vs Monday 00:01 local time →
  different weeks), `notEnoughBadges`, `itemNotInShop`, `giftGoesToEveryAccountWithReportAndAudit` (3 accounts, count
  2 → each has 2 more, report text, `audit_log` row), `giftRejectsBadCount` (0 and 101).
- [ ] **Step 2: Run** → fail.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** → pass. Stage.

### Task 9: Server rules

**Files:** Modify `server/.../ServerConfig.kt` (`rulesPath: String? = null`), `server/.../App.kt` (load text),
`server/.../api/Routes.kt` (`GET /api/rules`, register check), `shared/.../dto/Dtos.kt`
(`RegisterRequest.rulesAccepted = false`, `RulesDto(text)`), `client/.../net/ApiClient.kt`, `client/.../GameClient.kt`
(register passes the flag), `deploy/install.sh`, `deploy/test/scenarios.sh`; Create
`server/src/main/resources/rules-default.txt`; Test `ApiTest` additions.

**Interfaces (Produces):** `ApiClient.rules(): ApiResult<RulesDto>`; `GameClient.register(name, password, invite,
rulesAccepted: Boolean)`.

- [ ] **Step 1: Write the failing tests:** `registerWithoutAcceptingRulesFails` (`VALIDATION`), `rulesEndpointServesFileOrDefault`
  (with `rulesPath` file → its text; without → default text starting with "Serverregeln"); scenario in
  `scenarios.sh`: first install writes `/etc/ruinborn/rules.txt` 0640 root:ruinborn and `"rulesPath"` in config; a
  changed rules file survives an update.
- [ ] **Step 2: Run** `./gradlew :server:test` and `deploy/test/run.sh` → fail.
- [ ] **Step 3: Implement.** Default German text per spec §8. Existing test helpers that register over HTTP send
  `rulesAccepted = true`.
- [ ] **Step 4: Run** → pass, `shellcheck` clean. Stage.

### Task 10: Client

**Files:** Modify `core/.../dialog/MapDialogs.kt` (tile dialog: level gap, offline text), `core/.../render/MapRenderer.kt`
(offline mark), `core/.../dialog/SocialDialogs.kt` (alliance tab "Fortschritt"), `core/.../dialog/BaseDialogs.kt`
(MoreDialog: Shop, Serverregeln; profile badges), `core/.../screen/LoginScreen.kt` (checkbox and rules dialog),
`assets/i18n/strings.properties`; Create `core/.../dialog/ShopDialogs.kt`.

- [ ] **Step 1:** Build the UI on the DTOs from Tasks 4 to 9. The tile dialog computes the level gap with
  `rules.levelGapBlocks` from the own HQ and the base's HQ level (if the map DTO's `level` is not the owner's HQ,
  add `hq: Int = 0` to `MapObjectDto` in Task 4).
- [ ] **Step 2: Run** `./gradlew :core:test` → `AssetsTest` passes.
- [ ] **Step 3: Manual check** with the dev server and `--dialog`/`--screenshot`: alliance progress tab, shop, rules
  dialog from the register tab, tile dialog of a protected weak base, offline mark (set via a test account and
  `/`-free DB tweak or a fast `gameSpeed`). Stage.

### Task 11: Docs and final check

**Files:** Modify `docs/OPERATIONS.md` (admin commands: `/gift`, no `/shield`; rules file; account deletion),
`README.md` (test count), `docs/DEVLOG.md` (§15), `CLAUDE.md` if conventions changed.

- [ ] **Step 1:** Update docs. **Run** `./gradlew build :server:buildFatJar`, `deploy/test/run.sh`, `shellcheck`,
  `actionlint` → all green. Stage.
