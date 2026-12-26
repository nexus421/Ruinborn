# Ruinborn

A base building and strategy game for a private server with up to 50 friends. It is inspired by a well-known mobile
zombie strategy game. All progress is earned by playing. There are no in-app purchases.

Build your base, research, train troops and level heroes. Fight zombies and nests on a shared world map, gather
resources, attack other players and join alliances for rallies, help and chat. Alliances take outposts, fight over them
in the evening and hold them against the weekly horde.

## Status

The first version is implemented and playable. The desktop client was developed and tested on Linux. The Android app
was played on one real phone, all other tests ran in the emulator. Balancing still needs real play data.

The game is in German only for now. Code, comments and documentation are in English. The
[game concept](Ruinborn%20%E2%80%93%20Spielkonzept%20v1.md) is in German.

## Play

Ask the owner for access to the test server: you get its address and an invite code. Then download the app for your
platform from the [latest release](https://github.com/nexus421/Ruinborn/releases/latest), enter the server address on
the login screen and register with the invite code.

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
curl -fsSLO https://github.com/nexus421/Ruinborn/releases/latest/download/install.sh
bash install.sh
```

The script asks four questions, installs a hardened systemd service and prints the invite code and what to point the
reverse proxy at. Download and run it again to update. Details in [docs/OPERATIONS.md](docs/OPERATIONS.md).

## Tech stack

Kotlin Multiplatform, libGDX with KTX, Ktor (server and client), SQLite with Exposed. The game rules live in
`commonMain` and are shared by server and clients.

| Module | Content |
| --- | --- |
| `shared` | game rules, formulas, combat, DTOs, balance (`shared/balance/balance.json`) |
| `client` | HTTP and WebSocket client, game state |
| `core` | libGDX client: screens, HUD, dialogs, isometric rendering |
| `lwjgl3` | desktop launcher |
| `desktop` | desktop packages with bundled Java (`.deb`, `.msi`, `.dmg`) |
| `android` | Android launcher (only built if an Android SDK is found) |
| `server` | Ktor server, single-writer engine, SQLite, jobs, admin commands, balancing simulation |
| `tools` | texture packing and bitmap fonts |

## Getting started

Requirements:

- JDK 17 to 26 to start Gradle. The Gradle daemon and the build use Amazon Corretto 25, which is downloaded
  automatically if missing.
- For the Android app only: Android SDK with platform 37.
- For regenerating the graphics only: Python 3 with Pillow, NumPy and SciPy.

```bash
./gradlew build                                           # build and run all tests
./gradlew :server:run --args="--config dev/config.json"   # local server on port 8080
./gradlew :lwjgl3:run                                     # desktop client
```

Register with the invite code `dev`. Registering as `admin` gives admin rights.

Android app in the emulator:

```bash
./gradlew :android:installDebug -Pruinborn.androidServerUrl=http://10.0.2.2:8080
```

Development builds prefill the server field on the login screen with `http://localhost:8080`. Desktop launch options,
deployment, releases and admin commands are described in [docs/OPERATIONS.md](docs/OPERATIONS.md).

## Tests

`./gradlew build` runs 464 tests. The server tests use the real engine with a temporary SQLite file and a controllable
clock. One of them plays random games and checks the basic rules after every step. `./gradlew :server:runSim` runs a balancing simulation over 60 days and writes `sim-result.csv`.
`python3 tools/balance/longrun.py` estimates in seconds how many years the way to HQ 100 takes.

## Graphics and fonts

All graphics come from code. The Python scripts in `tools/sprites` make buildings, units and icons, the Gradle module `tools` paints the landscape.

```bash
python3 tools/sprites/generate.py   # buildings to assets/building, other frames to assets-raw/sprites
./gradlew :tools:paintScenery       # ground, walls and world map to assets/base and assets/world
./gradlew :tools:generateFonts      # bitmap fonts to assets/fonts and assets-raw/fonts
./gradlew :tools:packTextures       # atlases to assets/atlas, run it last
```

The font is Noto Sans under the SIL Open Font License ([assets-raw/fonts/OFL.txt](assets-raw/fonts/OFL.txt)).

## Documentation

- [docs/DECISIONS.md](docs/DECISIONS.md): decisions and deviations from the concept
- [docs/OPERATIONS.md](docs/OPERATIONS.md): configuration, deployment, admin commands, backups
- [docs/DEVLOG.md](docs/DEVLOG.md): implementation log
- [CLAUDE.md](CLAUDE.md): conventions for AI agents working on the code

## How this was made

Ruinborn is 100 % vibe-coded. The code, tests and documentation were generated with Claude Code. The implementation
plan and log are in [docs/superpowers/plans](docs/superpowers/plans) and [docs/DEVLOG.md](docs/DEVLOG.md).

## License

[MIT](LICENSE)
