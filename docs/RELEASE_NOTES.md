# Release notes

## 0.5.0

A minigame, a horde before your gate once a week, and a world that looks real and moves. All progress is kept.

**Update the server first, then the apps.** Apps of 0.4.0 still work with the new server, but without the minigame and the zombie attack. The new app does
not work with an older server.

**Update your server**

Run this as root, in any directory:

```bash
curl -fsSLO https://github.com/nexus421/Ruinborn/releases/latest/download/install.sh && bash install.sh
```

There is nothing to prepare: `config.json` and `balance.json` stay as they are, and the automatic neighbours need no update. Marches on their way keep
their time. Own values in `balance.json` still win: with own `units.*.secPerTile` or `zombies.rewardBase` the new march times or loot do not apply. Scouts
always need half the time of vehicles now, an own `scouting.secPerTile` is ignored.

**The minigame "Zombie-Säuberung"**

- Zombies walk down the road to your gate, you build towers beside it. Eight kinds of towers, six kinds of zombies and three bosses, each with
  something that helps against it.
- Stop whenever you like and go on exactly there later. A run needs a connection every few minutes, a short gap does not matter.
- After every fifth wave you choose one of three finds that change how you play. 29 of them exist, eight have to be discovered first.
- Every level of your headquarters brings something new for it: a tower, a higher level or a building plot.
- There is nothing to win but your place in the new ranking, so you miss nothing if you do not play it.

**The zombie attack**

- Once a week a horde stands before your gate, from HQ 5 on. Nobody knows the day. Your 24 hours begin with your first tap in the app on that day or
  later in the week.
- Hold ten waves in the minigame, as often as you want to try. It is always the same horde, and everybody on the server gets the same one, as strong
  as fits their headquarters.
- Win and you get a gift like the one for your HQ level. Otherwise a fifth of your units is wounded, but never more than fit into your hospital. Nobody
  dies.
- Whoever is not there all week loses nothing. If the server was off, you get that time back.

**A new bar at the bottom**

- The minigame has its own button "Säuberung". The heroes are under "Mehr" now.
- Chat and reports share the button "Post". What you looked at last opens first, one tap switches.

**Shorter ways**

- Marches take half as long as before, and the way home half of that again. Scouts are always twice as fast as vehicles.
- Zombie groups and the boss bring 20 % less, since you can beat many more groups in the same time.
- "Blitzangriff": from HQ 15 on your troops can be at their target within three seconds, once every 72 hours. Against players and the boss.
- "Empfehlung" now also helps with gathering and sends only as many as the field needs.

**A calmer screen**

- Your power stands beside your resources. The map shows nothing else any more, rewards wait in a gift at the lower right.
- Windows explain less. The new help has a search, and a "?" opens the right page.
- No question any more before you attack somebody, only if it would end your own protection.

**Your phone tells you when troops are back**

- Android only, off at first, in the settings under "Benachrichtigung bei Heimkehr". Android asks for notifications and, since Android 14, for alarms at an
  exact time.
- It works without any push service. What happens while the app is closed it cannot know. After a restart of the phone it needs the app to be opened once.

**Pictures**

- Buildings, people, zombies, the map and all eight fortresses are rendered with real light, shadows and surfaces.
- Everybody walks and turns smoothly, and nobody turns at the same moment as the others.
- The city has boulevards, main streets, quiet residential streets and cobbled alleys. The roads in your base are easy to see and get better with
  every stage.

**The world lives**

- Fights are shown: both sides fight, the losers fall and lie there for a while. Whoever does not want to see that turns off "Blut und Tote" in the
  settings.
- Nights are brighter. Jeeps have headlights, marches a torch, and the special places tell new stories.
- The gate of your base is closed and opens for your people and your marches. Guards on the towers shoot stray zombies, at night with searchlights.
- Builders hammer at scaffolds, shooters practise on their targets while you train some, soldiers sit in the jeeps, chimneys smoke and flags wave.
- Whoever gathers for you has the right tool: a hoe on the acre, an axe for the wood, a hammer for the scrap. Steel fields are scrapyards now, and on the richest ones stands a real crane.
- A thin stream winds through the dry rivers. Some wrecks still burn, crows sit on the rubble, and one wind turbine still turns.
- Marches walk around zombies and bases instead of through them.
- Whoever starts the app for the very first time sees a short film: how a family makes it into the fortress. A tap skips it.

