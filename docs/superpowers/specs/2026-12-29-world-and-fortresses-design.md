# Living world, fortresses, statistics, healing and upgrades: design

Date: 29.12.2026. Base: `master` 61dd62e. Status: approved by the owner on 29.12.2026, including the tests that change.

## Intent

The owner plays Ruinborn with friends and collected what bothers them: healing costs more than a won fight brings, old troops are useless, the
fortress skins cannot be told apart, the middle of the map is crowded and hard to tap, and there is little to compare or to look forward to.
This release fixes that and makes the world a place worth looking at. The pictures of the map and of the fortresses were drawn and approved before
building (`Ruinborn-entwuerfe-2026-12-29`, folders `runde-3` and `runde-4`). Two things are still to be shown, see "Shown before the ZIP".

**Goals**
- Whoever taps the map hits what they mean. Every group, nest and field stands free.
- Every fortress is a design of its own that shows technical progress.
- Clearly superior armies lose little against zombies. Fights between players cost as many units as today.
- Players and alliances can compare themselves by more than power.

**Not part of it:** rewards for rankings, any effect of the special places, HQ levels above 100, new units.

**Would make it a failure:** more load for phones, unclean overlaps, bright colors, an advantage for money, lost progress on the running server.

**Constraints:** The owner's server runs 0.3.0 with real players, so everything migrates. Apps before 0.4.0 are locked out anyway (E-124). Nothing is
committed here, the result is handed over as a ZIP with a patch.

## Approaches

The one decision that shapes the rest: how do server, app and generator agree on where roads, buildings and places are?

1. **A tile plan, one character per tile (chosen).** The generator writes `shared/world/tiles.txt` together with the pictures, `shared` embeds it
   like `balance.json`. Picture and rules cannot drift apart, everybody can read the file, a test compares it with the generator.
2. Road curves in shared code, distances computed. No file, but the city with its buildings and what hides behind them cannot be expressed.
3. The server sends blocked tiles. Most flexible, but more traffic, and the app would know nothing before it is connected.

## 1. Tile plan

| Sign | Tile | Base | Zombies, nests | Fields | Boss |
| --- | --- | --- | --- | --- | --- |
| `.` | open land, parks and car parks of the city | yes | yes | yes | yes, with 3 × 3 open tiles |
| `:` | a building, or hidden behind something tall | yes, the building disappears | no | no | no |
| `#` | road, street, square, runway, rails | no | yes | no | no |
| `+` | road hidden behind something tall | no | no | no | no |
| `P` | special place, all tiles its ground covers, at least 3 × 3 | no | no | no | no |
| `O` | outpost, 3 × 3 | no | no | no | no |

- A base may stand on a ruined house of the city. The house disappears as long as the base stands there and is back once it has moved on. Forest is open
  land, the trees around a base disappear as today. The dry river stays open.
- "Hidden" means: something in front covers more than 16 % of the group or of its plate. The generator measures it with the real pictures.
- Zombies, nests, fields and the boss keep at least one free tile to everything else, in all eight directions. Bases only need their own tile,
  alliances like to stand close together.
- The spawn job goes through the fitting tiles of a zone in random order instead of guessing 50 times, fields first, then nests, then zombies. So every zone
  gets full. `spawn.maxAttempts` disappears.
- Zone 3 gets 54 zombie groups (3 per level), 8 nests and 30 fields instead of 160, 8 and 60. Zones 1 and 2 keep their numbers.
- A refused relocation names the reason: "Auf einer Straße kann keine Basis stehen.", "Hier steht das Flugzeugwrack.". The app knows it beforehand
  and disables the button.
- A server with an own map size or own outpost sites keeps working: the server also blocks the 3 × 3 tiles around every outpost it has. Only the painted
  yard and road stay where they are. This goes into `OPERATIONS.md`.

### Moving into the new world

Once, at the first start of the new version (server meta `world_plan`), in this order:

1. Outposts move to their planned tile. Marches that stand there or are on their way get the new coordinates and keep their time.
2. Bases on forbidden tiles move to the closest allowed free tile of their zone, for free, with a report that says why. Marches from and to them get
   the new coordinates.
