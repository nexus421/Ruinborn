# Fields, zombie levels and the map boss: design

Date: 28.12.2026. Agreed with the owner in conversation and released for building the same day.

## Intent

More to do on the map, alone and together. Fields are worth fighting for, stronger zombies can be told apart at a glance, and three
times a week a boss gives alliances a reason to march together. With effort a single player can beat it too.

## Scope

One release after 0.4.0, planned as 0.5.0, in this order:

1. Fields and gathering, hospital warning
2. 30 zombie levels with new looks
3. Map boss

Not part of it: the tower defense minigame. The owner wants to talk about it again when these three are done.

## 1. Fields and gathering

### Remains disappear

- The spawn job (every 5 minutes) removes a field with less than 30 % of its original supply, if nobody gathers there and no march
  is on its way to it. Any march counts, of any player.
- This happens before the refill, so a new field appears in the same run.

### Two marches, one field

- A gathering march that arrives at a field where a foreign march gathers attacks it. The usual rules for battles between players
  apply: luck, hospital, hero experience, reports for both, 5 minutes without relocation for the attacker.
- **The arriving march wins:** it takes the cargo gathered so far, up to the load of its survivors, and gathers on until they are full or
  the field is empty. If they are full at once, it goes home. The loser goes home without cargo.
- **The gathering march wins:** it gathers on. Dead and wounded units no longer carry anything. The speed stays, it does not depend on
  the number of units. If it already has as much as the survivors can carry, it goes home.
- **No fight, the march turns back** and the report names the reason: march of the own alliance or an own march, attack limit
  between the HQ levels, or any protection of the arriving player (beginner, shield, recovery, offline). Gathering never ends a
  protection.
- **Start towards an occupied field:** allowed if there would be a fight. The dialog says who gathers there and that the march will
  attack. Otherwise it is refused as today.
- The gatherer is warned like before any attack. This includes marches that started when the field was still free.
- The deliberate attack on a gathering march stays as it is: take the cargo and go home. It still ends the own protection.

### Hospital warning

![Hospital warning](2026-12-28-map-boss/hospital-warning.jpg)

- The march dialog compares the expected losses with the **free** places in the hospital, always with the worst case.
- Enough room: a calm line in green. Not enough: a red card with the free places and the number of units that could die.
- It shows for zombies, nests, outposts and the boss. Where the game gives no forecast (attack on a player, joining a rally), the whole
  march counts as the worst case.
- It never blocks the button. Deciding is up to the player.

## 2. 30 zombie levels

- Levels 1 to 20 stay exactly as they are.
- Levels 21 to 30 replace 21 to 50. Number and values of the zombies grow by 19.8 % per level each, the reward by 34.2 %, the
  experience by 19.2 %. Each level needs about 50 % more troops than the one before (43 % from 19 to 20).
- Level 30 is as strong as level 50 was (calculated: 311,390 instead of 312,712 infantry T5) and gives the same reward.
- Zone 3 has levels 13 to 30, still 160 groups. That is almost 9 groups per level instead of 4.
- First win: 1 to 9, 10 to 19, 20 to 26 and 27 to 30 with the rewards of the four old ranges.
- The achievements for levels 30, 40 and 50 now ask for 25, 28 and 30. Their rewards and what was already reached stay.

Reached levels and the groups on the map move to the new level of the same strength, rounded down:

| Old | 21 | 22 | 23, 24 | 25, 26 | 27, 28 | 29 to 31 | 32 to 34 | 35 to 39 | 40 to 44 | 45 to 49 | 50 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| New | 20 | 21 | 22 | 23 | 24 | 25 | 26 | 27 | 28 | 29 | 30 |

### Looks

![Zombie stages and boss](2026-12-28-map-boss/looks.jpg)

The owner approved these pictures. `tools/sprites/zombies.py` draws the figures.

| Levels | Leader | Group on the map |
| --- | --- | --- |
| 1 to 5 | Schlurfer | 2 Schlurfer |
| 6 to 10 | Beißer | 2 Beißer, 1 Schlurfer |
| 11 to 15 | Gepanzerter | 2 Gepanzerte, 1 Beißer |
| 16 to 20 | Schläger | 1 Schläger, 2 Gepanzerte |
| 21 to 25 | Mutant | 1 Mutant, 2 Schläger |
| 26 to 30 | Albtraum | 1 Albtraum, 2 Mutanten |

The same figures appear in the short battle scene on the map. Outposts and the surroundings of the base keep their zombies.

## 3. Map boss

### When and where

- Three random days per week (Monday to Sunday), at a random time between 15:00 and 20:00, for one hour. Time zone of the server, real
  time, independent of the game speed.
- The daily reset (04:00) decides about the day. From then on everybody sees time and place in the game, on the main screen and on the
  map. Before that nobody knows, not even which days of the week it will be.
- The place is a free field in the middle zone. If something stands there when the boss appears, it takes the next free field.
- If nobody was active in the last 7 days, or nobody active has troops, there is no boss that day.

### Strength

- The boss mirrors the strongest march on the server: the best troops the player owns, as many as fit into one march, with research
  and the best hero for it. Troops at home, on marches and in the hospital count, so nobody can make it smaller by hiding troops.
