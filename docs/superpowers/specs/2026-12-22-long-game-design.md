# Long game: design

Date: 22.12.2026. Status: approved 22.12.2026. Builds on E-29 to E-44 (release and install, fairness package).

## Intent

Ruinborn should last for years. Today everything ends at HQ 20, which a normal player reaches after about a month.
Progress must continue to HQ 100 over roughly five years, limited by resources rather than by waiting, so gathering,
hunting, plundering, trading favours and alliances decide how fast someone grows.

What "fair" means here (owner, 22.12.2026): nobody can buy an advantage with money. Whoever invests time and effort may
be stronger. Latecomers get no help to catch up; they can choose a younger server. The game lives from partnership,
negotiation, punishment, villains and rescuers.

## Goals

1. All buildings go to level 100, research to 50, heroes to 100. Up to today's maximum the cost, time and yield curves
   stay as they are. The early pace may drift a little through the other rules: the simulation must still reach
   HQ 10 / 15 / 20 on days 7-11 / 14-21 / 25-36 (today 9 / 17 / 30).
2. Pace for the normal player defined in "Pace model": HQ 50 after 1.5 to 2.2 years, HQ 100 after 4.5 to 5.5 years
   (the owner accepted HQ 50 at about 1.8 instead of 2.5 years). The very active player is about a year faster.
3. Waiting is real but not extreme, resources are the stronger limit: a single HQ upgrade takes at most 4 days at level
   50 and 9 days at level 100 with construction research 10. Speed-ups shorten this but cannot remove it.
4. The HQ cannot run away from the base: every fixed building must be at most 5 levels below the next HQ level.
5. Zombies and nests give supply chests instead of direct resources. Stronger ones give more. A rally shares the loot.
6. New things to discover along the way: troops T6 to T8, zombies to level 50, richer fields in the centre, a milestone
   every ten HQ levels.
7. The catch-up bonus is removed without a trace.
8. Weak zombies never die out on the map.
9. Long simulations work, and there is a fast long-run model to tune the values.

## Non-goals

