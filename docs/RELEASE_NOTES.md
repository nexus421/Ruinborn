# Release notes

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
