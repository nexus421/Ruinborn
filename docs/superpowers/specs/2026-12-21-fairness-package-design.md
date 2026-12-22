# Fairness package: design

Date: 21.12.2026. Status: draft for review. Builds on the release and install work of the same day (E-29 to E-35).

## Intent

Ruinborn should be fun, fair and playable without money for a long time, also when strangers join a server. Two
problems stand in the way: late joiners and casual players get farmed by stronger players, and there is too little to
discover and work towards together. This package protects weaker players by rule instead of by goodwill, makes long
absences safe without leaving dead bases forever, and adds alliance progress, a currency earned by supporting the
alliance and a shop to spend it in. Fair play stays the guiding principle: nothing can be bought with money, admins
can never favour single players.

## Goals

1. **Attack limit.** While the target's HQ is below 15, the attacker's HQ may be at most 5 levels higher. From HQ 15
   on, a base is open to everyone. Applies to attacks and scouting on bases, to rallies (measured by the strongest
   participant) and to attacks on gathering marches (measured by the march owner's HQ).
2. **Offline shield.** After 7 days without login a base gets a visible offline shield. It falls 60 days after the
   last login. Accounts without login for 120 days are deleted with everything that belongs to them.
3. **More shields, used sparingly.** Items for 1 hour, 8 hours, 1 day, 3 days and 7 days. 1 h and 8 h are rare drops
   from zombies and nests. 7 days come from special achievements and twice at the start of every year. 1 day and
   3 days come only from the shop. There is no 14-day shield.
4. **Alliance progress.** Five categories with their own level 0 to 5, raised by member donations: members (+1 place
   per level, 5 to 10), gathering, production, attack and defense. Each category takes different resources, each
   donation gets more expensive with the category's level. At most 10 donations per player per day. With 5 active
   members donating every day, everything is maxed after about 2 months.
5. **Badges and shop.** Players earn badges ("Ehrenabzeichen") for alliance help, rallies, reinforcements that fight
   and donations. The shop sells 1-day and 3-day shields (each at most once per week) and, without limit, speed-ups,
   hero books and resource chests.
6. **Admin gift to everyone.** A command gives the same items to every account at once, with a report. Never to
   single players.
7. **Gentler start.** Alliances start with 5 places, newbie protection lasts 7 days or until HQ 10, the catch-up bonus
   also speeds up training.
8. **Server rules.** Every server has rules. New players must accept them when registering and can read them in the
   app at any time.

## Non-goals

- Events, seasons and territory. The 1-day and 3-day shields come only from the shop until events exist.
- Alliance technologies chosen by the leader. Every member donates to the category they want.
- Database migration code. Version 1.0.0 is not released yet: `V001__init.sql` is changed directly and the release
  notes say that databases from pre-release versions must be set up anew. Migrations start after 1.0.0.
- A balancing simulation of alliances. The donation numbers are checked by arithmetic (goal 4) and tuned with beta
  data later.
- Changes to the release and install work beyond writing the default rules file.

## Anti-goals

- Anything that money or an admin could give to a single player.
- A way around the attack limit (e.g. a weak rally leader with strong joiners, a gathering march, scouting first).
- Shields that let an active player hide permanently while growing (no stacking, weekly shop limit, rare drops).
- Production bonus changes that are counted wrongly backwards (a player must be settled before any bonus that
  affects their production changes).
- Deleting an account that is still in use or breaking the server with dangling references (marches, events,
  alliances).

## Constraints

- The concept is binding: sections 1 (fairness charter), 2, 7, 8, 9, 10, 11, 14, 15 and 16 change first, deviations
  get section 20 lines and `docs/DECISIONS.md` entries from E-36 on.
- Every game number lives in `shared/balance/balance.json`, validated by `BalanceValidator`. No numbers in code.
- New DTO fields get default values. All client texts in `assets/i18n/strings.properties` (German).
- Repo conventions from `CLAUDE.md` apply. No commits, changes are staged and handed over as a ZIP together with the
  release and install work.

## Approaches

| Approach | Trade-off | Decision |
| --- | --- | --- |
| Extend the existing mechanics: new balance sections, alliance bonuses through the same `Bonuses` sum as research and heroes, new columns and tables in `V001`, new items, one admin command | Fits the code base, each part small and testable | **Chosen** (only sensible way) |
| Alliance technologies as a separate research system chosen by the leader | More depth, much more UI and rules | Rejected by the owner (members choose by donating) |
| Badges as an item in the inventory | Reuses item storage, but items are things you use; a currency in an item list is confusing | Rejected, badges are a player column |

## Design

All numbers below are starting values in `balance.json` unless marked as rules.

### 1. Attack limit (section 8)

- Balance `protection.levelGap`: `{ "openFromHq": 15, "maxAbove": 5 }`.
- Rule: an action against a player is forbidden if `targetHq < openFromHq` and `actorHq > targetHq + maxAbove`.
- Checked for: attack and scouting on a base (actor = sender), attack on a gathering march (target = march owner),
  rally start (actor = starter), rally join (actor = joiner). At departure of a rally the actor is the highest HQ of
  all participants then; if the rule fails, the rally is cancelled like for a shielded target. All marches check again
  on arrival and turn back like on a shielded target ("Ziel ungültig").
- New error code `LEVEL_GAP` (409), text "Dieses Ziel ist zu schwach für dich (HQ-Abstand)." Reports for turned back
  marches say why.
- Reinforcements are not affected (owner's decision): a strong player may station troops in a weak member's base.
  The attack limit still uses the host's HQ. Known limit, recorded as a decision.
- Client: the tile dialog of a base or gathering march disables attack, scout and rally with that text when the rule
  applies. The map DTO of a base must carry the owner's HQ level (check `MapView`, add it if `level` is not the HQ).

### 2. Offline shield and account deletion (section 8, 16)

- Balance `protection`: `inactivityDays` 7 (exists), new `offlineShieldDays` 60, `deleteAfterDays` 120.
- Replaces the "until next login" inactivity shield (year 9999 sentinel). New player column `offline_until`
  (default 0). Daily reset: players with `last_active_at < now - 7 days` and `offline_until = 0` get
  `offline_until = last_active_at + 60 days`. Login (`GET /api/state`, existing activity hook) sets it to 0.
- Protection is `max(protection_until, shield_until, offline_until) > now`. Own PvP actions do not end the offline
  shield (E-11 stays).
- Visible: `PlayerState.offlineUntil` and map DTO `offline: Boolean`. The map draws the shield with a "Zz" mark, the
  tile dialog says "Offline-Schild bis …".
- Deletion: the daily cleanup deletes accounts whose inactivity reference is older than 120 days, except admins from
  `config.json`. The reference is the last login, but for banned accounts it is the end of the ban (owner's
  decision): a temporary ban only starts the 120 days when it ends; a permanent ban counts from the moment of the ban,
  so permanently banned bases disappear 120 days later and their names become free. This needs the ban start time
  (store it with the ban). The ban shield keeps working; it must no longer share the year-9999 sentinel with the
  removed inactivity shield. Before deleting: recall or remove their marches and rallies, remove scheduled events that point at
  their marches, timers or player, hand over or dissolve alliances they lead (same rules as leaving), then delete the
  account (cascades). Each deletion goes to the audit log with name and last login. The name becomes free.

### 3. Shields (sections 8, 10)

- Items: `SHIELD_1H`, `SHIELD_8H`, `SHIELD_24H`, `SHIELD_3D`, `SHIELD_7D` (new: 1H, 3D, 7D). `items.shields` gets
  hours 1, 8, 24, 72, 168. Using a shield works as today (`max(end, now + duration)`, no stacking).
- Rare drops: `zombies.rareDrops` and `nests.rareDrops`, lists of `{ "item", "chance" }` rolled independently after
  the normal drop with the injected `Random`. Zombies: `SHIELD_1H` 0.02, `SHIELD_8H` 0.005. Nests: `SHIELD_8H` 0.1.
- Achievements `HQ_15`, `HQ_20` and `ZOMBIES_200` additionally give one `SHIELD_7D`.
- Year start: on the first daily reset of each calendar year (server time zone), every existing account gets
  `yearStart` items (`{ "item": "SHIELD_7D", "count": 2 }`) and a system report. Server meta key `year_gift` stores
  the year so it happens once. Accounts created later in the year get nothing until the next year.

### 4. Alliance progress (section 9)

- Balance `allianceTech`:
  - `donationsPerDay` 10 (per player, all categories, reset with the daily reset),
  - `categories`: `MEMBERS`, `GATHER`, `PRODUCTION`, `ATTACK`, `DEFENSE`, each with
    `maxLevel` 5, `donationsPerLevel` `[40, 70, 110, 150, 190]` (donations needed from level L to L+1),
    `cost` (resources of one donation at level 0) and `costGrowth` 1.5 per level, and its effect per level.
  - Costs at level 0: MEMBERS 2,000 food + 2,000 wood, GATHER 3,000 food, PRODUCTION 3,000 wood, ATTACK 1,500 steel +
    1,500 food, DEFENSE 1,500 steel + 1,500 wood.
  - Effects per level: MEMBERS +1 place, GATHER +0.03 `GATHER_SPEED`, PRODUCTION +0.02 on each `PROD_*`, ATTACK
    +0.01 on each `*_ATK`, DEFENSE +0.01 on each `*_DEF`.
- `alliance.maxMembers` becomes `alliance.baseMembers` 5. Member limit = base + MEMBERS level.
- Arithmetic check (a test): the sum of all `donationsPerLevel` over 5 categories divided by 5 × 10 donations per day
  is 50 to 70 days.
- Storage: table `alliance_tech (alliance_id, category, level, progress)`. Levels stay when members leave and never
  drop. Disbanding deletes them.
- Donating (`POST /api/alliance/donate {category}`): member only, category below max level, daily limit not reached,
  enough resources. Pays the cost for the current level, adds 1 progress and badges. When progress reaches the
  threshold: level up, progress 0, system report to all members.
- Bonuses: alliance bonuses join the `Bonuses` sum for economy (production), gathering and battle forces (attacker,
  defender, reinforcements, rallies; each unit gets its owner's alliance bonus).
- Settling: before a production level changes, and before a player joins, leaves, is kicked or the alliance is
  disbanded, every affected player is settled up to now, so production before the change uses the old bonus.
- Client: alliance dialog tab "Fortschritt": per category level, effect, progress bar, cost of the next donation,
  button "Spenden", donations left today.

### 5. Badges and shop (section 10)

- Player column `badges` (default 0). Balance `badges`: `perHelp` 1, `perRally` 10 (each participant of a rally that
  reaches its fight), `perReinforcement` 10 (each player whose stationed reinforcement fights in a defense),
  `perDonation` 2.
- Balance `shop`: list of `{ "item", "price", "weeklyLimit" (optional) }`: `SHIELD_24H` 300 limit 1, `SHIELD_3D` 800
  limit 1, `SPEED_60M` 30, `SPEED_3H` 80, `HERO_XP_S` 40, `HERO_XP_L` 140, `RES_FOOD_M` 25, `RES_WOOD_M` 25,
  `RES_STEEL_M` 25.
- Week: Monday 00:00 to Sunday in the server time zone. Table `shop_purchase (player_id, item, week, count)`.
- `POST /api/shop/buy {item, count}`. `PlayerState` carries `badges` and the purchases of this week.
- Client: "Mehr" → "Shop" with badges, items, prices and remaining weekly limit. Badges also show in the profile.

### 6. Admin gift and admin shield (sections 1, 8, 11)

- The admin command `/shield <name> <duration>` is removed (owner's decision): no admin gives anything to a single
  player. Against harassment admins use mute and ban. The ban shield (a banned player's base is protected for the
  duration of the ban) stays. Concept section 8 and 11, `docs/OPERATIONS.md` and the admin help text change
  accordingly.

- `/gift <item-id> <count> [text]`, count 1 to 100. Every existing account gets the items in its inventory and a
  system report with the text (default "Ein Geschenk an alle Spieler."). Audit log entry. No `devMode` needed.
- Fairness charter: admins cannot give items, resources or shields to single players; a gift to all players at once
  is the only exception.

### 7. Gentler start (sections 2, 8, 9)

- `protection.newbieHours` 168, `protection.newbieEndsAtHq` 10, `catchup.bonuses.TRAIN_SPEED` 0.5,
  `alliance.baseMembers` 5.

### 8. Server rules (sections 11, 12, 15, 16)

- Config key `rulesPath` (optional). The server reads the file at startup; without the key or file it uses the
  built-in German default (`server/src/main/resources/rules-default.txt`). `GET /api/rules` returns `{ "text" }`
  without login.
- `RegisterRequest.rulesAccepted: Boolean = false`. Registration without it fails with `VALIDATION` "Bitte akzeptiere
  die Serverregeln."
- Client: the register tab shows a checkbox "Ich akzeptiere die Serverregeln" and a button "Regeln lesen". "Mehr" →
  "Serverregeln" shows them.
- `install.sh` writes `/etc/ruinborn/rules.txt` (0640 root:ruinborn) with the default text on first install, sets
  `rulesPath`, and never overwrites it. `deploy/test/scenarios.sh` checks both.
- Default text covers: one account per person, no account sharing or selling, no bug abuse (report bugs to the
  admin), respectful chat, no harassment or repeated attacks on the same much weaker player, the admin decides in
  disputes and can mute or ban.

### 9. Release notes

- New `docs/RELEASE_NOTES.md` with a section for 1.0.0: what is new (release and install work, this package) and
  "Datenbanken aus Vorabversionen sind nicht kompatibel: Server neu aufsetzen (Datenbank löschen)."

## Left to the builder

- Exact data structures, DTO shapes and endpoint details beyond the names above.
- How the daily donation count is stored (a column with a day key, or the existing daily progress table).
- How the client lays out the new tab, dialogs and the map mark, within the existing UI style.
- Sprites: new shield items reuse the existing shield icon.
- Tests: rules in `shared` (attack limit, donation cost, bonus sums, arithmetic check), server flows (attack limit
  for every action and on arrival, offline shield lifecycle, deletion with marches and alliance leadership, year gift
  once per year, donation and level up with settling, badges for each source, shop limits and week change, `/gift`,
  registration without rules), client (`AssetsTest` keys), install script scenario for the rules file.
