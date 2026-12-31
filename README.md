<p align="center">
  <img src="android/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="Ruinborn icon">
</p>

<h1 align="center">Ruinborn</h1>

<p align="center">
  <b>A base building and strategy game for a private server with up to 50 friends.</b><br>
  Build a base in a world full of zombies, train troops and fight with your alliance. On Android, Windows, macOS and
  Linux.
</p>

<p align="center">
  <a href="https://github.com/nexus421/Ruinborn/actions/workflows/build.yml"><img src="https://github.com/nexus421/Ruinborn/actions/workflows/build.yml/badge.svg" alt="Build"></a>
  <a href="https://github.com/nexus421/Ruinborn/releases/latest"><img src="https://img.shields.io/github/v/release/nexus421/Ruinborn?label=release" alt="Latest release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue" alt="License MIT"></a>
</p>

> [!IMPORTANT]
> **Want to play with me?** Write to [ruinborn.cwr0k@passmail.com](mailto:ruinborn.cwr0k@passmail.com) if you want to
> join my server and support the game. The game itself is in German for now.
>
> - **Test phase:** Ruinborn is still being tested, but you can already play it.
> - **Simple and fair:** There is no pay to win. Hard work wins.
> - **Hobby project:** I play it myself and work on it when I have time. My projects
>   [Dirl](https://github.com/nexus421/Dirl) and [Kodic](https://github.com/nexus421/Kodic) come first.

<p align="center">
  <img src="docs/images/base.jpg" width="32%" alt="A base at HQ level 74 with a fusion reactor, workshops, tents and vehicles">
  <img src="docs/images/map.jpg" width="32%" alt="World map with player bases, marches, zombie groups, nests and resource fields">
  <img src="docs/images/minigame.jpg" width="32%" alt="Minigame: towers beside a winding road shoot at a wave of zombies">
  <br>
  <a href="docs/screenshots.md">More screenshots</a>
</p>

## Features

- **Base:** Build up to HQ level 100. Your base starts as a camp and becomes a fortress in eight steps. On the way you unlock eight
  fortresses with their own design, from corrugated sheet to a fusion reactor.
- **Army:** Train infantry, vehicles and shooters in 8 tiers, upgrade old troops and lead them with 7 heroes.
- **Research:** Improve your base and army with 15 technologies.
- **World map:** Fight zombies and nests, gather resources and attack other players around a ruined city.
- **Alliances:** Help each other build, start rallies, reinforce your bases and chat.
- **Boss:** Three times a week a boss appears for an hour. Beat it with your alliance.
- **Outposts:** Alliances fight over nine outposts in the evening and hold them against the weekly horde.
- **Rankings:** Compare yourself and your alliance every week by more than power.
- **Minigame:** Hold off waves of zombies in a small tower defense for in between. You can stop at any time and go on later.
- **Zombie attack:** Once a week a horde stands before your gate. Stop it in the minigame and you get a gift.

It is inspired by a well-known mobile zombie strategy game.

## Fair play

- All progress is earned by playing. There are no in-app purchases, no premium currency and no loot boxes.
- Admins cannot give items to single players, only the same gift to everyone.
- New players are protected for up to 7 days. Until HQ 15, players more than five HQ levels above you cannot attack your
  base.
- If you lose three defenses within 12 hours or stay away for a week, your base gets a shield automatically.
- If you put in more time, you may be stronger. There is no catch-up bonus.

## Play

Write to [ruinborn.cwr0k@passmail.com](mailto:ruinborn.cwr0k@passmail.com) for access to my server. You get its address
and an invite code. Then download the app for your platform from the
[latest release](https://github.com/nexus421/Ruinborn/releases/latest), enter the server address on the login screen and
register with the invite code.

| Platform | File | First start |
| --- | --- | --- |
| Android | `ruinborn.apk` | allow installing from unknown sources once |
| Windows | `ruinborn-windows.msi` | SmartScreen warns about an unknown app: "Weitere Informationen" → "Trotzdem ausführen" |
| macOS (Apple Silicon) | `ruinborn-macos.dmg` | macOS calls the app damaged because it is not signed: run `xattr -dr com.apple.quarantine /Applications/Ruinborn.app` once |
| Linux | `ruinborn-linux.deb` or `ruinborn-linux.tar.gz` | none |

The desktop apps bring their own Java.

## Host your own server

On Debian 13 (LXC container or VPS) with Java 25 or newer installed and a reverse proxy with TLS in front, as root:

```bash
curl -fsSLO https://github.com/nexus421/Ruinborn/releases/latest/download/install.sh && bash install.sh
```

The script asks four questions, installs a hardened systemd service and prints the invite code and what to point the
reverse proxy at. The same command updates it later. Details in [docs/OPERATIONS.md](docs/OPERATIONS.md).

## Status

The desktop client was developed and tested on Linux. The Android app was played on one real phone, all other tests ran
in the emulator. Balancing still needs real play data.

The game is in German only for now. English is planned when the game gets closer to version 1.0, the
[design](docs/superpowers/specs/2026-12-27-english-language-design.md) is ready. Code, comments and documentation are in English.
The [game concept](Ruinborn%20%E2%80%93%20Spielkonzept%20v1.md) is in German.

## Development

Kotlin Multiplatform, libGDX with KTX, Ktor (server and client), SQLite with Exposed. The game rules live in
`commonMain` and are shared by server and clients. You need a JDK from 17 to 26.

```bash
./gradlew build                                           # build and run all tests
./gradlew :server:run --args="--config dev/config.json"   # local server on port 8080
./gradlew :lwjgl3:run                                     # desktop client
```

Register with the invite code `dev`. Modules, the Android build, tests and graphics are described in
[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

## Claude as a fellow player

`tools/player/ruinborn.py` plays one ordinary account through the HTTP API. With [tools/player/GUIDE.md](tools/player/GUIDE.md) Claude can
join a quiet server as a friendly neighbour, for example as a scheduled task. The script cannot attack other players and stops growing when it is
clearly ahead.

`tools/player/neighbours.py` plays five accounts by fixed rules, without any AI. A systemd timer on any small Linux machine starts them. See
[tools/player/NEIGHBOURS.md](tools/player/NEIGHBOURS.md).

## Documentation

- [docs/screenshots.md](docs/screenshots.md): base, world map, minigame and windows of the app
- [docs/DECISIONS.md](docs/DECISIONS.md): decisions and deviations from the concept
- [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md): modules, build, tests, graphics
- [docs/OPERATIONS.md](docs/OPERATIONS.md): configuration, deployment, admin commands, backups
- [docs/DEVLOG.md](docs/DEVLOG.md): implementation log
- [CLAUDE.md](CLAUDE.md): conventions for AI agents working on the code

## How this was made

Ruinborn is 100 % vibe-coded. The code, tests and documentation were generated with Claude Code. The implementation
plan and log are in [docs/superpowers/plans](docs/superpowers/plans) and [docs/DEVLOG.md](docs/DEVLOG.md).

## License

[MIT](LICENSE)
