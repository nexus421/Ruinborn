# Release notes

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
