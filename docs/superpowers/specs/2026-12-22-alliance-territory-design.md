# Alliance territory: design

Date: 22.12.2026. Fourth project after release, fairness and long game.

The owner asked for this project and left the decisions to the implementer ("nach bestem Wissen und Gewissen"). Every
decision made that way is marked **(D)** and listed again at the end, so it can be overruled later.

## Intent

Alliances get something on the map that is worth talking, trading and fighting about. Today an alliance is a help button
and a rally list. After this project it holds places on the map, defends them together and has to decide with whom it
shares, whom it threatens and what it gives up.

The fairness guideline holds: money buys nothing, diligence may make stronger, no catch-up help, and partnership,
negotiation, punishment, villains and rescuers belong to the game.

## Goals

1. A held outpost visibly colours the land around it and gives every member a small, understandable advantage.
2. No alliance can hold everything. There is always something left to fight for or to trade.
3. Nobody loses an outpost while asleep or at work.
4. The feature is fun on a server with a single alliance too.
5. Dead alliances do not keep outposts.
6. It reuses rallies, stationed marches, nests and the battle report. No second combat system.

## Non-goals

- Free placement of towers, connected borders, upkeep costs, building outposts up.
- Treaties enforced by the game. A pact is a promise between people and can be broken.
- Seasons, several worlds, a server-wide war event.
- Any change to attacks on bases.

## Approaches

| Approach | For | Against |
| --- | --- | --- |
| **A. Fixed outposts (chosen, D)** | Scarce by design, so there is something to negotiate. Reuses map objects, rallies and stationed marches. Easy to explain. | The map has nine hot spots instead of free borders. |
| B. Towers placed by alliances | Free borders, feels like a big strategy game. | Construction, connectivity and upkeep rules, endless sprawl by the largest alliance, much more code and UI. |
| C. Land around member bases belongs to the alliance | Almost free to build. | Nothing to conquer or defend, moving a base is enough. |

## The outposts

Nine outposts at fixed positions, defined in `balance.json` (`outposts.sites`):

| Id | Name | Position | Level | Bonus for all members |
| --- | --- | --- | --- | --- |
| 1 | Großfarm | 20, 20 | 1 | food production +5 % |
| 2 | Holzhafen | 80, 20 | 1 | wood production +5 % |
| 3 | Stahlhütte | 80, 80 | 1 | steel production +5 % |
| 4 | Feldlazarett | 20, 80 | 1 | healing speed +10 % |
| 5 | Bauhof | 50, 26 | 2 | building speed +5 % |
| 6 | Universität | 74, 50 | 2 | research speed +5 % |
| 7 | Kaserne | 50, 74 | 2 | training speed +10 % |
| 8 | Flugplatz | 26, 50 | 2 | march speed +10 % |
| 9 | Regierungsviertel | 50, 50 | 3 | production of all resources +5 % |

| Level | Radius | Gathering inside | Defence bonus | Base threat |
| --- | --- | --- | --- | --- |
| 1 (outer zone) | 9 | +10 % | +15 % | 1 |
| 2 (middle zone) | 8 | +15 % | +15 % | 3 |
| 3 (core) | 10 | +20 % | +15 % | 5 |

- Different bonuses give alliances different interests, which is what makes trades possible **(D)**. No attack or defence
  bonus, because those would make the strongest alliance stronger in every fight **(D)**.
- If the tile is taken when the outposts are placed, the nearest free tile is used. The spawn job places missing outposts.
- Outposts never move at night.

### Territory

- All tiles within the radius of a held outpost are territory of that alliance. The circles do not overlap (validated).
- Members gather faster on fields inside. The rate is fixed when gathering starts, as with every other bonus.
- Only members may move their base into it. Bases that are already there stay. Newcomers may still spawn there.
- No other rule changes inside: everyone may gather, hunt and march through.

## Holding and taking

- **Only by rally**, like a nest. A rally may consist of one march.
- **Held by zombies:** any member can start a rally at any time. The guards are as strong as a nest of the current threat level.
- **Held by an alliance:** the rally can only be started during the **battle time**, daily from 18:00 to 21:00 in the server's
  time zone **(D)**, and only by leader or officers, because it is a declaration of war **(D)**. The check applies to starting the
  rally: members can still join and the rally is carried out even if it arrives later. Members of the holding alliance see
  it like an attack on their own base, from its creation on.
- **One attack per alliance, outpost and evening (D).** A rally that departed counts, a cancelled one does not. So a large alliance
  cannot wear down five defenders with wave after wave. Two alliances that act together can, and that is diplomacy.
- **The victorious marches stay as the garrison.** Whoever does not want to stay recalls the march. There is no truce: during
  battle time an outpost can change hands several times, and the loser may strike back the same evening.
- **Limit:** an alliance holds at most three outposts **(D)**. Checked when a rally starts (running rallies count) and again on
  arrival; one too many turns back. The alliance may give one up first.
- **Retake lock:** an alliance that loses an outpost to the zombies, by giving it up or to the horde, cannot attack it for 24
  hours, even if someone else takes it meanwhile. Otherwise giving up and retaking at the right minute, alone or with a
  friendly alliance, would avoid battle time and horde. Everyone else can attack at once.
- **The owner changes while a rally is on its way:** if another alliance holds it now, the rally fights that alliance. If it went from an
  alliance to the zombies, from the zombies to an alliance, or to the own alliance, the rally turns back.
- The attack limit for bases below HQ 15 does not apply: whoever mans an outpost takes that risk knowingly, and the
  base stays protected **(D)**. Starting or joining a rally against an outpost held by an alliance ends the own shield and
  newcomer protection like every attack on players.
