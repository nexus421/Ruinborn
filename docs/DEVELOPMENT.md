# Development

How to build, run and test Ruinborn. Conventions for the code are in [CLAUDE.md](../CLAUDE.md).

## Modules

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
deployment, releases and admin commands are described in [OPERATIONS.md](OPERATIONS.md).

## Tests

`./gradlew build` runs all tests. The server tests use the real engine with a temporary SQLite file and a controllable
clock. One of them plays random games and checks the basic rules after every step. `./gradlew :server:runSim` runs a balancing simulation over 60 days and writes `sim-result.csv`.
`python3 tools/balance/longrun.py` estimates in seconds how many years the way to HQ 100 takes.

Two server tests compare the game with stored files (E-82). They fail on every change and say what is different.

- `GameNumbersTest` knows every value of `balance.json` and the costs, times and strengths computed from them (`numbers.txt`).
  Confirm an intended change with the first command and check the diff before committing.
- `CompatibilityTest` knows the paths, data formats and answers of every released version (`compat/<version>.json`). It names
  what an older app or a saved game cannot handle. Its KDoc says what to do if such a break is intended. The second command stores a new
  version, see [OPERATIONS.md](OPERATIONS.md#releases).

```bash
./gradlew :server:test --tests '*GameNumbersTest*' -Pruinborn.record
./gradlew :server:test --tests '*CompatibilityTest*' -Pruinborn.record
```

## Graphics and fonts

All graphics come from code. The Python scripts in `tools/sprites` make buildings, units and icons, the Gradle module `tools` paints the landscape.

```bash
python3 tools/sprites/generate.py   # buildings and fortresses to assets/building, other frames to assets-raw/sprites, 5 minutes
./gradlew :tools:paintScenery       # ground, walls and world map to assets/base and assets/world, tile plan to shared/world
./gradlew :tools:generateFonts      # bitmap fonts to assets/fonts and assets-raw/fonts
./gradlew :tools:packTextures       # atlases to assets/atlas, run it last
```

Keep this order: `paintScenery` measures the pictures of the city to know which tiles hide behind a tall house. It writes the landscape and what
may stand where ([shared/world/tiles.txt](../shared/world/tiles.txt)) in one go, never edit that file by hand. It stops if the city has no room for
all groups and nests of `balance.json`.

`BasePictureTest` and `WorldPictureTest` look at the finished pictures: walls without gaps, nothing drawn over something that stands in front of it.

The font is Noto Sans under the SIL Open Font License ([assets-raw/fonts/OFL.txt](../assets-raw/fonts/OFL.txt)).