3. Zone 3 loses the surplus, the most frequent levels first, never a target of a march. This has to come before step 4, otherwise there is no room.
4. Zombies, nests and fields that stand wrong move like at night, unless somebody is on the way or gathers there. Those follow at the next daily reset,
   which from now on always moves whatever stands wrong.

## 2. City and landscape

- **City:** streets every 5 tiles, two boulevards three tiles wide with a green strip that meet at the government quarter, between them quarters of
  2 × 2 tiles: 15 kinds of ruined buildings, parks, car parks, rubble. About a third is green, nature takes the city back (variant B). Tall houses do not
  stand where they would hide a street. `paintScenery` stops with an error if fewer than 62 groups fit into zone 3.
- **Roads:** every outpost gets an access road that ends cleanly at the main road and, except for the government quarter, a car park. Main roads end at
  the outer streets of the city. No crater, tree or wreck lies on roads, yards, fields or places.
- **Forest:** the trees of one tile are sorted from back to front and keep a minimum distance. Today about 3,300 trees are drawn in the wrong order.
- **Drawing order:** a building of 2 × 2 tiles belongs to the line of tiles right behind its center, places and outposts to their center tile. So the
  existing order by lines stays correct without any sorting at runtime.
- **Load:** streets, fields and car parks are part of the painted ground. In the middle about 600 single pictures instead of 896. Outposts, places
  and the city are loaded like the boss when they come into view. At most 5 MB more app and no more draw calls in the city than today, both measured.

## 3. Outposts

- 3 × 3 tiles, a tap anywhere on them means the outpost.
- While zombies hold it, it is a ruin of the same place with zombies in front. Held by an alliance it is intact, with cars on the car park and a flag in
  the color of the relation (own alliance blue, others red). Only the app changes, the owner is already part of the map data.
- Nine pairs of pictures: Großfarm, Holzhafen, Stahlhütte, Feldlazarett, Bauhof, Universität, Kaserne, Flugplatz, Regierungsviertel.

## 4. Special places

Eleven places without any effect: Flugzeugwrack (13, 62), Rummelplatz (88, 42), Gestrandetes Schiff (39, 13), Entgleister Zug (66, 10),
Eingestürzte Brücke (28, 32), Verlassenes Dorf (12, 9), Windpark (68, 88), Militärsperre (48, 88), Tagebaubagger (9, 80), Radioteleskop (91, 78),
Campingplatz am See (34, 92). These are the middle tiles of 3 × 3. The pit and the lake are larger, they block every tile that is mostly pit or water. The
bridge stands where the main road crosses the river, the ship in the river, the checkpoint on a main road. Each place has a small gray name when the
camera is close, and a tap on any of its tiles opens a dialog with name, coordinates and one sentence about what happened there. They help to say where
something is.

## 5. Level plates and tapping

- Zombies, nests and fields get a plate that lies flat on the ground in front of them, and a ring around their feet in the same color: threat for zombies,
  red for nests, gray for free fields, the relation for occupied ones. Bases and outposts keep their name plates.
- The selected target gets a white ring.
- Tapping works as today (plate, then figure, then tile). It becomes unambiguous because nothing stands side by side any more.

## 6. Fortresses

| HQ | Id (unchanged) | New name |
| --- | --- | --- |
| 10 | `SKIN_TIN` | Wellblech |
| 15 | `SKIN_FORT` | Alte Burg |
| 20 | `SKIN_CITADEL` | Zitadelle |
| 30 | `SKIN_MINE` | Zeche |
| 50 | `SKIN_EMERALD` | Kraftwerk |
| 70 | `SKIN_FROST` | Raketenbasis |
| 90 | `SKIN_OBSIDIAN` | Forschungszentrum |
| 100 | `SKIN_CROWN` | Fusionsfestung |

- Each design has one picture for the map and, inside the own base, its own wall, towers, gate and headquarters. All other buildings stay. A design looks
  the same at every HQ level, "Standard" keeps growing with the level. The color tint of today disappears.
- The profile shows the picture of the fortress instead of a colored square, locked ones with the HQ level that brings them.
- Inside the base only Alte Burg is drawn so far. The other seven follow the pictures of the map.
- Bunker, Arkologie, Bergwerk and Grüne Festung are not built. Their drafts stay in the draft folder.

## 7. Base picture