- Only players active in the last 7 days count.
- Its number of units is 90 to 110 % of that march, at random. The strength is fixed when it appears.
- Calculated with the battle formula for five armies from T1 to T8: at 90 % the first march always wins. At 100 % it is a coin toss. At
  110 % the first march always loses and leaves 27 to 48 % of the boss, a second full march always wins.

### Fighting

- Everybody can attack, alone or by rally, as often as they like, with any number of marches. Each march needs its own hero.
- Marches fight in the order of their arrival, always against what is left of the boss. **It does not heal.** This applies only to the boss.
  Zombies, nests and outposts still heal completely after a lost attack.
- Normal losses: hospital first, the rest dies.
- Everybody sees how much of the boss is left and how long it stays. The march dialog also says how much the chosen march will weaken it.
- Whoever arrives after its defeat or its hour turns back without losses. A march or rally that would arrive too late cannot be started.
- Fighting the boss does not end any protection.
- It falls as soon as it has no units left, even if the last attackers fall with it.

### Loot

**For damage, everyone, right after each battle, also if the boss survives.** The share is the units it lost in this battle divided by the
units it had at the beginning. All of it together is worth:

- supply chests like 10 zombie groups of the highest level any active player has beaten
- 10 hours of speed-ups, paid in the largest that fit (60, 15, 5 and 1 minutes)
- hero experience like those 10 groups

**For the last hit, on top of it.** Only the march or rally that beats the boss gets it, no matter who did the work before:

- one speed-up of 8 hours, one relocation voucher, 3 large hero manuals
- the **boss trophy**: a skull next to the base, visible to everybody on the map, with 10 % building and gathering speed. It stays until
  the next boss is beaten. If a boss leaves undefeated, the holders keep it.
- the frame „Kolosstöter“ for the first win, as an achievement

No shields: with three bosses a week the winner would be protected almost all the time, and nobody could take revenge.

**In a rally** damage loot and win bonus are shared by the combat power sent. Trophy and frame go to every participant who sent at least a
quarter of the strongest army in the rally.

## Approaches

- **Boss that heals like a nest:** weaker players could never contribute. Rejected.
- **No deaths and at most 3 attacks per player:** proposed, rejected by the owner. Everybody has to judge the risk, the warning is enough.
- **Win bonus by damage:** fairer, but the last hit is easy to understand, creates a race and gives a reason for revenge. Decided by
  the owner. The larger part of the loot goes by damage, otherwise nobody would start.
- **Strength as a level from a table:** never fits the players on the server. The mirror fits from the first week to T8.
- **Zombie levels squeezed evenly from 50 to 30:** beginners would need about 80 % more troops per level instead of 43 %. Rejected.
- **Linear growth from level 21 as before:** the first step alone would need more than twice the strength. Rejected.

## Calls made while writing

Nobody asked for these explicitly. They are open to correction:

- The boss counts troops the strongest player owns, not the best tier they could train. Otherwise a freshly unlocked tier would make the
  boss unbeatable for a player alone.
- In a rally the 8 hours are split into smaller speed-ups and the manuals into small ones. The voucher cannot be split, it goes to whoever
  sent the most combat power.
- If the server is off at the time of the boss, the boss appears when it is back within the hour, and stays a full hour. Otherwise it is skipped.
- Boss battles give combat badges like nests, but no alliance gift, and they do not count for the daily zombie hunt.
- The boss takes one field but is drawn about as large as a base. A place without bases or outposts next to it is preferred.

## What it touches

- **Concept first:** sections 1 (events are no longer excluded), 6, 7, 9, 10, 12, 13, 14, 15, 17 and 20, then `docs/DECISIONS.md` from
  E-119 on. The decision that damage never stays between attacks gets the boss as its only exception.
- **Balance:** all new numbers go to `balance.json`: remaining share of fields, growth of zombies from level 21, everything about the boss.
  Afterwards the simulation runs again.
- **Database:** migration V005 for the new zombie levels, the boss, its plan for the week and the trophy.
- **Apps:** old apps cannot read the new map object, frame and achievement. The minimum version rises to 0.5.0, everybody has to update.
  Servers first, then apps.
- **Graphics:** five new figures with standing and fighting. The boss is too large for the shared atlas and gets its own picture like the
  buildings.
- **Texts:** the in-game help explains fights over fields and the boss.

## Tests

Every rule above gets a test, written first. New dialogs go into `DialogWidthTest`, refusals into `RejectionTest`, and the boss joins
`RandomPlayTest`.

These existing tests hold rules that change. They need the owner's approval:

| Test | Today | New |
| --- | --- | --- |
| `LongGameRulesTest.lateMonsterLoot` | level 50 gives 19 times the loot of level 20 | level 30 does |
| `LongGameRulesTest.zombieStrengthFitsTheProgress` | HQ 40 to 100 against levels 20 to 50 | the same HQ levels against the converted levels 20 to 30 |
| `RejectionTest.fieldsSomebodyOrNobodyGathersOn` | gathering on any occupied field is refused | refused only where there would be no fight |
| `InviteTest.appsBeforeTheNewHeroesHaveToUpdate` | minimum version 0.2.0 | 0.5.0 |
| `CompatibilityTest`, list `intended` | empty | the breaks for older apps named above |

`numbers.txt` and `compat/0.5.0.json` are recorded again as described in `CLAUDE.md`.