- **No loot, no hero experience and no gift for beating the guards.** Otherwise swapping outposts would be a money machine. A battle
  against a garrison gives hero experience like a battle for a base, but no loot. Rally badges as everywhere, with the daily cap.

### Garrison

- Members station marches in an outpost of their alliance (new march kind `GARRISON`): at most five per outpost, one per
  player and outpost. Five is also the size of a full rally, so both sides have the same chance. A garrison ties up a hero.
- The garrison fights with the owner's research and hero plus the defence bonus. Losses go to the owner's hospital.
- The owner can recall it at any time. Leader and officers can send any garrison march home.
- Size of the garrison (marches and total units) is visible to everyone, like the size of marches on the map. No scouting.
- An outpost without a garrison can be held, but the first attacker gets it without a fight.
- Lost battle: survivors of the garrison return home.
- A stationed garrison does not block moving the base, it returns to the new place.

### The horde

Every Sunday at 12:00 server time zombies attack every held outpost **(D)**.

- Strength: a nest of the current **threat level**. The threat starts at the base value of the level and rises by one with every
  horde that is beaten off, up to level 15. Five players at HQ 100 can hold level 10, so nobody holds an outpost forever.
  A conquest by another alliance does not change it, otherwise friends could keep the horde weak by swapping.
- **Beaten off:** the garrison shares the loot of a nest of that level by the existing pot rule, with hero experience. Every
  member of the alliance gets the alliance gift of that level.
- **Not beaten off, or no garrison:** the outpost goes back to the zombies and the threat falls to its base value.
- An outpost the zombies have held for a full week also falls back to the base value. An outpost given up at threat 7 is
  therefore hard to retake for one or two weeks, but not blocked for good. (The first version reset it every Sunday. The
  final review showed that giving up shortly before the horde then paid off.)
- The dialog shows threat level, strength of the next horde and the time. An alliance can decide to hold or to leave.

Sooner or later every outpost falls, even for the strongest alliance. That gives a server with one alliance a goal ("how
long can we hold it?") and opens a window for everyone else.

What a garrison can hold, measured with the real combat formula (own losses below 30 %, defence bonus included):

| All players at HQ | 1 march | 3 marches | 5 marches |
| --- | --- | --- | --- |
| 10 | 1 | 2 | 2 |
| 15 | 2 | 3 | 3 |
| 20 | 3 | 4 | 4 |
| 40 | 4 | 5 | 5 |
| 60 | 5 | 6 | 7 |
| 100 | 6 | 8 | 10 |

So two players at HQ 8 can take an outer outpost, a solid alliance around HQ 15 to 20 one in the middle, and the core
needs about HQ 40.

### Giving up

Leader and officers can give up an outpost at any time. It goes back to the zombies at the current threat level, the
garrison returns home, the retake lock starts. This is also the way to hand over an outpost: give it up and let the
partner take it from the zombies. Someone else may be faster **(D)**.

### Leaving

- A member who leaves or is removed: own garrison marches return home, the bonus ends.
- The alliance is dissolved: its outposts go back to the zombies. A rally that is still on its way for it turns back, and
  marches of former members never stay as a garrison.
- An account is deleted: its garrison marches disappear with it.

## Moving the base

Territory only matters if a base can follow. Today every player gets one relocation voucher in the whole game, although
the middle zone opens at HQ 8 and the core at HQ 14. So:

- The achievements for HQ 10 and HQ 15 give one relocation voucher each, in addition to today's rewards.
- New achievement "Außenposten": take part in taking an outpost for the first time, reward one relocation voucher.
- The badge shop sells one relocation voucher per week for 200 badges.

## What players see

- **Map:** the ground of a held territory is tinted in the relation colour (own alliance, other alliance), the edge stronger.
  Outposts have a building sprite matching their bonus and a label with alliance tag and name, zombies show the threat level.
- **Tile dialog of an outpost:** holder, bonus, territory, garrison, battle time, next horde; actions rally, send
  garrison, give up.
- **Alliance dialog, new tab "Gebiet":** all nine outposts with holder and distance, own ones first, tap jumps to the map.
- **Incoming list and warning:** name of the outpost that is attacked.
- **Reports:** battle report with the outpost's name for everyone involved, a message to all members when an outpost is won,
  lost, given up or a horde was beaten off.
- All bonuses are part of the times and rates shown in the dialogs.

## Technical constraints

- All numbers in `balance.json`, validated: ids unique, positions on the map, circles do not overlap, every level defined,
  hours within a day, base threat between the lowest nest level and the highest threat.
- New table `outpost` directly in `V001__init.sql` (no migration before 1.0).
- Battle time and horde use the time zone from `config.json` and survive a change to summer time.
- After downtime a missed horde runs once, not several times.
- Before production bonuses change, all affected players are settled.
- New DTO fields have default values.

## Left to the builder

Exact texts, sprite choice, sizes and colours, order of rows, names of functions.

## Decisions made for the owner (D)

1. Fixed outposts instead of freely placed towers.
2. Different bonuses, none for attack or defence.
3. Battle time 18:00 to 21:00 every day.
4. At most three outposts per alliance.
5. The HQ 15 attack limit does not apply to outposts.
6. A weekly horde that gets stronger, so no outpost is held forever.
7. No direct handover between alliances.
8. One attack per alliance, outpost and evening, started by leader or officers.

## Builder check

A fresh reviewer read the first version. It found that a truce after every change of owner could be used to avoid battle time and
horde (give up, retake), that friends could lock out everyone else by swapping, that waves of rallies made "five against five"
untrue, and that a dissolved alliance could still conquer. The rules above replace the truce and close these gaps.