The approved draft goes in as it is (`basis-mauer-tuerme-tank.patch`): towers stand behind the wall and the wall ends cleanly in them, new water tank,
no object inside another one. A new test checks all eight stages and all eight fortresses for wrong order and overlaps, a second one the world map.

## 8. Attacking a gathering march

- The winner of a deliberate attack takes the cargo and gathers on, as a gathering march already does (extends E-120). It goes home if it is full, if the
  field is empty or if it may not gather there.
- One button at a field where a stranger gathers. "Angreifen und sammeln" sends a gathering march: it fights on arrival or simply gathers if the field is
  free by then. Only where a gathering march would turn back, "Sammelmarsch angreifen" takes its place and sends an attack: under an own shield, the app
  asks before because this ends it, or without the machines for the field, then the winner goes home with the cargo.
- An attack that finds the field free gathers there if it may, instead of going home empty.
- A march on a field can be attacked even if its owner has a shield. This is how it works today, it gets a test of its own.

## 9. Statistics

| Ranking | Counts | Who |
| --- | --- | --- |
| Besiegte Einheiten | enemy player units that drop out of a fight, wounded or dead, on both sides | players, alliances |
| Plünderer | resources taken from other players, from bases and gathering marches | players |
| Besiegte Bosse | last hit, for everybody who gets the trophy, once for the alliance | players, alliances |
| Zombiejäger | beaten groups | players |
| Retter | badges for help and donations | members of the own alliance only |

- Every ranking has "diese Woche" and "insgesamt", power stays without. No rewards. The numbers also stand in the profile, "Retter" excepted.
- Several winners share by the combat power they sent. An alliance gets what its members do while they belong to it.
- Whoever leaves an alliance starts at zero as "Retter".
- Tables `player_stat` and `alliance_stat` (V006), week as in the shop. Zombies start with the known number. Units and loot are counted once from the
  battle reports of the last 30 days, alliances start at zero.
- The dialog gets three groups (Spieler, Allianzen, Meine Allianz) and a switch for the week.

## 10. Healing

- **Costs:** 35 % of the training costs instead of 50 %. The research Feldmedizin lowers them by 5 % per level (a fifth of that above level 10, as for every
  research): half at level 10, a tenth at level 50. New bonus `HEAL_COST`.
- **Time:** every unit takes 10 seconds, whatever its tier. Every level of the hospital above the first and Feldmedizin (as today) add speed: 10 % and 5 %.
  A march that is wiped out completely takes 7 hours at HQ 12 (today 7.5), 12 at HQ 60 (today 126), 15 at HQ 100 (today 285).
- **Light wounds, only against zombies:** of the units an army loses, only a part goes to the hospital: loss share divided by 30 %, at most all. The
  rest marches on. Counted per player and battle, for every kind of zombies: groups, nests, outposts, hordes, boss. Reports show "leicht verwundet".
- **"Überlegen"** means at most 5 % in the hospital instead of 20 % losses. "Empfehlung" and the hospital warning use the same numbers.
- Fights between players cost as many units as today. The hospital does not know who caused a wound, so the lower costs and times count for all of them.

## 11. Upgrading troops

- In the training building, in its queue and up to its order size: from any lower tier at home to any unlocked higher one.
- Costs and time are the difference between both tiers. An upgrade is never cheaper or more expensive than training the higher tier at once.
- Meanwhile the units are away. They do not defend, but still count for power and for the strength of the boss. Cancelling gives them back in the old
  tier with half the costs. Speed-ups and help work as for training.
- They count for the daily task "Drill", not again as trained units.

## 12. Boss

Only members of an alliance can attack it, alone is enough. Whoever has left the alliance before arriving turns back.

## 13. Version and documents

- The next release is 0.4.0. What the repository calls 0.4.0 and 0.5.0 was never published and is merged: `versionName`, `MIN_CLIENT_VERSION` 400, release
  notes, comments, concept, `compat/0.5.0.json` becomes `compat/0.4.0.json`.
- Concept first (sections 5 to 12, 14, 15, 20), then `DECISIONS.md` from E-125 on, `OPERATIONS.md`, release notes.
- Pace: simulation of 16 days and `longrun.py` at the very end. A few days faster is fine, the owner decides if it is more.

## Tests that change

