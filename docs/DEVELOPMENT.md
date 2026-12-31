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

## The minigame

The rules of "Zombie-Säuberung" are in `shared/.../siege`, all its numbers in the part `siege` of `balance.json`. App and server have to compute exactly the same,
so only + − × ÷ and `sqrt` are allowed in there. `SiegeGoldenTest` replays recorded runs down to the last bit.

- Changed numbers: `./gradlew :server:siegeSim` shows how far test players come. Then `./gradlew :server:rehearseAlarms` plays all alarms again and
  writes their strengths (about ten minutes), and `SiegeAlarmTest` checks them. Every open run of the players ends with the update.
- Changed rules, so that a run comes out differently: raise `SIEGE_RULES`, record new runs in `golden.json` and raise `MIN_CLIENT_VERSION` to the version
  that brings the change.

## Graphics and fonts

All graphics come from code. The Python scripts in `tools/sprites` make buildings, units and icons, the Gradle module `tools` paints the landscape.

```bash
python3 tools/sprites/generate.py   # buildings and fortresses to assets/building, other frames to assets-raw/sprites
./gradlew :tools:paintScenery       # ground, walls and world map to assets/base and assets/world, tile plan to shared/world
./gradlew :tools:generateFonts      # bitmap fonts to assets/fonts and assets-raw/fonts
./gradlew :tools:packTextures       # atlases to assets/atlas
python3 tools/sprites/shrink.py     # palettes for the finished pages, only before a commit or a release
```

`generate.py` needs Python 3 with numpy, scipy and Pillow (with libimagequant) and a C++ compiler. It compiles its path tracer (`tools/sprites/raytracer`)
into `tools/build` and keeps every rendered picture in `tools/build/sprite-cache`: the first run takes half an hour with 16 threads, later
runs only render what has changed. Any change in `raytracer/` renders everything anew.

| File in `tools/sprites` | Content |
| --- | --- |
| `iso3d.py` | scene, materials, projection, call of the tracer |
| `models.py`, `stages.py`, `parts.py` | buildings and their parts |
| `figures.py`, `gait.py`, `zombies.py` | people and zombies, their poses by phase |
| `city.py`, `outposts.py`, `places.py`, `fortresses.py`, `fortress_base.py`, `gates.py`, `base_shapes.py` | everything else that stands somewhere |
| `world.py`, `scrapyard.py` | fields and nests of the map, the crane and its scrap |
| `effects.py` | smoke, fire, stains, crows, wind turbine |

Things that move on a building (flags, smoke, fire) are not part of its picture. The model only marks the place (`Scene.mark`), the catalog passes it on
(`Look.marks`) and the app draws them. The targets of the shooting range are marked the same way, so shooters and shots find them.

`python3 -m unittest discover tools/sprites` tests what cannot be seen in a finished picture: every shot at the range goes through the model and hits a
target, and pictures with a palette look like before. `python3 -m unittest discover tools/film/blender` does the same for the shots of the intro.

Keep this order: `paintScenery` measures the pictures of the city to know which tiles hide behind a tall house. It writes the landscape and what
may stand where ([shared/world/tiles.txt](../shared/world/tiles.txt)) in one go, never edit that file by hand. It stops if the city has no room for
all groups and nests of `balance.json`.

`BasePictureTest` and `WorldPictureTest` look at the finished pictures: walls without gaps, nothing drawn over something that stands in front of it.
`BaseWaysTest` follows everybody in every stage of the base for some minutes: nobody walks through a house, a tree, a closed gate or somebody else.
`MotionTest`, `FightTest`, `RanksTest` and `WatchTest` do the same for steps, battles, marches and guards.

### Intro film

`tools/film/blender` renders the film the Android app shows at the very first start (E-147, E-150). It is not part of the build and needs a few programs of its
own: [Blender](https://www.blender.org) 5.2 with the add-on MPFB 2 (bodies and skeletons), Python 3 with numpy, scipy and Pillow, and ffmpeg. Trees, grass,
surfaces and skies come from [Poly Haven](https://polyhaven.com) (CC0), `fetch.py` loads them once into `~/.cache/ruinborn-film` (about 1 GB). None of this
lies in the repository, only the finished video does.

```bash
cd tools/film/blender
python3 fetch.py                                                    # trees, surfaces and skies, once
python3 export.py                                                   # the fortress of the game as geometry, after a change of its models
blender -b -P performances.py -- rescue-father hand-son ...         # movement, faces and cloth of single people, the names are in ALL
python3 calm.py rescue-father hand-son ...                          # once for every new performance: cloth that lies still does not tremble
blender -b -P render.py -- --quality preview                        # small and rough, to see the movement
blender -b -P render.py -- --only 5.4 12.6                          # single moments in seconds
./film.sh 4                                                         # the film itself: works for four hours, the next call goes on where it was
python3 cut.py                                                      # glow, grain, fades and the video
```

Every picture is a file of its own in `tools/film/out`, so the work can be stopped at any time. `film.sh` uses the graphics card from the beginning and the
processor from the end of the film, and starts a process again that has not finished a picture for ten minutes. Never run two on the graphics card, they can
block each other. After a change delete the pictures it concerns. The finished `intro.mp4` belongs into `android/src/main/assets`.

| File in `tools/film/blender` | Content |
| --- | --- |
| `script.py` | who is where and does what when, and all cameras, as plain functions of the time |
| `test_script.py` | whether this makes sense: shots hit, nobody stands in somebody else or in the camera, the car stays on its lane (`python3 -m unittest discover tools/film/blender`) |
| `people.py`, `clothes.py`, `cast.py`, `gear.py` | faces, skin, hair, clothes and gear of everybody |
| `moves.py`, `act.py`, `performances.py`, `calm.py` | poses, how they become a performance with falling cloth, and the list of all of them |
| `wagon.py`, `place.py`, `fortress.py` | the cars, the road through the forest, the fortress and the evening sky |
| `stage.py`, `render.py`, `cut.py`, `film.sh` | sets and light of every shot, rendering, the finished film |

A performance reports cloth that is torn away (`REISST AUS`) or gets caught (`LANGSAM`), such a one must not be used. The first version of the film with the path
tracer of the sprites is still in `tools/film` (`render.py`, `film.cpp`), `export.py` uses its fortress.

The font is Noto Sans under the SIL Open Font License ([assets-raw/fonts/OFL.txt](../assets-raw/fonts/OFL.txt)).