- Alliance territory (own project afterwards), seasons, several worlds on one server, a server list in the app.
- A protection from HQ 15 on. PvP stays open there (owner's decision).
- Database migration code (before 1.0 `V001` is changed directly, E-44).
- Raising `maxPlayers` or a load test.

## Anti-goals

- Any mechanic that shrinks the lead of players who invested more time.
- A dead end: a player who cannot store the cost of the next level, or finds no zombie they are allowed to attack.
- Any single build timer longer than 10 days (with construction research 10).
- Lead that grows without limit through percentage bonuses (+250 % production at research 50).

## Constraints

- The concept is binding and changes first. Decisions from E-45 on in `docs/DECISIONS.md`, lines in section 20.
- Every number in `shared/balance/balance.json`, validated. German client texts. Conventions from `CLAUDE.md`.
- No commits, everything is staged and handed over in one ZIP with projects 1 and 2.

## Approaches

| Approach | Trade-off | Decision |
| --- | --- | --- |
| Linear growth after today's maximum, a few global numbers | Even pace over years, one formula change, costs stay readable (HQ 100 about 48 million) | **Chosen** |
| Keep exponential growth with a smaller factor | The first 50 levels fly by, the last 20 take years | Rejected |
| Limit by build time | Both queues blocked for weeks, logging in is pointless | Rejected |
| Limit by resources, moderate times | Rewards activity and interaction | **Chosen** |

Measured in a throwaway copy with the real engine (110 days) and a model calibrated against it (within about 10 %).

## Pace model

Estimate, not the engine: `tools/balance/longrun.py`. An earlier version of it matched three
110-day runs of the real engine within about 10 % (HQ 30 on day 101 / 78 / 99, model 105 / 83 / 108).

- "Evenly" means all 20 buildings including the ten resource plots, plus research in one queue.
- Normal player: 4 logins, 10 zombie wins a day, five marches gathering half of the time, a fifth of all resources goes
  into troops. Casual: 2 logins, 4 wins, 35 %. Very active: 8 logins, 20 wins, 60 %. Plundering is not included.

| Years to | HQ 30 | HQ 50 | HQ 70 | HQ 100 | everything 100 |
| --- | --- | --- | --- | --- | --- |
| Casual | 0.6 | 2.1 | 3.6 | 5.9 | 6.0 |
| Normal | 0.4 | 1.7 | 2.9 | 5.1 | 5.1 |
| Very active | 0.3 | 1.4 | 2.4 | 4.5 | 4.6 |

The table shows the final tool, which also counts lucky finds and daily chests. The approved draft said 6.3 / 5.1 / 4.2
years to HQ 100.

The final engine run (100 days) is slower than this model: normal HQ 26 on day 96 instead of 79, casual HQ 24 on day 88
instead of 67, very active HQ 26 on day 93 instead of 57. The years above are therefore a lower estimate, and the lead of
very active players is not confirmed by the engine (`docs/DEVLOG.md`, section 16).

Income of the normal player between HQ 30 and 50 / between HQ 70 and 100: production 56 / 40 %, hunting 20 / 41 %,
gathering 23 / 19 %. So hunting and gathering become more important over time, as intended.

## Design

### 1. Late curves

- New balance block `late`: `{ "costPerLevel": 2.0, "timePerLevel": 0.5, "yieldPerLevel": 0.16, "bonusShare": 0.2 }`.
- For a level above the start level F the value is `X(F) * (1 + p * (L - F))` with X(F) from today's formula. F is 20 for
  buildings, 10 for research, 30 for heroes (new field `lateFrom` next to each `maxLevel`).
- `costPerLevel`: building and research costs, warehouse capacity (so the warehouse keeps up). `timePerLevel`: building
  and research time. `yieldPerLevel`: production, hospital capacity, hero experience needed.
- Percentage bonuses per level (research, heroes, wall defense) count with `bonusShare` for each level above F. Research
  50 in agriculture gives 50 % + 40 levels x 5 % x 0.2 = +90 %.
- Linear values (march size, training order size, alliance help, reinforcement places) keep today's formula.
- `costPerLevel` cannot go above about 2.2: HQ 21 must fit into warehouse 20 (896,000 of 977,000). A slower pace has to
  come from yield or loot.
- Validator: for every building the cost of level L + 1 must fit into a warehouse of level L without bonuses, for all L.
- Research level n still needs lab 2n - 1.

### 2. HQ requirement

- Balance `hqMaxGap`: 5. HQ level L needs every fixed building that is unlocked at the current HQ at level L - 5 or
  higher, in addition to the wall at L - 1. Resource plots do not count (their cost pressure is enough).
- The error and the building dialog name the first missing building and level.

### 3. Supply chests

- Chest items per resource with 10, 100, 1,000, 10,000, 100,000 and 1,000,000 units. They replace the three old sizes;
  steel uses the same sizes. Item ids `RES_FOOD_10` to `RES_FOOD_1M` and so on.
- Zombies: no direct resources. The reward value per resource (today's formula) is rounded to tens and packed into the
  fewest chests. Every win drops something. A lucky find (balance: chance 0.05, factor 5) multiplies the value and is
  named in the report.
- Nests: one pot per nest, packed into chests per player. Whoever sent the most combat power gets today's reward (a full
  share), everyone else a share in proportion to that. Together at most three shares (`nests.potMaxShares`), above that all
  are cut. Alone nobody gains more than today, up to three equal participants get what they get today, five equal
  participants get 60 % each, a helper with one soldier gets next to nothing. Speed-ups and hero experience stay per
  participant. (Changed after the review: the first version counted heads, so token helpers enlarged the pot.)
- Chests cannot be plundered, never expire and may fill the warehouse beyond its capacity (as today).
- Inventory: chests are grouped per resource with the total and a button "Alle öffnen" per resource.
- Daily tasks: chests by HQ with size and count: 1 x 1,000 up to HQ 7, 1 x 10,000 up to 14, 5 x 10,000 up to 29,
  3 x 100,000 up to 69, 1 x 1,000,000 above. Food and wood stay as today up to HQ 20, steel doubles because it uses the
  same sizes (accepted).
- Shop: chests of 10,000 (25 badges), 100,000 (150) and 1,000,000 (1,000) for each resource.

### 4. Things to discover

- Troops T6, T7, T8 unlocked at training building level 35, 60 and 90, same growth per tier as today.
- Zombies to level 50. Above level 20 count, stats and reward grow linearly with their own numbers in `zombies.late`.
  Reward: +60 % per level (`rewardPerLevel` 0.6). Strength criterion: a player with everything at level L (tier, march
  size, research) beats a zombie of level L / 2 with less than a quarter of losses from HQ 40 on, and level 50 is not
  beatable below about HQ 90. Monsters of every level drop only small speed-ups
  (owner's decision): 1 minute (50 % of wins), sometimes 5 minutes (10 %), very rarely 1 hour (0.5 %). Nests give
  5 x 1 minute per nest level and participant, 5 minutes in 50 % and an hour in 1 % of the cases. So speed-ups never replace waiting.
- Nests to level 10 with the same kind of late values; zone 2 levels 1 to 3, zone 3 levels 3 to 10. A nest is beatable
  alone only by players far above its level.
- Fields to level 10 so gathering keeps its value: above level 4 the rate grows by 200 % of the level 4 rate per level,
  the stock doubles per level as today. Fields from level 5 need better machines, unlocked by
  the own production of that resource (owner's decision): the player's highest farm, sawmill or steel mill must be at
  level 30 for a level 5 field, then ten more per field level, 80 for level 10 (`fields.minProductionLevel`).
- Map: zone 2 zombies 6 to 18, zone 3 zombies 13 to 50 (count 160), fields in zone 3 levels 3 to 10 (count 60).
- Milestones as achievements: HQ 30, 40, 50, 60, 70, 80, 90, 100 and zombie level 30, 40, 50. New skins at HQ 30, 50, 70,
  90 and 100, new frames at HQ 40, 60, 80 and for each zombie milestone. HQ 50 and 100 also give a 7-day shield, every
  milestone gives 8-hour speed-ups.

### 5. Zombie supply

- Spawning fills the level with the fewest zombies in the zone first, instead of a random level. The same for nests and
  fields. A newcomer always finds level 1.

### 6. Catch-up bonus removed

- Balance `catchup`, the HQ median, `player.catchup_until`, the bonus in economy, research, training, DTO, HUD icon,
  texts, tests and the concept passages (guiding principle 4, section 8) disappear.

### 7. Simulation and long-run model

- Simulation bots count as active on every login, build the rally point and all fixed buildings (needed by the HQ rule)
  and open their chests. Targets are read from the balance maximum.
- `tools/balance/longrun.py`: the pace model as a small tool. It reads all values from `balance.json` instead of carrying
  its own, runs in seconds and prints the table above. It is compared once more with a 110-day engine run after the bots
  are fixed. `docs/DEVLOG.md` records its result.

## Left to the builder

- Exact late numbers may be tuned within goals 2 and 3; the final values go into the decisions.
- DTO shapes, the split algorithm's rounding, names and colours of the new cosmetics.
- Tests: curve continuity at F, storage check for all levels, HQ rule, packing (value preserved, fewest chests), loot
  split by power, spawn keeps every level present, zombie criterion via `simulateCombat`, no `catchup` left in the code.