All rules were tried out in a throwaway copy with every test running. These have to change, the owner approves them together with this design. Everything
else stays green without being touched.

| Test | Change | Why |
| --- | --- | --- |
| `FormulasTest.unitTiers` | healing costs and time | section 10 |
| `BaseFlowTest.healingCostsHalfAndReturnsUnits` | costs and time, name | section 10 |
| `BaseFlowTest.woundedDoNotCountForPower` | waits for the new healing time | section 10 |
| `LuckAndGiftsRulesTest.theForecastCoversEveryPossibleResult` | compares the units for the hospital instead of all losses | light wounds |
| `ZombieLevelsTest.thereAreThirtyLevels` | 54 instead of 160 groups in zone 3 | section 1 |
| `BattleFlowTest.beatenGathererGoesHomeEmptyAndTheAttackerPaysToo` | the winner gathers on | section 8 |
| `FieldFightTest.anAttackStillGoesHomeAfterwards` | becomes the opposite: the winner stays | section 8 |
| `FieldFightDialogTest.theDialogSaysThatTheMarchWillFight` | one button instead of two | section 8 |
| `BossDialogTest.withoutAnAllianceASingleMarchStillGoes` | becomes the opposite: the dialog says that an alliance is needed | section 12 |
| `BossFightTest` (only its helper for attacks) | whoever has no alliance founds one before attacking, expected results stay | section 12 |
| `BossRandomTest.nothingGetsLostWhateverHappens` (only its start) | the two players without an alliance found one | section 12 |
| `OutpostTest.outpostTakesTheNearestFreeTile` | the outpost stays at its place and the base moves | section 1 |
| `InviteTest.appsBeforeTheNewHeroesHaveToUpdate` | 399 and 400 instead of 499 and 500 | section 13 |
| `CompatibilityTest.intended` | 0.4.0 was never released, texts | section 13 |
| `PlayerActionsTest` (texts of two entries) | "Alte Burg" instead of "Festung", "Angreifen und sammeln" instead of "Sammeln" at a contested field | sections 6 and 8 |
| `SystemTest.migrationsFromEmptyDatabaseAreIdempotent`, `SystemTest.backupCreatesFileAndKeepsNewest` | 6 instead of 5 migrations, 38 instead of 36 tables, approved afterwards | V006 |
| `UpdateTest.updatedAndNewDatabasesHaveTheSameSchema`, `UpdateTest.aRunningWorldSurvivesTheUpdate` | 6 instead of 5 migrations, the way back drops the two new tables as well, approved afterwards | V006 |

Recorded anew: `numbers.txt` and `compat/0.4.0.json`. `compat/0.5.0.json` goes, neither of the two was ever released.

## Shown before the ZIP

The owner sees the seven fortresses from the inside and the city with its boulevards as soon as they are drawn. Building goes on meanwhile. Both were sent on
29.12.2026. The ZIP was made without waiting for an answer to them, corrections are still possible.

## Decided while building

- City plan with seed 324 instead of the drafted one: it shows all kinds of buildings and has room for 64 groups and nests, 62 are
  needed. Stadium, television tower and church stand at fixed places. The tiles under the name of an outpost stay free as well.
- Zone 3 is placed anew as a whole at the first start, not only what stands wrong. Otherwise fields found only 22 of 30 places. Targets of
  marches stay.
- The spawn job fills the zones from the core outwards. Objects right behind the border of the city took places away from it.
- The boss may appear beside something if somebody has moved onto its announced place meanwhile, or if the zone is crowded.
- A tap on the picture of an outpost or a special place only means it where nothing else could be meant. Whoever stands behind it comes first.
- In a rally on the boss everybody is checked on arrival: whoever has left the alliance turns back, the others fight.
- Every step of the first start runs on its own. If one fails, the others still happen, and the log names it.
- The new rankings only list values above zero. Zombies keep listing everybody.
- The atlas `world` repeats pictures the atlas `game` also holds, about 0.75 MB, marching figures included. So the map draws from one texture.
- Walls, towers and gate of all fortresses follow one plan (`assets/base/fortress.json`), only their pictures differ.

## Left to the builder

Resolution and packing of the pictures within the limits above, the exact city plan, the sentences for the special places, the layout of the ranking and
upgrade dialogs in the style of the existing ones.