**Smooth and easy on the battery**

- The app draws 60 pictures per second, never more. With "Akku sparen" it draws 30 and the landscape stands still.

## 0.4.0

A world worth looking at, eight fortresses, a boss, troops you can upgrade, healing that takes time instead of resources, and rankings for more
than power. All progress is kept.

**Update the server first, then the apps. Everybody has to update:** apps before 0.4.0 no longer work with the new server, and the new app does
not work with an older one.

**Update your server**

Run this as root, in any directory:

```bash
curl -fsSLO https://github.com/nexus421/Ruinborn/releases/latest/download/install.sh && bash install.sh
```

Check before you update:

- Look into `/var/lib/ruinborn/backups`. A daily backup that is much smaller than the others, or that has a file ending in `-journal`
  beside it, is not complete. Delete both.
- `bindHost` in `config.json` must be `127.0.0.1`, `::1`, `0.0.0.0` or `::`.
- If your `/var/lib/ruinborn/balance.json` has own values under `zombies.late`, zombie levels above 30, `hospital.healTimeShare` or
  `spawn.maxAttempts`, remove them. The new server does not start with them, and the update would go back to the old version.

Do you use the automatic neighbours? Update them right after the server as described in `tools/player/NEIGHBOURS.md`. The old scripts cannot
read the new zombie values and stop before they send marches.

At the first start the world is put in order once: bases that would stand on a road or a special place move to the closest free tile for free and
their owners get a message, and everything in the middle of the map is placed anew. Marches keep their target and their time.

**The world**

- The middle of the map is a ruined city that nature takes back: streets, boulevards, 15 kinds of ruins, parks and car parks.
- Outposts are places of their own with a yard and a road. Held by zombies they are ruins, held by an alliance they are in use, with a flag
  in blue for your own alliance and red for others.
- Eleven special places to discover, from the plane wreck to the camp site at the lake. Tap them to read what happened there.
- Everything stands free now, so a tap hits what you mean. In the middle there are fewer groups and fields at a time, new ones still
  come every five minutes.
- No base can stand on a road, a yard or a special place. Trees and ruins make room for a base as long as it stands there.
- Levels lie flat on the ground in front of zombies, nests and fields, with a ring in the same colour around their feet.

**Fortresses**

- The base skins are eight designs of their own now: Wellblech (HQ 10), Alte Burg (15), Zitadelle (20), Zeche (30), Kraftwerk (50),
  Raketenbasis (70), Forschungszentrum (90) and Fusionsfestung (100). Each has its own picture on the map and its own walls, towers, gate and
  headquarters inside your base. Skins you already have become the new designs.

**Healing**

- Healing costs 35 % instead of 50 % of the training costs, and the research "Feldmedizin" lowers this by up to nine tenths.
- Every unit takes 10 seconds, whatever its tier. The hospital gets 10 % faster with every level. For new players healing takes longer than
  before, later it is many times faster.
- Whoever is clearly stronger than the zombies hardly loses anybody: most units are only lightly wounded and march on. Fights between
  players cost as many units as before.

**Upgrading troops**

- Barracks, factory and range have a new tab "Aufwerten". Turn old troops at home into any open higher tier and pay only the difference.

**Rankings and profile**

- Beaten units, loot, bosses and zombie groups for players, beaten units and bosses for alliances, each for this week and in total. Within your
  alliance you see who helps the most.
- The profile shows the fortress and all these numbers.

**The boss**

- On three random days a week a boss appears between 15:00 and 20:00 and stays for an hour. From 4 o'clock in the morning on, the main screen
  says when and where.
- It is about as strong as the strongest march on the server and does not heal. Everybody in an alliance can attack it, alone or by rally, as
  often as they like.
- Everybody gets loot for their damage, even if the boss survives. The last hit brings a bonus and the boss trophy: a skull beside your
  base and 10 % building and gathering speed until the next boss is beaten.

**Zombies**

- 30 levels instead of 50. Levels 1 to 20 stay the same, level 30 is as strong as level 50 was. The levels you have reached are converted by
  strength.
- Every five levels the groups look different, bigger and meaner.

**Resource fields**

