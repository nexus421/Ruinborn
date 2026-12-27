# Release notes

## Next version

This update closes security gaps and protects your backups. Please update your server soon. Players can keep the app from
0.2.0, but fixes in the app need the new one.

**Security**

- A single request without a login could stop the server. Requests are now limited to 64 KB and WebSocket messages from the
  app to 4 KB.
- Ktor is updated to 3.6.3. Older versions accept requests with two contradicting lengths (CVE-2026-123318).
- Guessing passwords is harder. IPv6 addresses count per network, and a name allows 20 wrong logins per minute. Changing the
  password and deleting the account share 5 attempts per minute.
- The time a login takes no longer tells whether a name exists.
- Changing your password disconnects all other devices completely. Until now they could still read the chat.

**For server admins**

- Whoever is no longer listed under `admins` in `config.json` loses the admin role at the next start. Check the list before
  you update.
- Restoring an old backup no longer replaces the newer ones, and a long downtime no longer pushes old backups out. If you have
  to restore a backup before this update, copy the whole backup folder first.
- After a new world, accounts that do not come back within 120 days are deleted and free their place. `/ban` and `/unban` work
  for them too.
- `/ban` and `/mute` refuse durations beyond the year 9999. Before, some of them were confirmed and did nothing.
- Updates started from `/root` work again.
- Did you raise `outposts.levels.*.threat` in your `balance.json`? Then set `maxThreat` beside it, at least as high. Otherwise the server does
  not start and says why.

**Playing alone**

Nobody else on your server? Almost everything works alone now. Other players are an advantage, not a condition.

- Attack an outpost held by zombies with a single march, without a rally and without waiting. You need an alliance for it, and you
  can found one just for yourself.
- Hordes stop growing at level 3, 5 or 8, depending on the outpost. If you are strong enough for that, you keep it until another
  alliance takes it.
- The daily task "Kamerad" counts donations too.
- Beating off a horde counts as a won defense.
- Your next goal no longer gets stuck at scouting a player.

**Changed**

- The inventory opens supply chests one by one, all of one resource or all at once.
- Give a hero handbooks one by one or all together. No more are used than the hero needs for the last level.
- Marches show which resource they gather.
- Hints open the tab where something waits for you.
- Numbers from 10,000 on are short, for example 12,3k and 10,7M.
- Factory and rally point swapped places.
- The night really lasts until 8:00. Dawn starts then.

**Fixed**

- Your reinforcements fight with everything you have finished, even if you are offline. Until now a finished hospital did not
  count, and the wounded died.
- A base that reaches HQ 15 while its player is away can be attacked at once, not only after the next login. The same goes for
  the end of the newbie protection at HQ 10.
- Text you type in the alliance window no longer disappears when something happens in the game.
- Alliance names are unique with umlauts too.
- The app only says that a message was reported if it was.
- Dialogs are never wider than the display.
- The number on "Mehr" disappears once you have looked at the news. A free laboratory no longer counts.
- Logging out over a slow connection no longer asks you to sign in again.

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
