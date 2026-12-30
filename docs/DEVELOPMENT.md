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
target, and pictures with a palette look like before. `python3 -m unittest discover tools/film` does the same for the shots of the rescue in the intro.

Keep this order: `paintScenery` measures the pictures of the city to know which tiles hide behind a tall house. It writes the landscape and what
may stand where ([shared/world/tiles.txt](../shared/world/tiles.txt)) in one go, never edit that file by hand. It stops if the city has no room for
all groups and nests of `balance.json`.

`BasePictureTest` and `WorldPictureTest` look at the finished pictures: walls without gaps, nothing drawn over something that stands in front of it.
`BaseWaysTest` follows everybody in every stage of the base for some minutes: nobody walks through a house, a tree, a closed gate or somebody else.
`MotionTest`, `FightTest`, `RanksTest` and `WatchTest` do the same for steps, battles, marches and guards.

### Intro film

`tools/film` renders the film the Android app shows at the very first start (E-147). It uses the models of `tools/sprites` and the same path tracer, with
a camera, haze, headlights and motion blur of its own. It only needs the processor and the same programs as `generate.py`, plus ffmpeg for the video.

```bash
python3 tools/film/render.py                      # the whole film, 773 pictures: a night on a fast computer
python3 tools/film/render.py --quality preview    # small and rough, to see the movement
python3 tools/film/render.py --only 5.4 12.6      # single moments in seconds
```

Every picture is a file of its own in `tools/film/out`, so it can be stopped at any time and goes on where it was. With `--part 1/2` and `--part 2/2` two
computers share the work. After a change in the film delete the pictures it concerns. The finished `intro.mp4` belongs into `android/src/main/assets`.

| File in `tools/film` | Content |
| --- | --- |
| `film.cpp`, `frame.py` | the renderer, and how a picture is described to it |
| `face.py`, `family.py` | heads with expressions, the family and the soldiers |
| `car.py`, `sets.py` | the station wagon, the road through the forest, the fortress |
| `shots.py` | the script: who does what when, and where the camera is |
| `render.py` | the program that renders everything |

The font is Noto Sans under the SIL Open Font License ([assets-raw/fonts/OFL.txt](../assets-raw/fonts/OFL.txt)).