- Two gathering marches at the same field now fight for it. The winner takes the cargo and gathers on. The same goes for whoever attacks a
  gathering march on purpose.
- Nobody fights within an alliance, beyond the attack limit or while they are protected. Gathering never ends your own shield.
- Fields with less than 30 % left disappear when nobody uses them, so new ones can grow.

**Fairer**

- Every troop type now really beats the one it counters. The counter bonus is 50 % instead of 25 %, and vehicles have about 8 % fewer hit points.
- Below HQ 15 the attack limit works both ways: whoever may attack you can also be attacked by you.
- No shield while your own attack on another player is on its way.
- The recovery shield only starts after defeats that hurt.
- New nests come every four hours, at 0, 4, 8, 12, 16 and 20 o'clock.
- At most 30 badges a day for alliance help. Rallies only bring badges if they were a real fight.
- Your base is defended by the hero who helps the troops at home most.
- Hermes makes marches much faster: 4 % instead of 1 % per level.

**Better to use**

- "Empfehlung" picks just enough troops for a safe win against zombies, nests and guarded outposts. The buttons stay in view below the
  heroes, and every hero says what it is good for.
- Before every attack the march dialog says whether the hospital has enough room, and how many units could die if not. It also notices when its
  target is gone or somebody else has reached the field first.
- Emergency recall from HQ 10 on: all your attack and gathering marches are home within three seconds.
- The hospital in the base shows the wounded and warns when it runs out of space.
- Open all supply chests of one size at once.
- The number at "Allianz" also counts waiting rallies and requests to join.
- An attack on a gathering march says where it happens and no longer looks like an attack on your base.
- Fields show your own gathering rate and how long it takes.
- Orders of more than an hour ask first, and so does a shield that would be wasted.
- A finished alliance still takes donations.

**Fixed**

- Towers of the base stand behind the wall and the wall ends in them, and the water tank stands on its legs.
- Time in which the server is switched off no longer counts as absence. Before, a pause of more than 120 days deleted almost all accounts.
- An interrupted backup no longer counts as a backup, and starting an update twice no longer destroys the way back.
- A tap on the roof or the name of a base, a zombie or an outpost opens it, no longer the free tile behind or in front of it.
- The stock in the app no longer stands still, and the hospital no longer gets stuck after healing.
- On Android the app could freeze at night when the phone took its graphics memory away in the background.
- Alliance tags such as SKY or RED are visible, and chat messages can no longer be coloured or hidden.
- The leadership of an alliance only goes to players who are active.
- Messages of deleted accounts no longer look like messages of the system.
- After logging in on an older server you can log out again.

## 0.3.0

This update closes security gaps, protects your backups and makes the game playable alone. All progress is kept.

**Update the server first, then the apps.** The new app does not work with an older server. The app from 0.2.0 keeps working with the new
server.

**Update your server**

Run this as root, in any directory. Do not reuse an old copy of the script, it fails when it is started in `/root`.

```bash
curl -fsSLO https://github.com/nexus421/Ruinborn/releases/latest/download/install.sh && bash install.sh
```

If the new version does not start, the old one comes back with its database. The update now also finishes if your SSH connection breaks.

Check before you update:

- Admins must be listed under `admins` in `config.json`. Everybody else loses the admin role at the next start.
- Only if you raised `outposts.levels.*.threat` in `balance.json`: set `maxThreat` beside it, at least as high.

**Security and backups**

- A single request without a login could stop the server. Requests and messages now have a size limit, and Ktor is updated (CVE-2026-123318).
- Guessing passwords is harder, and changing your password disconnects all other devices.
- Restoring an old backup no longer replaces newer ones, and a long downtime no longer pushes old ones out.
- After a new world, accounts that do not come back within 120 days are deleted.

**Playing alone**

- Attack outposts held by zombies with a single march, without a rally. You need an alliance, and you can found one just for yourself.
- Hordes stop growing at level 3, 5 or 8, depending on the outpost. If you are strong enough, you keep it until another
  alliance takes it.
- Donations count for the daily task "Kamerad", a horde beaten off counts as a won defense, and the next goal no longer gets stuck.

**Better to use**

- Open supply chests and give handbooks one by one or all at once.
- Marches show what they gather, and hints open the right tab.
- Large numbers are short, for example 12,3k and 10,7M.
- The night lasts until 8:00. Factory and rally point swapped places.

**Fixed**

- Reinforcements of offline players fight with everything that is finished, including the hospital.
- Bases that reach HQ 10 or 15 while their player is away can be attacked at once.
- Text in the alliance window no longer disappears while you type.
- Alliance names are unique with umlauts too, and `/ban` and `/mute` refuse durations that are too long.
- Dialogs always fit the display, and the number on "Mehr" disappears once you have looked.

## 0.2.0

The first big update after playing it for real. Everybody needs the new app. The server asks for it by itself, and all progress
is kept. If the app was open during the update, sign in once more.

**New**

- **Your base grows with you.** It starts as a camp and becomes a fortress in eight steps. Buildings change their shape,
  people walk around and it gets dark from 20:00 to 8:00. You can zoom.
- **The world map is a landscape** with roads, fields and a ruined city. You can see battles while they happen.
- **Combat power** everywhere, for your troops and for zombies. Before you attack zombies the app tells you how it will go and
  what you may lose. Players you have to scout first.
- **Gifts for every HQ level**, with very special ones at level 50, 75 and 100.
- **Seven heroes** with names from Greek myth. The last one waits at HQ 100.
- **A bonus for the first win** over every zombie level.
- **More relocation vouchers:** two at the start, two every year and a rare drop from zombies from HQ 20.
- **A third build queue** from HQ 10.
- **A game guide** under "Mehr" explains fighting, luck, troops and what comes when.
- **Administration in the app** for admins: create, copy and share invite codes, manage players, send gifts and announcements.
- **Delete your account** in the settings.
- **Battery saver** in the settings. It is off by default.

**Changed**

- Dialogs come from the bottom and close when you tap beside them. "Mehr" shows where something new waits.
- Your protection, all queues and your next goal are always visible.
- Marches take a little longer at the start. Logistics research makes them up to four times as fast.
- Each side fights with up to 5 % luck or bad luck. That only matters when both are almost equally strong.
- Donations cost a quarter, and you can donate 20 times a day.
- After attacking a player you cannot relocate for 5 minutes.

**Fixed**

- Lost connections no longer break anything. The app catches up by itself and never runs a command twice.
- With high troop tiers the defender no longer wins just because the battle takes long.

## 0.1.1

- The top and bottom bar, dialogs and the login form are no longer cut off by rounded display corners or the camera cutout.
- Marches are about six times faster and need at most 5 seconds per tile. Scouts are five times faster.

## 0.1.0

The first release of Ruinborn, a base building and strategy game in a world full of zombies. You play on a private
server with up to 50 friends. There are no in-app purchases. The game itself is in German only for now.

**The game**

- **Base:** Build your base up to HQ level 100 and research 15 technologies.
- **Army:** Train infantry, vehicles and shooters in 8 tiers and lead them into battle with 5 heroes.
- **World map:** Fight zombies and nests, gather resources and attack other players.
- **Alliances:** Help each other build, start rallies, reinforce your bases and unlock bonuses with donations.
- **Outposts:** Nine outposts give the whole alliance a bonus. Alliances fight over them between 18:00 and 21:00, and a
  horde attacks every Sunday at 12:00.
- **Fair play:** New players are protected for up to 7 days. Much stronger players cannot attack small bases. If you stay
  away for longer, your base gets a shield automatically.

**Play**

You need the address of a server and an invite code. Download the app for your device, enter the address on the login
screen and register.

| Device | File |
| --- | --- |
| Android | `ruinborn.apk` |
| Windows | `ruinborn-windows.msi` |
| macOS (Apple Silicon) | `ruinborn-macos.dmg` |
| Linux | `ruinborn-linux.deb` or `ruinborn-linux.tar.gz` |

The desktop apps are not signed, so Windows and macOS show a warning at the first start. The
[README](https://github.com/nexus421/Ruinborn#play) explains what to do.

**Host your own server**

`install.sh` sets up a server on Debian 13 and updates it later. Java 25 and a reverse proxy with TLS must already be
set up. See [OPERATIONS.md](https://github.com/nexus421/Ruinborn/blob/master/docs/OPERATIONS.md).

**Good to know**

This is an early version. Android has only been tested in the emulator so far, and the Windows and macOS packages have not
been tested at all. Balancing is based on simulations and will change with real players.
